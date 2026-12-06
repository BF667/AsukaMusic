package com.metrolist.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class PoTokenProvider(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val json: Json,
) {
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val callSeq = AtomicInteger(0)

    private var webView: WebView? = null
    private var minterReady = false
    private var minterExpiresAtMs = 0L
    private val tokenCache = LinkedHashMap<String, String>()

    @Volatile
    private var activeCallId = 0

    @Volatile
    private var pendingCallback: CompletableDeferred<String>? = null

    suspend fun prewarm(
        apiKey: String,
        visitorData: String = "",
        cookieHeader: String? = null,
        authHeader: String? = null,
    ) = mutex.withLock {
        val now = System.currentTimeMillis()
        if (minterReady && now < minterExpiresAtMs) return@withLock
        withTimeoutOrNull(20_000L) {
            runCatching {
                initializeMinter(
                    apiKey = apiKey,
                    visitorData = visitorData,
                    cookieHeader = cookieHeader,
                    authHeader = authHeader,
                )
            }
        }
    }

    suspend fun getPoToken(
        identifier: String,
        apiKey: String,
        visitorData: String = "",
        cookieHeader: String? = null,
        authHeader: String? = null,
    ): String? = mutex.withLock {
        if (identifier.isBlank()) return@withLock null
        val now = System.currentTimeMillis()
        if (minterReady && now < minterExpiresAtMs) {
            tokenCache[identifier]?.let { return@withLock it }
        } else {
            tokenCache.clear()
        }

        withTimeoutOrNull(20_000L) {
            runCatching {
                if (!minterReady || now >= minterExpiresAtMs) {
                    tokenCache.clear()
                    initializeMinter(
                        apiKey = apiKey,
                        visitorData = visitorData,
                        cookieHeader = cookieHeader,
                        authHeader = authHeader,
                    )
                }
                mintToken(identifier)
            }.getOrNull()
        }?.also { token ->
            if (tokenCache.size >= 24) {
                val oldestKey = tokenCache.keys.firstOrNull()
                if (oldestKey != null) tokenCache.remove(oldestKey)
            }
            tokenCache[identifier] = token
        }
    }

    private suspend fun initializeMinter(
        apiKey: String,
        visitorData: String,
        cookieHeader: String?,
        authHeader: String?,
    ) {
        val effectiveKey = apiKey.ifBlank { DEFAULT_WEB_API_KEY }
        val challengeObj = withContext(Dispatchers.IO) {
            val url = "https://www.youtube.com/youtubei/v1/att/get?prettyPrint=false&key=$effectiveKey"
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20250401.01.00")
                        put("hl", "en")
                        put("gl", "US")
                        if (visitorData.isNotBlank()) put("visitorData", visitorData)
                    }
                }
                put("engagementType", "ENGAGEMENT_TYPE_UNBOUND")
            }
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Content-Type", "application/json")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .apply {
                    if (!cookieHeader.isNullOrBlank()) header("Cookie", cookieHeader)
                    if (!authHeader.isNullOrBlank()) {
                        header("Authorization", authHeader)
                        header("X-Origin", "https://www.youtube.com")
                    }
                    if (visitorData.isNotBlank()) header("X-Goog-Visitor-Id", visitorData)
                }
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("att/get HTTP ${resp.code}")
                json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            }
        }

        val bgChallenge = challengeObj["bgChallenge"]?.jsonObject ?: error("Missing bgChallenge")
        val interpreterUrlRaw = bgChallenge["interpreterUrl"]?.jsonObject
            ?.get("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue")
            ?.jsonPrimitive?.contentOrNull
            ?: error("Missing interpreterUrl")
        val interpreterUrl = if (interpreterUrlRaw.startsWith("//")) "https:$interpreterUrlRaw" else interpreterUrlRaw
        val program = bgChallenge["program"]?.jsonPrimitive?.contentOrNull ?: error("Missing program")
        val globalName = bgChallenge["globalName"]?.jsonPrimitive?.contentOrNull ?: error("Missing globalName")

        val interpreterJs = withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(interpreterUrl)
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Interpreter HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        }

        val challengePayload = buildJsonObject {
            put("globalName", globalName)
            put("program", program)
            putJsonObject("interpreterJavascript") {
                put("privateDoNotAccessOrElseSafeScriptWrappedValue", interpreterJs)
            }
        }

        val wv = ensureWebView()
        val callId1 = callSeq.incrementAndGet()
        val bgResultJson = evalAsyncJs(
            wv = wv,
            callId = callId1,
            script = """
            (function() {
                runBotGuard($challengePayload).then(function(res) {
                    window._asukaBgSig = res.webPoSignalOutput;
                    PoTokenBridge.onBgResult($callId1, JSON.stringify({ ok: true, response: res.botguardResponse }));
                }).catch(function(err) {
                    PoTokenBridge.onBgResult($callId1, JSON.stringify({ ok: false, error: String(err) }));
                });
            })();
            """.trimIndent(),
        )
        val bgResult = json.parseToJsonElement(bgResultJson).jsonObject
        val botguardResponse = bgResult["response"]?.jsonPrimitive?.contentOrNull
            ?: error("BotGuard failed: ${bgResult["error"]}")

        val (integrityToken, ttlSeconds) = withContext(Dispatchers.IO) {
            val reqKey = "O43z0dpjhgX20SCx4KAo"
            val rpcArray = buildJsonArray {
                add(JsonPrimitive(reqKey))
                add(JsonPrimitive(botguardResponse))
            }
            val req = Request.Builder()
                .url("https://jnn-pa.googleapis.com/\$rpc/google.internal.waa.v1.Waa/Create")
                .post(rpcArray.toString().toRequestBody("application/json+protobuf".toMediaType()))
                .header("Content-Type", "application/json+protobuf")
                .header("X-Goog-Api-Key", WAA_API_KEY)
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Waa/Create HTTP ${resp.code}")
                val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                val token = arr.getOrNull(0)?.jsonPrimitive?.contentOrNull ?: error("Missing integrity token")
                val ttl = arr.getOrNull(1)?.jsonPrimitive?.longOrNull ?: 3600L
                token to ttl
            }
        }

        val callId2 = callSeq.incrementAndGet()
        val minterResult = evalAsyncJs(
            wv = wv,
            callId = callId2,
            script = """
            (function() {
                createPoTokenMinter(window._asukaBgSig, ${JsonPrimitive(integrityToken)}).then(function() {
                    PoTokenBridge.onBgResult($callId2, JSON.stringify({ ok: true }));
                }).catch(function(err) {
                    PoTokenBridge.onBgResult($callId2, JSON.stringify({ ok: false, error: String(err) }));
                });
            })();
            """.trimIndent(),
        )
        val minterObj = json.parseToJsonElement(minterResult).jsonObject
        if (minterObj["ok"]?.jsonPrimitive?.contentOrNull != "true") {
            error("Minter failed: ${minterObj["error"]}")
        }
        minterReady = true
        minterExpiresAtMs = System.currentTimeMillis() + (ttlSeconds * 1000L).coerceAtLeast(60_000L) - 30_000L
    }

    private suspend fun mintToken(identifier: String): String {
        val wv = ensureWebView()
        val idBytes = identifier.toByteArray(Charsets.UTF_8)
        val byteArrayLiteral = idBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
        val callId = callSeq.incrementAndGet()
        val resultJson = evalAsyncJs(
            wv = wv,
            callId = callId,
            script = """
            (function() {
                obtainPoToken(new Uint8Array([$byteArrayLiteral])).then(function(bytes) {
                    var arr = Array.from(bytes);
                    PoTokenBridge.onBgResult($callId, JSON.stringify({ ok: true, bytes: arr }));
                }).catch(function(err) {
                    PoTokenBridge.onBgResult($callId, JSON.stringify({ ok: false, error: String(err) }));
                });
            })();
            """.trimIndent(),
        )
        val obj = json.parseToJsonElement(resultJson).jsonObject
        if (obj["ok"]?.jsonPrimitive?.contentOrNull != "true") {
            error("obtainPoToken failed: ${obj["error"]}")
        }
        val arr: JsonArray = obj["bytes"]?.jsonArray ?: error("Missing bytes")
        val rawBytes = ByteArray(arr.size) { idx -> (arr[idx].jsonPrimitive.content.toInt() and 0xFF).toByte() }
        return Base64.encodeToString(rawBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWebView(): WebView = withContext(Dispatchers.Main) {
        webView?.let {
            it.onResume()
            it.resumeTimers()
            return@withContext it
        }
        val htmlContent = withContext(Dispatchers.IO) {
            context.assets.open("po_token.html").bufferedReader().use { it.readText() }
        }
        suspendCoroutine { cont ->
            val wv = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = WEB_USER_AGENT
                onResume()
                resumeTimers()
            }
            val bridge = object {
                @JavascriptInterface
                fun onJsInitializationProgress(state: String) {
                    // Progress hook expected by po_token.html
                }

                @JavascriptInterface
                fun onBgResult(callId: Int, payload: String) {
                    if (callId == activeCallId) {
                        pendingCallback?.complete(payload)
                    }
                }
            }
            wv.addJavascriptInterface(bridge, "PoTokenBridge")
            var resumed = false
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (resumed) return
                    resumed = true
                    webView = wv
                    cont.resume(wv)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (resumed) return
                    resumed = true
                    webView = wv
                    cont.resume(wv)
                }
            }
            wv.loadDataWithBaseURL("https://www.youtube.com/", htmlContent, "text/html", "UTF-8", null)
        }
    }

    private suspend fun evalAsyncJs(wv: WebView, callId: Int, script: String): String {
        val deferred = CompletableDeferred<String>()
        activeCallId = callId
        pendingCallback = deferred
        mainHandler.post {
            wv.onResume()
            wv.resumeTimers()
            wv.evaluateJavascript(script, null)
        }
        return deferred.await()
    }

    companion object {
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private const val WAA_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        private const val DEFAULT_WEB_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    }
}

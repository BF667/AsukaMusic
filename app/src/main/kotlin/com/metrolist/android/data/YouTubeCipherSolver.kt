package com.metrolist.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

data class CipherInput(
    val url: String,
    val sp: String = "",
    val s: String = "",
)

/**
 * Loads YouTube Music's player base.js inside a lightweight offscreen WebView (served via
 * WebResourceResponse stream to avoid Android's 1 MB Binder limit) and executes YouTube's
 * own signature + n-parameter decipher functions directly in Chromium V8.
 */
class YouTubeCipherSolver(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val callSeq = AtomicInteger(0)

    private var webView: WebView? = null
    private var loadedPlayerUrl: String = ""
    private var cachedSignatureTimestamp: Int? = null
    private var isReady: Boolean = false

    @Volatile
    private var patchedBaseJsBytes: ByteArray = ByteArray(0)

    @Volatile
    private var activeCallId: Int = 0

    @Volatile
    private var pendingCallback: CompletableDeferred<String>? = null

    suspend fun getSignatureTimestamp(preferredJsUrl: String? = null): Int? = mutex.withLock {
        if (isReady && cachedSignatureTimestamp != null) {
            return@withLock cachedSignatureTimestamp
        }
        withTimeoutOrNull(18_000L) {
            runCatching { ensurePlayerLoadedLocked(preferredJsUrl) }
        }
        cachedSignatureTimestamp
    }

    suspend fun prewarm(preferredJsUrl: String? = null) = mutex.withLock {
        if (isReady) return@withLock
        withTimeoutOrNull(18_000L) {
            runCatching { ensurePlayerLoadedLocked(preferredJsUrl) }
        }
    }

    suspend fun decipherUrls(
        inputs: List<CipherInput>,
        preferredJsUrl: String? = null,
    ): List<String?> = mutex.withLock {
        if (inputs.isEmpty()) return@withLock emptyList()

        val ready = withTimeoutOrNull(18_000L) {
            runCatching {
                ensurePlayerLoadedLocked(preferredJsUrl)
                isReady
            }.getOrDefault(false)
        } ?: false

        if (!ready) return@withLock List(inputs.size) { null }

        val wv = webView ?: return@withLock List(inputs.size) { null }
        val payloadJson = buildJsonArray {
            inputs.forEach { item ->
                add(
                    buildJsonObject {
                        put("url", item.url)
                        put("sp", item.sp)
                        put("s", item.s)
                    },
                )
            }
        }.toString()

        val callId = callSeq.incrementAndGet()
        val deferred = CompletableDeferred<String>()
        activeCallId = callId
        pendingCallback = deferred

        val script = """
            (function() {
                try {
                    var fn = window.__asukaDecipher;
                    if (typeof fn !== 'function') {
                        AsukaCipherBridge.onResult($callId, '[]');
                        return;
                    }
                    var items = $payloadJson;
                    var out = items.map(function(it) {
                        try {
                            var obj = fn(it.url, it.sp || '', it.s || '');
                            if (!obj) return null;
                            var proto = Object.getPrototypeOf(obj);
                            var names = Object.getOwnPropertyNames(proto);
                            for (var i = 0; i < names.length; i++) {
                                var k = names[i];
                                if (k === 'constructor') continue;
                                if (typeof obj[k] === 'function' && obj[k].length === 1) {
                                    try { obj[k]('n'); break; } catch (e) {}
                                }
                            }
                            for (var j = 0; j < names.length; j++) {
                                var m = names[j];
                                if (m === 'constructor' || m === 'clone') continue;
                                if (typeof obj[m] === 'function' && obj[m].length === 0) {
                                    try {
                                        var res = obj[m]();
                                        if (typeof res === 'string' && res.indexOf('https://') === 0) {
                                            return res;
                                        }
                                    } catch (e) {}
                                }
                            }
                            return null;
                        } catch (e) {
                            return null;
                        }
                    });
                    AsukaCipherBridge.onResult($callId, JSON.stringify(out));
                } catch (err) {
                    AsukaCipherBridge.onResult($callId, '[]');
                }
            })();
        """.trimIndent()

        mainHandler.post {
            wv.onResume()
            wv.resumeTimers()
            wv.evaluateJavascript(script, null)
        }

        val rawResult = withTimeoutOrNull(8_000L) { deferred.await() } ?: "[]"
        runCatching {
            val arr = json.parseToJsonElement(rawResult).jsonArray
            List(inputs.size) { idx ->
                val elem = arr.getOrNull(idx) as? JsonPrimitive
                elem?.contentOrNull?.takeIf { it.startsWith("https://") }
            }
        }.getOrDefault(List(inputs.size) { null })
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensurePlayerLoadedLocked(preferredJsUrl: String?) {
        if (isReady && webView != null && (preferredJsUrl.isNullOrBlank() || preferredJsUrl == loadedPlayerUrl)) {
            return
        }

        val resolvedJsUrl = preferredJsUrl?.takeIf { it.isNotBlank() } ?: fetchMusicBaseJsUrl()
            ?: error("Could not locate YouTube Music player script")

        val rawJs = withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(resolvedJsUrl)
                .header("User-Agent", CHROME_USER_AGENT)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("base.js HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        }
        if (rawJs.isBlank()) error("Empty base.js")

        cachedSignatureTimestamp = Regex("""signatureTimestamp\s*:\s*(\d+)""")
            .find(rawJs)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()

        val patchedJs = patchDecipherFunction(rawJs) ?: error("Could not locate decipher entry in base.js")
        patchedBaseJsBytes = patchedJs.toByteArray(Charsets.UTF_8)

        val loadDeferred = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            webView?.apply {
                stopLoading()
                destroy()
            }
            val wv = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = CHROME_USER_AGENT
                onResume()
                resumeTimers()
            }
            val bridge = object {
                @JavascriptInterface
                fun onPlayerScriptReady(ok: Boolean) {
                    if (!loadDeferred.isCompleted) {
                        loadDeferred.complete(ok)
                    }
                }

                @JavascriptInterface
                fun onResult(callId: Int, jsonArrayStr: String) {
                    if (callId == activeCallId) {
                        pendingCallback?.complete(jsonArrayStr)
                    }
                }
            }
            wv.addJavascriptInterface(bridge, "AsukaCipherBridge")
            wv.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString().orEmpty()
                    if (reqUrl == VIRTUAL_PLAYER_JS_URL) {
                        return WebResourceResponse(
                            "application/javascript",
                            "utf-8",
                            ByteArrayInputStream(patchedBaseJsBytes),
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
            webView = wv
            val bootstrapHtml = """
                <!DOCTYPE html>
                <html><head><meta charset="utf-8"></head><body>
                <script src="$VIRTUAL_PLAYER_JS_URL"></script>
                <script>
                  AsukaCipherBridge.onPlayerScriptReady(typeof window.__asukaDecipher === 'function');
                </script>
                </body></html>
            """.trimIndent()
            wv.loadDataWithBaseURL("https://music.youtube.com/", bootstrapHtml, "text/html", "UTF-8", null)
        }

        val ok = withTimeoutOrNull(10_000L) { loadDeferred.await() } ?: false
        if (!ok) {
            isReady = false
            error("base.js decipher bootstrap failed")
        }
        loadedPlayerUrl = resolvedJsUrl
        isReady = true
    }

    private suspend fun fetchMusicBaseJsUrl(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://music.youtube.com/")
                .header("User-Agent", CHROME_USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val rel = Regex("""(/s/player/[a-zA-Z0-9_-]+/[^"']+/base\.js)""")
                    .find(html)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?: return@use null
                "https://music.youtube.com$rel"
            }
        }.getOrNull()
    }

    private fun patchDecipherFunction(js: String): String? {
        val primary = Regex(
            """([;}\n])([a-zA-Z0-9_${'$'}]+)=function\(([a-zA-Z0-9_${'$'}]+),([a-zA-Z0-9_${'$'}]+)="",([a-zA-Z0-9_${'$'}]+)=""\)\{\3=new [^;]+?;\3\.set\("alr","yes"\)""",
        )
        val secondary = Regex(
            """([;}\n])([a-zA-Z0-9_${'$'}]+)=function\(([a-zA-Z0-9_${'$'}]+),([a-zA-Z0-9_${'$'}]+)(?:="")?,([a-zA-Z0-9_${'$'}]+)(?:="")?\)\{\3=new [^;]+?;\3\.set\("alr","yes"\)""",
        )
        val match = primary.find(js) ?: secondary.find(js) ?: return null
        val prefix = match.groupValues[1]
        val fnName = match.groupValues[2]
        val fullStart = match.range.first
        val targetPrefix = "$prefix$fnName=function("
        val replacementPrefix = "${prefix}window.__asukaDecipher=$fnName=function("
        val segment = js.substring(fullStart, (fullStart + targetPrefix.length + 12).coerceAtMost(js.length))
        if (!segment.startsWith(targetPrefix)) return null
        return buildString(js.length + 32) {
            append(js, 0, fullStart)
            append(replacementPrefix)
            append(js, fullStart + targetPrefix.length, js.length)
        }
    }

    companion object {
        private const val VIRTUAL_PLAYER_JS_URL = "https://music.youtube.com/__asuka_player_base.js"
        private const val CHROME_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }
}

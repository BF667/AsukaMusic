package com.metrolist.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed class WebStreamOutcome {
    data class Success(val stream: ResolvedStream) : WebStreamOutcome()
    data class LoginRequired(val reason: String) : WebStreamOutcome()
    data object Unavailable : WebStreamOutcome()
}

class WebViewStreamResolver(
    private val context: Context,
) {
    private val mutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val seq = AtomicInteger(0)

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private var webView: WebView? = null
    private var resolvedUserAgent: String = ""

    @Volatile
    private var activeId: Int = 0

    @Volatile
    private var activeOrigin: String = "https://music.youtube.com"

    @Volatile
    private var activeDeferred: CompletableDeferred<WebStreamOutcome>? = null

    suspend fun resolveAudioStream(videoId: String): WebStreamOutcome = mutex.withLock {
        if (videoId.isBlank()) return@withLock WebStreamOutcome.Unavailable

        activeOrigin = "https://music.youtube.com"
        val musicOutcome = loadAndCapture(
            url = "https://music.youtube.com/watch?v=$videoId",
            timeoutMs = 8_500L,
        )
        if (musicOutcome is WebStreamOutcome.Success || musicOutcome is WebStreamOutcome.LoginRequired) {
            return@withLock musicOutcome
        }

        activeOrigin = "https://m.youtube.com"
        loadAndCapture(
            url = "https://m.youtube.com/watch?v=$videoId",
            timeoutMs = 8_500L,
        )
    }

    private suspend fun loadAndCapture(url: String, timeoutMs: Long): WebStreamOutcome {
        val wv = ensureWebView()
        val deferred = CompletableDeferred<WebStreamOutcome>()
        val attemptId = seq.incrementAndGet()
        activeId = attemptId
        activeDeferred = deferred

        withContext(Dispatchers.Main) {
            wv.onResume()
            wv.resumeTimers()
            wv.loadUrl(url)
        }

        val result = withTimeoutOrNull(timeoutMs) {
            deferred.await()
        } ?: WebStreamOutcome.Unavailable

        withContext(Dispatchers.Main) {
            if (activeId == attemptId) {
                activeDeferred = null
                wv.stopLoading()
                wv.loadUrl("about:blank")
            }
        }
        return result
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureWebView(): WebView = withContext(Dispatchers.Main) {
        webView?.let { return@withContext it }

        val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault(
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36",
        )
        resolvedUserAgent = ua

        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = ua
            onResume()
            resumeTimers()
        }

        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(wv, true)
        }

        val bridge = object {
            @JavascriptInterface
            fun onLoginRequired(reason: String) {
                activeDeferred?.complete(WebStreamOutcome.LoginRequired(reason))
            }
        }
        wv.addJavascriptInterface(bridge, "AsukaStreamBridge")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val method = request.method ?: "GET"
                val lower = reqUrl.lowercase()

                if (lower.contains("manifest.googlevideo.com") || lower.contains(".m3u8")) {
                    if (method.equals("GET", ignoreCase = true)) {
                        val headers = buildStreamHeaders()
                        if (verifyCandidateUrl(reqUrl, headers, isHls = true)) {
                            activeDeferred?.complete(
                                WebStreamOutcome.Success(
                                    ResolvedStream(
                                        url = reqUrl,
                                        userAgent = resolvedUserAgent,
                                        isHls = true,
                                        clientName = "WEB_HLS",
                                        headers = headers,
                                    ),
                                ),
                            )
                            return emptyResponse()
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                if (lower.contains("googlevideo.com/videoplayback")) {
                    val isAudio = lower.contains("mime=audio") || lower.contains("mime%3daudio")
                    val isProgressiveMp4 = lower.contains("itag=18") && (lower.contains("mime=video") || lower.contains("mime%3dvideo"))

                    if ((isAudio || isProgressiveMp4) && method.equals("GET", ignoreCase = true)) {
                        val cleaned = stripStreamingChunkParams(reqUrl)
                        val headers = buildStreamHeaders()
                        if (verifyCandidateUrl(cleaned, headers, isHls = false)) {
                            activeDeferred?.complete(
                                WebStreamOutcome.Success(
                                    ResolvedStream(
                                        url = cleaned,
                                        userAgent = resolvedUserAgent,
                                        isHls = false,
                                        clientName = "WEB_PLAYER",
                                        headers = headers,
                                    ),
                                ),
                            )
                            return emptyResponse()
                        }
                    }
                    if (lower.contains("mime=video") || lower.contains("mime%3dvideo")) {
                        return emptyResponse()
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                if (loadedUrl == null || loadedUrl == "about:blank") return
                mainHandler.post {
                    view?.evaluateJavascript(
                        """
                        (function() {
                            try {
                                document.querySelectorAll('audio,video').forEach(function(m) {
                                    m.muted = true;
                                    m.volume = 0;
                                    if (m.paused) { try { m.play(); } catch(e) {} }
                                });
                                var pr = window.ytInitialPlayerResponse;
                                if (pr && pr.playabilityStatus && pr.playabilityStatus.status === 'LOGIN_REQUIRED') {
                                    AsukaStreamBridge.onLoginRequired(pr.playabilityStatus.reason || 'Sign in to confirm you\u2019re not a bot');
                                    return;
                                }
                                var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                                if (bodyText.indexOf('Sign in to confirm you') !== -1 || bodyText.indexOf('confirm you\u2019re not a bot') !== -1) {
                                    AsukaStreamBridge.onLoginRequired('Sign in to confirm you\u2019re not a bot');
                                }
                            } catch (e) {}
                        })();
                        """.trimIndent(),
                        null,
                    )
                }
            }
        }

        webView = wv
        wv
    }

    private fun buildStreamHeaders(): Map<String, String> {
        val origin = activeOrigin
        val map = LinkedHashMap<String, String>()
        map["User-Agent"] = resolvedUserAgent
        map["Origin"] = origin
        map["Referer"] = "$origin/"
        val cookie = runCatching { CookieManager.getInstance().getCookie(origin).orEmpty() }.getOrDefault("")
        if (cookie.isNotBlank()) {
            map["Cookie"] = cookie
        }
        return map
    }

    private fun verifyCandidateUrl(url: String, headers: Map<String, String>, isHls: Boolean): Boolean {
        return runCatching {
            val builder = Request.Builder().url(url)
            headers.forEach { (k, v) -> builder.header(k, v) }
            if (!isHls) {
                builder.header("Range", "bytes=0-1023")
            }
            probeClient.newCall(builder.build()).execute().use { resp ->
                if (resp.code !in 200..299) return@use false
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (isHls) {
                    val body = resp.body?.string().orEmpty()
                    body.contains("#EXTM3U")
                } else {
                    !contentType.startsWith("text/html") && !contentType.startsWith("text/plain")
                }
            }
        }.getOrDefault(false)
    }

    private fun stripStreamingChunkParams(rawUrl: String): String {
        val qIdx = rawUrl.indexOf('?')
        if (qIdx < 0) return rawUrl
        val base = rawUrl.substring(0, qIdx)
        val query = rawUrl.substring(qIdx + 1)
        val dropKeys = setOf("ump", "srfvp", "range", "rn", "rbuf", "alr")
        val kept = query.split("&").filter { pair ->
            val eq = pair.indexOf('=')
            val key = (if (eq >= 0) pair.substring(0, eq) else pair).lowercase()
            key.isNotBlank() && key !in dropKeys
        }
        return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
    }

    private fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}

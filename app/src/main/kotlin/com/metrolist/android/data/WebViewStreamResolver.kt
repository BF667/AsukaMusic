package com.metrolist.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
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
import java.io.ByteArrayInputStream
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

    private var webView: WebView? = null
    private var resolvedUserAgent: String = ""

    @Volatile
    private var activeId: Int = 0

    @Volatile
    private var activeDeferred: CompletableDeferred<WebStreamOutcome>? = null

    suspend fun resolveAudioStream(videoId: String): WebStreamOutcome = mutex.withLock {
        if (videoId.isBlank()) return@withLock WebStreamOutcome.Unavailable

        val musicOutcome = loadAndCapture(
            url = "https://music.youtube.com/watch?v=$videoId",
            timeoutMs = 7_500L,
        )
        if (musicOutcome is WebStreamOutcome.Success || musicOutcome is WebStreamOutcome.LoginRequired) {
            return@withLock musicOutcome
        }

        loadAndCapture(
            url = "https://m.youtube.com/watch?v=$videoId",
            timeoutMs = 7_500L,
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
                if (reqUrl.contains("googlevideo.com/videoplayback")) {
                    val lower = reqUrl.lowercase()
                    val isAudio = lower.contains("mime=audio") || lower.contains("mime%3daudio")
                    val isProgressiveMp4 = lower.contains("itag=18") && (lower.contains("mime=video") || lower.contains("mime%3dvideo"))

                    if (isAudio || isProgressiveMp4) {
                        val cleaned = stripStreamingChunkParams(reqUrl)
                        activeDeferred?.complete(
                            WebStreamOutcome.Success(
                                ResolvedStream(
                                    url = cleaned,
                                    userAgent = resolvedUserAgent,
                                    isHls = false,
                                    clientName = "WEB_PLAYER",
                                ),
                            ),
                        )
                        return emptyResponse()
                    }
                    // Block non-audio video streams to save bandwidth and prevent video buffering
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

    private fun stripStreamingChunkParams(rawUrl: String): String {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
        val builder = uri.buildUpon().clearQuery()
        val dropKeys = setOf("ump", "srfvp", "range", "rn", "rbuf", "alr")
        for (name in uri.queryParameterNames) {
            if (name.lowercase() !in dropKeys) {
                uri.getQueryParameters(name).forEach { v ->
                    builder.appendQueryParameter(name, v)
                }
            }
        }
        return builder.build().toString()
    }

    private fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}

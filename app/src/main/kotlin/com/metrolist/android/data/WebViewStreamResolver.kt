package com.metrolist.android.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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
    private val authStore: YouTubeAuthStore? = null,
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

        // Sync persisted cookies into CookieManager if needed
        syncSavedCookiesIfMissing()

        // Prefer m.youtube.com with MediaSource disabled so YouTube emits progressive/HLS GET URLs
        // instead of SABR POST chunks, while carrying full logged-in CookieManager cookies.
        activeOrigin = "https://m.youtube.com"
        val mobileOutcome = loadAndCapture(
            url = "https://m.youtube.com/watch?v=$videoId",
            timeoutMs = 9_000L,
        )
        if (mobileOutcome is WebStreamOutcome.Success) {
            return@withLock mobileOutcome
        }

        activeOrigin = "https://music.youtube.com"
        val musicOutcome = loadAndCapture(
            url = "https://music.youtube.com/watch?v=$videoId",
            timeoutMs = 8_500L,
        )
        if (musicOutcome is WebStreamOutcome.Success) {
            return@withLock musicOutcome
        }

        if (musicOutcome is WebStreamOutcome.LoginRequired) musicOutcome else mobileOutcome
    }

    private suspend fun syncSavedCookiesIfMissing() = withContext(Dispatchers.Main) {
        val saved = authStore?.state?.value?.cookie.orEmpty()
        if (saved.isBlank()) return@withContext
        runCatching {
            val cm = CookieManager.getInstance()
            val existing = cm.getCookie("https://music.youtube.com").orEmpty()
            if (extractSapisid(existing) == null) {
                saved.split(";").forEach { rawCookie ->
                    val trimmed = rawCookie.trim()
                    if (trimmed.contains("=")) {
                        cm.setCookie("https://music.youtube.com", trimmed)
                        cm.setCookie("https://www.youtube.com", trimmed)
                        cm.setCookie("https://m.youtube.com", trimmed)
                    }
                }
                cm.flush()
            }
        }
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

            @JavascriptInterface
            fun onDirectMediaUrl(mediaUrl: String) {
                if (!mediaUrl.startsWith("https://")) return
                val isHls = mediaUrl.contains(".m3u8", ignoreCase = true) ||
                    mediaUrl.contains("manifest.googlevideo.com", ignoreCase = true)
                val cleaned = if (isHls) mediaUrl else stripStreamingChunkParams(mediaUrl)
                val headers = buildStreamHeaders()
                if (verifyCandidateUrl(cleaned, headers, isHls = isHls)) {
                    activeDeferred?.complete(
                        WebStreamOutcome.Success(
                            ResolvedStream(
                                url = cleaned,
                                userAgent = resolvedUserAgent,
                                isHls = isHls,
                                clientName = if (isHls) "WEB_HLS" else "WEB_PLAYER",
                                headers = headers,
                            ),
                        ),
                    )
                }
            }
        }
        wv.addJavascriptInterface(bridge, "AsukaStreamBridge")

        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (url == null || url == "about:blank") return
                // Disable MediaSource so YouTube mobile falls back to direct progressive/HLS URLs
                // instead of POST SABR chunks.
                view?.evaluateJavascript(
                    """
                    (function() {
                        try {
                            Object.defineProperty(window, 'MediaSource', { value: undefined, configurable: true });
                            Object.defineProperty(window, 'ManagedMediaSource', { value: undefined, configurable: true });
                        } catch (e) {}
                    })();
                    """.trimIndent(),
                    null,
                )
            }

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
                                var btn = document.querySelector('#play-pause-button, tp-yt-paper-icon-button.play-pause-button, button.ytp-play-button, button[aria-label="Play"]');
                                if (btn) { try { btn.click(); } catch(e) {} }
                                document.querySelectorAll('audio,video').forEach(function(m) {
                                    m.muted = true;
                                    m.volume = 0;
                                    var src = m.currentSrc || m.src || '';
                                    if (src.indexOf('https://') === 0 && src.indexOf('googlevideo.com') !== -1) {
                                        AsukaStreamBridge.onDirectMediaUrl(src);
                                    }
                                    if (m.paused) { try { m.play(); } catch(e) {} }
                                });
                                var pr = window.ytInitialPlayerResponse;
                                if (pr && pr.playabilityStatus && pr.playabilityStatus.status === 'LOGIN_REQUIRED') {
                                    AsukaStreamBridge.onLoginRequired(pr.playabilityStatus.reason || 'Sign in to confirm you\u2019re not a bot');
                                    return;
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
            .ifBlank { authStore?.currentCookieOrWebView(origin).orEmpty() }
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

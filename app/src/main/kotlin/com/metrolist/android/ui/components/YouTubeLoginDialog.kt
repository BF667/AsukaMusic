package com.metrolist.android.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrolist.android.R
import com.metrolist.android.data.extractSapisid

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeLoginDialog(
    onDismiss: () -> Unit,
    onAuthenticated: (cookie: String, visitorData: String, dataSyncId: String, authUser: String) -> Unit,
) {
    var isLoading by remember { mutableStateOf(true) }
    var onYouTubeMusic by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var completing by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val popupViews = remember { mutableListOf<WebView>() }

    fun cleanConfigValue(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim().removePrefix("\"").removeSuffix("\"")
        return if (trimmed == "null" || trimmed == "undefined") "" else trimmed
    }

    fun tryCompleteAuth(view: WebView?, forceManual: Boolean) {
        if (view == null || completing) return
        val cm = CookieManager.getInstance()
        cm.flush()
        val ytmCookie = cm.getCookie("https://music.youtube.com").orEmpty()
        val ytCookie = cm.getCookie("https://www.youtube.com").orEmpty()
        val bestCookie = if (extractSapisid(ytmCookie) != null) ytmCookie else ytCookie
        if (extractSapisid(bestCookie) == null) {
            if (forceManual) {
                errorText = "Sign in completely on YouTube Music before tapping Done."
            }
            return
        }

        completing = true
        view.evaluateJavascript(
            """
            (function() {
                var cfg = (window.yt && window.yt.config_) ? window.yt.config_ : {};
                return JSON.stringify({
                    visitorData: cfg.VISITOR_DATA || "",
                    dataSyncId: cfg.DATASYNC_ID || "",
                    authUser: cfg.SESSION_INDEX || "0"
                });
            })();
            """.trimIndent(),
        ) { rawJson ->
            val cleaned = rawJson
                ?.removePrefix("\"")?.removeSuffix("\"")
                ?.replace("\\\"", "\"")
                ?.replace("\\\\", "\\")
                .orEmpty()
            val visitor = Regex("\"visitorData\":\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)
                ?.let(::cleanConfigValue).orEmpty()
            val dataSyncRaw = Regex("\"dataSyncId\":\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)
                ?.let(::cleanConfigValue).orEmpty()
            val dataSyncId = dataSyncRaw.substringBefore("||").trim()
            val authUser = Regex("\"authUser\":\"?([^\",}]*)\"?").find(cleaned)?.groupValues?.getOrNull(1)
                ?.let(::cleanConfigValue).orEmpty().ifBlank { "0" }

            onAuthenticated(bestCookie, visitor, dataSyncId, authUser)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            popupViews.forEach { pv ->
                pv.stopLoading()
                pv.destroy()
            }
            popupViews.clear()
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("youtube_login_dialog"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("yt_login_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cancel),
                        )
                    }
                    Text(
                        text = stringResource(R.string.yt_sign_in_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { tryCompleteAuth(webViewRef, forceManual = true) },
                        enabled = onYouTubeMusic && !completing,
                        modifier = Modifier.testTag("yt_login_done"),
                    ) {
                        Text(
                            text = stringResource(R.string.action_done),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (isLoading || completing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    setSupportMultipleWindows(true)
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                        errorText = null
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
                                        onYouTubeMusic = host.endsWith("youtube.com")
                                        if (host == "music.youtube.com") {
                                            tryCompleteAuth(view, forceManual = false)
                                        }
                                    }

                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
                                        onYouTubeMusic = host.endsWith("youtube.com")
                                        if (host == "music.youtube.com") {
                                            tryCompleteAuth(view, forceManual = false)
                                        }
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isLoading = false
                                            errorText = error?.description?.toString() ?: "Page load error"
                                        }
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onCreateWindow(
                                        view: WebView,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message,
                                    ): Boolean {
                                        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                                        val popup = WebView(view.context).apply {
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(
                                                    pv: WebView?,
                                                    req: WebResourceRequest?,
                                                ): Boolean {
                                                    val target = req?.url?.toString() ?: return false
                                                    view.loadUrl(target)
                                                    return true
                                                }
                                            }
                                        }
                                        popupViews += popup
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }
                                }

                                loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com")
                            }
                        },
                    )

                    errorText?.let { err ->
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(16.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(onClick = {
                                    errorText = null
                                    webViewRef?.reload()
                                }) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }

                    if (completing) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = stringResource(R.string.yt_signing_in),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

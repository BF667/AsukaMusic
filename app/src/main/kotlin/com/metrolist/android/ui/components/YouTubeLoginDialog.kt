package com.metrolist.android.ui.components

import android.accounts.Account
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrolist.android.R
import com.metrolist.android.data.extractSapisid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

private const val YTM_CONTINUE_URL = "https://music.youtube.com"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeLoginDialog(
    onDismiss: () -> Unit,
    onAuthenticated: (
        cookie: String,
        visitorData: String,
        dataSyncId: String,
        authUser: String,
        accountLabel: String,
    ) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    var selectedAccount by remember { mutableStateOf<Account?>(null) }
    var targetLoadUrl by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var isResolvingAccountToken by remember { mutableStateOf(false) }
    var pickerDismissedWithoutSelection by remember { mutableStateOf(false) }
    var onYouTubeMusic by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var completing by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val popupViews = remember { mutableListOf<WebView>() }

    fun accountChooserUrlFor(email: String?): String {
        val encodedContinue = URLEncoder.encode(YTM_CONTINUE_URL, "UTF-8")
        return if (!email.isNullOrBlank()) {
            val encodedEmail = URLEncoder.encode(email, "UTF-8")
            "https://accounts.google.com/AccountChooser?Email=$encodedEmail&service=youtube&continue=$encodedContinue"
        } else {
            "https://accounts.google.com/AccountChooser?service=youtube&continue=$encodedContinue"
        }
    }

    lateinit var resolveTokenForAccount: (Account) -> Unit

    val tokenConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val acct = selectedAccount
        if (res.resultCode == Activity.RESULT_OK && acct != null) {
            resolveTokenForAccount(acct)
        } else {
            isResolvingAccountToken = false
            targetLoadUrl = accountChooserUrlFor(acct?.name)
        }
    }

    resolveTokenForAccount = { account ->
        selectedAccount = account
        isResolvingAccountToken = true
        pickerDismissedWithoutSelection = false
        errorText = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val am = AccountManager.get(context)
                    val authTokenType = "weblogin:service=youtube&continue=${URLEncoder.encode(YTM_CONTINUE_URL, "UTF-8")}"
                    val future = am.getAuthToken(
                        account,
                        authTokenType,
                        null,
                        activity,
                        null,
                        null,
                    )
                    future.result
                }
            }
            val bundle = outcome.getOrNull()
            @Suppress("DEPRECATION")
            val consentIntent = bundle?.getParcelable<Intent>(AccountManager.KEY_INTENT)
            val webLoginUrl = bundle?.getString(AccountManager.KEY_AUTHTOKEN)

            when {
                consentIntent != null -> {
                    tokenConsentLauncher.launch(consentIntent)
                }
                !webLoginUrl.isNullOrBlank() -> {
                    isResolvingAccountToken = false
                    targetLoadUrl = webLoginUrl
                    webViewRef?.loadUrl(webLoginUrl)
                }
                else -> {
                    isResolvingAccountToken = false
                    val fallbackUrl = accountChooserUrlFor(account.name)
                    targetLoadUrl = fallbackUrl
                    webViewRef?.loadUrl(fallbackUrl)
                }
            }
        }
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val name = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME).orEmpty()
            val type = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE) ?: "com.google"
            if (name.isNotBlank()) {
                resolveTokenForAccount(Account(name, type))
            } else {
                pickerDismissedWithoutSelection = true
            }
        } else {
            pickerDismissedWithoutSelection = true
        }
    }

    fun launchSystemAccountPicker() {
        pickerDismissedWithoutSelection = false
        errorText = null
        val intent = AccountManager.newChooseAccountIntent(
            selectedAccount,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null,
        )
        val canHandle = intent.resolveActivity(context.packageManager) != null
        if (canHandle) {
            accountPickerLauncher.launch(intent)
        } else {
            targetLoadUrl = accountChooserUrlFor(selectedAccount?.name)
        }
    }

    LaunchedEffect(Unit) {
        launchSystemAccountPicker()
    }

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
                errorText = "Select your account and complete sign-in before tapping Done."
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

            onAuthenticated(bestCookie, visitor, dataSyncId, authUser, selectedAccount?.name.orEmpty())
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.yt_sign_in_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        selectedAccount?.name?.takeIf { it.isNotBlank() }?.let { email ->
                            Text(
                                text = email,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { launchSystemAccountPicker() },
                            modifier = Modifier.testTag("yt_login_switch_account"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.yt_switch_account))
                        }
                        if (targetLoadUrl != null) {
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
                    }
                }

                if (isLoading || completing || isResolvingAccountToken) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val activeUrl = targetLoadUrl
                    if (activeUrl != null) {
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

                                    loadUrl(activeUrl)
                                }
                            },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        modifier = Modifier.size(64.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.AccountCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(38.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.yt_select_google_account),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = stringResource(R.string.yt_select_account_sub),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = { launchSystemAccountPicker() },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("yt_pick_account_btn"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.yt_select_google_account),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (pickerDismissedWithoutSelection) {
                                        OutlinedButton(
                                            onClick = { targetLoadUrl = accountChooserUrlFor(null) },
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("yt_account_chooser_btn"),
                                        ) {
                                            Text(stringResource(R.string.yt_use_browser_chooser))
                                        }
                                    }
                                }
                            }
                        }
                    }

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

                    if (completing || isResolvingAccountToken) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = selectedAccount?.name?.let { "Connecting $it…" }
                                            ?: stringResource(R.string.yt_signing_in),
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

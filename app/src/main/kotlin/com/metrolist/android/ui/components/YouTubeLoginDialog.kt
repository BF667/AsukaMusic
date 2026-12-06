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
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonAddAlt
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.common.AccountPicker
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.metrolist.android.R
import com.metrolist.android.data.extractSapisid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import kotlin.math.abs

private const val YTM_CONTINUE_URL = "https://music.youtube.com"

private val GoogleSheetBg = Color(0xFFFFFFFF)
private val GoogleTitleInk = Color(0xFF1F1F1F)
private val GoogleSubtitleInk = Color(0xFF444746)
private val GoogleDivider = Color(0xFFE0E3E7)
private val GoogleBlue = Color(0xFF1A73E8)
private val AvatarPalette = listOf(
    Color(0xFF1A73E8),
    Color(0xFFE91E63),
    Color(0xFF8E24AA),
    Color(0xFF2E7D32),
    Color(0xFFEF6C00),
    Color(0xFF00838F),
)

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

    val appIconBitmap = remember(context) {
        runCatching {
            context.packageManager
                .getApplicationIcon(context.applicationInfo)
                .toBitmap(width = 160, height = 160)
                .asImageBitmap()
        }.getOrNull()
    }

    var visibleDeviceAccounts by remember {
        mutableStateOf(
            runCatching { AccountManager.get(context).getAccountsByType("com.google").toList() }
                .getOrDefault(emptyList()),
        )
    }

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

    fun refreshVisibleAccounts() {
        visibleDeviceAccounts = runCatching {
            AccountManager.get(context).getAccountsByType("com.google").toList()
        }.getOrDefault(emptyList())
    }

    fun accountChooserUrlFor(email: String?): String {
        val encodedContinue = URLEncoder.encode(YTM_CONTINUE_URL, "UTF-8")
        return if (!email.isNullOrBlank()) {
            val encodedEmail = URLEncoder.encode(email, "UTF-8")
            "https://accounts.google.com/AccountChooser?Email=$encodedEmail&service=youtube&continue=$encodedContinue"
        } else {
            "https://accounts.google.com/AccountChooser?service=youtube&continue=$encodedContinue"
        }
    }

    fun addSessionUrl(): String {
        val encodedContinue = URLEncoder.encode(YTM_CONTINUE_URL, "UTF-8")
        return "https://accounts.google.com/AddSession?service=youtube&continue=$encodedContinue"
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
            val authTokenType = "weblogin:service=youtube&continue=${URLEncoder.encode(YTM_CONTINUE_URL, "UTF-8")}"

            // 1. Prefer Play Services GoogleAuthUtil.getToken for frictionless device SSO into YouTube Music
            var consentIntent: Intent? = null
            var webLoginUrl: String? = null

            val gmsResult = withContext(Dispatchers.IO) {
                try {
                    val token = GoogleAuthUtil.getToken(context, account, authTokenType)
                    Pair<String?, Intent?>(token, null)
                } catch (recoverable: UserRecoverableAuthException) {
                    Pair<String?, Intent?>(null, recoverable.intent)
                } catch (_: Throwable) {
                    Pair<String?, Intent?>(null, null)
                }
            }
            webLoginUrl = gmsResult.first
            consentIntent = gmsResult.second

            // 2. Secondary fallback via Android AccountManager.getAuthToken if Play Services didn't return a URL/intent
            if (webLoginUrl.isNullOrBlank() && consentIntent == null) {
                val bundle = withContext(Dispatchers.IO) {
                    runCatching {
                        val am = AccountManager.get(context)
                        val future = if (activity != null) {
                            am.getAuthToken(account, authTokenType, null, activity, null, null)
                        } else {
                            am.getAuthToken(account, authTokenType, null, false, null, null)
                        }
                        future.result
                    }.getOrNull()
                }
                @Suppress("DEPRECATION")
                consentIntent = bundle?.getParcelable(AccountManager.KEY_INTENT)
                webLoginUrl = bundle?.getString(AccountManager.KEY_AUTHTOKEN)
            }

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
        refreshVisibleAccounts()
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

        val gmsAvailable = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)

        val gmsIntent = if (gmsAvailable) {
            runCatching {
                val options = AccountPicker.AccountChooserOptions.Builder()
                    .setAllowableAccountsTypes(listOf("com.google"))
                    .setAlwaysShowAccountPicker(true)
                    .apply { selectedAccount?.let { setSelectedAccount(it) } }
                    .setTitleOverrideText(
                        context.getString(R.string.yt_continue_to_app, context.getString(R.string.app_name)),
                    )
                    .build()
                AccountPicker.newChooseAccountIntent(options)
            }.getOrNull()
        } else {
            null
        }

        val intent = if (gmsIntent != null && gmsIntent.resolveActivity(context.packageManager) != null) {
            gmsIntent
        } else {
            AccountManager.newChooseAccountIntent(
                selectedAccount,
                null,
                arrayOf("com.google"),
                null,
                null,
                null,
                null,
            )
        }

        if (intent.resolveActivity(context.packageManager) != null) {
            accountPickerLauncher.launch(intent)
        } else {
            targetLoadUrl = accountChooserUrlFor(selectedAccount?.name)
        }
    }

    val addAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        refreshVisibleAccounts()
        launchSystemAccountPicker()
    }

    fun launchAddAnotherAccount() {
        val addIntent = Intent(Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
        }
        if (addIntent.resolveActivity(context.packageManager) != null) {
            addAccountLauncher.launch(addIntent)
        } else {
            targetLoadUrl = addSessionUrl()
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
        val activeUrl = targetLoadUrl
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("youtube_login_dialog"),
            color = if (activeUrl == null) GoogleSheetBg else MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                if (activeUrl != null) {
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

                    if (isLoading || completing || isResolvingAccountToken) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("yt_login_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                tint = GoogleSubtitleInk,
                            )
                        }
                    }
                    if (isResolvingAccountToken) {
                        LinearProgressIndicator(
                            color = GoogleBlue,
                            trackColor = GoogleDivider,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                        // Clean Google Account Chooser aesthetic matching Android Google Identity sheet
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(GoogleSheetBg)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(8.dp))
                            if (appIconBitmap != null) {
                                Image(
                                    bitmap = appIconBitmap,
                                    contentDescription = stringResource(R.string.app_name),
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(54.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.AccountCircle,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(34.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.yt_choose_account_heading),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = GoogleTitleInk,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.yt_continue_to_app,
                                    stringResource(R.string.app_name),
                                ),
                                fontSize = 15.sp,
                                color = GoogleSubtitleInk,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(28.dp))

                            if (visibleDeviceAccounts.isNotEmpty()) {
                                visibleDeviceAccounts.forEach { acct ->
                                    GoogleAccountRow(
                                        email = acct.name,
                                        displayName = acct.name.substringBefore("@"),
                                        onClick = { resolveTokenForAccount(acct) },
                                        modifier = Modifier.testTag("yt_account_row_${acct.name}"),
                                    )
                                    HorizontalDivider(color = GoogleDivider, thickness = 0.8.dp)
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { launchSystemAccountPicker() }
                                        .padding(vertical = 14.dp)
                                        .testTag("yt_pick_account_btn"),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = GoogleBlue,
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.AccountCircle,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.yt_select_google_account),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = GoogleTitleInk,
                                        )
                                        Text(
                                            text = stringResource(R.string.yt_select_account_sub),
                                            fontSize = 13.sp,
                                            color = GoogleSubtitleInk,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                HorizontalDivider(color = GoogleDivider, thickness = 0.8.dp)
                            }

                            if (visibleDeviceAccounts.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { launchSystemAccountPicker() }
                                        .padding(vertical = 14.dp)
                                        .testTag("yt_pick_account_btn"),
                                ) {
                                    Box(
                                        modifier = Modifier.size(40.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            tint = GoogleSubtitleInk,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Text(
                                        text = stringResource(R.string.yt_select_google_account),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = GoogleTitleInk,
                                    )
                                }
                                HorizontalDivider(color = GoogleDivider, thickness = 0.8.dp)
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { launchAddAnotherAccount() }
                                    .padding(vertical = 14.dp)
                                    .testTag("yt_add_account_btn"),
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAddAlt,
                                        contentDescription = null,
                                        tint = GoogleSubtitleInk,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    text = stringResource(R.string.yt_add_another_account),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = GoogleTitleInk,
                                )
                            }
                            HorizontalDivider(color = GoogleDivider, thickness = 0.8.dp)

                            if (pickerDismissedWithoutSelection) {
                                Spacer(Modifier.height(10.dp))
                                TextButton(
                                    onClick = { targetLoadUrl = accountChooserUrlFor(null) },
                                    modifier = Modifier.testTag("yt_account_chooser_btn"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.yt_use_browser_chooser),
                                        color = GoogleBlue,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }

                            Spacer(Modifier.height(22.dp))
                            Text(
                                text = stringResource(
                                    R.string.yt_google_consent_note,
                                    stringResource(R.string.app_name),
                                ),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = GoogleSubtitleInk,
                                modifier = Modifier.fillMaxWidth(),
                            )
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
                                Spacer(Modifier.width(8.dp))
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
                            color = if (activeUrl == null) {
                                GoogleSheetBg.copy(alpha = 0.86f)
                            } else {
                                MaterialTheme.colorScheme.background.copy(alpha = 0.78f)
                            },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = if (activeUrl == null) GoogleBlue else MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = selectedAccount?.name?.let { "Connecting $it…" }
                                            ?: stringResource(R.string.yt_signing_in),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (activeUrl == null) GoogleTitleInk else MaterialTheme.colorScheme.onBackground,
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

@Composable
private fun GoogleAccountRow(
    email: String,
    displayName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val avatarColor = remember(email) {
        AvatarPalette[abs(email.hashCode()) % AvatarPalette.size]
    }
    val initial = remember(displayName, email) {
        (displayName.firstOrNull() ?: email.firstOrNull() ?: 'G').uppercaseChar().toString()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = avatarColor,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initial,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName.ifBlank { email },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = GoogleTitleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = email,
                fontSize = 13.sp,
                color = GoogleSubtitleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

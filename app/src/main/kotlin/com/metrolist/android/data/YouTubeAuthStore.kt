package com.metrolist.android.data

import android.content.Context
import android.webkit.CookieManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.security.MessageDigest

private val Context.ytAuthDataStore by preferencesDataStore(name = "asuka_yt_auth")

data class YouTubeAuthState(
    val cookie: String = "",
    val visitorData: String = "",
    val dataSyncId: String = "",
    val authUser: String = "0",
    val accountLabel: String = "",
) {
    val isSignedIn: Boolean
        get() = extractSapisid(cookie) != null
}

fun extractSapisid(cookie: String): String? {
    if (cookie.isBlank()) return null
    val pairs = cookie.split(";")
        .map { it.trim() }
        .mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim() to part.substring(eq + 1).trim()
        }
        .toMap()
    return pairs["SAPISID"]
        ?: pairs["__Secure-3PAPISID"]
        ?: pairs["__Secure-1PAPISID"]
        ?: pairs["APISID"]
}

fun buildSapisidHashHeader(cookie: String, origin: String): String? {
    if (cookie.isBlank()) return null
    val pairs = cookie.split(";")
        .map { it.trim() }
        .mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim() to part.substring(eq + 1).trim()
        }
        .toMap()

    val timestamp = (System.currentTimeMillis() / 1000L).toString()
    val parts = mutableListOf<String>()

    fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    (pairs["SAPISID"] ?: pairs["__Secure-3PAPISID"])?.takeIf { it.isNotBlank() }?.let { sid ->
        parts += "SAPISIDHASH ${timestamp}_${sha1Hex("$timestamp $sid $origin")}"
    }
    pairs["__Secure-1PAPISID"]?.takeIf { it.isNotBlank() }?.let { sid ->
        parts += "SAPISID1PHASH ${timestamp}_${sha1Hex("$timestamp $sid $origin")}"
    }
    pairs["__Secure-3PAPISID"]?.takeIf { it.isNotBlank() }?.let { sid ->
        parts += "SAPISID3PHASH ${timestamp}_${sha1Hex("$timestamp $sid $origin")}"
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
}

class YouTubeAuthStore(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val COOKIE = stringPreferencesKey("yt_cookie")
        val VISITOR_DATA = stringPreferencesKey("yt_visitor_data")
        val DATA_SYNC_ID = stringPreferencesKey("yt_data_sync_id")
        val AUTH_USER = stringPreferencesKey("yt_auth_user")
        val ACCOUNT_LABEL = stringPreferencesKey("yt_account_label")
    }

    private val _state = MutableStateFlow(YouTubeAuthState())
    val state: StateFlow<YouTubeAuthState> = _state.asStateFlow()

    init {
        scope.launch {
            val prefs = context.ytAuthDataStore.data.first()
            _state.value = YouTubeAuthState(
                cookie = prefs[Keys.COOKIE].orEmpty(),
                visitorData = prefs[Keys.VISITOR_DATA].orEmpty(),
                dataSyncId = prefs[Keys.DATA_SYNC_ID].orEmpty(),
                authUser = prefs[Keys.AUTH_USER].orEmpty().ifBlank { "0" },
                accountLabel = prefs[Keys.ACCOUNT_LABEL].orEmpty(),
            )
        }
    }

    fun currentCookieOrWebView(domain: String = "https://music.youtube.com"): String {
        val wvCookie = runCatching { CookieManager.getInstance().getCookie(domain).orEmpty() }.getOrDefault("")
        if (extractSapisid(wvCookie) != null) return wvCookie
        val saved = _state.value.cookie
        if (saved.isNotBlank()) return saved
        return wvCookie
    }

    suspend fun saveSession(
        cookie: String,
        visitorData: String,
        dataSyncId: String,
        authUser: String,
        accountLabel: String = "",
    ) {
        val cleaned = YouTubeAuthState(
            cookie = cookie.trim(),
            visitorData = visitorData.trim(),
            dataSyncId = dataSyncId.trim(),
            authUser = authUser.trim().ifBlank { "0" },
            accountLabel = accountLabel.trim(),
        )
        _state.value = cleaned
        context.ytAuthDataStore.edit { prefs ->
            prefs[Keys.COOKIE] = cleaned.cookie
            prefs[Keys.VISITOR_DATA] = cleaned.visitorData
            prefs[Keys.DATA_SYNC_ID] = cleaned.dataSyncId
            prefs[Keys.AUTH_USER] = cleaned.authUser
            prefs[Keys.ACCOUNT_LABEL] = cleaned.accountLabel
        }
    }

    suspend fun clearSession() {
        _state.value = YouTubeAuthState()
        context.ytAuthDataStore.edit { it.clear() }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }
}

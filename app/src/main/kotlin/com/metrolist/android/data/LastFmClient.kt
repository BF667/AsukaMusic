package com.metrolist.android.data

import com.metrolist.android.BuildConfig
import com.metrolist.android.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class LastFmSession(val username: String, val key: String)

/**
 * Last.fm scrobbling client (auth.getMobileSession, track.updateNowPlaying, track.scrobble, track.love).
 * Request signing follows the Last.fm API: md5 of the sorted key+value pairs plus the shared secret,
 * with `format` left out of the signature. Port of the scrobbling flow in Metrolist's LastFM.kt.
 */
class LastFmClient {
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    private val apiKey: String get() = BuildConfig.LASTFM_API_KEY
    private val secret: String get() = BuildConfig.LASTFM_SECRET

    val isConfigured: Boolean get() = apiKey.isNotBlank() && secret.isNotBlank()

    suspend fun login(username: String, password: String): Result<LastFmSession> = suspendRunCatching {
        check(isConfigured) { "Last.fm API key/secret missing. Set LASTFM_API_KEY and LASTFM_SECRET in local.properties." }
        val root = post(
            mapOf(
                "method" to "auth.getMobileSession",
                "username" to username,
                "password" to password,
            ),
        )
        val session = root["session"]?.jsonObject
        val name = session?.get("name")?.jsonPrimitive?.contentOrNull
        val key = session?.get("key")?.jsonPrimitive?.contentOrNull
        check(!name.isNullOrBlank() && !key.isNullOrBlank()) { "Last.fm returned an invalid session" }
        LastFmSession(name, key)
    }

    suspend fun updateNowPlaying(sessionKey: String, song: Song): Boolean = suspendRunCatching {
        post(trackParams("track.updateNowPlaying", song, sessionKey))
        true
    }.getOrDefault(false)

    suspend fun scrobble(sessionKey: String, song: Song, timestampSeconds: Long): Boolean = suspendRunCatching {
        val params = trackParams("track.scrobble", song, sessionKey) +
            mapOf("timestamp" to timestampSeconds.toString(), "chosenByUser" to "1")
        val root = post(params)
        val accepted = root["scrobbles"]?.jsonObject?.get("@attr")?.jsonObject
            ?.get("accepted")?.jsonPrimitive?.intOrNull ?: 0
        accepted > 0
    }.getOrDefault(false)

    suspend fun love(sessionKey: String, song: Song, love: Boolean): Boolean = suspendRunCatching {
        post(
            mapOf(
                "method" to if (love) "track.love" else "track.unlove",
                "artist" to song.artist,
                "track" to song.title,
                "sk" to sessionKey,
            ),
        )
        true
    }.getOrDefault(false)

    private fun trackParams(method: String, song: Song, sessionKey: String): Map<String, String> =
        buildMap {
            put("method", method)
            put("artist", song.artist)
            put("track", song.title)
            put("sk", sessionKey)
            song.album?.takeIf { it.isNotBlank() }?.let { put("album", it) }
            song.durationSeconds?.takeIf { it > 0 }?.let { put("duration", it.toString()) }
        }

    private fun sign(params: Map<String, String>): String {
        val raw = params.entries.sortedBy { it.key }.joinToString("") { it.key + it.value } + secret
        return MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private suspend fun post(extra: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val params = extra + ("api_key" to apiKey)
        val body = FormBody.Builder().apply {
            params.forEach { (k, v) -> add(k, v) }
            add("api_sig", sign(params))
            add("format", "json")
        }.build()
        val request = Request.Builder().url("https://ws.audioscrobbler.com/2.0/").post(body).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val root = json.parseToJsonElement(text).jsonObject
            val errorCode = root["error"]?.jsonPrimitive?.intOrNull
            if (errorCode != null) {
                error(root["message"]?.jsonPrimitive?.contentOrNull ?: "Last.fm error $errorCode")
            }
            check(response.isSuccessful) { "Last.fm HTTP ${response.code}" }
            root
        }
    }
}

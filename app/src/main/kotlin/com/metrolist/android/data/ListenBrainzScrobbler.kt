package com.metrolist.android.data

import com.metrolist.android.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Minimal ListenBrainz client: "playing now" and "single" listen submissions. */
class ListenBrainzScrobbler {
    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    suspend fun playingNow(token: String, song: Song): Boolean =
        submit(token, "playing_now", song, listenedAtSeconds = null)

    suspend fun listen(token: String, song: Song, listenedAtSeconds: Long): Boolean =
        submit(token, "single", song, listenedAtSeconds)

    private suspend fun submit(token: String, type: String, song: Song, listenedAtSeconds: Long?): Boolean {
        if (token.isBlank() || song.isLocal) return false
        val trackMetadata = JsonObject(
            mapOf(
                "artist_name" to JsonPrimitive(song.artist),
                "track_name" to JsonPrimitive(song.title),
            ) + (song.album?.takeIf { it.isNotBlank() }?.let { mapOf("release_name" to JsonPrimitive(it)) } ?: emptyMap()),
        )
        val listen = JsonObject(
            buildMap {
                if (listenedAtSeconds != null) put("listened_at", JsonPrimitive(listenedAtSeconds))
                put("track_metadata", trackMetadata)
            },
        )
        val body = JsonObject(
            mapOf(
                "listen_type" to JsonPrimitive(type),
                "payload" to JsonArray(listOf(listen)),
            ),
        ).toString()
        return withContext(Dispatchers.IO) {
            suspendRunCatching {
                val request = Request.Builder()
                    .url("https://api.listenbrainz.org/1/submit-listens")
                    .header("Authorization", "Token $token")
                    .post(body.toRequestBody(json))
                    .build()
                client.newCall(request).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }
    }
}

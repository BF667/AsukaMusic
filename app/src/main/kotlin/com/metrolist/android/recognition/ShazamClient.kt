package com.metrolist.android.recognition

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Shazam recognition over the unofficial discovery endpoint. Adapted from Metrolist's
 * ShazamRecognitionClient (GPL-3.0). The endpoint is undocumented and can change without notice.
 */
class ShazamClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** [pcm16kMono] is 16-bit little-endian mono PCM at 16 kHz. */
    suspend fun recognize(pcm16kMono: ByteArray): Result<RecognitionResult> {
        val sampleMs = pcm16kMono.size / 2L * 1000L / RecognitionRecorder.SAMPLE_RATE
        val signature = withContext(Dispatchers.Default) { ShazamSignatureGenerator.fromI16(pcm16kMono) }
        repeat(3) { attempt ->
            try {
                return Result.success(request(signature, sampleMs))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 2 || e is NoRecognitionMatchException || e is RecognitionUserException) {
                    return Result.failure(e)
                }
                delay(1000L * (attempt + 1))
            }
        }
        return Result.failure(IllegalStateException("Recognition failed"))
    }

    private suspend fun request(signature: String, sampleMs: Long): RecognitionResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis() / 1000L
        val body = buildJsonObject {
            put("geolocation", buildJsonObject {
                put("altitude", Random.nextDouble(100.0, 500.0))
                put("latitude", Random.nextDouble(-90.0, 90.0))
                put("longitude", Random.nextDouble(-180.0, 180.0))
            })
            put("signature", buildJsonObject {
                put("samplems", sampleMs)
                put("timestamp", now)
                put("uri", signature)
            })
            put("timestamp", now)
            put("timezone", TimeZone.getDefault().id)
        }.toString()

        val locale = Locale.getDefault()
        val hl = locale.language
        val gl = locale.country
        if (hl.isBlank() || gl.isBlank()) {
            throw RecognitionUserException("Set a device language and region to use music recognition")
        }
        val localePath = "$hl/$gl"
        val url = "https://amp.shazam.com/discovery/v5/$localePath/android/-/tag/" +
            "${UUID.randomUUID().toString().uppercase()}/${UUID.randomUUID()}" +
            "?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Dalvik/2.1.0 (Linux; U; Android ${android.os.Build.VERSION.RELEASE}; ${android.os.Build.MODEL})")
            .header("Content-Language", "${hl}_$gl")
            .post(body.toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                when (response.code) {
                    404 -> throw NoRecognitionMatchException("No match found")
                    429 -> throw RecognitionUserException("Too many requests, try again in a moment")
                    in 500..599 -> throw RecognitionUserException("Shazam is temporarily unavailable")
                    else -> throw IllegalStateException("Shazam request failed (HTTP ${response.code})")
                }
            }
            parseResult(text) ?: throw NoRecognitionMatchException("No match found")
        }
    }

    internal fun parseResult(text: String): RecognitionResult? {
        val root = json.parseToJsonElement(text).jsonObject
        val track = root["track"]?.jsonObject ?: return null
        val metadata = track["sections"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .firstOrNull { it["type"]?.jsonPrimitive?.contentOrNull == "SONG" }
            ?.get("metadata")?.jsonArray.orEmpty()
            .mapNotNull { item ->
                val obj = item.jsonObject
                (obj["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null) to
                    obj["text"]?.jsonPrimitive?.contentOrNull
            }.toMap()
        fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
        return RecognitionResult(
            trackId = track.str("key") ?: root.str("tagid").orEmpty(),
            title = track.str("title").orEmpty(),
            artist = track.str("subtitle").orEmpty(),
            album = metadata["Album"],
            coverArtUrl = track["images"]?.jsonObject?.let { it.str("coverarthq") ?: it.str("coverart") },
            genre = track["genres"]?.jsonObject?.str("primary"),
            releaseDate = metadata["Released"],
            shazamUrl = track.str("url"),
        ).takeIf { it.title.isNotBlank() }
    }
}

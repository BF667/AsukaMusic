package com.metrolist.android.data

import com.metrolist.android.model.CollectionDetail
import com.metrolist.android.model.CollectionSection
import com.metrolist.android.model.CollectionType
import com.metrolist.android.model.HomeFeed
import com.metrolist.android.model.HomeShelf
import com.metrolist.android.model.LyricLine
import com.metrolist.android.model.MoodChip
import com.metrolist.android.model.MusicCollection
import com.metrolist.android.model.MusicItem
import com.metrolist.android.model.SearchResults
import com.metrolist.android.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class BotVerificationRequiredException(message: String) : IllegalStateException(message)

data class ResolvedStream(
    val url: String,
    val userAgent: String,
    val isHls: Boolean = false,
    val clientName: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** Progressive stream carrying video + audio (used muted as an animated canvas). */
    val isMuxed: Boolean = false,
)

private data class PlayerClientSpec(
    val name: String,
    val version: String,
    val clientId: String,
    val endpoint: String,
    val userAgent: String,
    val origin: String = "https://www.youtube.com",
    val supportsCookies: Boolean = false,
    val requiresSts: Boolean = false,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val osName: String? = null,
    val osVersion: String? = null,
    val androidSdkVersion: Int? = null,
)

class YouTubeMusicClient(
    private val poTokenProvider: PoTokenProvider? = null,
    private val cipherSolver: YouTubeCipherSolver? = null,
    private val webStreamResolver: WebViewStreamResolver? = null,
    private val authStore: YouTubeAuthStore? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val probeClient = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedApiKey: String = ""

    @Volatile
    private var cachedVisitorData: String = ""

    @Volatile
    private var cachedBaseJsUrl: String = ""

    private fun currentLocale(): Pair<String, String> {
        val locale = Locale.getDefault()
        val hl = locale.language.takeIf { it.isNotBlank() } ?: "en"
        val gl = locale.country.takeIf { it.isNotBlank() } ?: "US"
        return hl to gl
    }

    private fun activeAuthCookies(domain: String = "https://music.youtube.com"): String =
        authStore?.currentCookieOrWebView(domain).orEmpty()

    private fun effectiveVisitorData(): String =
        authStore?.state?.value?.visitorData?.takeIf { it.isNotBlank() } ?: cachedVisitorData

    private fun webRemixContext(): JsonObject {
        val (hl, gl) = currentLocale()
        val visitor = effectiveVisitorData()
        return buildJsonObject {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", "1.20250401.01.00")
                put("hl", hl)
                put("gl", gl)
                if (visitor.isNotBlank()) {
                    put("visitorData", visitor)
                }
            }
        }
    }

    private fun Request.Builder.applyYouTubeAuthHeaders(
        origin: String,
        useCookies: Boolean = true,
    ): Request.Builder {
        val visitor = effectiveVisitorData()
        if (visitor.isNotBlank()) {
            header("X-Goog-Visitor-Id", visitor)
        }
        if (useCookies) {
            val cookie = activeAuthCookies(origin)
            if (cookie.isNotBlank()) {
                header("Cookie", cookie)
                buildSapisidHashHeader(cookie, origin)?.let { auth ->
                    header("Authorization", auth)
                    header("X-Origin", origin)
                    val authUser = authStore?.state?.value?.authUser?.ifBlank { "0" } ?: "0"
                    header("X-Goog-AuthUser", authUser)
                }
            }
            val dataSyncId = authStore?.state?.value?.dataSyncId.orEmpty()
            if (dataSyncId.isNotBlank()) {
                header("X-Goog-PageId", dataSyncId)
            }
        }
        return this
    }

    private suspend fun ensureSessionContext() = withContext(Dispatchers.IO) {
        if (cachedApiKey.isNotBlank() && cachedVisitorData.isNotBlank() && cachedBaseJsUrl.isNotBlank()) return@withContext
        runCatching {
            val req = Request.Builder()
                .url("https://music.youtube.com/")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .applyYouTubeAuthHeaders("https://music.youtube.com")
                .build()
            client.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                if (cachedApiKey.isBlank()) {
                    Regex("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1)
                        ?.let { cachedApiKey = it }
                }
                if (cachedVisitorData.isBlank()) {
                    Regex("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1)
                        ?.let { cachedVisitorData = it }
                }
                if (cachedBaseJsUrl.isBlank()) {
                    Regex("""(/s/player/[a-zA-Z0-9_-]+/[^"']+/base\.js)""").find(html)?.groupValues?.getOrNull(1)
                        ?.let { cachedBaseJsUrl = "https://music.youtube.com$it" }
                }
            }
        }
        if (cipherSolver != null) {
            prewarmScope.launch {
                cipherSolver.prewarm(cachedBaseJsUrl.ifBlank { null })
            }
        }
        if (poTokenProvider != null && cachedApiKey.isNotBlank()) {
            prewarmScope.launch {
                val cookie = activeAuthCookies("https://www.youtube.com").takeIf { it.isNotBlank() }
                val auth = cookie?.let { buildSapisidHashHeader(it, "https://www.youtube.com") }
                poTokenProvider.prewarm(
                    apiKey = cachedApiKey,
                    visitorData = effectiveVisitorData(),
                    cookieHeader = cookie,
                    authHeader = auth,
                )
            }
        }
    }

    private suspend fun postInnerTube(
        endpoint: String,
        body: JsonObject,
        userAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
    ): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("User-Agent", userAgent)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .applyYouTubeAuthHeaders("https://music.youtube.com")
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("YouTube Music HTTP ${response.code}")
            }
            val parsed = json.parseToJsonElement(raw).jsonObject
            parsed["responseContext"]?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { cachedVisitorData = it }
            parsed
        }
    }

    suspend fun fetchHome(chipParams: String? = null): Result<HomeFeed> = suspendRunCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", "FEmusic_home")
            if (!chipParams.isNullOrBlank()) {
                put("params", chipParams)
            }
        }
        val root = postInnerTube("browse", payload)
        parseHomeFeed(root)
    }

    private companion object { const val VIDEOS_FILTER_PARAMS = "EgWKAQIQAWoMEA4QChADEAQQCRAF" }

    /** When true, songs flagged explicit are dropped from search and collection results. */
    @Volatile
    var hideExplicit: Boolean = false

    private fun List<Song>.contentFiltered(): List<Song> = if (hideExplicit) filterNot { it.isExplicit } else this

    suspend fun search(query: String): Result<SearchResults> = suspendRunCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("query", query)
        }
        val mixed = parseSearchResults(postInnerTube("search", payload))
        // The default search hides most uploads. The Videos filter surfaces rare tracks
        // (bootlegs, live, remixes, deleted-from-streaming songs) that exist only on YouTube.
        val videos = suspendRunCatching {
            val videoPayload = buildJsonObject {
                put("context", webRemixContext())
                put("query", query)
                put("params", VIDEOS_FILTER_PARAMS)
            }
            parseSearchResults(postInnerTube("search", videoPayload)).songs
                .map { it.copy(isVideo = true) }
        }.getOrDefault(emptyList())
        mixed.copy(songs = (mixed.songs + videos).distinctBy { it.id }.contentFiltered())
    }

    suspend fun fetchCollectionSongs(browseId: String): Result<Pair<String, List<Song>>> =
        fetchCollectionDetail(browseId).map { it.title to it.songs }

    suspend fun fetchCollectionDetail(
        browseId: String,
        params: String? = null,
    ): Result<CollectionDetail> = suspendRunCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", browseId)
            if (!params.isNullOrBlank()) {
                put("params", params)
            }
        }
        val root = postInnerTube("browse", payload)
        parseCollectionDetail(root, browseId)
    }

    suspend fun fetchUpNextSongs(videoId: String): Result<List<Song>> = suspendRunCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("videoId", videoId)
            put("isAudioOnly", true)
        }
        val root = postInnerTube("next", payload)
        val songs = mutableListOf<Song>()
        collectPlaylistPanelSongs(root, songs)
        songs.filterNot { it.id == videoId }.distinctBy { it.id }.take(20)
    }

    /** A small progressive video stream for [videoId], or null. Used muted as an animated canvas. */
    suspend fun resolveVideoCanvasStream(videoId: String): ResolvedStream? =
        resolveStreamCandidates(videoId).getOrNull()?.firstOrNull { it.isMuxed && !it.isHls }

    suspend fun resolveStreamUrl(videoId: String): Result<String> =
        resolveStreamCandidates(videoId).map { it.first().url }

    private data class CachedStreams(val streams: List<ResolvedStream>, val savedAtMs: Long)

    private val streamCache = java.util.concurrent.ConcurrentHashMap<String, CachedStreams>()
    private val streamCacheTtlMs = 60L * 60L * 1000L

    suspend fun resolveStreamCandidates(videoId: String): Result<List<ResolvedStream>> {
        val now = System.currentTimeMillis()
        streamCache[videoId]?.let { hit ->
            if (now - hit.savedAtMs < streamCacheTtlMs && hit.streams.isNotEmpty()) {
                return Result.success(hit.streams)
            }
            streamCache.remove(videoId)
        }
        val result = resolveStreamCandidatesUncached(videoId)
        result.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
            if (streamCache.size > 40) streamCache.clear()
            streamCache[videoId] = CachedStreams(it, System.currentTimeMillis())
        }
        return result
    }

    fun invalidateStreamCache(videoId: String) {
        streamCache.remove(videoId)
    }

    private data class RaceOutcome(
        val verified: List<ResolvedStream>,
        val raw: List<ResolvedStream>,
        val reason: String?,
        val loginRequired: Boolean,
    )

    // Query several player clients at once and return as soon as one yields a verified stream.
    private suspend fun raceClients(specs: List<PlayerClientSpec>, videoId: String): RaceOutcome = coroutineScope {
        val channel = Channel<RaceOutcome>(specs.size)
        val jobs = specs.map { spec ->
            launch {
                val outcome = suspendRunCatching {
                    val (streams, reason, loginReq) = queryPlayerClient(spec, videoId, poToken = null)
                    val verified = if (streams.isNotEmpty()) verifyPlayableStreams(streams) else emptyList()
                    RaceOutcome(verified, streams, reason, loginReq)
                }.getOrElse { RaceOutcome(emptyList(), emptyList(), it.localizedMessage, false) }
                channel.send(outcome)
            }
        }
        val rawAll = mutableListOf<ResolvedStream>()
        var lastReason: String? = null
        var login = false
        repeat(specs.size) {
            val o = channel.receive()
            if (o.verified.isNotEmpty()) {
                jobs.forEach { it.cancel() }
                return@coroutineScope o
            }
            rawAll += o.raw
            if (!o.reason.isNullOrBlank()) lastReason = o.reason
            if (o.loginRequired) login = true
        }
        RaceOutcome(emptyList(), rawAll, lastReason, login)
    }

    private suspend fun resolveStreamCandidatesUncached(videoId: String): Result<List<ResolvedStream>> = suspendRunCatching {
        require(videoId.isNotBlank()) { "Missing track ID" }
        ensureSessionContext()

        val apiKeyParam = if (cachedApiKey.isNotBlank()) "key=$cachedApiKey&" else ""
        val isSignedIn = extractSapisid(activeAuthCookies("https://music.youtube.com")) != null ||
            extractSapisid(activeAuthCookies("https://www.youtube.com")) != null

        val webRemixClient = PlayerClientSpec(
            name = "WEB_REMIX",
            version = "1.20250401.01.00",
            clientId = "67",
            endpoint = "https://music.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
            userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
            origin = "https://music.youtube.com",
            supportsCookies = true,
            requiresSts = true,
        )

        val nativeClients = listOf(
            PlayerClientSpec(
                name = "ANDROID_VR",
                version = "1.65.10",
                clientId = "28",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 14; Quest 3 Build/UKQ1.231003.002)",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
            PlayerClientSpec(
                name = "IOS",
                version = "20.14.2",
                clientId = "5",
                endpoint = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                userAgent = "com.google.ios.youtube/20.14.2 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
            ),
            PlayerClientSpec(
                name = "ANDROID",
                version = "20.14.41",
                clientId = "3",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.youtube/20.14.41 (Linux; U; Android 14) gzip",
                deviceMake = "Google",
                deviceModel = "Pixel 8",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
            PlayerClientSpec(
                name = "ANDROID_VR",
                version = "1.62.27",
                clientId = "28",
                endpoint = "https://youtubei.googleapis.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 14; Quest 3 Build/UKQ1.231003.002)",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
        )

        val webClients = listOf(
            PlayerClientSpec(
                name = "WEB",
                version = "2.20250401.01.00",
                clientId = "1",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
                origin = "https://www.youtube.com",
                supportsCookies = true,
                requiresSts = true,
            ),
            PlayerClientSpec(
                name = "TVHTML5_SIMPLY",
                version = "1.0",
                clientId = "75",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
                origin = "https://www.youtube.com",
                supportsCookies = true,
                requiresSts = true,
            ),
            PlayerClientSpec(
                name = "MWEB",
                version = "2.20250401.01.00",
                clientId = "2",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.3 Mobile/15E148 Safari/604.1",
                origin = "https://m.youtube.com",
                supportsCookies = true,
            ),
        )

        val unverifiedFallback = mutableListOf<ResolvedStream>()
        var lastReason: String? = null
        var sawLoginRequired = false

        // Pass 1: Direct InnerTube clients.
        // When signed in, prioritize cookie-authenticated WEB_REMIX (+ signatureCipher/n-param solver)
        // so bot-blocked IPs succeed immediately on the first player request.
        val pass1Clients = if (isSignedIn) {
            listOf(webRemixClient) + nativeClients + webClients
        } else {
            nativeClients + listOf(webRemixClient) + webClients.take(2)
        }
        val raceSpecs = pass1Clients.take(3)
        val raced = raceClients(raceSpecs, videoId)
        if (raced.verified.isNotEmpty()) return@suspendRunCatching raced.verified
        unverifiedFallback += raced.raw
        if (raced.loginRequired) sawLoginRequired = true
        if (!raced.reason.isNullOrBlank()) lastReason = raced.reason
        for (spec in pass1Clients.drop(raceSpecs.size)) {
            val (streams, reason, loginReq) = queryPlayerClient(spec, videoId, poToken = null)
            if (streams.isNotEmpty()) {
                val verified = verifyPlayableStreams(streams)
                if (verified.isNotEmpty()) return@suspendRunCatching verified
                unverifiedFallback += streams
            }
            if (loginReq) sawLoginRequired = true
            if (!reason.isNullOrBlank()) lastReason = reason
        }

        // Pass 2: Mint content & session BotGuard PoTokens and retry if no verified stream succeeded
        if (poTokenProvider != null) {
            val cookie = activeAuthCookies("https://www.youtube.com").takeIf { it.isNotBlank() }
            val auth = cookie?.let { buildSapisidHashHeader(it, "https://www.youtube.com") }
            val visitor = effectiveVisitorData()
            val contentPoToken = poTokenProvider.getPoToken(
                identifier = videoId,
                apiKey = cachedApiKey,
                visitorData = visitor,
                cookieHeader = cookie,
                authHeader = auth,
            )
            val sessionPoToken = if (visitor.isNotBlank() && visitor != videoId) {
                poTokenProvider.getPoToken(
                    identifier = visitor,
                    apiKey = cachedApiKey,
                    visitorData = visitor,
                    cookieHeader = cookie,
                    authHeader = auth,
                )
            } else {
                contentPoToken
            }

            if (!contentPoToken.isNullOrBlank()) {
                val pass2Clients = if (isSignedIn) {
                    listOf(webRemixClient) + webClients + nativeClients
                } else {
                    nativeClients + listOf(webRemixClient) + webClients
                }
                for (spec in pass2Clients) {
                    val (streams, reason, loginReq) = queryPlayerClient(
                        spec = spec,
                        videoId = videoId,
                        poToken = contentPoToken,
                        sessionPoToken = sessionPoToken,
                    )
                    if (streams.isNotEmpty()) {
                        val verified = verifyPlayableStreams(streams)
                        if (verified.isNotEmpty()) return@suspendRunCatching verified
                        unverifiedFallback += streams
                    }
                    if (loginReq) sawLoginRequired = true
                    if (!reason.isNullOrBlank()) lastReason = reason
                }
            }
        }

        // Pass 3: Offscreen WebView player extraction (honors CookieManager + base.js cipher/n/PoToken + OkHttp verification)
        if (webStreamResolver != null) {
            when (val webOutcome = webStreamResolver.resolveAudioStream(videoId)) {
                is WebStreamOutcome.Success -> return@suspendRunCatching listOf(webOutcome.stream)
                is WebStreamOutcome.LoginRequired -> {
                    sawLoginRequired = true
                    if (webOutcome.reason.isNotBlank()) lastReason = webOutcome.reason
                }
                WebStreamOutcome.Unavailable -> Unit
            }
        }

        if (unverifiedFallback.isNotEmpty()) {
            val hlsFirst = unverifiedFallback.filter { it.isHls } + unverifiedFallback.filterNot { it.isHls }
            return@suspendRunCatching hlsFirst.distinctBy { it.url }
        }

        val reasonText = lastReason ?: "Stream unavailable for this track"
        if (sawLoginRequired || isBotVerificationMessage(reasonText)) {
            throw BotVerificationRequiredException(reasonText)
        }
        error(reasonText)
    }

    suspend fun resolveWebFallbackStream(videoId: String): ResolvedStream? {
        val resolver = webStreamResolver ?: return null
        return when (val outcome = resolver.resolveAudioStream(videoId)) {
            is WebStreamOutcome.Success -> outcome.stream
            else -> null
        }
    }

    private fun isBotVerificationMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("not a bot") ||
            lower.contains("confirm you") ||
            lower.contains("login_required") ||
            lower.contains("sign in to confirm")
    }

    private fun generateCpn(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return buildString(16) {
            repeat(16) { append(chars.random()) }
        }
    }

    private fun extractCipherInput(fmt: JsonObject): CipherInput? {
        val directUrl = fmt["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (directUrl != null) {
            return CipherInput(url = directUrl)
        }
        val cipherRaw = (fmt["signatureCipher"] ?: fmt["cipher"])?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: return null
        var rawUrl = ""
        var sp = "sig"
        var s = ""
        cipherRaw.split("&").forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val key = part.substring(0, eq)
                val value = android.net.Uri.decode(part.substring(eq + 1))
                when (key) {
                    "url" -> rawUrl = value
                    "sp" -> if (value.isNotBlank()) sp = value
                    "s" -> s = value
                }
            }
        }
        if (rawUrl.isBlank() || s.isBlank()) return null
        return CipherInput(url = rawUrl, sp = sp, s = s)
    }

    private suspend fun queryPlayerClient(
        spec: PlayerClientSpec,
        videoId: String,
        poToken: String?,
        sessionPoToken: String? = null,
    ): Triple<List<ResolvedStream>, String?, Boolean> {
        val sts = if (spec.requiresSts) {
            cipherSolver?.getSignatureTimestamp(cachedBaseJsUrl.ifBlank { null })
        } else {
            null
        }
        return withContext(Dispatchers.IO) {
            val (hl, gl) = currentLocale()
            val visitor = effectiveVisitorData()
            val payload = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", spec.name)
                        put("clientVersion", spec.version)
                        put("hl", hl)
                        put("gl", gl)
                        if (visitor.isNotBlank()) put("visitorData", visitor)
                        spec.deviceMake?.let { put("deviceMake", it) }
                        spec.deviceModel?.let { put("deviceModel", it) }
                        spec.osName?.let { put("osName", it) }
                        spec.osVersion?.let { put("osVersion", it) }
                        spec.androidSdkVersion?.let { put("androidSdkVersion", it) }
                    }
                }
                put("videoId", videoId)
                put("cpn", generateCpn())
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                if (spec.requiresSts) {
                    putJsonObject("playbackContext") {
                        putJsonObject("contentPlaybackContext") {
                            put("html5Preference", "HTML5_PREF_WANTS")
                            if (sts != null) {
                                put("signatureTimestamp", sts)
                            }
                        }
                    }
                }
                if (!poToken.isNullOrBlank()) {
                    putJsonObject("serviceIntegrityDimensions") {
                        put("poToken", poToken)
                    }
                }
            }

            val streamHeaders = buildMap {
                put("User-Agent", spec.userAgent)
                if (spec.supportsCookies) {
                    put("Origin", spec.origin)
                    put("Referer", "${spec.origin}/")
                    val cookie = activeAuthCookies(spec.origin)
                    if (cookie.isNotBlank()) put("Cookie", cookie)
                }
            }

            try {
                val req = Request.Builder()
                    .url(spec.endpoint)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", spec.userAgent)
                    .header("X-YouTube-Client-Name", spec.clientId)
                    .header("X-YouTube-Client-Version", spec.version)
                    .apply {
                        if (spec.supportsCookies) {
                            header("Origin", spec.origin)
                            header("Referer", "${spec.origin}/")
                        }
                    }
                    .applyYouTubeAuthHeaders(origin = spec.origin, useCookies = spec.supportsCookies)
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Triple(emptyList(), "Player HTTP ${resp.code}", false)
                    }
                    val root = json.parseToJsonElement(raw).jsonObject
                    val playability = root["playabilityStatus"]?.jsonObject
                    val status = playability?.get("status")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val reason = playability?.get("reason")?.jsonPrimitive?.contentOrNull
                    val loginReq = status.equals("LOGIN_REQUIRED", ignoreCase = true) || isBotVerificationMessage(reason)

                    val streamingData = root["streamingData"]?.jsonObject
                        ?: return@withContext Triple(emptyList(), reason ?: status.ifBlank { null }, loginReq)

                    val adaptive = streamingData["adaptiveFormats"]?.jsonArray.orEmpty()
                    val muxed = streamingData["formats"]?.jsonArray.orEmpty()

                    fun attachPot(url: String): String {
                        val pot = sessionPoToken?.takeIf { it.isNotBlank() } ?: poToken?.takeIf { it.isNotBlank() }
                        return if (pot != null && !url.contains("pot=")) {
                            val sep = if (url.contains("?")) "&" else "?"
                            "$url${sep}pot=${URLEncoder.encode(pot, "UTF-8")}"
                        } else {
                            url
                        }
                    }

                    val audioCandidates = adaptive.mapNotNull { it as? JsonObject }
                        .mapNotNull { fmt ->
                            val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            if (!mime.startsWith("audio/")) return@mapNotNull null
                            val cipher = extractCipherInput(fmt) ?: return@mapNotNull null
                            val bitrate = fmt["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
                            val codecBonus = if (mime.contains("mp4a")) 500_000 else 0
                            (bitrate + codecBonus) to cipher
                        }
                        .sortedByDescending { it.first }
                        .map { it.second }
                        .take(6)

                    val muxedCandidates = muxed.mapNotNull { it as? JsonObject }
                        .mapNotNull { extractCipherInput(it) }
                        .take(2)

                    val combinedCiphers = audioCandidates + muxedCandidates
                    val resolvedUrls: List<String?> = if (
                        combinedCiphers.isNotEmpty() &&
                        (spec.requiresSts || combinedCiphers.any { it.s.isNotBlank() })
                    ) {
                        val deciphered = cipherSolver?.decipherUrls(
                            combinedCiphers,
                            cachedBaseJsUrl.ifBlank { null },
                        )
                        combinedCiphers.indices.map { idx ->
                            deciphered?.getOrNull(idx)
                                ?: combinedCiphers[idx].takeIf { it.s.isBlank() }?.url
                        }
                    } else {
                        combinedCiphers.map { if (it.s.isBlank()) it.url else null }
                    }

                    val audioCount = audioCandidates.size
                    val audioStreams = resolvedUrls.take(audioCount).mapNotNull { finalUrl ->
                        finalUrl?.takeIf { it.startsWith("https://") }?.let { url ->
                            ResolvedStream(
                                url = attachPot(url),
                                userAgent = spec.userAgent,
                                isHls = false,
                                clientName = spec.name,
                                headers = streamHeaders,
                            )
                        }
                    }
                    val muxedStreams = resolvedUrls.drop(audioCount).mapNotNull { finalUrl ->
                        finalUrl?.takeIf { it.startsWith("https://") }?.let { url ->
                            ResolvedStream(
                                url = attachPot(url),
                                userAgent = spec.userAgent,
                                isHls = false,
                                clientName = spec.name,
                                headers = streamHeaders,
                                isMuxed = true,
                            )
                        }
                    }

                    val hlsStream = streamingData["hlsManifestUrl"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?.let { url ->
                            ResolvedStream(
                                url = url,
                                userAgent = spec.userAgent,
                                isHls = true,
                                clientName = spec.name,
                                headers = streamHeaders,
                            )
                        }

                    val all = buildList {
                        addAll(audioStreams.take(4))
                        if (hlsStream != null) add(hlsStream)
                        addAll(audioStreams.drop(4).take(2))
                        addAll(muxedStreams.take(2))
                    }
                    Triple(all, reason, loginReq)
                }
            } catch (t: Throwable) {
                Triple(emptyList(), t.localizedMessage, false)
            }
        }
    }

    private suspend fun verifyPlayableStreams(candidates: List<ResolvedStream>): List<ResolvedStream> =
        withContext(Dispatchers.IO) {
            val verified = mutableListOf<ResolvedStream>()
            for (candidate in candidates.take(8)) {
                val ok = suspendRunCatching {
                    val req = Request.Builder()
                        .url(candidate.url)
                        .apply {
                            if (candidate.headers.isNotEmpty()) {
                                candidate.headers.forEach { (k, v) -> header(k, v) }
                            } else {
                                header("User-Agent", candidate.userAgent)
                            }
                            if (!candidate.isHls) header("Range", "bytes=0-1023")
                        }
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        if (resp.code !in 200..299) return@use false
                        if (!candidate.isHls) {
                            val ct = resp.header("Content-Type").orEmpty().lowercase()
                            return@use !ct.startsWith("text/html") && !ct.startsWith("text/plain")
                        }
                        val playlistText = resp.body?.string().orEmpty()
                        if (!playlistText.contains("#EXTM3U")) return@use false
                        val childUrl = playlistText.lines()
                            .map { it.trim() }
                            .firstOrNull { it.isNotBlank() && !it.startsWith("#") && it.startsWith("http") }
                        if (childUrl == null) return@use true
                        val childReq = Request.Builder()
                            .url(childUrl)
                            .apply {
                                if (candidate.headers.isNotEmpty()) {
                                    candidate.headers.forEach { (k, v) -> header(k, v) }
                                } else {
                                    header("User-Agent", candidate.userAgent)
                                }
                            }
                            .build()
                        probeClient.newCall(childReq).execute().use { childResp ->
                            childResp.code in 200..299
                        }
                    }
                }.getOrDefault(false)
                if (ok) {
                    verified += candidate
                    break
                }
            }
            if (verified.isNotEmpty()) {
                verified + candidates.filterNot { c -> verified.any { it.url == c.url } }.take(2)
            } else {
                verified
            }
        }

    private val lyricsCache = java.util.concurrent.ConcurrentHashMap<String, List<LyricLine>>()

    suspend fun fetchLyrics(title: String, artist: String, durationSeconds: Int?): Result<List<LyricLine>> = suspendRunCatching {
        withContext(Dispatchers.IO) {
            val key = "$title|$artist|${durationSeconds ?: 0}"
            lyricsCache[key]?.let { return@withContext it }
            val cleanTitle = title.replace(Regex("\\s*\\(.*?\\)|\\s*\\[.*?]"), "").trim().ifBlank { title }
            val cleanArtist = artist.substringBefore(",").substringBefore("&").trim()

            var lines = lrclibGet(cleanTitle, cleanArtist, durationSeconds)
            if (lines.isEmpty() && durationSeconds != null) lines = lrclibGet(cleanTitle, cleanArtist, null)
            if (lines.isEmpty()) lines = lrclibSearch("$cleanTitle $cleanArtist", durationSeconds)
            if (lines.isEmpty()) lines = lrclibSearch(cleanTitle, durationSeconds)
            if (lines.isNotEmpty()) {
                if (lyricsCache.size > 60) lyricsCache.clear()
                lyricsCache[key] = lines
            }
            lines
        }
    }

    private fun linesFromLyricObject(obj: JsonObject): List<LyricLine> {
        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
        if (!synced.isNullOrBlank()) {
            val parsed = parseLrc(synced)
            if (parsed.isNotEmpty()) return parsed
        }
        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
        if (!plain.isNullOrBlank()) {
            return plain.lines().filter { it.isNotBlank() }.map { LyricLine(null, it.trim()) }
        }
        return emptyList()
    }

    private fun lrclibRequest(url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "AsukaMusic/1.0 (Android)")
            .build()
        probeClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }.getOrNull()

    private fun lrclibGet(track: String, artist: String, durationSeconds: Int?): List<LyricLine> {
        val durParam = durationSeconds?.let { "&duration=$it" } ?: ""
        val url = "https://lrclib.net/api/get?track_name=${URLEncoder.encode(track, "UTF-8")}" +
            "&artist_name=${URLEncoder.encode(artist, "UTF-8")}$durParam"
        val body = lrclibRequest(url) ?: return emptyList()
        return runCatching { linesFromLyricObject(json.parseToJsonElement(body).jsonObject) }
            .getOrDefault(emptyList())
    }

    private fun lrclibSearch(query: String, durationSeconds: Int?): List<LyricLine> {
        val body = lrclibRequest("https://lrclib.net/api/search?q=${URLEncoder.encode(query, "UTF-8")}")
            ?: return emptyList()
        return runCatching {
            val items = json.parseToJsonElement(body).jsonArray.map { it.jsonObject }
            fun durationGap(o: JsonObject): Double {
                val d = o["duration"]?.jsonPrimitive?.doubleOrNull ?: return Double.MAX_VALUE
                return if (durationSeconds == null) 0.0 else kotlin.math.abs(d - durationSeconds)
            }
            val ranked = items
                .filter { durationSeconds == null || durationGap(it) <= 8.0 }
                .sortedWith(
                    compareByDescending<JsonObject> { !it["syncedLyrics"]?.jsonPrimitive?.contentOrNull.isNullOrBlank() }
                        .thenBy { durationGap(it) },
                )
            ranked.firstNotNullOfOrNull { obj -> linesFromLyricObject(obj).takeIf { it.isNotEmpty() } }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("""\[(\d+):(\d+(?:\.\d+)?)]\s*(.*)""")
        return lrc.lines().mapNotNull { line ->
            val match = regex.find(line.trim()) ?: return@mapNotNull null
            val mins = match.groupValues[1].toLongOrNull() ?: 0L
            val secs = match.groupValues[2].toDoubleOrNull() ?: 0.0
            val text = match.groupValues[3].trim()
            val ms = mins * 60_000L + (secs * 1000.0).toLong()
            if (text.isBlank()) null else LyricLine(ms, text)
        }
    }

    private fun parseHomeFeed(root: JsonObject): HomeFeed {
        val chips = mutableListOf<MoodChip>()
        val shelves = mutableListOf<HomeShelf>()
        collectMoodChips(root, chips)
        collectShelves(root, shelves)
        return HomeFeed(
            chips = chips.distinctBy { it.params },
            shelves = shelves.filter { it.items.isNotEmpty() },
        )
    }

    private fun collectMoodChips(element: JsonElement, out: MutableList<MoodChip>) {
        when (element) {
            is JsonObject -> {
                val chip = element["chipCloudChipRenderer"]?.jsonObject
                if (chip != null) {
                    val title = extractRunsText(chip["text"])
                    val params = chip["navigationEndpoint"]?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("params")?.jsonPrimitive?.contentOrNull
                    if (!title.isNullOrBlank() && !params.isNullOrBlank()) {
                        out += MoodChip(title, params)
                    }
                }
                element.values.forEach { collectMoodChips(it, out) }
            }
            is JsonArray -> element.forEach { collectMoodChips(it, out) }
            is JsonPrimitive -> Unit
        }
    }

    private fun collectShelves(element: JsonElement, out: MutableList<HomeShelf>) {
        when (element) {
            is JsonObject -> {
                val carousel = element["musicCarouselShelfRenderer"]?.jsonObject
                if (carousel != null) {
                    val header = carousel["header"]?.jsonObject
                        ?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject
                    val title = extractRunsText(header?.get("title")) ?: "Discover"
                    val browseId = header?.get("moreContentButton")?.jsonObject
                        ?.get("buttonRenderer")?.jsonObject
                        ?.get("navigationEndpoint")?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("browseId")?.jsonPrimitive?.contentOrNull
                    val items = carousel["contents"]?.jsonArray.orEmpty().mapNotNull { parseMusicItem(it) }
                    if (items.isNotEmpty()) out += HomeShelf(title, items, browseId)
                    return
                }
                val shelf = element["musicShelfRenderer"]?.jsonObject
                if (shelf != null) {
                    val title = extractRunsText(shelf["title"]) ?: "Quick Picks"
                    val items = shelf["contents"]?.jsonArray.orEmpty().mapNotNull { parseMusicItem(it) }
                    if (items.isNotEmpty()) out += HomeShelf(title, items)
                    return
                }
                element.values.forEach { collectShelves(it, out) }
            }
            is JsonArray -> element.forEach { collectShelves(it, out) }
            is JsonPrimitive -> Unit
        }
    }

    private fun parseSearchResults(root: JsonObject): SearchResults {
        val songs = mutableListOf<Song>()
        val collections = mutableListOf<MusicCollection>()
        collectSearchItems(root, songs, collections)
        return SearchResults(
            songs = songs.distinctBy { it.id },
            collections = collections.distinctBy { it.id },
        )
    }

    private fun collectSearchItems(
        element: JsonElement,
        songs: MutableList<Song>,
        collections: MutableList<MusicCollection>,
    ) {
        when (element) {
            is JsonObject -> {
                val responsive = element["musicResponsiveListItemRenderer"]?.jsonObject
                if (responsive != null) {
                    when (val item = parseResponsiveItem(responsive)) {
                        is MusicItem.SongItem -> songs += item.song
                        is MusicItem.CollectionItem -> collections += item.collection
                        null -> Unit
                    }
                    return
                }
                element.values.forEach { collectSearchItems(it, songs, collections) }
            }
            is JsonArray -> element.forEach { collectSearchItems(it, songs, collections) }
            is JsonPrimitive -> Unit
        }
    }

    private fun collectSongsFromElement(element: JsonElement, out: MutableList<Song>) {
        when (element) {
            is JsonObject -> {
                val responsive = element["musicResponsiveListItemRenderer"]?.jsonObject
                if (responsive != null) {
                    val item = parseResponsiveItem(responsive)
                    if (item is MusicItem.SongItem) out += item.song
                    return
                }
                element.values.forEach { collectSongsFromElement(it, out) }
            }
            is JsonArray -> element.forEach { collectSongsFromElement(it, out) }
            is JsonPrimitive -> Unit
        }
    }

    private fun collectPlaylistPanelSongs(element: JsonElement, out: MutableList<Song>) {
        when (element) {
            is JsonObject -> {
                val renderer = element["playlistPanelVideoRenderer"]?.jsonObject
                if (renderer != null) {
                    val videoId = renderer["videoId"]?.jsonPrimitive?.contentOrNull
                    val title = extractRunsText(renderer["title"])
                    val artist = extractRunsText(renderer["longBylineText"]) ?: "YouTube Music"
                    val thumb = extractThumbnail(renderer["thumbnail"])
                    val durationText = extractRunsText(renderer["lengthText"])
                    if (!videoId.isNullOrBlank() && !title.isNullOrBlank()) {
                        out += Song(
                            id = videoId,
                            title = title,
                            artist = artist.substringBefore(" • ").trim(),
                            durationSeconds = parseDurationSeconds(durationText),
                            thumbnailUrl = upgradeThumb(thumb),
                        )
                    }
                    return
                }
                element.values.forEach { collectPlaylistPanelSongs(it, out) }
            }
            is JsonArray -> element.forEach { collectPlaylistPanelSongs(it, out) }
            is JsonPrimitive -> Unit
        }
    }

    private fun parseMusicItem(element: JsonElement): MusicItem? {
        val obj = element as? JsonObject ?: return null
        obj["musicResponsiveListItemRenderer"]?.jsonObject?.let { return parseResponsiveItem(it) }
        obj["musicTwoRowItemRenderer"]?.jsonObject?.let { return parseTwoRowItem(it) }
        return null
    }

    private fun parseResponsiveItem(renderer: JsonObject): MusicItem? {
        val flexColumns = renderer["flexColumns"]?.jsonArray.orEmpty()
        val firstCol = flexColumns.getOrNull(0)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")
        val secondCol = flexColumns.getOrNull(1)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")
        val title = extractRunsText(firstCol) ?: return null
        val subtitle = extractRunsText(secondCol).orEmpty()
        val thumb = upgradeThumb(extractThumbnail(renderer["thumbnail"]))

        val videoId = renderer["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: renderer["overlay"]?.jsonObject
                ?.get("musicItemThumbnailOverlayRenderer")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("musicPlayButtonRenderer")?.jsonObject
                ?.get("playNavigationEndpoint")?.jsonObject
                ?.get("watchEndpoint")?.jsonObject
                ?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: extractWatchVideoId(firstCol)

        if (!videoId.isNullOrBlank()) {
            val parts = subtitle.split(" • ").map { it.trim() }.filter { it.isNotBlank() }
            val filteredParts = parts.filterNot {
                it.equals("Song", true) || it.equals("Video", true) ||
                    it.matches(Regex("""\d+:\d+(?::\d+)?""")) ||
                    it.contains("plays", true) || it.contains("views", true)
            }
            val artist = filteredParts.firstOrNull() ?: parts.firstOrNull() ?: "YouTube Music"
            val album = filteredParts.getOrNull(1)
            val duration = parts.lastOrNull()?.let(::parseDurationSeconds)
            val isVideo = parts.firstOrNull()?.equals("Video", true) == true
            val isExplicit = renderer.toString().contains("MUSIC_EXPLICIT_BADGE")
            return MusicItem.SongItem(
                Song(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationSeconds = duration,
                    thumbnailUrl = thumb,
                    isVideo = isVideo,
                    isExplicit = isExplicit,
                ),
            )
        }

        val browseEndpoint = renderer["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return null
        val browseParams = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
        val type = when {
            browseId.startsWith("UC") -> CollectionType.ARTIST
            browseId.startsWith("MPRE") || browseId.startsWith("OLAK") -> CollectionType.ALBUM
            else -> CollectionType.PLAYLIST
        }
        return MusicItem.CollectionItem(
            MusicCollection(
                id = browseId,
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumb,
                type = type,
                browseId = browseId,
                params = browseParams,
            ),
        )
    }

    private fun parseTwoRowItem(renderer: JsonObject): MusicItem? {
        val title = extractRunsText(renderer["title"]) ?: return null
        val subtitle = extractRunsText(renderer["subtitle"]).orEmpty()
        val thumb = upgradeThumb(extractThumbnail(renderer["thumbnailRenderer"]))
        val nav = renderer["navigationEndpoint"]?.jsonObject
        val watchVideoId = nav?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
        if (!watchVideoId.isNullOrBlank()) {
            val artist = subtitle.substringBefore(" • ").ifBlank { "YouTube Music" }
            return MusicItem.SongItem(
                Song(
                    id = watchVideoId,
                    title = title,
                    artist = artist,
                    thumbnailUrl = thumb,
                ),
            )
        }
        val browseEndpoint = nav?.get("browseEndpoint")?.jsonObject
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return null
        val browseParams = browseEndpoint["params"]?.jsonPrimitive?.contentOrNull
        val type = when {
            browseId.startsWith("UC") -> CollectionType.ARTIST
            browseId.startsWith("MPRE") || browseId.startsWith("OLAK") -> CollectionType.ALBUM
            else -> CollectionType.PLAYLIST
        }
        return MusicItem.CollectionItem(
            MusicCollection(
                id = browseId,
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumb,
                type = type,
                browseId = browseId,
                params = browseParams,
            ),
        )
    }

    private fun extractWatchVideoId(textObj: JsonElement?): String? {
        val runs = (textObj as? JsonObject)?.get("runs")?.jsonArray ?: return null
        for (run in runs) {
            val vid = run.jsonObject["navigationEndpoint"]?.jsonObject
                ?.get("watchEndpoint")?.jsonObject
                ?.get("videoId")?.jsonPrimitive?.contentOrNull
            if (!vid.isNullOrBlank()) return vid
        }
        return null
    }

    private fun extractRunsText(element: JsonElement?): String? {
        val obj = element as? JsonObject ?: return null
        obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
        val runs = obj["runs"]?.jsonArray ?: return null
        return runs.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            .joinToString("")
            .takeIf { it.isNotBlank() }
    }

    private fun extractThumbnail(element: JsonElement?): String? {
        val obj = element as? JsonObject ?: return null
        val thumbs = obj["musicThumbnailRenderer"]?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?: obj["thumbnails"]?.jsonArray
            ?: return null
        return thumbs.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
    }

    private fun findFirstText(element: JsonElement, keyName: String): String? {
        when (element) {
            is JsonObject -> {
                element[keyName]?.jsonObject?.let { header ->
                    extractRunsText(header["title"])?.let { return it }
                }
                element.values.forEach { child ->
                    findFirstText(child, keyName)?.let { return it }
                }
            }
            is JsonArray -> {
                element.forEach { child ->
                    findFirstText(child, keyName)?.let { return it }
                }
            }
            is JsonPrimitive -> Unit
        }
        return null
    }

    private fun upgradeThumb(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url
            .replace(Regex("=w\\d+-h\\d+[^&]*"), "=w544-h544-l90-rj")
            .replace(Regex("=s\\d+[^&]*"), "=s544-l90-rj")
    }

    private fun parseDurationSeconds(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val parts = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    private fun parseCollectionDetail(root: JsonObject, fallbackBrowseId: String): CollectionDetail {
        val headerObj = root["header"]?.jsonObject
        val twoCol = root["contents"]?.jsonObject?.get("twoColumnBrowseResultsRenderer")?.jsonObject
        val singleCol = root["contents"]?.jsonObject?.get("singleColumnBrowseResultsRenderer")?.jsonObject

        val twoColPrimaryList = twoCol?.get("tabs")?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("tabRenderer")?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("sectionListRenderer")?.jsonObject
            ?.get("contents")?.jsonArray
            .orEmpty()

        val responsiveHeader = twoColPrimaryList
            .mapNotNull { (it as? JsonObject)?.get("musicResponsiveHeaderRenderer")?.jsonObject }
            .firstOrNull()
            ?: findObjectByKey(root, "musicResponsiveHeaderRenderer")

        val immersiveHeader = headerObj?.get("musicImmersiveHeaderRenderer")?.jsonObject
        val visualHeader = headerObj?.get("musicVisualHeaderRenderer")?.jsonObject
        val detailHeader = headerObj?.get("musicDetailHeaderRenderer")?.jsonObject

        val activeHeader = immersiveHeader ?: visualHeader ?: responsiveHeader ?: detailHeader

        val title = extractRunsText(activeHeader?.get("title")) ?: "Collection"
        val headerThumb = upgradeThumb(
            extractThumbnail(activeHeader?.get("thumbnail"))
                ?: extractThumbnail(activeHeader?.get("foregroundThumbnail")),
        )
        val description = extractRunsText(activeHeader?.get("description"))
            ?: extractRunsText(findObjectByKey(root, "descriptionShelfRenderer")?.get("description"))
            ?: ""

        var artistName: String? = null
        var artistBrowseId: String? = null
        responsiveHeader?.get("straplineTextOne")?.jsonObject?.get("runs")?.jsonArray
            ?.firstOrNull()?.jsonObject?.let { firstRun ->
                artistName = firstRun["text"]?.jsonPrimitive?.contentOrNull
                artistBrowseId = firstRun["navigationEndpoint"]?.jsonObject
                    ?.get("browseEndpoint")?.jsonObject
                    ?.get("browseId")?.jsonPrimitive?.contentOrNull
            }

        val subtitle = buildList {
            if (immersiveHeader != null || visualHeader != null) {
                extractRunsText(activeHeader?.get("monthlyListenerCount"))?.let { add(it) }
                val subText = activeHeader?.get("subscriptionButton")?.jsonObject
                    ?.get("subscribeButtonRenderer")?.jsonObject
                    ?.get("subscriberCountText")
                extractRunsText(subText)?.let { add("$it subscribers") }
            } else {
                extractRunsText(activeHeader?.get("subtitle"))?.let { add(it) }
                extractRunsText(activeHeader?.get("secondSubtitle"))?.let { add(it) }
            }
        }.filter { it.isNotBlank() }.joinToString(" • ")

        val sectionContainers: List<JsonElement> = if (twoCol != null) {
            twoCol["secondaryContents"]?.jsonObject
                ?.get("sectionListRenderer")?.jsonObject
                ?.get("contents")?.jsonArray
                .orEmpty()
        } else {
            singleCol?.get("tabs")?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("tabRenderer")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("sectionListRenderer")?.jsonObject
                ?.get("contents")?.jsonArray
                .orEmpty()
        }

        val sections = mutableListOf<CollectionSection>()
        val mainSongs = mutableListOf<Song>()
        val isArtistOrDiscography = fallbackBrowseId.startsWith("UC") || fallbackBrowseId.startsWith("MPAD")

        for (entry in sectionContainers) {
            val obj = entry as? JsonObject ?: continue

            obj["musicShelfRenderer"]?.jsonObject?.let { shelf ->
                val secTitle = extractRunsText(shelf["title"]).orEmpty()
                val shelfSongs = mutableListOf<Song>()
                val shelfCols = mutableListOf<MusicCollection>()
                shelf["contents"]?.jsonArray.orEmpty().forEach { itemEl ->
                    when (val parsed = parseMusicItem(itemEl)) {
                        is MusicItem.SongItem -> {
                            val enriched = if (parsed.song.artist == "YouTube Music" && !artistName.isNullOrBlank()) {
                                parsed.song.copy(artist = artistName!!)
                            } else {
                                parsed.song
                            }
                            shelfSongs += enriched
                        }
                        is MusicItem.CollectionItem -> shelfCols += parsed.collection
                        null -> Unit
                    }
                }
                val moreEp = shelf["bottomEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
                val moreBrowseId = moreEp?.get("browseId")?.jsonPrimitive?.contentOrNull
                val moreParams = moreEp?.get("params")?.jsonPrimitive?.contentOrNull

                if (!isArtistOrDiscography) {
                    mainSongs += shelfSongs
                }
                if (shelfSongs.isNotEmpty() || shelfCols.isNotEmpty()) {
                    sections += CollectionSection(
                        title = secTitle.ifBlank { if (isArtistOrDiscography) "Top Songs" else "Tracks" },
                        songs = shelfSongs.distinctBy { it.id },
                        collections = shelfCols.distinctBy { it.id },
                        moreBrowseId = moreBrowseId,
                        moreParams = moreParams,
                    )
                }
            }

            obj["musicPlaylistShelfRenderer"]?.jsonObject?.let { plShelf ->
                val secTitle = extractRunsText(plShelf["title"]).orEmpty()
                val shelfSongs = mutableListOf<Song>()
                plShelf["contents"]?.jsonArray.orEmpty().forEach { itemEl ->
                    val parsed = parseMusicItem(itemEl)
                    if (parsed is MusicItem.SongItem) shelfSongs += parsed.song
                }
                if (!isArtistOrDiscography) {
                    mainSongs += shelfSongs
                }
                if (shelfSongs.isNotEmpty()) {
                    sections += CollectionSection(
                        title = secTitle.ifBlank { "Tracks" },
                        songs = shelfSongs.distinctBy { it.id },
                    )
                }
            }

            obj["musicCarouselShelfRenderer"]?.jsonObject?.let { carousel ->
                val hdr = carousel["header"]?.jsonObject
                    ?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject
                val secTitle = extractRunsText(hdr?.get("title")).orEmpty()
                val moreEp = hdr?.get("moreContentButton")?.jsonObject
                    ?.get("buttonRenderer")?.jsonObject
                    ?.get("navigationEndpoint")?.jsonObject
                    ?.get("browseEndpoint")?.jsonObject
                val moreBrowseId = moreEp?.get("browseId")?.jsonPrimitive?.contentOrNull
                val moreParams = moreEp?.get("params")?.jsonPrimitive?.contentOrNull

                val cSongs = mutableListOf<Song>()
                val cCols = mutableListOf<MusicCollection>()
                carousel["contents"]?.jsonArray.orEmpty().forEach { itemEl ->
                    when (val parsed = parseMusicItem(itemEl)) {
                        is MusicItem.SongItem -> cSongs += parsed.song
                        is MusicItem.CollectionItem -> cCols += parsed.collection
                        null -> Unit
                    }
                }
                if (cSongs.isNotEmpty() || cCols.isNotEmpty()) {
                    sections += CollectionSection(
                        title = secTitle.ifBlank { "More" },
                        songs = cSongs.distinctBy { it.id },
                        collections = cCols.distinctBy { it.id },
                        moreBrowseId = moreBrowseId,
                        moreParams = moreParams,
                    )
                }
            }

            obj["gridRenderer"]?.jsonObject?.let { grid ->
                val gSongs = mutableListOf<Song>()
                val gCols = mutableListOf<MusicCollection>()
                grid["items"]?.jsonArray.orEmpty().forEach { itemEl ->
                    when (val parsed = parseMusicItem(itemEl)) {
                        is MusicItem.SongItem -> gSongs += parsed.song
                        is MusicItem.CollectionItem -> gCols += parsed.collection
                        null -> Unit
                    }
                }
                if (gSongs.isNotEmpty() || gCols.isNotEmpty()) {
                    sections += CollectionSection(
                        title = title,
                        songs = gSongs.distinctBy { it.id },
                        collections = gCols.distinctBy { it.id },
                    )
                }
            }
        }

        // Album track rows carry no thumbnail of their own, so they inherit the album cover.
        val isAlbum = !isArtistOrDiscography &&
            (fallbackBrowseId.startsWith("MPRE") || fallbackBrowseId.startsWith("OLAK"))
        val albumTitle = title
        fun Song.withAlbumArt(): Song = copy(
            thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() } ?: headerThumb,
            album = if (isAlbum && album.isNullOrBlank()) albumTitle else album,
            albumId = if (isAlbum && albumId.isNullOrBlank()) fallbackBrowseId else albumId,
            artist = if (artist == "YouTube Music" && !artistName.isNullOrBlank()) artistName!! else artist,
        )
        val artSections = if (isArtistOrDiscography) {
            sections
        } else {
            sections.map { sec -> sec.copy(songs = sec.songs.map { it.withAlbumArt() }) }
        }
        val resolvedMainSongs = when {
            mainSongs.isNotEmpty() -> mainSongs.distinctBy { it.id }
            else -> artSections.firstOrNull { it.songs.isNotEmpty() }?.songs.orEmpty()
        }.let { list -> if (isArtistOrDiscography) list else list.map { it.withAlbumArt() } }

        return CollectionDetail(
            title = title,
            subtitle = subtitle,
            description = description,
            thumbnailUrl = headerThumb,
            artistName = artistName,
            artistBrowseId = artistBrowseId,
            songs = resolvedMainSongs.contentFiltered(),
            sections = artSections.map { sec -> sec.copy(songs = sec.songs.contentFiltered()) },
        )
    }

    private fun findObjectByKey(element: JsonElement, keyName: String): JsonObject? {
        when (element) {
            is JsonObject -> {
                element[keyName]?.jsonObject?.let { return it }
                element.values.forEach { child ->
                    findObjectByKey(child, keyName)?.let { return it }
                }
            }
            is JsonArray -> {
                element.forEach { child ->
                    findObjectByKey(child, keyName)?.let { return it }
                }
            }
            is JsonPrimitive -> Unit
        }
        return null
    }
}


/**
 * Like [runCatching], but lets coroutine cancellation propagate. Plain runCatching turns a cancelled
 * job into a failed Result, which used to surface as "StandaloneCoroutine was cancelled" in the UI.
 */
internal inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

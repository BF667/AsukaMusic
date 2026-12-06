package com.metrolist.android.data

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
)

private data class PlayerClientSpec(
    val name: String,
    val version: String,
    val clientId: String,
    val endpoint: String,
    val userAgent: String,
    val origin: String = "https://www.youtube.com",
    val supportsCookies: Boolean = false,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val osName: String? = null,
    val osVersion: String? = null,
    val androidSdkVersion: Int? = null,
)

class YouTubeMusicClient(
    private val poTokenProvider: PoTokenProvider? = null,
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
        if (cachedApiKey.isNotBlank() && cachedVisitorData.isNotBlank()) return@withContext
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

    suspend fun fetchHome(chipParams: String? = null): Result<HomeFeed> = runCatching {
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

    suspend fun search(query: String): Result<SearchResults> = runCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("query", query)
        }
        val root = postInnerTube("search", payload)
        parseSearchResults(root)
    }

    suspend fun fetchCollectionSongs(browseId: String): Result<Pair<String, List<Song>>> = runCatching {
        ensureSessionContext()
        val payload = buildJsonObject {
            put("context", webRemixContext())
            put("browseId", browseId)
        }
        val root = postInnerTube("browse", payload)
        val title = findFirstText(root, "musicResponsiveHeaderRenderer")
            ?: findFirstText(root, "musicDetailHeaderRenderer")
            ?: "Collection"
        val songs = mutableListOf<Song>()
        collectSongsFromElement(root, songs)
        title to songs.distinctBy { it.id }
    }

    suspend fun fetchUpNextSongs(videoId: String): Result<List<Song>> = runCatching {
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

    suspend fun resolveStreamUrl(videoId: String): Result<String> =
        resolveStreamCandidates(videoId).map { it.first().url }

    suspend fun resolveStreamCandidates(videoId: String): Result<List<ResolvedStream>> = runCatching {
        require(videoId.isNotBlank()) { "Missing track ID" }
        ensureSessionContext()

        val apiKeyParam = if (cachedApiKey.isNotBlank()) "key=$cachedApiKey&" else ""
        val isSignedIn = extractSapisid(activeAuthCookies("https://music.youtube.com")) != null

        val nativeClients = listOf(
            PlayerClientSpec(
                name = "ANDROID_VR",
                version = "1.62.27",
                clientId = "28",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 14; Quest 3 Build/UKQ1.231003.002)",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
            PlayerClientSpec(
                name = "IOS",
                version = "20.10.4",
                clientId = "5",
                endpoint = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
            ),
            PlayerClientSpec(
                name = "ANDROID",
                version = "20.10.38",
                clientId = "3",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
                deviceMake = "Google",
                deviceModel = "Pixel 8",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
            PlayerClientSpec(
                name = "ANDROID_VR",
                version = "1.60.19",
                clientId = "28",
                endpoint = "https://youtubei.googleapis.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 14; Quest 3 Build/UKQ1.231003.002)",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
            ),
        )

        val webClients = listOf(
            PlayerClientSpec(
                name = "MWEB",
                version = "2.20250401.01.00",
                clientId = "2",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.3 Mobile/15E148 Safari/604.1",
                origin = "https://m.youtube.com",
                supportsCookies = true,
            ),
            PlayerClientSpec(
                name = "TVHTML5",
                version = "7.20250401.00.00",
                clientId = "7",
                endpoint = "https://www.youtube.com/youtubei/v1/player?${apiKeyParam}prettyPrint=false",
                userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
                origin = "https://www.youtube.com",
                supportsCookies = true,
            ),
        )

        val collected = mutableListOf<ResolvedStream>()
        var lastReason: String? = null
        var sawLoginRequired = false

        // Pass 1: Fast direct InnerTube clients (if signed in, also try cookie-aware web clients quickly)
        val pass1Clients = if (isSignedIn) nativeClients + webClients else nativeClients
        for (spec in pass1Clients) {
            val (streams, reason, loginReq) = queryPlayerClient(spec, videoId, poToken = null)
            if (streams.isNotEmpty()) {
                val verified = verifyPlayableStreams(streams)
                if (verified.isNotEmpty()) return@runCatching verified
                collected += streams
            }
            if (loginReq) sawLoginRequired = true
            if (!reason.isNullOrBlank()) lastReason = reason
        }

        // Pass 2: Mint content & session BotGuard PoTokens and retry both native and web clients
        if (collected.isEmpty() && sawLoginRequired && poTokenProvider != null) {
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
                for (spec in (nativeClients + webClients)) {
                    val (streams, reason, _) = queryPlayerClient(
                        spec = spec,
                        videoId = videoId,
                        poToken = contentPoToken,
                        sessionPoToken = sessionPoToken,
                    )
                    if (streams.isNotEmpty()) {
                        val verified = verifyPlayableStreams(streams)
                        if (verified.isNotEmpty()) return@runCatching verified
                        collected += streams
                    }
                    if (!reason.isNullOrBlank()) lastReason = reason
                }
            }
        }

        // Pass 3: Offscreen WebView player extraction (honors signed-in CookieManager + native base.js cipher/n/PoToken)
        if (collected.isEmpty() && webStreamResolver != null) {
            when (val webOutcome = webStreamResolver.resolveAudioStream(videoId)) {
                is WebStreamOutcome.Success -> {
                    val verified = verifyPlayableStreams(listOf(webOutcome.stream))
                    if (verified.isNotEmpty()) return@runCatching verified
                    collected += webOutcome.stream
                }
                is WebStreamOutcome.LoginRequired -> {
                    sawLoginRequired = true
                    if (webOutcome.reason.isNotBlank()) lastReason = webOutcome.reason
                }
                WebStreamOutcome.Unavailable -> Unit
            }
        }

        if (collected.isNotEmpty()) {
            return@runCatching collected.distinctBy { it.url }
        }

        val reasonText = lastReason ?: "Stream unavailable for this track"
        if (sawLoginRequired || isBotVerificationMessage(reasonText)) {
            throw BotVerificationRequiredException(reasonText)
        }
        error(reasonText)
    }

    private fun isBotVerificationMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("not a bot") ||
            lower.contains("confirm you") ||
            lower.contains("login_required") ||
            lower.contains("sign in to confirm")
    }

    private suspend fun queryPlayerClient(
        spec: PlayerClientSpec,
        videoId: String,
        poToken: String?,
        sessionPoToken: String? = null,
    ): Triple<List<ResolvedStream>, String?, Boolean> = withContext(Dispatchers.IO) {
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
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            if (!poToken.isNullOrBlank()) {
                putJsonObject("serviceIntegrityDimensions") {
                    put("poToken", poToken)
                }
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
                .header("Origin", spec.origin)
                .header("Referer", "${spec.origin}/")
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

                val audioStreams = adaptive.mapNotNull { it as? JsonObject }
                    .filter { fmt ->
                        val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        mime.startsWith("audio/") && !fmt["url"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                    }
                    .sortedByDescending { fmt ->
                        val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val bitrate = fmt["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
                        val codecBonus = if (mime.contains("mp4a")) 500_000 else 0
                        bitrate + codecBonus
                    }
                    .mapNotNull { fmt ->
                        fmt["url"]?.jsonPrimitive?.contentOrNull?.let { url ->
                            ResolvedStream(
                                url = attachPot(url),
                                userAgent = spec.userAgent,
                                isHls = false,
                                clientName = spec.name,
                            )
                        }
                    }

                val muxedStreams = muxed.mapNotNull { it as? JsonObject }
                    .mapNotNull { fmt ->
                        fmt["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { url ->
                            ResolvedStream(
                                url = attachPot(url),
                                userAgent = spec.userAgent,
                                isHls = false,
                                clientName = spec.name,
                            )
                        }
                    }

                val hlsStream = streamingData["hlsManifestUrl"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?.let { url ->
                        ResolvedStream(url = url, userAgent = spec.userAgent, isHls = true, clientName = spec.name)
                    }

                val all = buildList {
                    addAll(audioStreams)
                    addAll(muxedStreams)
                    if (hlsStream != null) add(hlsStream)
                }
                Triple(all, reason, loginReq)
            }
        } catch (t: Throwable) {
            Triple(emptyList(), t.localizedMessage, false)
        }
    }

    private suspend fun verifyPlayableStreams(candidates: List<ResolvedStream>): List<ResolvedStream> =
        withContext(Dispatchers.IO) {
            val verified = mutableListOf<ResolvedStream>()
            for (candidate in candidates.take(4)) {
                val ok = runCatching {
                    val req = Request.Builder()
                        .url(candidate.url)
                        .header("User-Agent", candidate.userAgent)
                        .apply {
                            if (!candidate.isHls) header("Range", "bytes=0-1")
                        }
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        resp.code in 200..299
                    }
                }.getOrDefault(false)
                if (ok) {
                    verified += candidate
                    if (verified.size >= 2) break
                }
            }
            verified
        }

    suspend fun fetchLyrics(title: String, artist: String, durationSeconds: Int?): Result<List<LyricLine>> = runCatching {
        withContext(Dispatchers.IO) {
            val cleanTitle = title.replace(Regex("\\s*\\(.*?\\)|\\s*\\[.*?]"), "").trim()
            val cleanArtist = artist.substringBefore(",").substringBefore("&").trim()
            val encodedTrack = URLEncoder.encode(cleanTitle, "UTF-8")
            val encodedArtist = URLEncoder.encode(cleanArtist, "UTF-8")
            val durParam = durationSeconds?.let { "&duration=$it" } ?: ""
            val url = "https://lrclib.net/api/get?track_name=$encodedTrack&artist_name=$encodedArtist$durParam"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AsukaMusic/1.0 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
                if (!synced.isNullOrBlank()) return@use parseLrc(synced)
                val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
                if (!plain.isNullOrBlank()) {
                    return@use plain.lines().filter { it.isNotBlank() }.map { LyricLine(null, it.trim()) }
                }
                emptyList()
            }
        }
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
            return MusicItem.SongItem(
                Song(
                    id = videoId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationSeconds = duration,
                    thumbnailUrl = thumb,
                ),
            )
        }

        val browseEndpoint = renderer["navigationEndpoint"]?.jsonObject?.get("browseEndpoint")?.jsonObject
        val browseId = browseEndpoint?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return null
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
        val browseId = nav?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull ?: return null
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
}

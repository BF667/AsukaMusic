package com.metrolist.android.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.metrolist.android.data.BotVerificationRequiredException
import com.metrolist.android.data.LibraryRepository
import com.metrolist.android.data.ResolvedStream
import com.metrolist.android.data.YouTubeMusicClient
import com.metrolist.android.model.LyricLine
import com.metrolist.android.model.RepeatMode
import com.metrolist.android.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class PlaybackUiState(
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackError: String? = null,
    val requiresBotSignIn: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val isLoadingLyrics: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val sleepAfterTrack: Boolean = false,
) {
    val currentSong: Song? get() = queue.getOrNull(currentIndex)
}

@Serializable
private data class SavedQueue(val queue: List<Song> = emptyList(), val index: Int = -1)

class PlayerController(
    private val context: Context,
    private val ytClient: YouTubeMusicClient,
    private val libraryRepo: LibraryRepository,
    private val bassProcessor: BassReactiveAudioProcessor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    val bassEnergy: StateFlow<Float> = bassProcessor.bassEnergy
    val beatPulse: StateFlow<Float> = bassProcessor.beatPulse
    val spectrumBands: StateFlow<List<Float>> = bassProcessor.spectrumBands

    @Volatile
    var activeStreamUserAgent: String =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 14; Quest 3 Build/UKQ1.231003.002)"
        private set

    @Volatile
    var activeStreamHeaders: Map<String, String> = mapOf("User-Agent" to activeStreamUserAgent)
        private set

    private val streamHeadersByUrl = ConcurrentHashMap<String, Map<String, String>>()

    fun headersForUri(uri: String): Map<String, String> =
        streamHeadersByUrl[uri] ?: activeStreamHeaders

    private var player: Player? = null
    private var skipSilenceEnabled = false
    private var controllerStarted = false
    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var progressJob: Job? = null

    private var pendingCandidates: List<ResolvedStream> = emptyList()
    private var candidateIndex: Int = 0
    private var triedWebRecoveryForCurrent: Boolean = false

    private var currentSpeed = 1.0f
    private var currentPitch = 1.0f

    private val queueJson = Json { ignoreUnknownKeys = true }
    private val queueFile = File(context.filesDir, "asukamusic_queue.json")

    init {
        runCatching {
            if (queueFile.exists()) {
                val saved = queueJson.decodeFromString<SavedQueue>(queueFile.readText())
                if (saved.queue.isNotEmpty() && saved.index in saved.queue.indices) {
                    val song = saved.queue[saved.index]
                    _state.update {
                        it.copy(
                            queue = saved.queue,
                            currentIndex = saved.index,
                            durationMs = (song.durationSeconds ?: 0) * 1000L,
                        )
                    }
                }
            }
        }
        scope.launch {
            _state.map { it.queue to it.currentIndex }
                .distinctUntilChanged()
                .collectLatest { (queue, index) ->
                    delay(800L)
                    withContext(Dispatchers.IO) {
                        runCatching {
                            queueFile.writeText(queueJson.encodeToString(SavedQueue(queue.take(200), index)))
                        }
                    }
                }
        }
    }

    fun ensureConnected() {
        if (controllerStarted) return
        controllerStarted = true
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
        }.onFailure {
            runCatching { context.startService(Intent(context, PlaybackService::class.java)) }
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                runCatching { future.get() }.getOrNull()?.let { controller ->
                    if (player == null) {
                        attachServicePlayer(controller)
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    internal fun attachServicePlayer(p: Player) {
        if (player === p) return
        player = p
        p.playbackParameters = PlaybackParameters(currentSpeed, currentPitch)
        (p as? ExoPlayer)?.skipSilenceEnabled = skipSilenceEnabled
        p.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                    if (!isPlaying) bassProcessor.resetVisualizer()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val buffering = playbackState == Player.STATE_BUFFERING
                    val dur = p.duration.takeIf { it > 0 } ?: (_state.value.currentSong?.durationSeconds?.times(1000L) ?: 0L)
                    _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
                    if (playbackState == Player.STATE_ENDED) {
                        handleTrackEnded()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val song = _state.value.currentSong
                    if (candidateIndex + 1 < pendingCandidates.size) {
                        candidateIndex++
                        if (song != null) {
                            prepareCandidate(p, song, pendingCandidates[candidateIndex])
                            return
                        }
                    }
                    if (song != null && !song.isLocal && !triedWebRecoveryForCurrent) {
                        triedWebRecoveryForCurrent = true
                        ytClient.invalidateStreamCache(song.id)
                        resolveJob?.cancel()
                        resolveJob = scope.launch {
                            val recovered = ytClient.resolveWebFallbackStream(song.id)
                            if (recovered != null && _state.value.currentSong?.id == song.id) {
                                pendingCandidates = listOf(recovered)
                                candidateIndex = 0
                                prepareCandidate(p, song, recovered)
                            } else {
                                val detail = extractReadableError(error)
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        playbackError = detail,
                                    )
                                }
                            }
                        }
                        return
                    }
                    val detail = extractReadableError(error)
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            playbackError = detail,
                        )
                    }
                }
            },
        )
        startProgressPolling()
    }

    private fun extractReadableError(error: PlaybackException): String {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return "Stream HTTP ${cause.responseCode} — tap retry or try another track"
            }
            cause = cause.cause
        }
        return error.cause?.localizedMessage ?: error.localizedMessage ?: "Playback failed"
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val p = player
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0 }
                        ?: _state.value.currentSong?.durationSeconds?.times(1000L)
                        ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                }
                delay(200L)
            }
        }
    }

    fun playSong(song: Song, queue: List<Song> = listOf(song)) {
        ensureConnected()
        val normalizedQueue = if (queue.any { it.id == song.id }) queue else listOf(song) + queue
        val idx = normalizedQueue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        _state.update {
            it.copy(
                queue = normalizedQueue,
                currentIndex = idx,
                playbackError = null,
                requiresBotSignIn = false,
                positionMs = 0L,
                durationMs = (song.durationSeconds ?: 0) * 1000L,
            )
        }
        loadAndPlayCurrent()
        if (normalizedQueue.size == 1 && !song.isLocal) {
            scope.launch {
                ytClient.fetchUpNextSongs(song.id).onSuccess { related ->
                    if (related.isNotEmpty()) {
                        _state.update { current ->
                            if (current.currentSong?.id == song.id && current.queue.size == 1) {
                                current.copy(queue = current.queue + related)
                            } else {
                                current
                            }
                        }
                    }
                }
            }
        }
    }

    fun retryCurrent() {
        _state.value.currentSong?.let { ytClient.invalidateStreamCache(it.id) }
        loadAndPlayCurrent()
    }

    fun playNextInQueue(song: Song) {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentIndex < 0) {
            playSong(song)
            return
        }
        val mutable = current.queue.toMutableList()
        val insertAt = (current.currentIndex + 1).coerceAtMost(mutable.size)
        mutable.add(insertAt, song)
        _state.update { it.copy(queue = mutable) }
    }

    fun addToQueue(song: Song) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            playSong(song)
            return
        }
        if (current.queue.none { it.id == song.id }) {
            _state.update { it.copy(queue = it.queue + song) }
        }
    }

    fun playPlaylistNext(songs: List<Song>) {
        if (songs.isEmpty()) return
        val current = _state.value
        if (current.queue.isEmpty() || current.currentIndex < 0) {
            playSong(songs.first(), songs)
            return
        }
        val mutable = current.queue.toMutableList()
        val insertAt = (current.currentIndex + 1).coerceAtMost(mutable.size)
        mutable.addAll(insertAt, songs)
        _state.update { it.copy(queue = mutable) }
    }

    fun addPlaylistToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        val current = _state.value
        if (current.queue.isEmpty()) {
            playSong(songs.first(), songs)
            return
        }
        val existingIds = current.queue.map { it.id }.toSet()
        val additions = songs.filterNot { it.id in existingIds }
        if (additions.isNotEmpty()) {
            _state.update { it.copy(queue = it.queue + additions) }
        }
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices || index == current.currentIndex) return
        val mutable = current.queue.toMutableList()
        mutable.removeAt(index)
        val newCurrentIdx = if (index < current.currentIndex) current.currentIndex - 1 else current.currentIndex
        _state.update { it.copy(queue = mutable, currentIndex = newCurrentIdx) }
    }

    fun skipToIndex(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        _state.update { it.copy(currentIndex = index, playbackError = null, positionMs = 0L) }
        loadAndPlayCurrent()
    }

    fun togglePlayPause() {
        val p = player
        if (p == null || (p.mediaItemCount == 0 && _state.value.currentSong != null)) {
            ensureConnected()
            loadAndPlayCurrent()
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                loadAndPlayCurrent()
            } else {
                p.play()
            }
        }
    }

    fun skipNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val nextIndex = when {
            current.shuffleEnabled && current.queue.size > 1 -> {
                val candidates = current.queue.indices.filter { it != current.currentIndex }
                candidates.random()
            }
            current.currentIndex + 1 < current.queue.size -> current.currentIndex + 1
            current.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        _state.update { it.copy(currentIndex = nextIndex, playbackError = null, positionMs = 0L) }
        loadAndPlayCurrent()
    }

    fun skipPrevious() {
        val p = player
        if (p != null && p.currentPosition > 3500L) {
            p.seekTo(0L)
            return
        }
        val current = _state.value
        if (current.queue.isEmpty()) return
        val prevIndex = if (current.currentIndex > 0) current.currentIndex - 1 else 0
        _state.update { it.copy(currentIndex = prevIndex, playbackError = null, positionMs = 0L) }
        loadAndPlayCurrent()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    /** Skips silent stretches (Metrolist "Skip silence"). Needs the service ExoPlayer. */
    fun setSkipSilence(enabled: Boolean) {
        skipSilenceEnabled = enabled
        (player as? ExoPlayer)?.skipSilenceEnabled = enabled
    }

    fun applyAudioFx(bassBoost: Float, speed: Float, pitch: Float) {
        bassProcessor.bassBoostStrength = bassBoost.coerceIn(0f, 1f)
        currentSpeed = speed.coerceIn(0.5f, 2.0f)
        currentPitch = pitch.coerceIn(0.75f, 1.35f)
        player?.playbackParameters = PlaybackParameters(currentSpeed, currentPitch)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == -1) {
            _state.update { it.copy(sleepTimerRemainingMs = null, sleepAfterTrack = true) }
            return
        }
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingMs = null, sleepAfterTrack = false) }
            player?.volume = 1f
            return
        }
        val totalMs = minutes * 60_000L
        _state.update { it.copy(sleepTimerRemainingMs = totalMs, sleepAfterTrack = false) }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining -= 1000L
                _state.update { it.copy(sleepTimerRemainingMs = remaining.coerceAtLeast(0L)) }
                if (remaining in 1..10_000L) {
                    player?.volume = (remaining / 10_000f).coerceIn(0.05f, 1f)
                }
            }
            player?.pause()
            player?.volume = 1f
            _state.update { it.copy(sleepTimerRemainingMs = null) }
        }
    }

    fun clearError() {
        _state.update { it.copy(playbackError = null, requiresBotSignIn = false) }
    }

    private fun handleTrackEnded() {
        val current = _state.value
        if (current.sleepAfterTrack) {
            _state.update { it.copy(sleepAfterTrack = false, isPlaying = false, positionMs = 0L) }
            bassProcessor.resetVisualizer()
            return
        }
        when (current.repeatMode) {
            RepeatMode.ONE -> {
                player?.seekTo(0L)
                player?.play()
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                if (current.currentIndex + 1 < current.queue.size || current.shuffleEnabled) {
                    skipNext()
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = 0L) }
                    bassProcessor.resetVisualizer()
                }
            }
        }
    }

    private fun loadAndPlayCurrent() {
        val song = _state.value.currentSong ?: return
        resolveJob?.cancel()
        lyricsJob?.cancel()

        scope.launch { libraryRepo.recordPlay(song) }

        _state.update { it.copy(lyrics = emptyList(), isLoadingLyrics = true) }
        lyricsJob = scope.launch {
            val result = ytClient.fetchLyrics(song.title, song.artist, song.durationSeconds)
            _state.update {
                it.copy(
                    lyrics = result.getOrDefault(emptyList()),
                    isLoadingLyrics = false,
                )
            }
        }

        _state.update { it.copy(isBuffering = true, playbackError = null, requiresBotSignIn = false) }
        triedWebRecoveryForCurrent = false
        resolveJob = scope.launch {
            val candidates = if (song.isLocal) {
                listOf(ResolvedStream(url = song.localUri!!, userAgent = activeStreamUserAgent))
            } else {
                ytClient.resolveStreamCandidates(song.id).getOrElse { err ->
                    val isBot = err is BotVerificationRequiredException ||
                        err.localizedMessage?.contains("not a bot", ignoreCase = true) == true ||
                        err.localizedMessage?.contains("confirm you", ignoreCase = true) == true
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            requiresBotSignIn = isBot,
                            playbackError = if (isBot) {
                                "YouTube bot check blocked this IP — sign in with your YouTube account to play."
                            } else {
                                err.localizedMessage ?: "Stream unavailable for ${song.title}"
                            },
                        )
                    }
                    return@launch
                }
            }

            pendingCandidates = candidates
            candidateIndex = 0

            var attempts = 0
            while (player == null && attempts < 25) {
                delay(80L)
                attempts++
            }
            val p = player ?: run {
                _state.update { it.copy(isBuffering = false, playbackError = "Audio engine unavailable") }
                return@launch
            }

            prepareCandidate(p, song, candidates.first())
            prefetchNext()
        }
    }

    private var prefetchJob: Job? = null

    private fun prefetchNext() {
        prefetchJob?.cancel()
        val st = _state.value
        val next = st.queue.getOrNull(st.currentIndex + 1) ?: return
        if (next.isLocal) return
        prefetchJob = scope.launch {
            delay(1500L)
            ytClient.resolveStreamCandidates(next.id)
        }
    }

    private fun prepareCandidate(p: Player, song: Song, candidate: ResolvedStream) {
        val headers = candidate.headers.ifEmpty { mapOf("User-Agent" to candidate.userAgent) }
        activeStreamUserAgent = candidate.userAgent
        activeStreamHeaders = headers
        if (streamHeadersByUrl.size > 32) {
            streamHeadersByUrl.clear()
        }
        streamHeadersByUrl[candidate.url] = headers

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.artworkUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
            .build()

        val mediaItemBuilder = MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(candidate.url)
            .setMediaMetadata(metadata)

        if (candidate.isHls) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        p.setMediaItem(mediaItemBuilder.build())
        p.playbackParameters = PlaybackParameters(currentSpeed, currentPitch)
        p.prepare()
        p.play()
    }
}

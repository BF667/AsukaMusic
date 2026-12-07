package com.metrolist.android.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.metrolist.android.MetrolistApplication
import com.metrolist.android.data.AccentPreset
import com.metrolist.android.data.LibrarySnapshot
import com.metrolist.android.data.MiniPlayerStyle
import com.metrolist.android.data.NavBarStyle
import com.metrolist.android.data.ThemeMode
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.data.YouTubeAuthState
import com.metrolist.android.model.CollectionSection
import com.metrolist.android.model.HomeFeed
import com.metrolist.android.model.MusicCollection
import com.metrolist.android.model.SearchResults
import com.metrolist.android.model.Song
import com.metrolist.android.playback.PlaybackUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val feed: HomeFeed = HomeFeed(emptyList(), emptyList()),
    val selectedChipParams: String? = null,
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: SearchResults? = null,
    val error: String? = null,
)

data class CollectionDetailState(
    val collection: MusicCollection? = null,
    val isLoading: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    val description: String = "",
    val thumbnailUrl: String? = null,
    val artistName: String? = null,
    val artistBrowseId: String? = null,
    val songs: List<Song> = emptyList(),
    val sections: List<CollectionSection> = emptyList(),
    val error: String? = null,
)

class AsukaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MetrolistApplication
    private val ytClient = app.youtubeMusicClient
    private val libraryRepo = app.libraryRepository
    private val settingsRepo = app.settingsRepository
    private val authStore = app.youtubeAuthStore
    private val playerController = app.playerController

    val preferences: StateFlow<UserPreferences> = settingsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val youtubeAuthState: StateFlow<YouTubeAuthState> = authStore.state
    val libraryState: StateFlow<LibrarySnapshot> = libraryRepo.state
    val playbackState: StateFlow<PlaybackUiState> = playerController.state
    val bassEnergy: StateFlow<Float> = playerController.bassEnergy
    val beatPulse: StateFlow<Float> = playerController.beatPulse
    val spectrumBands: StateFlow<List<Float>> = playerController.spectrumBands

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val collectionBackstack = mutableListOf<CollectionDetailState>()

    private val _collectionState = MutableStateFlow(CollectionDetailState())
    val collectionState: StateFlow<CollectionDetailState> = _collectionState.asStateFlow()

    init {
        loadHome()
        viewModelScope.launch {
            preferences.collect { prefs ->
                playerController.applyAudioFx(
                    bassBoost = prefs.bassBoostStrength,
                    speed = prefs.playbackSpeed,
                    pitch = prefs.playbackPitch,
                )
            }
        }
    }

    fun loadHome(chipParams: String? = _homeState.value.selectedChipParams) {
        viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, selectedChipParams = chipParams, error = null) }
            ytClient.fetchHome(chipParams)
                .onSuccess { feed ->
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            feed = feed,
                            error = if (feed.shelves.isEmpty()) "No shelves returned" else null,
                        )
                    }
                }
                .onFailure { err ->
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            error = err.localizedMessage ?: "Failed to load feed",
                        )
                    }
                }
        }
    }

    fun selectMoodChip(params: String?) {
        val nextParams = if (_homeState.value.selectedChipParams == params) null else params
        loadHome(nextParams)
    }

    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query) }
        if (query.isBlank()) {
            _searchState.update { it.copy(results = null, error = null, isSearching = false) }
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        _searchState.update { it.copy(query = trimmed, isSearching = true, error = null) }
        viewModelScope.launch {
            libraryRepo.addSearchQuery(trimmed)
            ytClient.search(trimmed)
                .onSuccess { results ->
                    _searchState.update { it.copy(isSearching = false, results = results, error = null) }
                }
                .onFailure { err ->
                    _searchState.update {
                        it.copy(isSearching = false, error = err.localizedMessage ?: "Search failed")
                    }
                }
        }
    }

    fun removeSearchHistory(query: String) {
        viewModelScope.launch { libraryRepo.removeSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { libraryRepo.clearSearchHistory() }
    }

    fun openCollection(collection: MusicCollection) {
        val current = _collectionState.value
        if (current.collection != null &&
            (current.collection.browseId != collection.browseId || current.collection.params != collection.params)
        ) {
            collectionBackstack += current
        }
        _collectionState.value = CollectionDetailState(
            collection = collection,
            isLoading = true,
            title = collection.title,
            subtitle = collection.subtitle,
            thumbnailUrl = collection.thumbnailUrl,
        )
        viewModelScope.launch {
            ytClient.fetchCollectionDetail(collection.browseId, collection.params)
                .onSuccess { detail ->
                    _collectionState.update {
                        it.copy(
                            isLoading = false,
                            title = detail.title.ifBlank { collection.title },
                            subtitle = detail.subtitle.ifBlank { collection.subtitle },
                            description = detail.description,
                            thumbnailUrl = detail.thumbnailUrl ?: collection.thumbnailUrl,
                            artistName = detail.artistName,
                            artistBrowseId = detail.artistBrowseId,
                            songs = detail.songs,
                            sections = detail.sections,
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _collectionState.update {
                        it.copy(isLoading = false, error = err.localizedMessage ?: "Failed to load details")
                    }
                }
        }
    }

    fun closeCollection() {
        if (collectionBackstack.isNotEmpty()) {
            _collectionState.value = collectionBackstack.removeAt(collectionBackstack.lastIndex)
        } else {
            _collectionState.value = CollectionDetailState()
        }
    }

    fun clearCollectionStack() {
        collectionBackstack.clear()
        _collectionState.value = CollectionDetailState()
    }

    fun playSong(song: Song, queue: List<Song> = listOf(song)) {
        playerController.playSong(song, queue)
    }

    fun playNext(song: Song) = playerController.playNextInQueue(song)
    fun addToQueue(song: Song) = playerController.addToQueue(song)
    fun removeFromQueue(index: Int) = playerController.removeFromQueue(index)
    fun skipToQueueIndex(index: Int) = playerController.skipToIndex(index)
    fun togglePlayPause() = playerController.togglePlayPause()
    fun skipNext() = playerController.skipNext()
    fun skipPrevious() = playerController.skipPrevious()
    fun seekTo(ms: Long) = playerController.seekTo(ms)
    fun toggleShuffle() = playerController.toggleShuffle()
    fun cycleRepeatMode() = playerController.cycleRepeatMode()
    fun setSleepTimer(minutes: Int?) = playerController.setSleepTimer(minutes)
    fun clearPlaybackError() = playerController.clearError()
    fun retryCurrentPlayback() = playerController.retryCurrent()

    fun saveYouTubeAuth(
        cookie: String,
        visitorData: String,
        dataSyncId: String,
        authUser: String,
        accountLabel: String = "",
    ) {
        viewModelScope.launch {
            authStore.saveSession(
                cookie = cookie,
                visitorData = visitorData,
                dataSyncId = dataSyncId,
                authUser = authUser,
                accountLabel = accountLabel,
            )
            loadHome()
            if (playbackState.value.currentSong != null &&
                (playbackState.value.requiresBotSignIn || playbackState.value.playbackError != null)
            ) {
                playerController.retryCurrent()
            }
        }
    }

    fun signOutYouTube() {
        viewModelScope.launch {
            authStore.clearSession()
            loadHome()
        }
    }

    fun toggleLike(song: Song) {
        viewModelScope.launch { libraryRepo.toggleLike(song) }
    }

    fun createPlaylist(name: String, initialSong: Song? = null, description: String = "") {
        viewModelScope.launch { libraryRepo.createPlaylist(name, initialSong, description) }
    }

    fun saveCollectionAsPlaylist(name: String, description: String, songs: List<Song>) {
        viewModelScope.launch { libraryRepo.savePlaylistWithSongs(name, description, songs) }
    }

    fun renamePlaylist(playlistId: String, name: String, description: String) {
        viewModelScope.launch { libraryRepo.renamePlaylist(playlistId, name, description) }
    }

    fun togglePinPlaylist(playlistId: String) {
        viewModelScope.launch { libraryRepo.togglePinPlaylist(playlistId) }
    }

    fun moveSongInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch { libraryRepo.moveSongInPlaylist(playlistId, fromIndex, toIndex) }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        viewModelScope.launch { libraryRepo.addSongToPlaylist(playlistId, song) }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch { libraryRepo.removeSongFromPlaylist(playlistId, songId) }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch { libraryRepo.deletePlaylist(playlistId) }
    }

    fun playPlaylistNext(songs: List<Song>) = playerController.playPlaylistNext(songs)
    fun addPlaylistToQueue(songs: List<Song>) = playerController.addPlaylistToQueue(songs)

    fun exportLibrary(uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(libraryRepo.exportTo(uri)) }
    }

    fun importLibrary(uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(libraryRepo.importFrom(uri)) }
    }

    fun saveQueueAsPlaylist(name: String) {
        val queue = playbackState.value.queue
        if (queue.isEmpty()) return
        viewModelScope.launch { libraryRepo.savePlaylistWithSongs(name, "Saved from queue", queue) }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepo.clearHistory() }
    }

    fun importAndPlayLocalAudio(uri: Uri) {
        viewModelScope.launch {
            val song = libraryRepo.importLocalAudioUri(uri)
            playerController.playSong(song, listOf(song))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun setPureBlack(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setPureBlack(enabled) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setUseDynamicColor(enabled) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { settingsRepo.setAccentPreset(preset) }
    }

    fun setRichPlayerEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setRichPlayerEnabled(enabled) }
    }

    fun setBassBounceIntensity(intensity: Float) {
        viewModelScope.launch { settingsRepo.setBassBounceIntensity(intensity) }
    }

    fun setArtworkCornerRadiusDp(radiusDp: Float) {
        viewModelScope.launch { settingsRepo.setArtworkCornerRadiusDp(radiusDp) }
    }

    fun setVinylSpinEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setVinylSpinEnabled(enabled) }
    }

    fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        viewModelScope.launch { settingsRepo.setMiniPlayerStyle(style) }
    }

    fun setNavBarStyle(style: NavBarStyle) {
        viewModelScope.launch { settingsRepo.setNavBarStyle(style) }
    }

    fun setCompactDensity(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setCompactDensity(enabled) }
    }

    fun setAudioFx(bassBoost: Float, speed: Float, pitch: Float) {
        playerController.applyAudioFx(bassBoost, speed, pitch)
        viewModelScope.launch { settingsRepo.setAudioFx(bassBoost, speed, pitch) }
    }
}

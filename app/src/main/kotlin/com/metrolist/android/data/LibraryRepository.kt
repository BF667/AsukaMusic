package com.metrolist.android.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.metrolist.android.model.HistoryEntry
import com.metrolist.android.model.Song
import com.metrolist.android.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class LibrarySnapshot(
    val likedSongs: List<Song> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val totalPlays: Int = 0,
    val totalListeningSeconds: Long = 0L,
)

class LibraryRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val file = File(context.filesDir, "asukamusic_library.json")
    private val mutex = Mutex()

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<LibrarySnapshot> = _state.asStateFlow()

    private fun loadInitial(): LibrarySnapshot {
        if (!file.exists()) return LibrarySnapshot()
        return runCatching {
            json.decodeFromString<LibrarySnapshot>(file.readText())
        }.getOrDefault(LibrarySnapshot())
    }

    private suspend fun updateAndPersist(transform: (LibrarySnapshot) -> LibrarySnapshot) {
        mutex.withLock {
            val next = transform(_state.value)
            _state.value = next
            withContext(Dispatchers.IO) {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(next))
                tmp.renameTo(file)
            }
        }
    }

    suspend fun toggleLike(song: Song) {
        updateAndPersist { current ->
            val exists = current.likedSongs.any { it.id == song.id }
            val updated = if (exists) {
                current.likedSongs.filterNot { it.id == song.id }
            } else {
                listOf(song) + current.likedSongs
            }
            current.copy(likedSongs = updated)
        }
    }

    fun isLiked(songId: String): Boolean = _state.value.likedSongs.any { it.id == songId }

    suspend fun recordPlay(song: Song) {
        updateAndPersist { current ->
            val filtered = current.history.filterNot { it.song.id == song.id }
            val updated = (listOf(HistoryEntry(song, System.currentTimeMillis())) + filtered).take(100)
            current.copy(
                history = updated,
                totalPlays = current.totalPlays + 1,
                totalListeningSeconds = current.totalListeningSeconds + (song.durationSeconds ?: 180),
            )
        }
    }

    suspend fun clearHistory() {
        updateAndPersist { it.copy(history = emptyList()) }
    }

    suspend fun addSearchQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        updateAndPersist { current ->
            val updated = (listOf(trimmed) + current.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) }).take(15)
            current.copy(recentSearches = updated)
        }
    }

    suspend fun removeSearchQuery(query: String) {
        updateAndPersist { current ->
            current.copy(recentSearches = current.recentSearches.filterNot { it == query })
        }
    }

    suspend fun clearSearchHistory() {
        updateAndPersist { it.copy(recentSearches = emptyList()) }
    }

    suspend fun createPlaylist(
        name: String,
        initialSong: Song? = null,
        description: String = "",
    ): UserPlaylist {
        val playlist = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Untitled Playlist" },
            songs = listOfNotNull(initialSong),
            description = description.trim(),
        )
        updateAndPersist { current ->
            current.copy(playlists = listOf(playlist) + current.playlists)
        }
        return playlist
    }

    suspend fun savePlaylistWithSongs(
        name: String,
        description: String,
        songs: List<Song>,
    ): UserPlaylist {
        val playlist = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Saved Playlist" },
            songs = songs.distinctBy { it.id },
            description = description.trim(),
        )
        updateAndPersist { current ->
            current.copy(playlists = listOf(playlist) + current.playlists)
        }
        return playlist
    }

    suspend fun renamePlaylist(playlistId: String, name: String, description: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        updateAndPersist { current ->
            val updated = current.playlists.map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(name = cleanName, description = description.trim())
                } else {
                    pl
                }
            }
            current.copy(playlists = updated)
        }
    }

    suspend fun togglePinPlaylist(playlistId: String) {
        updateAndPersist { current ->
            val updated = current.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(pinned = !pl.pinned) else pl
            }
            current.copy(playlists = updated)
        }
    }

    suspend fun moveSongInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        updateAndPersist { current ->
            val updated = current.playlists.map { pl ->
                if (pl.id == playlistId &&
                    fromIndex in pl.songs.indices &&
                    toIndex in pl.songs.indices &&
                    fromIndex != toIndex
                ) {
                    val mutable = pl.songs.toMutableList()
                    val moved = mutable.removeAt(fromIndex)
                    mutable.add(toIndex, moved)
                    pl.copy(songs = mutable)
                } else {
                    pl
                }
            }
            current.copy(playlists = updated)
        }
    }

    suspend fun addSongToPlaylist(playlistId: String, song: Song) {
        updateAndPersist { current ->
            val updated = current.playlists.map { pl ->
                if (pl.id == playlistId && pl.songs.none { it.id == song.id }) {
                    pl.copy(songs = pl.songs + song)
                } else {
                    pl
                }
            }
            current.copy(playlists = updated)
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: String, songId: String) {
        updateAndPersist { current ->
            val updated = current.playlists.map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(songs = pl.songs.filterNot { it.id == songId })
                } else {
                    pl
                }
            }
            current.copy(playlists = updated)
        }
    }

    suspend fun deletePlaylist(playlistId: String) {
        updateAndPersist { current ->
            current.copy(playlists = current.playlists.filterNot { it.id == playlistId })
        }
    }

    suspend fun exportTo(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = json.encodeToString(_state.value).toByteArray(Charsets.UTF_8)
            val out = checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "No output stream" }
            out.use { it.write(bytes) }
        }.isSuccess
    }

    suspend fun importFrom(uri: Uri): Boolean {
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val input = checkNotNull(context.contentResolver.openInputStream(uri)) { "No input stream" }
                val text = input.bufferedReader().use { it.readText() }
                json.decodeFromString<LibrarySnapshot>(text)
            }.getOrNull()
        } ?: return false
        updateAndPersist { parsed }
        return true
    }

    suspend fun importLocalAudioUri(uri: Uri): Song = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        var displayName = "Local Track"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) displayName = cursor.getString(idx) ?: displayName
            }
        }
        var title = displayName.substringBeforeLast('.')
        var artist = "Local Audio"
        var album: String? = null
        var durationSeconds: Int? = null
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            durationSeconds = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { (it / 1000L).toInt() }
        }
        runCatching { retriever.release() }

        Song(
            id = "local:${uri}",
            title = title,
            artist = artist,
            album = album,
            durationSeconds = durationSeconds,
            localUri = uri.toString(),
        )
    }
}

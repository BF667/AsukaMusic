package com.metrolist.android.model

import kotlinx.serialization.Serializable

@Serializable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val durationSeconds: Int? = null,
    val thumbnailUrl: String? = null,
    val localUri: String? = null,
    val isVideo: Boolean = false,
    val isExplicit: Boolean = false,
) {
    val isLocal: Boolean get() = !localUri.isNullOrBlank()

    /** Cover art that never comes back empty for remote tracks. */
    val artworkUrl: String?
        get() = thumbnailUrl?.takeIf { it.isNotBlank() } ?: videoFallbackArtUrl

    /** Last-resort art: the YouTube video frame. Used when a track has no album thumbnail. */
    val videoFallbackArtUrl: String?
        get() = if (isLocal || id.isBlank()) null else "https://i.ytimg.com/vi/$id/hqdefault.jpg"
}

@Serializable
enum class CollectionType {
    ALBUM,
    PLAYLIST,
    ARTIST,
}

@Serializable
data class MusicCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String? = null,
    val type: CollectionType = CollectionType.PLAYLIST,
    val browseId: String = id,
    val params: String? = null,
)

@Serializable
data class CollectionSection(
    val title: String,
    val songs: List<Song> = emptyList(),
    val collections: List<MusicCollection> = emptyList(),
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
)

@Serializable
data class CollectionDetail(
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val thumbnailUrl: String? = null,
    val artistName: String? = null,
    val artistBrowseId: String? = null,
    val songs: List<Song> = emptyList(),
    val sections: List<CollectionSection> = emptyList(),
)

@Serializable
sealed interface MusicItem {
    @Serializable
    data class SongItem(val song: Song) : MusicItem

    @Serializable
    data class CollectionItem(val collection: MusicCollection) : MusicItem
}

@Serializable
data class MoodChip(
    val title: String,
    val params: String,
)

@Serializable
data class HomeShelf(
    val title: String,
    val items: List<MusicItem>,
    val browseId: String? = null,
)

@Serializable
data class HomeFeed(
    val chips: List<MoodChip>,
    val shelves: List<HomeShelf>,
)

@Serializable
data class SearchResults(
    val songs: List<Song>,
    val collections: List<MusicCollection>,
)

@Serializable
data class UserPlaylist(
    val id: String,
    val name: String,
    val songs: List<Song> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val description: String = "",
    val pinned: Boolean = false,
)

@Serializable
data class HistoryEntry(
    val song: Song,
    val playedAt: Long,
)

@Serializable
data class LyricLine(
    val timeMs: Long?,
    val text: String,
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class AudioFxPreset(
    val label: String,
    val speed: Float,
    val pitch: Float,
    val bassBoost: Float,
) {
    NORMAL("Studio Flat", 1.0f, 1.0f, 0.10f),
    BASS_HEAVY("Sub-Bass Boost", 1.0f, 1.0f, 0.78f),
    SLOWED("Slowed + Warm", 0.86f, 0.90f, 0.45f),
    NIGHTCORE("Nightcore", 1.22f, 1.18f, 0.25f),
}

package com.metrolist.android.data

import com.metrolist.android.model.Song

/**
 * A source of short looping artist videos ("canvas") for a track. Return an https media URL or null.
 * Implementations are registered in [CanvasRepository]; none ship by default.
 */
fun interface CanvasProvider {
    suspend fun find(song: Song): CanvasSource?
}

data class CanvasSource(
    val url: String,
    val userAgent: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

/** Canvas from the track's own YouTube video (muted). Only for tracks that are music videos. */
class YouTubeVideoCanvasProvider(private val client: YouTubeMusicClient) : CanvasProvider {
    override suspend fun find(song: Song): CanvasSource? {
        if (!song.isVideo) return null
        val stream = client.resolveVideoCanvasStream(song.id) ?: return null
        return CanvasSource(stream.url, stream.userAgent, stream.headers)
    }
}

/** Looks a canvas up across providers, with a small in-memory LRU cache (misses are cached too). */
class CanvasRepository(private val providers: List<CanvasProvider> = emptyList()) {
    private val cache = object : LinkedHashMap<String, CanvasSource?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CanvasSource?>?) = size > 64
    }

    val hasProviders: Boolean get() = providers.isNotEmpty()

    suspend fun canvasFor(song: Song): CanvasSource? {
        if (song.isLocal || providers.isEmpty()) return null
        synchronized(cache) { if (cache.containsKey(song.id)) return cache[song.id] }
        var found: CanvasSource? = null
        for (provider in providers) {
            found = suspendRunCatching { provider.find(song) }.getOrNull()
                ?.takeIf { it.url.startsWith("https://") }
            if (found != null) break
        }
        synchronized(cache) { cache[song.id] = found }
        return found
    }
}

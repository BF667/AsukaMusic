package com.metrolist.android.data

import com.metrolist.android.model.Song

/**
 * A source of short looping artist videos ("canvas") for a track. Return an https media URL or null.
 * Implementations are registered in [CanvasRepository]; none ship by default.
 */
fun interface CanvasProvider {
    suspend fun find(song: Song): String?
}

/** Looks a canvas up across providers, with a small in-memory LRU cache (misses are cached too). */
class CanvasRepository(private val providers: List<CanvasProvider> = emptyList()) {
    private val cache = object : LinkedHashMap<String, String?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>?) = size > 64
    }

    val hasProviders: Boolean get() = providers.isNotEmpty()

    suspend fun canvasFor(song: Song): String? {
        if (song.isLocal || providers.isEmpty()) return null
        synchronized(cache) { if (cache.containsKey(song.id)) return cache[song.id] }
        var found: String? = null
        for (provider in providers) {
            found = suspendRunCatching { provider.find(song) }.getOrNull()
                ?.takeIf { it.startsWith("https://") }
            if (found != null) break
        }
        synchronized(cache) { cache[song.id] = found }
        return found
    }
}

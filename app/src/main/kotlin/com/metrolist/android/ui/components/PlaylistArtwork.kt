package com.metrolist.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.metrolist.android.model.Song

@Composable
fun PlaylistMosaicArtwork(
    songs: List<Song>,
    contentDescription: String?,
    size: Dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    val thumbs = songs.mapNotNull { it.thumbnailUrl?.takeIf(String::isNotBlank) }.distinct()
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f),
                    ),
                ),
            )
            .border(
                width = 0.6.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            thumbs.isEmpty() -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    modifier = Modifier.size(size * 0.42f),
                )
            }

            thumbs.size == 1 -> {
                AsyncImage(
                    model = thumbs.first(),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            else -> {
                val tl = thumbs[0]
                val tr = thumbs[1]
                val bl = if (thumbs.size >= 3) thumbs[2] else thumbs[1]
                val br = if (thumbs.size >= 4) thumbs[3] else thumbs[0]
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(
                            model = tl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        AsyncImage(
                            model = tr,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(
                            model = bl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        AsyncImage(
                            model = br,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

fun formatPlaylistStats(songs: List<Song>): String {
    val countLabel = if (songs.size == 1) "1 track" else "${songs.size} tracks"
    val totalSecs = songs.sumOf { it.durationSeconds ?: 0 }
    if (totalSecs <= 0) return countLabel
    val totalMins = (totalSecs / 60).coerceAtLeast(1)
    val hrs = totalMins / 60
    val remMins = totalMins % 60
    val durationLabel = if (hrs > 0) "${hrs}h ${remMins}m" else "${totalMins}m"
    return "$countLabel • $durationLabel"
}

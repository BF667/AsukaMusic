package com.metrolist.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.LibrarySnapshot
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.CollectionType
import com.metrolist.android.model.Song
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.components.SongRow
import com.metrolist.android.ui.components.TrackArtwork
import com.metrolist.android.ui.theme.rememberArtworkColors
import com.metrolist.android.viewmodel.CollectionDetailState

@Composable
fun CollectionDetailScreen(
    state: CollectionDetailState,
    libraryState: LibrarySnapshot,
    playbackState: PlaybackUiState,
    preferences: UserPreferences,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onSaveAsPlaylist: (name: String, description: String, songs: List<Song>) -> Unit = { _, _, _ -> },
) {
    BackHandler(onBack = onBack)
    val collection = state.collection ?: return
    val likedIds = libraryState.likedSongs.map { it.id }.toSet()
    val artColors = rememberArtworkColors(collection.thumbnailUrl)
    var savedLocally by remember(collection.id) { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "collection_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                artColors.dominant.copy(alpha = 0.42f),
                                artColors.darkBackdrop.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 14.dp, start = 18.dp, end = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(Modifier.weight(1f))
                    }

                    val heroShape = if (collection.type == CollectionType.ARTIST) CircleShape else RoundedCornerShape(16.dp)
                    TrackArtwork(
                        url = collection.thumbnailUrl,
                        contentDescription = collection.title,
                        size = 212.dp,
                        cornerRadius = 16.dp,
                        isCircle = collection.type == CollectionType.ARTIST,
                        modifier = Modifier.shadow(18.dp, heroShape, ambientColor = artColors.vibrant, spotColor = artColors.vibrant),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = state.title.ifBlank { collection.title },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (collection.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = collection.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (state.songs.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = { onPlaySong(state.songs.first(), state.songs) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Play", fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val shuffled = state.songs.shuffled()
                                    onPlaySong(shuffled.first(), shuffled)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_shuffle), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            onClick = {
                                if (!savedLocally) {
                                    onSaveAsPlaylist(
                                        state.title.ifBlank { collection.title },
                                        collection.subtitle,
                                        state.songs,
                                    )
                                    savedLocally = true
                                }
                            },
                            shape = CircleShape,
                            color = if (savedLocally) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                0.5.dp,
                                if (savedLocally) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            ) {
                                Icon(
                                    imageVector = if (savedLocally) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
                                    contentDescription = null,
                                    tint = if (savedLocally) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (savedLocally) R.string.playlist_saved_to_library else R.string.playlist_save_to_library,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (savedLocally) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            state.isLoading -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            state.error != null -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.error, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRetry) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }

            else -> {
                itemsIndexed(state.songs, key = { _, it -> "col_${it.id}" }) { idx, song ->
                    SongRow(
                        song = song,
                        isPlaying = playbackState.isPlaying,
                        isCurrent = playbackState.currentSong?.id == song.id,
                        isLiked = song.id in likedIds,
                        compact = preferences.compactDensity,
                        showDivider = idx < state.songs.lastIndex,
                        onClick = { onPlaySong(song, state.songs) },
                        onMoreClick = { onSongMore(song) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

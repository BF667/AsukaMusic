package com.metrolist.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.LibrarySnapshot
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.CollectionSection
import com.metrolist.android.model.CollectionType
import com.metrolist.android.model.MusicCollection
import com.metrolist.android.model.Song
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.components.CollectionCard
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
    onOpenCollection: (MusicCollection) -> Unit = {},
    onSaveAsPlaylist: (name: String, description: String, songs: List<Song>) -> Unit = { _, _, _ -> },
) {
    BackHandler(onBack = onBack)
    val collection = state.collection ?: return
    val likedIds = libraryState.likedSongs.map { it.id }.toSet()
    val heroThumb = state.thumbnailUrl ?: collection.thumbnailUrl
    val artColors = rememberArtworkColors(heroThumb)
    var savedLocally by remember(collection.id) { mutableStateOf(false) }
    var bioExpanded by remember(collection.id, collection.params) { mutableStateOf(false) }

    val isArtistPage = collection.type == CollectionType.ARTIST || collection.browseId.startsWith("UC")
    val isDiscographyGrid = collection.browseId.startsWith("MPAD")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("collection_detail_screen"),
        contentPadding = PaddingValues(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "collection_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                artColors.dominant.copy(alpha = 0.44f),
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
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("collection_back_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(Modifier.weight(1f))
                    }

                    val heroShape = if (isArtistPage) CircleShape else RoundedCornerShape(16.dp)
                    TrackArtwork(
                        url = heroThumb,
                        contentDescription = state.title.ifBlank { collection.title },
                        size = 212.dp,
                        cornerRadius = 16.dp,
                        isCircle = isArtistPage,
                        modifier = Modifier.shadow(
                            18.dp,
                            heroShape,
                            ambientColor = artColors.vibrant,
                            spotColor = artColors.vibrant,
                        ),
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

                    if (!state.artistName.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            onClick = {
                                val aId = state.artistBrowseId
                                if (!aId.isNullOrBlank()) {
                                    onOpenCollection(
                                        MusicCollection(
                                            id = aId,
                                            title = state.artistName,
                                            subtitle = "",
                                            thumbnailUrl = null,
                                            type = CollectionType.ARTIST,
                                            browseId = aId,
                                        ),
                                    )
                                }
                            },
                            enabled = !state.artistBrowseId.isNullOrBlank(),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.testTag("collection_artist_chip"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = state.artistName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (!state.artistBrowseId.isNullOrBlank()) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    val heroSubtitle = state.subtitle.ifBlank { collection.subtitle }
                    if (heroSubtitle.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = heroSubtitle,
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
                                    .height(48.dp)
                                    .testTag("collection_play_btn"),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_play), fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val shuffled = state.songs.shuffled()
                                    onPlaySong(shuffled.first(), shuffled)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("collection_shuffle_btn"),
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_shuffle), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (!isArtistPage) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                onClick = {
                                    if (!savedLocally) {
                                        onSaveAsPlaylist(
                                            state.title.ifBlank { collection.title },
                                            heroSubtitle,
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
                                modifier = Modifier.testTag("collection_save_playlist_btn"),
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

            isDiscographyGrid && state.sections.isNotEmpty() -> {
                val allCollections = state.sections.flatMap { it.collections }.distinctBy { it.id }
                val rows = allCollections.chunked(2)
                itemsIndexed(rows, key = { idx, _ -> "grid_row_$idx" }) { _, pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { itemCol ->
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                CollectionCard(
                                    collection = itemCol,
                                    onClick = { onOpenCollection(itemCol) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            isArtistPage && state.sections.isNotEmpty() -> {
                state.sections.forEachIndexed { sIdx, section ->
                    if (section.collections.isNotEmpty()) {
                        item(key = "sec_hdr_${sIdx}_${section.title}") {
                            SectionHeaderRow(
                                section = section,
                                onSeeAll = {
                                    val targetId = section.moreBrowseId ?: return@SectionHeaderRow
                                    onOpenCollection(
                                        MusicCollection(
                                            id = targetId,
                                            title = "${state.title} • ${section.title}",
                                            subtitle = section.title,
                                            thumbnailUrl = heroThumb,
                                            type = CollectionType.PLAYLIST,
                                            browseId = targetId,
                                            params = section.moreParams,
                                        ),
                                    )
                                },
                            )
                        }
                        item(key = "sec_carousel_${sIdx}_${section.title}") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(section.collections, key = { col -> "${sIdx}_${col.id}" }) { itemCol ->
                                    CollectionCard(
                                        collection = itemCol,
                                        onClick = { onOpenCollection(itemCol) },
                                    )
                                }
                            }
                        }
                    } else if (section.songs.isNotEmpty()) {
                        item(key = "sec_hdr_${sIdx}_${section.title}") {
                            SectionHeaderRow(
                                section = section,
                                onSeeAll = {
                                    val targetId = section.moreBrowseId ?: return@SectionHeaderRow
                                    onOpenCollection(
                                        MusicCollection(
                                            id = targetId,
                                            title = "${state.title} • ${section.title}",
                                            subtitle = section.title,
                                            thumbnailUrl = heroThumb,
                                            type = CollectionType.PLAYLIST,
                                            browseId = targetId,
                                            params = section.moreParams,
                                        ),
                                    )
                                },
                            )
                        }
                        val isHorizontalVideos = section.title.contains("Video", ignoreCase = true) ||
                            section.title.contains("Live", ignoreCase = true)
                        if (isHorizontalVideos) {
                            item(key = "sec_videos_${sIdx}_${section.title}") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(section.songs, key = { v -> "vid_${sIdx}_${v.id}" }) { vidSong ->
                                        Column(
                                            modifier = Modifier
                                                .width(172.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onPlaySong(vidSong, section.songs) },
                                        ) {
                                            TrackArtwork(
                                                url = vidSong.artworkUrl,
                                                fallbackUrl = vidSong.videoFallbackArtUrl,
                                                contentDescription = vidSong.title,
                                                size = 172.dp,
                                                cornerRadius = 12.dp,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = vidSong.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = vidSong.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(section.songs, key = { idx, s -> "sec_${sIdx}_${s.id}_$idx" }) { idx, song ->
                                SongRow(
                                    song = song,
                                    isPlaying = playbackState.isPlaying,
                                    isCurrent = playbackState.currentSong?.id == song.id,
                                    isLiked = song.id in likedIds,
                                    compact = preferences.compactDensity,
                                    showDivider = idx < section.songs.lastIndex,
                                    onClick = { onPlaySong(song, section.songs) },
                                    onMoreClick = { onSongMore(song) },
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                itemsIndexed(state.songs, key = { idx, it -> "col_${it.id}_$idx" }) { idx, song ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp),
                    ) {
                        if (collection.type == CollectionType.ALBUM) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(24.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                        SongRow(
                            song = song,
                            isPlaying = playbackState.isPlaying,
                            isCurrent = playbackState.currentSong?.id == song.id,
                            isLiked = song.id in likedIds,
                            compact = preferences.compactDensity,
                            showDivider = idx < state.songs.lastIndex,
                            onClick = { onPlaySong(song, state.songs) },
                            onMoreClick = { onSongMore(song) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Related sections below Album/Playlist tracklist (e.g. Other Versions / More by Artist)
                val extraCarousels = state.sections.filter { it.collections.isNotEmpty() }
                extraCarousels.forEachIndexed { sIdx, section ->
                    item(key = "extra_hdr_${sIdx}_${section.title}") {
                        SectionHeaderRow(
                            section = section,
                            onSeeAll = {
                                val targetId = section.moreBrowseId ?: return@SectionHeaderRow
                                onOpenCollection(
                                    MusicCollection(
                                        id = targetId,
                                        title = section.title,
                                        subtitle = "",
                                        thumbnailUrl = heroThumb,
                                        type = CollectionType.PLAYLIST,
                                        browseId = targetId,
                                        params = section.moreParams,
                                    ),
                                )
                            },
                        )
                    }
                    item(key = "extra_row_${sIdx}_${section.title}") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(section.collections, key = { col -> "ex_${sIdx}_${col.id}" }) { itemCol ->
                                CollectionCard(
                                    collection = itemCol,
                                    onClick = { onOpenCollection(itemCol) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!state.isLoading && state.description.isNotBlank()) {
            item(key = "collection_about") {
                Surface(
                    onClick = { bioExpanded = !bioExpanded },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.artist_about),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    section: CollectionSection,
    onSeeAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 10.dp, top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (!section.moreBrowseId.isNullOrBlank()) {
            TextButton(onClick = onSeeAll) {
                Text(
                    text = stringResource(R.string.action_see_all),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

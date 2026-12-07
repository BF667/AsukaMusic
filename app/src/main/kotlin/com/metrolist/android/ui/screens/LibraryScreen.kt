package com.metrolist.android.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.LibrarySnapshot
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.Song
import com.metrolist.android.model.UserPlaylist
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.components.CreatePlaylistDialog
import com.metrolist.android.ui.components.PlaylistMosaicArtwork
import com.metrolist.android.ui.components.SongRow
import com.metrolist.android.ui.components.formatPlaylistStats

private enum class LibraryTab {
    LIKED,
    PLAYLISTS,
    HISTORY,
}

@Composable
fun LibraryScreen(
    libraryState: LibrarySnapshot,
    playbackState: PlaybackUiState,
    preferences: UserPreferences,
    bottomContentPadding: Dp,
    onPlaySong: (Song, List<Song>) -> Unit,
    onSongMore: (Song) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddSongToPlaylist: (String, Song) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
    onMoveSongInPlaylist: (String, Int, Int) -> Unit,
    onRenamePlaylist: (String, String, String) -> Unit,
    onTogglePinPlaylist: (String) -> Unit,
    onPlayPlaylistNext: (List<Song>) -> Unit,
    onAddPlaylistToQueue: (List<Song>) -> Unit,
    onClearHistory: () -> Unit,
    onImportLocalAudio: () -> Unit,
    isSignedIn: Boolean = false,
    signedInAccountLabel: String = "",
    onOpenYouTubeSignIn: () -> Unit = {},
    onSignOutYouTube: () -> Unit = {},
    onBackupLibrary: () -> Unit = {},
    onRestoreLibrary: () -> Unit = {},
) {
    var activeTab by remember { mutableStateOf(LibraryTab.LIKED) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var playlistPendingDelete by remember { mutableStateOf<UserPlaylist?>(null) }

    val likedIds = libraryState.likedSongs.map { it.id }.toSet()
    val openedPlaylist = libraryState.playlists.firstOrNull { it.id == selectedPlaylistId }

    if (openedPlaylist != null) {
        PlaylistDetailScreen(
            playlist = openedPlaylist,
            libraryState = libraryState,
            playbackState = playbackState,
            likedIds = likedIds,
            compact = preferences.compactDensity,
            bottomContentPadding = bottomContentPadding,
            onBack = { selectedPlaylistId = null },
            onPlaySong = onPlaySong,
            onPlayPlaylistNext = onPlayPlaylistNext,
            onAddPlaylistToQueue = onAddPlaylistToQueue,
            onSongMore = onSongMore,
            onAddSong = { song -> onAddSongToPlaylist(openedPlaylist.id, song) },
            onRemoveSong = { songId -> onRemoveFromPlaylist(openedPlaylist.id, songId) },
            onMoveSong = { fromIdx, toIdx -> onMoveSongInPlaylist(openedPlaylist.id, fromIdx, toIdx) },
            onRenamePlaylist = { name, desc -> onRenamePlaylist(openedPlaylist.id, name, desc) },
            onTogglePin = { onTogglePinPlaylist(openedPlaylist.id) },
            onDeletePlaylist = { onDeletePlaylist(openedPlaylist.id) },
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_screen"),
        contentPadding = PaddingValues(top = 10.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "library_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.nav_library),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    onClick = onImportLocalAudio,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("library_import_audio"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_import_audio),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Apple Music Grouped Library Menu Rows
        item(key = "library_grouped_rows") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
            ) {
                Column {
                    LibraryNavRow(
                        icon = Icons.Rounded.Favorite,
                        title = stringResource(R.string.library_liked),
                        count = libraryState.likedSongs.size,
                        selected = activeTab == LibraryTab.LIKED,
                        onClick = { activeTab = LibraryTab.LIKED },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 54.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    LibraryNavRow(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = stringResource(R.string.library_playlists),
                        count = libraryState.playlists.size,
                        selected = activeTab == LibraryTab.PLAYLISTS,
                        onClick = { activeTab = LibraryTab.PLAYLISTS },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 54.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    LibraryNavRow(
                        icon = Icons.Rounded.History,
                        title = stringResource(R.string.library_history),
                        count = libraryState.history.size,
                        selected = activeTab == LibraryTab.HISTORY,
                        onClick = { activeTab = LibraryTab.HISTORY },
                    )
                }
            }
        }

        // Listening Pulse Stats Card
        item(key = "listening_pulse") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                        ),
                    ),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = stringResource(R.string.library_stats).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatBlock(label = "Plays", value = libraryState.totalPlays.toString())
                            StatBlock(label = "Minutes", value = (libraryState.totalListeningSeconds / 60L).toString())
                            StatBlock(label = "Liked", value = libraryState.likedSongs.size.toString())
                            StatBlock(label = "Playlists", value = libraryState.playlists.size.toString())
                        }
                    }
                }
            }
        }

        // YouTube Account Connection Row
        item(key = "yt_account_card") {
            Surface(
                onClick = { if (!isSignedIn) onOpenYouTubeSignIn() },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    0.6.dp,
                    if (isSignedIn) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .testTag("library_yt_account_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isSignedIn && signedInAccountLabel.isNotBlank()) {
                                "${stringResource(R.string.yt_signed_in_label)} • $signedInAccountLabel"
                            } else {
                                stringResource(
                                    if (isSignedIn) R.string.yt_signed_in_label else R.string.yt_account_title,
                                )
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                if (isSignedIn) R.string.yt_account_signed_in_sub else R.string.yt_account_signed_out_sub,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (isSignedIn) {
                        TextButton(
                            onClick = onSignOutYouTube,
                            modifier = Modifier.testTag("library_yt_sign_out"),
                        ) {
                            Text(stringResource(R.string.yt_sign_out_btn))
                        }
                    } else {
                        Surface(
                            onClick = onOpenYouTubeSignIn,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("library_yt_sign_in"),
                        ) {
                            Text(
                                text = stringResource(R.string.yt_sign_in_btn),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "backup_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .testTag("library_backup_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.backup_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.backup_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onBackupLibrary) { Text(stringResource(R.string.backup_export)) }
                    TextButton(onClick = onRestoreLibrary) { Text(stringResource(R.string.backup_import)) }
                }
            }
        }

        when (activeTab) {
            LibraryTab.LIKED -> {
                item(key = "liked_section_title") {
                    Text(
                        text = stringResource(R.string.library_liked),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
                if (libraryState.likedSongs.isEmpty()) {
                    item { EmptyLibraryNotice(stringResource(R.string.library_empty)) }
                } else {
                    itemsIndexed(libraryState.likedSongs, key = { _, it -> "liked_${it.id}" }) { idx, song ->
                        SongRow(
                            song = song,
                            isPlaying = playbackState.isPlaying,
                            isCurrent = playbackState.currentSong?.id == song.id,
                            isLiked = true,
                            compact = preferences.compactDensity,
                            showDivider = idx < libraryState.likedSongs.lastIndex,
                            onClick = { onPlaySong(song, libraryState.likedSongs) },
                            onMoreClick = { onSongMore(song) },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }

            LibraryTab.PLAYLISTS -> {
                item(key = "create_playlist_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.library_playlists),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Button(
                            onClick = { showCreatePlaylist = true },
                            shape = CircleShape,
                            modifier = Modifier.testTag("create_playlist_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.create_playlist))
                        }
                    }
                }
                if (libraryState.playlists.isEmpty()) {
                    item { EmptyLibraryNotice("Create a playlist to organize your favorite tracks.") }
                } else {
                    val orderedPlaylists = libraryState.playlists.sortedByDescending { it.pinned }
                    itemsIndexed(orderedPlaylists, key = { _, it -> it.id }) { _, playlist ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                0.5.dp,
                                if (playlist.pinned) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { selectedPlaylistId = playlist.id }
                                .testTag("playlist_card_${playlist.id}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp),
                            ) {
                                PlaylistMosaicArtwork(
                                    songs = playlist.songs,
                                    contentDescription = playlist.name,
                                    size = 64.dp,
                                    cornerRadius = 12.dp,
                                    modifier = Modifier.shadow(6.dp, RoundedCornerShape(12.dp)),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (playlist.pinned) {
                                            Icon(
                                                imageVector = Icons.Rounded.PushPin,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .padding(end = 4.dp)
                                                    .size(14.dp),
                                            )
                                        }
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (playlist.description.isNotBlank()) {
                                        Text(
                                            text = playlist.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = formatPlaylistStats(playlist.songs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (playlist.songs.isNotEmpty()) {
                                    Surface(
                                        onClick = { onPlaySong(playlist.songs.first(), playlist.songs) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = stringResource(R.string.action_play),
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = { playlistPendingDelete = playlist }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.delete),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.HISTORY -> {
                item(key = "history_header_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.library_history),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (libraryState.history.isNotEmpty()) {
                            TextButton(onClick = onClearHistory) {
                                Text(stringResource(R.string.clear_all))
                            }
                        }
                    }
                }
                if (libraryState.history.isNotEmpty()) {
                    val historySongs = libraryState.history.map { it.song }
                    itemsIndexed(libraryState.history, key = { _, it -> "h_${it.song.id}_${it.playedAt}" }) { idx, entry ->
                        SongRow(
                            song = entry.song,
                            isPlaying = playbackState.isPlaying,
                            isCurrent = playbackState.currentSong?.id == entry.song.id,
                            isLiked = entry.song.id in likedIds,
                            compact = preferences.compactDensity,
                            showDivider = idx < libraryState.history.lastIndex,
                            onClick = { onPlaySong(entry.song, historySongs) },
                            onMoreClick = { onSongMore(entry.song) },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                } else {
                    item { EmptyLibraryNotice("Tracks you play will appear here.") }
                }
            }
        }
    }

    if (showCreatePlaylist) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylist = false },
            onCreate = { name, desc ->
                onCreatePlaylist(name, desc)
                showCreatePlaylist = false
            },
        )
    }

    playlistPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { playlistPendingDelete = null },
            title = { Text(stringResource(R.string.playlist_delete_confirm_title)) },
            text = { Text("${pending.name}: ${stringResource(R.string.playlist_delete_confirm_body)}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePlaylist(pending.id)
                        playlistPendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistPendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun LibraryNavRow(
    icon: ImageVector,
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun StatBlock(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyLibraryNotice(message: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp),
        )
    }
}

package com.metrolist.android.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.metrolist.android.model.CollectionType
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.LibrarySnapshot
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.MusicCollection
import com.metrolist.android.model.Song
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.components.CollectionCard
import com.metrolist.android.ui.components.SongRow
import com.metrolist.android.viewmodel.SearchUiState

private data class BrowseCategoryTile(
    val title: String,
    val query: String,
    val startColor: Color,
    val endColor: Color,
    val icon: ImageVector,
)

private val BROWSE_CATEGORIES = listOf(
    BrowseCategoryTile("Spatial & Bass", "Phonk Bass", Color(0xFFFA243C), Color(0xFF9F1239), Icons.Rounded.SpatialAudio),
    BrowseCategoryTile("Lo-Fi Chill", "Lo-Fi Beats", Color(0xFF6366F1), Color(0xFF312E81), Icons.Rounded.Headphones),
    BrowseCategoryTile("Anime & J-Pop", "Anime OST", Color(0xFFEC4899), Color(0xFF831843), Icons.Rounded.AutoAwesome),
    BrowseCategoryTile("Synthwave", "Synthwave", Color(0xFF8B5CF6), Color(0xFF4C1D95), Icons.Rounded.GraphicEq),
    BrowseCategoryTile("City Pop", "City Pop", Color(0xFFF59E0B), Color(0xFFB45309), Icons.Rounded.Star),
    BrowseCategoryTile("Late Night", "Late Night R&B", Color(0xFF0EA5E9), Color(0xFF0C4A6E), Icons.Rounded.NightsStay),
    BrowseCategoryTile("Focus Flow", "Ambient Focus", Color(0xFF10B981), Color(0xFF065F46), Icons.Rounded.MusicNote),
    BrowseCategoryTile("Electronic", "Electronic Hits", Color(0xFFEF4444), Color(0xFF7F1D1D), Icons.Rounded.GraphicEq),
)

@Composable
fun SearchScreen(
    searchState: SearchUiState,
    libraryState: LibrarySnapshot,
    playbackState: PlaybackUiState,
    preferences: UserPreferences,
    bottomContentPadding: Dp,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onRemoveSearchHistory: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onSongMore: (Song) -> Unit,
    onRecognizeMusic: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val likedIds = libraryState.likedSongs.map { it.id }.toSet()
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("search_screen"),
    ) {
        Text(
            text = stringResource(R.string.nav_search),
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp),
        )

        TextField(
            value = searchState.query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.search_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (searchState.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear_all))
                    }
                } else {
                    IconButton(onClick = onRecognizeMusic, modifier = Modifier.testTag("button_recognize_music")) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Recognize music")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    onSubmitSearch(searchState.query)
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .testTag("search_input"),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                searchState.isSearching -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                searchState.error != null -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = searchState.error,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { onSubmitSearch(searchState.query) }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                searchState.results != null -> {
                    val results = searchState.results
                    item(key = "search_filters") {
                        val labels = listOf("All", "Songs", "Albums", "Playlists", "Artists", "Rare & Videos")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(labels.size) { i ->
                                val selected = filterIndex == i
                                Surface(
                                    onClick = { filterIndex = i },
                                    shape = CircleShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = labels[i],
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    }
                    val shownCollections = when (filterIndex) {
                        1, 5 -> emptyList()
                        2 -> results.collections.filter { it.type == CollectionType.ALBUM }
                        3 -> results.collections.filter { it.type == CollectionType.PLAYLIST }
                        4 -> results.collections.filter { it.type == CollectionType.ARTIST }
                        else -> results.collections
                    }
                    val showSongs = filterIndex == 0 || filterIndex == 1 || filterIndex == 5
                    val shownSongs = when (filterIndex) {
                        1 -> results.songs.filterNot { it.isVideo }
                        5 -> results.songs.filter { it.isVideo }
                        else -> results.songs
                    }
                    if (shownCollections.isNotEmpty()) {
                        item(key = "search_collections") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Albums, Artists & Playlists",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(shownCollections, key = { it.id }) { collection ->
                                        CollectionCard(
                                            collection = collection,
                                            onClick = { onOpenCollection(collection) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showSongs && shownSongs.isNotEmpty()) {
                        item(key = "search_songs_header") {
                            Text(
                                text = if (filterIndex == 5) "Rare tracks & uploads" else "Songs",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                            )
                        }
                        itemsIndexed(shownSongs, key = { _, it -> it.id }) { idx, song ->
                            SongRow(
                                song = song,
                                isPlaying = playbackState.isPlaying,
                                isCurrent = playbackState.currentSong?.id == song.id,
                                isLiked = song.id in likedIds,
                                compact = preferences.compactDensity,
                                showDivider = idx < shownSongs.lastIndex,
                                onClick = { onPlaySong(song, shownSongs) },
                                onMoreClick = { onSongMore(song) },
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                    if ((!showSongs || shownSongs.isEmpty()) && shownCollections.isEmpty()) {
                        item {
                            Text(
                                text = "No matches found for \"${searchState.query}\"",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                }

                else -> {
                    if (libraryState.recentSearches.isNotEmpty()) {
                        item(key = "recent_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.recent_searches),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                TextButton(onClick = onClearSearchHistory) {
                                    Text(stringResource(R.string.clear_all))
                                }
                            }
                        }
                        items(libraryState.recentSearches, key = { "recent_$it" }) { q ->
                            Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                                ListItem(
                                    headlineContent = { Text(q) },
                                    leadingContent = {
                                        Icon(
                                            Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                    trailingContent = {
                                        IconButton(onClick = { onRemoveSearchHistory(q) }) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.delete),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            focusManager.clearFocus()
                                            onSubmitSearch(q)
                                        },
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                        }
                    }

                    // Apple Music Browse Categories 2-column grid
                    item(key = "browse_categories_title") {
                        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                            Text(
                                text = stringResource(R.string.search_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.search_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    items(BROWSE_CATEGORIES.chunked(2)) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            pair.forEach { cat ->
                                CategoryCardTile(
                                    tile = cat,
                                    onClick = {
                                        focusManager.clearFocus()
                                        onSubmitSearch(cat.query)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCardTile(
    tile: BrowseCategoryTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        modifier = modifier.height(92.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(tile.startColor, tile.endColor)))
                .padding(14.dp),
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.24f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(54.dp)
                    .graphicsLayer { rotationZ = -12f },
            )
            Text(
                text = tile.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

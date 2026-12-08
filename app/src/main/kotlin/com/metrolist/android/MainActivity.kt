package com.metrolist.android

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.metrolist.android.data.NavBarStyle
import com.metrolist.android.model.Song
import com.metrolist.android.ui.components.MiniPlayerBar
import com.metrolist.android.ui.components.RichPlayerSheet
import com.metrolist.android.ui.components.SongActionsSheet
import com.metrolist.android.ui.components.RecognitionDialog
import com.metrolist.android.ui.components.YouTubeLoginDialog
import com.metrolist.android.ui.screens.CollectionDetailScreen
import com.metrolist.android.ui.screens.CustomizeScreen
import com.metrolist.android.ui.screens.HomeScreen
import com.metrolist.android.ui.screens.LibraryScreen
import com.metrolist.android.ui.screens.SearchScreen
import com.metrolist.android.ui.theme.AsukaTheme
import com.metrolist.android.viewmodel.AsukaViewModel

private enum class RootTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    HOME(R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    SEARCH(R.string.nav_search, Icons.Rounded.Search, Icons.Outlined.Search, "nav_search"),
    LIBRARY(R.string.nav_library, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_library"),
    CUSTOMIZE(R.string.action_customize, Icons.Rounded.Palette, Icons.Outlined.Palette, "nav_customize"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val vm: AsukaViewModel = viewModel()
            val hostContext = LocalContext.current
            val preferences by vm.preferences.collectAsStateWithLifecycle()
            val youtubeAuthState by vm.youtubeAuthState.collectAsStateWithLifecycle()
            val libraryState by vm.libraryState.collectAsStateWithLifecycle()
            val playbackState by vm.playbackState.collectAsStateWithLifecycle()
            val homeState by vm.homeState.collectAsStateWithLifecycle()
            val searchState by vm.searchState.collectAsStateWithLifecycle()
            val collectionState by vm.collectionState.collectAsStateWithLifecycle()
            val lastFmStatus by vm.lastFmStatus.collectAsStateWithLifecycle()
            val recognitionStatus by vm.recognition.collectAsStateWithLifecycle()
            val canvasUrl by vm.canvasUrl.collectAsStateWithLifecycle()
            val bassEnergy by vm.bassEnergy.collectAsStateWithLifecycle()
            val beatPulse by vm.beatPulse.collectAsStateWithLifecycle()
            val spectrumBands by vm.spectrumBands.collectAsStateWithLifecycle()

            var selectedTab by rememberSaveable { mutableStateOf(RootTab.HOME) }
            var playerExpanded by rememberSaveable { mutableStateOf(false) }
            var showYouTubeLogin by remember { mutableStateOf(false) }
            var menuSong by remember { mutableStateOf<Song?>(null) }

            val micPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    vm.startRecognition()
                } else {
                    Toast.makeText(hostContext, "Microphone permission is needed to recognize music", Toast.LENGTH_SHORT).show()
                }
            }
            val startRecognition = {
                val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                    hostContext,
                    android.Manifest.permission.RECORD_AUDIO,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasMic) vm.startRecognition() else micPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            }

            val localAudioPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    vm.importAndPlayLocalAudio(uri)
                    playerExpanded = true
                }
            }

            val backupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json"),
            ) { uri ->
                if (uri != null) {
                    vm.exportLibrary(uri) { ok ->
                        Toast.makeText(
                            hostContext,
                            if (ok) R.string.backup_done else R.string.backup_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
            val restoreLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    vm.importLibrary(uri) { ok ->
                        Toast.makeText(
                            hostContext,
                            if (ok) R.string.restore_done else R.string.restore_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }

            AsukaTheme(preferences = preferences) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                                        Color.Transparent,
                                    ),
                                    endY = 1400f,
                                ),
                            ),
                    )
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0),
                        bottomBar = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.navigationBars),
                            ) {
                                AnimatedVisibility(
                                    visible = playbackState.currentSong != null,
                                    enter = slideInVertically(
                                        animationSpec = spring(
                                            dampingRatio = 0.74f,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                        initialOffsetY = { it },
                                    ) + fadeIn(tween(180)),
                                    exit = slideOutVertically { it } + fadeOut(tween(140)),
                                ) {
                                    Column {
                                        MiniPlayerBar(
                                            playbackState = playbackState,
                                            preferences = preferences,
                                            bassEnergy = bassEnergy,
                                            beatPulse = beatPulse,
                                            onExpand = { playerExpanded = true },
                                            onTogglePlayPause = vm::togglePlayPause,
                                            onSkipNext = vm::skipNext,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                    }
                                }
                                AsukaBottomNavBar(
                                    selectedTab = selectedTab,
                                    navBarStyle = preferences.navBarStyle,
                                    onSelectTab = { tab ->
                                        if (collectionState.collection != null) vm.clearCollectionStack()
                                        selectedTab = tab
                                    },
                                )
                            }
                        },
                    ) { innerPadding ->
                        val bottomPad = innerPadding.calculateBottomPadding() + 12.dp
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.statusBars),
                        ) {
                            if (collectionState.collection != null) {
                                CollectionDetailScreen(
                                    state = collectionState,
                                    libraryState = libraryState,
                                    playbackState = playbackState,
                                    preferences = preferences,
                                    bottomContentPadding = bottomPad,
                                    onBack = vm::closeCollection,
                                    onRetry = { collectionState.collection?.let(vm::openCollection) },
                                    onPlaySong = vm::playSong,
                                    onSongMore = { menuSong = it },
                                    onOpenCollection = vm::openCollection,
                                    onSaveAsPlaylist = vm::saveCollectionAsPlaylist,
                                )
                            } else {
                                when (selectedTab) {
                                    RootTab.HOME -> {
                                        HomeScreen(
                                            homeState = homeState,
                                            libraryState = libraryState,
                                            playbackState = playbackState,
                                            preferences = preferences,
                                            bottomContentPadding = bottomPad,
                                            onSelectChip = vm::selectMoodChip,
                                            onRefresh = { vm.loadHome() },
                                            onPlaySong = vm::playSong,
                                            onOpenCollection = vm::openCollection,
                                            onSongMore = { menuSong = it },
                                            onOpenLocalAudio = { localAudioPicker.launch(arrayOf("audio/*")) },
                                            onOpenCustomize = { selectedTab = RootTab.CUSTOMIZE },
                                            isSignedIn = youtubeAuthState.isSignedIn,
                                            onOpenYouTubeAccount = {
                                                if (youtubeAuthState.isSignedIn) {
                                                    selectedTab = RootTab.LIBRARY
                                                } else {
                                                    showYouTubeLogin = true
                                                }
                                            },
                                        )
                                    }

                                    RootTab.SEARCH -> {
                                        SearchScreen(
                                            searchState = searchState,
                                            libraryState = libraryState,
                                            playbackState = playbackState,
                                            preferences = preferences,
                                            bottomContentPadding = bottomPad,
                                            onQueryChange = vm::updateSearchQuery,
                                            onSubmitSearch = vm::submitSearch,
                                            onRemoveSearchHistory = vm::removeSearchHistory,
                                            onClearSearchHistory = vm::clearSearchHistory,
                                            onPlaySong = vm::playSong,
                                            onOpenCollection = vm::openCollection,
                                            onSongMore = { menuSong = it },
                                            onRecognizeMusic = startRecognition,
                                        )
                                    }

                                    RootTab.LIBRARY -> {
                                        LibraryScreen(
                                            libraryState = libraryState,
                                            playbackState = playbackState,
                                            preferences = preferences,
                                            bottomContentPadding = bottomPad,
                                            onPlaySong = vm::playSong,
                                            onSongMore = { menuSong = it },
                                            onCreatePlaylist = { name, desc -> vm.createPlaylist(name, description = desc) },
                                            onDeletePlaylist = vm::deletePlaylist,
                                            onAddSongToPlaylist = vm::addSongToPlaylist,
                                            onRemoveFromPlaylist = vm::removeSongFromPlaylist,
                                            onMoveSongInPlaylist = vm::moveSongInPlaylist,
                                            onRenamePlaylist = vm::renamePlaylist,
                                            onTogglePinPlaylist = vm::togglePinPlaylist,
                                            onPlayPlaylistNext = vm::playPlaylistNext,
                                            onAddPlaylistToQueue = vm::addPlaylistToQueue,
                                            onClearHistory = vm::clearHistory,
                                            onImportLocalAudio = { localAudioPicker.launch(arrayOf("audio/*")) },
                                            isSignedIn = youtubeAuthState.isSignedIn,
                                            signedInAccountLabel = youtubeAuthState.accountLabel,
                                            onOpenYouTubeSignIn = { showYouTubeLogin = true },
                                            onSignOutYouTube = vm::signOutYouTube,
                                            onBackupLibrary = { backupLauncher.launch("asukamusic-backup.json") },
                                            onRestoreLibrary = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                                        )
                                    }

                                    RootTab.CUSTOMIZE -> {
                                        CustomizeScreen(
                                            preferences = preferences,
                                            bassEnergy = bassEnergy,
                                            beatPulse = beatPulse,
                                            isPlaying = playbackState.isPlaying,
                                            bottomContentPadding = bottomPad,
                                            onSetThemeMode = vm::setThemeMode,
                                            onSetPureBlack = vm::setPureBlack,
                                            onSetDynamicColor = vm::setUseDynamicColor,
                                            onSetAccentPreset = vm::setAccentPreset,
                                            onSetRichPlayer = vm::setRichPlayerEnabled,
                                            onSetBassBounceIntensity = vm::setBassBounceIntensity,
                                            onSetArtworkCornerRadius = vm::setArtworkCornerRadiusDp,
                                            onSetVinylSpin = vm::setVinylSpinEnabled,
                                            onSetMiniPlayerStyle = vm::setMiniPlayerStyle,
                                            onSetNavBarStyle = vm::setNavBarStyle,
                                            onSetCompactDensity = vm::setCompactDensity,
                                            onSetSkipSilence = vm::setSkipSilence,
                                            onSetCanvasEnabled = vm::setCanvasEnabled,
                                            onSetHideExplicit = vm::setHideExplicit,
                                            onSetListenBrainzToken = vm::setListenBrainzToken,
                                            lastFmConfigured = vm.lastFmConfigured,
                                            lastFmStatus = lastFmStatus,
                                            onLastFmLogin = vm::lastFmLogin,
                                            onLastFmLogout = vm::lastFmLogout,
                                            onApplyAudioFx = vm::setAudioFx,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = playerExpanded && playbackState.currentSong != null,
                        enter = slideInVertically(
                            animationSpec = spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            initialOffsetY = { it },
                        ) + fadeIn(tween(180)),
                        exit = slideOutVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            targetOffsetY = { it },
                        ) + fadeOut(tween(160)),
                    ) {
                        BackHandler { playerExpanded = false }
                        val currentSong = playbackState.currentSong
                        val isLiked = currentSong != null && libraryState.likedSongs.any { it.id == currentSong.id }
                        RichPlayerSheet(
                            playbackState = playbackState,
                            preferences = preferences,
                            isLiked = isLiked,
                            playlists = libraryState.playlists,
                            bassEnergy = bassEnergy,
                            beatPulse = beatPulse,
                            canvasSource = canvasUrl,
                            spectrumBands = spectrumBands,
                            onCollapse = { playerExpanded = false },
                            onTogglePlayPause = vm::togglePlayPause,
                            onSkipNext = vm::skipNext,
                            onSkipPrevious = vm::skipPrevious,
                            onSeekTo = vm::seekTo,
                            onToggleShuffle = vm::toggleShuffle,
                            onCycleRepeat = vm::cycleRepeatMode,
                            onToggleLike = { currentSong?.let(vm::toggleLike) },
                            onSelectQueueIndex = vm::skipToQueueIndex,
                            onRemoveQueueIndex = vm::removeFromQueue,
                            onToggleRichPlayer = vm::setRichPlayerEnabled,
                            onApplyAudioFx = vm::setAudioFx,
                            onSetSleepTimer = vm::setSleepTimer,
                            onAddToPlaylist = { playlistId ->
                                currentSong?.let { vm.addSongToPlaylist(playlistId, it) }
                            },
                            onCreatePlaylistWithSong = { name ->
                                currentSong?.let { vm.createPlaylist(name, it) }
                            },
                            onOpenUiStudio = {
                                playerExpanded = false
                                selectedTab = RootTab.CUSTOMIZE
                            },
                            onRetryPlayback = vm::retryCurrentPlayback,
                            onSaveQueue = {
                                vm.saveQueueAsPlaylist(
                                    "Queue • " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date()),
                                )
                                Toast.makeText(hostContext, R.string.queue_saved, Toast.LENGTH_SHORT).show()
                            },
                            onOpenYouTubeSignIn = { showYouTubeLogin = true },
                        )
                    }

                    menuSong?.let { song ->
                        SongActionsSheet(
                            song = song,
                            isLiked = libraryState.likedSongs.any { it.id == song.id },
                            playlists = libraryState.playlists,
                            onDismiss = { menuSong = null },
                            onPlayNext = { vm.playNext(song) },
                            onAddToQueue = { vm.addToQueue(song) },
                            onToggleLike = { vm.toggleLike(song) },
                            onAddToPlaylist = { plId -> vm.addSongToPlaylist(plId, song) },
                            onCreatePlaylistWithSong = { name -> vm.createPlaylist(name, song) },
                            onStartRadio = { vm.playSong(song) },
                            onShare = {
                                val text = if (song.isLocal) {
                                    "${song.title} — ${song.artist}"
                                } else {
                                    "${song.title} — ${song.artist}\nhttps://music.youtube.com/watch?v=${song.id}"
                                }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                runCatching { hostContext.startActivity(Intent.createChooser(send, null)) }
                            },
                        )
                    }

                    RecognitionDialog(
                        status = recognitionStatus,
                        onDismiss = vm::dismissRecognition,
                        onRetry = startRecognition,
                        onPlay = vm::playRecognized,
                    )

                    if (showYouTubeLogin) {
                        YouTubeLoginDialog(
                            onDismiss = { showYouTubeLogin = false },
                            onAuthenticated = { cookie, visitorData, dataSyncId, authUser, accountLabel ->
                                showYouTubeLogin = false
                                vm.saveYouTubeAuth(
                                    cookie = cookie,
                                    visitorData = visitorData,
                                    dataSyncId = dataSyncId,
                                    authUser = authUser,
                                    accountLabel = accountLabel,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AsukaBottomNavBar(
    selectedTab: RootTab,
    navBarStyle: NavBarStyle,
    onSelectTab: (RootTab) -> Unit,
) {
    if (navBarStyle == NavBarStyle.FLOATING_PILL) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RootTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
                    Surface(
                        onClick = { onSelectTab(tab) },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(tab.tag),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = 7.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    } else {
        NavigationBar(
            windowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
        ) {
            RootTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = stringResource(tab.labelRes),
                        )
                    },
                    label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                    modifier = Modifier.testTag(tab.tag),
                )
            }
        }
    }
}

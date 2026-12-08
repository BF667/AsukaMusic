package com.metrolist.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.RepeatMode
import com.metrolist.android.model.UserPlaylist
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.theme.ArtworkColors
import com.metrolist.android.ui.theme.rememberArtworkColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class PlayerSubPanel {
    ARTWORK,
    QUEUE,
    LYRICS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichPlayerSheet(
    playbackState: PlaybackUiState,
    preferences: UserPreferences,
    isLiked: Boolean,
    playlists: List<UserPlaylist>,
    bassEnergy: Float,
    beatPulse: Float,
    spectrumBands: List<Float>,
    canvasSource: com.metrolist.android.data.CanvasSource? = null,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onToggleRichPlayer: (Boolean) -> Unit,
    onApplyAudioFx: (Float, Float, Float) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onCreatePlaylistWithSong: (String) -> Unit,
    onOpenUiStudio: () -> Unit,
    onRetryPlayback: () -> Unit,
    onSaveQueue: () -> Unit = {},
    onOpenYouTubeSignIn: () -> Unit,
) {
    val song = playbackState.currentSong ?: return
    val artColors = rememberArtworkColors(song.artworkUrl)
    var activePanel by remember { mutableStateOf(PlayerSubPanel.ARTWORK) }
    var showAudioFxSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }

    val isRich = preferences.richPlayerEnabled
    val isActivePlaying = playbackState.isPlaying
    val intensity = preferences.bassBounceIntensity

    val infiniteTransition = rememberInfiniteTransition(label = "richAura")
    val auraAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart,
        ),
        label = "auraAngle",
    )
    val vinylAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart,
        ),
        label = "vinylSpin",
    )

    val smoothBass by animateFloatAsState(
        targetValue = if (isRich && isActivePlaying) bassEnergy else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "smoothBass",
    )
    val smoothBeat by animateFloatAsState(
        targetValue = if (isRich && isActivePlaying) beatPulse else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "smoothBeat",
    )

    val artworkScale by animateFloatAsState(
        targetValue = if (isRich && isActivePlaying) {
            1f + (smoothBass * 0.075f + smoothBeat * 0.08f) * intensity
        } else {
            1f
        },
        animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow),
        label = "artworkScale",
    )
    val artworkLiftY by animateFloatAsState(
        targetValue = if (isRich && isActivePlaying) -(smoothBeat * 12f + smoothBass * 5f) * intensity else 0f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow),
        label = "artworkLiftY",
    )
    val artworkTilt by animateFloatAsState(
        targetValue = if (isRich && isActivePlaying && !preferences.vinylSpinEnabled) {
            (smoothBeat * 2.1f - smoothBass * 1.0f) * intensity
        } else {
            0f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow),
        label = "artworkTilt",
    )

    val animatedDominant by animateColorAsState(artColors.dominant, tween(550), label = "dom")
    val animatedVibrant by animateColorAsState(artColors.vibrant, tween(550), label = "vib")
    val animatedBackdrop by animateColorAsState(artColors.darkBackdrop, tween(550), label = "back")
    val animatedGlow by animateColorAsState(artColors.accentGlow, tween(550), label = "glow")

    // Apple Music always renders a lush tinted dark backdrop for Now Playing, enhanced by Rich Player aura
    val contentColor = Color.White
    val mutedContentColor = Color.White.copy(alpha = 0.68f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A090E))
            .drawBehind {
                // Base cover-art vertical gradient: deep rich tone at top, glowing cover color rising from the bottom
                val bottomTone = lerp(animatedDominant, animatedVibrant, (0.34f + smoothBass * 0.30f).coerceIn(0f, 0.78f))
                val baseGrad = Brush.verticalGradient(
                    colors = listOf(
                        lerp(animatedBackdrop, Color(0xFF0D0B12), 0.38f),
                        lerp(animatedDominant, animatedBackdrop, 0.35f).copy(alpha = 0.92f),
                        bottomTone.copy(alpha = (0.78f + smoothBeat * 0.18f).coerceIn(0f, 0.96f)),
                    ),
                )
                drawRect(baseGrad)

                // Rising bottom-to-up primary color wave bouncing with bass and beat
                val surgeRise = (smoothBass * 0.24f + smoothBeat * 0.22f) * intensity
                val bottomCx = size.width * 0.5f + cos(auraAngle) * size.width * (if (isRich) 0.22f else 0.08f)
                val bottomCy = size.height * (0.94f - surgeRise.coerceIn(0f, 0.42f))
                val bottomR = size.width * (0.86f + if (isRich) smoothBass * 0.38f * intensity + smoothBeat * 0.26f else 0f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedVibrant.copy(
                                alpha = if (isRich) (0.48f + smoothBass * 0.32f + smoothBeat * 0.16f).coerceIn(0f, 0.92f) else 0.32f,
                            ),
                            animatedDominant.copy(alpha = 0.28f),
                            Color.Transparent,
                        ),
                        center = Offset(bottomCx, bottomCy),
                        radius = bottomR.coerceAtLeast(1f),
                    ),
                    center = Offset(bottomCx, bottomCy),
                    radius = bottomR.coerceAtLeast(1f),
                )

                // Secondary bright cover accent crest surging upward from the bottom edge
                if (isRich) {
                    val waveCx = size.width * 0.5f - sin(auraAngle * 0.85f) * size.width * 0.24f
                    val waveCy = size.height * (0.86f - (smoothBeat * 0.34f + smoothBass * 0.16f) * intensity)
                    val waveR = size.width * (0.68f + smoothBeat * 0.36f * intensity)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animatedGlow.copy(alpha = (0.32f + smoothBeat * 0.44f).coerceIn(0f, 0.82f)),
                                animatedVibrant.copy(alpha = (0.18f + smoothBass * 0.22f).coerceIn(0f, 0.50f)),
                                Color.Transparent,
                            ),
                            center = Offset(waveCx, waveCy),
                            radius = waveR.coerceAtLeast(1f),
                        ),
                        center = Offset(waveCx, waveCy),
                        radius = waveR.coerceAtLeast(1f),
                    )

                    // Vertical bottom-up energy curtain rising behind controls toward the artwork
                    val curtainStartY = size.height * (0.42f - (smoothBass * 0.18f + smoothBeat * 0.14f) * intensity).coerceIn(0.08f, 0.50f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                animatedVibrant.copy(alpha = (0.14f + smoothBass * 0.22f).coerceIn(0f, 0.45f)),
                                animatedGlow.copy(alpha = (0.26f + smoothBeat * 0.38f).coerceIn(0f, 0.68f)),
                            ),
                            startY = curtainStartY,
                            endY = size.height,
                        ),
                    )
                }

                // Soft cover-art ambient glow behind the artwork stage reacting to upward wave
                val artCx = size.width * 0.5f + cos(auraAngle * 0.6f) * size.width * 0.10f
                val artCy = size.height * 0.33f - (if (isRich) smoothBeat * size.height * 0.03f * intensity else 0f)
                val artR = size.width * (0.62f + if (isRich) smoothBass * 0.26f * intensity else 0f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedVibrant.copy(alpha = if (isRich) (0.26f + smoothBass * 0.26f).coerceIn(0f, 0.62f) else 0.18f),
                            Color.Transparent,
                        ),
                        center = Offset(artCx, artCy),
                        radius = artR.coerceAtLeast(1f),
                    ),
                    center = Offset(artCx, artCy),
                    radius = artR.coerceAtLeast(1f),
                )
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("rich_player_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Apple Music Drag Handle Pill
            Box(
                modifier = Modifier
                    .padding(top = 4.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.34f))
                    .clickable(onClick = onCollapse),
            )

            // Top Chrome Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("player_collapse_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.now_playing),
                        tint = contentColor,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Surface(
                    onClick = { onToggleRichPlayer(!isRich) },
                    shape = CircleShape,
                    color = if (isRich) animatedVibrant.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(
                        0.8.dp,
                        if (isRich) animatedGlow.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                    ),
                    modifier = Modifier.testTag("rich_player_toggle_pill"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (isRich) animatedGlow else mutedContentColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isRich) "Rich Player" else "Classic",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                        )
                    }
                }

                IconButton(
                    onClick = onOpenUiStudio,
                    modifier = Modifier.testTag("player_open_customize"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.action_customize),
                        tint = contentColor,
                    )
                }
            }

            // Apple Music-style compact track header when Lyrics or Queue panel is active
            if (activePanel != PlayerSubPanel.ARTWORK) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { activePanel = PlayerSubPanel.ARTWORK }
                        .padding(4.dp),
                ) {
                    TrackArtwork(
                        url = song.artworkUrl,
                        fallbackUrl = song.videoFallbackArtUrl,
                        contentDescription = song.title,
                        size = 48.dp,
                        cornerRadius = 9.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = mutedContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onToggleLike) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isLiked) animatedGlow else contentColor,
                        )
                    }
                }
            }

            // Center Stage: Artwork / Queue / Lyrics
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when (activePanel) {
                    PlayerSubPanel.ARTWORK -> {
                        BassReactiveArtworkStage(
                            thumbnailUrl = song.artworkUrl,
                            fallbackUrl = song.videoFallbackArtUrl,
                            canvasSource = canvasSource,
                            title = song.title,
                            isRich = isRich,
                            isPlaying = isActivePlaying,
                            vinylSpinEnabled = preferences.vinylSpinEnabled,
                            vinylAngle = vinylAngle,
                            cornerRadiusDp = preferences.artworkCornerRadiusDp,
                            artworkScale = artworkScale,
                            artworkLiftY = artworkLiftY,
                            artworkTilt = artworkTilt,
                            bassEnergy = smoothBass,
                            beatPulse = smoothBeat,
                            spectrumBands = spectrumBands,
                            artColors = ArtworkColors(animatedDominant, animatedVibrant, animatedBackdrop, animatedGlow),
                        )
                    }

                    PlayerSubPanel.QUEUE -> {
                        PlayerQueuePanel(
                            playbackState = playbackState,
                            contentColor = contentColor,
                            mutedColor = mutedContentColor,
                            accentColor = animatedGlow,
                            onSelect = onSelectQueueIndex,
                            onRemove = onRemoveQueueIndex,
                            onSaveQueue = onSaveQueue,
                        )
                    }

                    PlayerSubPanel.LYRICS -> {
                        PlayerLyricsPanel(
                            playbackState = playbackState,
                            isRich = isRich,
                            bassEnergy = smoothBass,
                            contentColor = contentColor,
                            mutedColor = mutedContentColor,
                            accentColor = animatedGlow,
                            onSeekTo = onSeekTo,
                        )
                    }
                }
            }

            // Song Metadata Row (shown in Artwork view, Apple Music style)
            if (activePanel == PlayerSubPanel.ARTWORK) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = mutedContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isRich) {
                        MiniSpectrumBars(
                            bands = spectrumBands,
                            color = animatedGlow,
                            isPlaying = isActivePlaying,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                    Surface(
                        onClick = onToggleLike,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("player_like_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = stringResource(if (isLiked) R.string.action_unlike else R.string.action_like),
                                tint = if (isLiked) animatedGlow else contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = { showPlaylistSheet = true },
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("player_add_playlist"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = stringResource(R.string.action_add_playlist),
                                tint = contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // Playback error banner with one-tap Sign in to YouTube (for bot check) + Retry
            AnimatedVisibility(visible = playbackState.playbackError != null) {
                Surface(
                    onClick = {
                        if (playbackState.requiresBotSignIn) onOpenYouTubeSignIn() else onRetryPlayback()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.22f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag("player_error_banner"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = playbackState.playbackError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFB4AB),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = onRetryPlayback,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("player_retry_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_retry),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (playbackState.requiresBotSignIn) {
                            Surface(
                                onClick = onOpenYouTubeSignIn,
                                shape = CircleShape,
                                color = animatedVibrant.copy(alpha = 0.92f),
                                modifier = Modifier.testTag("player_bot_sign_in_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.yt_sign_in_btn),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Apple Music Seek Bar + Elapsed / Remaining Timestamps
            var isDragging by remember { mutableStateOf(false) }
            var dragPosition by remember { mutableFloatStateOf(0f) }
            val durationMs = playbackState.durationMs.coerceAtLeast(1L)
            val sliderValue = if (isDragging) {
                dragPosition
            } else {
                (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            }

            Slider(
                value = sliderValue,
                onValueChange = {
                    isDragging = true
                    dragPosition = it
                },
                onValueChangeFinished = {
                    onSeekTo((dragPosition * durationMs).toLong())
                    isDragging = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.90f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_seek_bar"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val displayMs = if (isDragging) (dragPosition * durationMs).toLong() else playbackState.positionMs
                val remainingMs = (playbackState.durationMs - displayMs).coerceAtLeast(0L)
                Text(
                    text = formatDuration(displayMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = mutedContentColor,
                )
                Text(
                    text = if (playbackState.durationMs > 0L) "-${formatDuration(remainingMs)}" else "0:00",
                    style = MaterialTheme.typography.labelMedium,
                    color = mutedContentColor,
                )
            }

            Spacer(Modifier.height(8.dp))

            // Apple Music Clean Transport Controls + Bass-Reactive Play/Pause
            val playBtnScale by animateFloatAsState(
                targetValue = if (isRich && isActivePlaying) 1f + smoothBeat * 0.12f * intensity else 1f,
                animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                label = "playBtnScale",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier.testTag("player_shuffle"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.action_shuffle),
                        tint = if (playbackState.shuffleEnabled) animatedGlow else mutedContentColor,
                    )
                }

                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("player_previous"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.action_previous),
                        tint = contentColor,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = if (isRich) animatedVibrant.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.14f),
                    shadowElevation = if (isRich) 14.dp else 0.dp,
                    modifier = Modifier
                        .size(68.dp)
                        .graphicsLayer {
                            scaleX = playBtnScale
                            scaleY = playBtnScale
                        }
                        .testTag("player_play_pause"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (playbackState.isPlaying) R.string.action_pause else R.string.action_play,
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("player_next"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = contentColor,
                        modifier = Modifier.size(38.dp),
                    )
                }

                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier.testTag("player_repeat"),
                ) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = stringResource(R.string.action_repeat),
                        tint = if (playbackState.repeatMode != RepeatMode.OFF) animatedGlow else mutedContentColor,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Apple Music Bottom Utility Bar: Lyrics | Queue | Sound FX | Timer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerToolPill(
                    icon = Icons.Rounded.Lyrics,
                    label = stringResource(R.string.action_lyrics),
                    selected = activePanel == PlayerSubPanel.LYRICS,
                    accent = animatedGlow,
                    onClick = {
                        activePanel = if (activePanel == PlayerSubPanel.LYRICS) PlayerSubPanel.ARTWORK else PlayerSubPanel.LYRICS
                    },
                )
                PlayerToolPill(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = stringResource(R.string.action_queue),
                    selected = activePanel == PlayerSubPanel.QUEUE,
                    accent = animatedGlow,
                    onClick = {
                        activePanel = if (activePanel == PlayerSubPanel.QUEUE) PlayerSubPanel.ARTWORK else PlayerSubPanel.QUEUE
                    },
                )
                PlayerToolPill(
                    icon = Icons.Rounded.GraphicEq,
                    label = stringResource(R.string.action_fx),
                    selected = preferences.bassBoostStrength > 0.25f || preferences.playbackSpeed != 1f,
                    accent = animatedGlow,
                    onClick = { showAudioFxSheet = true },
                )
                PlayerToolPill(
                    icon = Icons.Rounded.Timer,
                    label = playbackState.sleepTimerRemainingMs?.let { "${(it / 60_000L) + 1}m" }
                        ?: if (playbackState.sleepAfterTrack) "End" else stringResource(R.string.action_timer),
                    selected = playbackState.sleepTimerRemainingMs != null || playbackState.sleepAfterTrack,
                    accent = animatedGlow,
                    onClick = { showSleepTimerDialog = true },
                )
            }
        }
    }

    if (showAudioFxSheet) {
        AudioFxBottomSheet(
            preferences = preferences,
            onDismiss = { showAudioFxSheet = false },
            onApply = onApplyAudioFx,
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            remainingMs = playbackState.sleepTimerRemainingMs,
            onDismiss = { showSleepTimerDialog = false },
            onSelectMinutes = { mins ->
                onSetSleepTimer(mins)
                showSleepTimerDialog = false
            },
        )
    }

    if (showPlaylistSheet) {
        SongActionsSheet(
            song = song,
            isLiked = isLiked,
            playlists = playlists,
            onDismiss = { showPlaylistSheet = false },
            onPlayNext = {},
            onAddToQueue = {},
            onToggleLike = onToggleLike,
            onAddToPlaylist = onAddToPlaylist,
            onCreatePlaylistWithSong = onCreatePlaylistWithSong,
        )
    }
}

@Composable
private fun PlayerToolPill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) Color.White.copy(alpha = 0.20f) else Color.Transparent,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accent else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(20.dp),
            )
            if (selected) {
                Spacer(Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

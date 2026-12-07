package com.metrolist.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.MiniPlayerStyle
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.theme.rememberArtworkColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    preferences: UserPreferences,
    bassEnergy: Float,
    beatPulse: Float,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = playbackState.currentSong ?: return
    val artColors = rememberArtworkColors(song.artworkUrl)
    val richEnabled = preferences.richPlayerEnabled
    val isActivePlaying = playbackState.isPlaying
    val intensity = preferences.bassBounceIntensity

    val animatedDominant by animateColorAsState(artColors.dominant, tween(480), label = "miniDom")
    val animatedVibrant by animateColorAsState(artColors.vibrant, tween(480), label = "miniVib")
    val animatedBackdrop by animateColorAsState(artColors.darkBackdrop, tween(480), label = "miniBack")
    val animatedGlow by animateColorAsState(artColors.accentGlow, tween(480), label = "miniGlow")

    val smoothBass by animateFloatAsState(
        targetValue = if (richEnabled && isActivePlaying) bassEnergy else 0f,
        animationSpec = spring(
            dampingRatio = 0.45f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "miniSmoothBass",
    )
    val smoothBeat by animateFloatAsState(
        targetValue = if (richEnabled && isActivePlaying) beatPulse else 0f,
        animationSpec = spring(
            dampingRatio = 0.38f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "miniSmoothBeat",
    )

    val waveTransition = rememberInfiniteTransition(label = "miniBottomUpWave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "miniWavePhase",
    )

    val thumbScale by animateFloatAsState(
        targetValue = if (richEnabled && isActivePlaying) {
            1f + (smoothBass * 0.08f + smoothBeat * 0.11f) * intensity
        } else {
            1f
        },
        animationSpec = spring(
            dampingRatio = 0.40f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "miniThumbBounce",
    )

    val containerLiftY by animateFloatAsState(
        targetValue = if (richEnabled && isActivePlaying) {
            -(smoothBeat * 5.5f + smoothBass * 2.5f) * intensity
        } else {
            0f
        },
        animationSpec = spring(
            dampingRatio = 0.42f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "miniBarBounce",
    )

    val containerShape = when (preferences.miniPlayerStyle) {
        MiniPlayerStyle.EXPRESSIVE_PILL -> RoundedCornerShape(18.dp)
        MiniPlayerStyle.DOCKED_BAR -> RoundedCornerShape(12.dp)
        MiniPlayerStyle.COMPACT_CARD -> RoundedCornerShape(22.dp)
    }

    val horizontalPad = when (preferences.miniPlayerStyle) {
        MiniPlayerStyle.EXPRESSIVE_PILL -> 12.dp
        MiniPlayerStyle.DOCKED_BAR -> 6.dp
        MiniPlayerStyle.COMPACT_CARD -> 16.dp
    }

    val progress = if (playbackState.durationMs > 0L) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val borderStroke = if (richEnabled) {
        BorderStroke(
            width = (0.8f + smoothBeat * 0.8f * intensity).dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.14f),
                    animatedVibrant.copy(alpha = (0.42f + smoothBass * 0.25f).coerceIn(0f, 0.90f)),
                    animatedGlow.copy(alpha = (0.50f + smoothBeat * 0.48f).coerceIn(0f, 1f)),
                ),
            ),
        )
    } else {
        BorderStroke(0.6.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
    }

    Surface(
        shape = containerShape,
        color = if (richEnabled) {
            lerp(animatedBackdrop, Color(0xFF141219), 0.32f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        },
        border = borderStroke,
        shadowElevation = (12f + smoothBeat * 8f * intensity).dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad)
            .graphicsLayer {
                translationY = containerLiftY
            }
            .clickable(onClick = onExpand)
            .testTag("mini_player_bar"),
    ) {
        Column(
            modifier = Modifier.drawBehind {
                if (!richEnabled) return@drawBehind

                // Deep cover-art vertical base tint (brighter at the bottom edge, fading upward)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            lerp(animatedBackdrop, Color(0xFF121017), 0.35f),
                            lerp(animatedDominant, animatedBackdrop, 0.45f).copy(alpha = 0.88f),
                            lerp(animatedVibrant, animatedDominant, 0.30f).copy(
                                alpha = (0.55f + smoothBass * 0.30f + smoothBeat * 0.15f).coerceIn(0f, 0.95f),
                            ),
                        ),
                    ),
                )

                // Primary animated bottom-to-up bouncing cover-art color surge
                val drift = sin(wavePhase) * size.width * 0.18f
                val surgeBoost = (smoothBass * 0.50f + smoothBeat * 0.65f) * intensity
                val surgeCenter = Offset(
                    x = size.width * 0.36f + drift,
                    y = size.height * (1.12f - (0.34f * surgeBoost).coerceIn(0f, 0.70f)),
                )
                val surgeRadius = size.width * (0.48f + surgeBoost * 0.38f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedGlow.copy(alpha = (0.36f + smoothBeat * 0.50f).coerceIn(0f, 0.88f)),
                            animatedVibrant.copy(alpha = (0.28f + smoothBass * 0.35f).coerceIn(0f, 0.72f)),
                            Color.Transparent,
                        ),
                        center = surgeCenter,
                        radius = surgeRadius.coerceAtLeast(1f),
                    ),
                    center = surgeCenter,
                    radius = surgeRadius.coerceAtLeast(1f),
                )

                // Secondary bottom-up upward-bouncing bloom on the right side
                val secondaryCenter = Offset(
                    x = size.width * 0.74f - drift * 0.8f,
                    y = size.height * (1.08f - (0.28f * surgeBoost).coerceIn(0f, 0.60f)),
                )
                val secondaryRadius = size.width * (0.40f + smoothBass * 0.30f * intensity)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedVibrant.copy(alpha = (0.28f + smoothBass * 0.42f).coerceIn(0f, 0.78f)),
                            Color.Transparent,
                        ),
                        center = secondaryCenter,
                        radius = secondaryRadius.coerceAtLeast(1f),
                    ),
                    center = secondaryCenter,
                    radius = secondaryRadius.coerceAtLeast(1f),
                )

                // Bottom edge upward-rising luminous crest
                val crestTopY = (size.height * (0.58f - smoothBeat * 0.40f * intensity)).coerceIn(0f, size.height)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            animatedVibrant.copy(alpha = (0.14f + smoothBass * 0.24f).coerceIn(0f, 0.48f)),
                            animatedGlow.copy(alpha = (0.24f + smoothBeat * 0.44f).coerceIn(0f, 0.74f)),
                        ),
                        startY = crestTopY,
                        endY = size.height,
                    ),
                )
            },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            ) {
                TrackArtwork(
                    url = song.artworkUrl,
                    fallbackUrl = song.videoFallbackArtUrl,
                    contentDescription = song.title,
                    size = 42.dp,
                    cornerRadius = 8.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                            translationY = if (richEnabled && isActivePlaying) {
                                -(smoothBeat * 2.5f) * intensity
                            } else {
                                0f
                            }
                        }
                        .shadow(6.dp, RoundedCornerShape(8.dp), ambientColor = animatedVibrant, spotColor = animatedGlow),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (richEnabled) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (playbackState.requiresBotSignIn) {
                            "Tap to sign in to YouTube"
                        } else {
                            song.artist
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (playbackState.requiresBotSignIn) {
                            MaterialTheme.colorScheme.error
                        } else if (richEnabled) {
                            Color.White.copy(alpha = 0.78f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (playbackState.isBuffering) {
                    CircularProgressIndicator(
                        color = if (richEnabled) animatedGlow else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(20.dp),
                        strokeWidth = 2.dp,
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("mini_player_play_pause"),
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (playbackState.isPlaying) R.string.action_pause else R.string.action_play,
                        ),
                        tint = if (richEnabled) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                }
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.testTag("mini_player_next"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = if (richEnabled) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (richEnabled) {
                                Brush.horizontalGradient(listOf(animatedVibrant, animatedGlow))
                            } else {
                                Brush.horizontalGradient(
                                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary),
                                )
                            },
                        ),
                )
            }
        }
    }
}

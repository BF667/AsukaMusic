package com.metrolist.android.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
    val artColors = rememberArtworkColors(song.thumbnailUrl)
    val richEnabled = preferences.richPlayerEnabled && playbackState.isPlaying

    val thumbScale by animateFloatAsState(
        targetValue = if (richEnabled) {
            1f + (bassEnergy * 0.08f + beatPulse * 0.09f) * preferences.bassBounceIntensity
        } else {
            1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "miniThumbBounce",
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
            width = 0.8.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    artColors.vibrant.copy(alpha = (0.35f + beatPulse * 0.45f).coerceIn(0f, 0.9f)),
                    Color.White.copy(alpha = 0.14f),
                ),
            ),
        )
    } else {
        BorderStroke(0.6.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    }

    Surface(
        shape = containerShape,
        color = if (richEnabled) {
            Color(0xFF1A181D).copy(alpha = 0.94f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
        },
        border = borderStroke,
        shadowElevation = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad)
            .clickable(onClick = onExpand)
            .testTag("mini_player_bar"),
    ) {
        val bgModifier = if (richEnabled) {
            Modifier.background(
                Brush.horizontalGradient(
                    listOf(
                        artColors.darkBackdrop.copy(alpha = 0.48f + bassEnergy * 0.24f),
                        artColors.dominant.copy(alpha = 0.22f + beatPulse * 0.18f),
                        Color(0xFF1A181D).copy(alpha = 0.88f),
                    ),
                ),
            )
        } else {
            Modifier
        }

        Column(modifier = bgModifier) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            ) {
                TrackArtwork(
                    url = song.thumbnailUrl,
                    contentDescription = song.title,
                    size = 42.dp,
                    cornerRadius = 8.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                        }
                        .shadow(4.dp, RoundedCornerShape(8.dp)),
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
                            Color.White.copy(alpha = 0.70f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (playbackState.isBuffering) {
                    CircularProgressIndicator(
                        color = if (richEnabled) artColors.accentGlow else MaterialTheme.colorScheme.primary,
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
                        tint = if (richEnabled) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (richEnabled) artColors.accentGlow else MaterialTheme.colorScheme.primary,
                        ),
                )
            }
        }
    }
}

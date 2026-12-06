package com.metrolist.android.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.android.playback.PlaybackUiState
import com.metrolist.android.ui.theme.ArtworkColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BassReactiveArtworkStage(
    thumbnailUrl: String?,
    title: String,
    isRich: Boolean,
    isPlaying: Boolean,
    vinylSpinEnabled: Boolean,
    vinylAngle: Float,
    cornerRadiusDp: Float,
    artworkScale: Float,
    artworkLiftY: Float,
    artworkTilt: Float,
    bassEnergy: Float,
    beatPulse: Float,
    spectrumBands: List<Float>,
    artColors: ArtworkColors,
) {
    // Apple Music signature: subtle shrink when paused, crisp full pop when playing + bass bounce
    val playPausePop by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.89f,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "playPausePop",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isRich) {
            Canvas(modifier = Modifier.size(324.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.minDimension * 0.42f

                val ringRadius = baseRadius + (bassEnergy * 20f + beatPulse * 32f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(artColors.vibrant, artColors.accentGlow, artColors.dominant, artColors.vibrant),
                        center = center,
                    ),
                    radius = ringRadius,
                    center = center,
                    alpha = (0.16f + beatPulse * 0.48f).coerceIn(0f, 0.72f),
                    style = Stroke(width = 2.5.dp.toPx() + beatPulse * 2.5.dp.toPx()),
                )

                drawCircle(
                    color = artColors.accentGlow.copy(alpha = (0.12f + bassEnergy * 0.30f).coerceIn(0f, 0.48f)),
                    radius = baseRadius + bassEnergy * 14f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )

                val count = spectrumBands.size.coerceAtLeast(1)
                for (i in 0 until count) {
                    val band = spectrumBands[i]
                    val angle = (i.toFloat() / count) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
                    val startR = baseRadius + 4.dp.toPx()
                    val barLen = 5.dp.toPx() + band * 26.dp.toPx() * (if (isPlaying) 1f else 0.18f)
                    val start = Offset(center.x + cos(angle) * startR, center.y + sin(angle) * startR)
                    val end = Offset(center.x + cos(angle) * (startR + barLen), center.y + sin(angle) * (startR + barLen))
                    drawLine(
                        color = lerp(artColors.vibrant, artColors.accentGlow, i / count.toFloat())
                            .copy(alpha = (0.32f + band * 0.64f).coerceIn(0f, 0.94f)),
                        start = start,
                        end = end,
                        strokeWidth = 3.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        val effectiveCorner = if (vinylSpinEnabled) 150.dp else cornerRadiusDp.dp
        val artShape = if (vinylSpinEnabled) CircleShape else RoundedCornerShape(effectiveCorner)
        TrackArtwork(
            url = thumbnailUrl,
            contentDescription = title,
            size = 286.dp,
            cornerRadius = effectiveCorner,
            isCircle = vinylSpinEnabled,
            modifier = Modifier
                .graphicsLayer {
                    val combinedScale = artworkScale * playPausePop
                    scaleX = combinedScale
                    scaleY = combinedScale
                    translationY = artworkLiftY
                    rotationZ = if (vinylSpinEnabled && isPlaying) vinylAngle else artworkTilt
                }
                .shadow(
                    elevation = if (isPlaying) (if (isRich) (22f + beatPulse * 16f).dp else 20.dp) else 8.dp,
                    shape = artShape,
                    ambientColor = artColors.vibrant,
                    spotColor = artColors.accentGlow,
                ),
        )
    }
}

@Composable
fun MiniSpectrumBars(
    bands: List<Float>,
    color: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(width = 44.dp, height = 20.dp)) {
        val barCount = 8
        val step = size.width / barCount
        val barWidth = step * 0.56f
        for (i in 0 until barCount) {
            val v = bands.getOrElse(i * 2) { 0f }
            val h = (if (isPlaying) (0.18f + v * 0.82f) else 0.18f) * size.height
            drawRoundRect(
                color = color.copy(alpha = 0.88f),
                topLeft = Offset(i * step, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }
}

@Composable
fun PlayerQueuePanel(
    playbackState: PlaybackUiState,
    contentColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSelect: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.queue_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        )
        if (playbackState.queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.queue_empty),
                    color = mutedColor,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(playbackState.queue) { index, item ->
                val current = index == playbackState.currentIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (current) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        )
                        .clickable { onSelect(index) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    TrackArtwork(
                        url = item.thumbnailUrl,
                        contentDescription = item.title,
                        size = 46.dp,
                        cornerRadius = 9.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (current) accentColor else contentColor,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (current) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = accentColor,
                        )
                    } else {
                        IconButton(onClick = { onRemove(index) }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.delete),
                                tint = mutedColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlayerLyricsPanel(
    playbackState: PlaybackUiState,
    isRich: Boolean,
    bassEnergy: Float,
    contentColor: Color,
    mutedColor: Color,
    accentColor: Color,
    onSeekTo: (Long) -> Unit,
) {
    if (playbackState.isLoadingLyrics) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = accentColor)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.lyrics_loading), color = mutedColor)
            }
        }
        return
    }
    if (playbackState.lyrics.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.lyrics_empty),
                color = mutedColor,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        }
        return
    }

    val activeIndex = playbackState.lyrics.indexOfLast { it.timeMs != null && it.timeMs <= playbackState.positionMs }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    // Apple Music Sing-inspired large bold left-aligned synced lyrics + bass pulse
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(playbackState.lyrics) { index, line ->
            val isActive = index == activeIndex
            val scale by animateFloatAsState(
                targetValue = if (isActive && isRich) 1.03f + bassEnergy * 0.05f else if (isActive) 1.02f else 0.98f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "lyricScale",
            )
            Text(
                text = line.text,
                fontSize = if (isActive) 25.sp else 21.sp,
                lineHeight = if (isActive) 32.sp else 27.sp,
                fontWeight = FontWeight.Bold,
                color = if (isActive) Color.White else contentColor.copy(alpha = 0.36f),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = line.timeMs != null) {
                        line.timeMs?.let(onSeekTo)
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

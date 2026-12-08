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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    fallbackUrl: String? = null,
    canvasSource: com.metrolist.android.data.CanvasSource? = null,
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

    val artworkSize = 286.dp
    val combinedScale = artworkScale * playPausePop
    val activeTilt = if (vinylSpinEnabled && isPlaying) vinylAngle else artworkTilt

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isRich) {
            Canvas(
                modifier = Modifier
                    .size(344.dp)
                    .graphicsLayer {
                        translationY = artworkLiftY
                        if (!vinylSpinEnabled) {
                            rotationZ = artworkTilt
                        }
                    },
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val artSidePx = artworkSize.toPx() * combinedScale
                val halfArt = artSidePx / 2f
                val count = spectrumBands.size.coerceAtLeast(1)

                if (vinylSpinEnabled) {
                    val baseRadius = halfArt
                    val ringRadius = baseRadius + (bassEnergy * 12.dp.toPx() + beatPulse * 18.dp.toPx())
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(artColors.vibrant, artColors.accentGlow, artColors.dominant, artColors.vibrant),
                            center = center,
                        ),
                        radius = ringRadius,
                        center = center,
                        alpha = (0.18f + beatPulse * 0.48f).coerceIn(0f, 0.74f),
                        style = Stroke(width = 2.5.dp.toPx() + beatPulse * 2.5.dp.toPx()),
                    )

                    drawCircle(
                        color = artColors.accentGlow.copy(alpha = (0.14f + bassEnergy * 0.32f).coerceIn(0f, 0.50f)),
                        radius = baseRadius + bassEnergy * 8.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )

                    for (i in 0 until count) {
                        val band = spectrumBands[i]
                        val angle = (i.toFloat() / count) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
                        val startR = baseRadius + 4.dp.toPx()
                        val barLen = 4.dp.toPx() + band * 22.dp.toPx() * (if (isPlaying) 1f else 0.18f)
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
                } else {
                    val artCornerPx = (cornerRadiusDp.dp.toPx() * combinedScale).coerceIn(0f, halfArt)

                    // Soft square ambient glow framing the cover art
                    val glowExpand = 10.dp.toPx() + bassEnergy * 10.dp.toPx() + beatPulse * 12.dp.toPx()
                    val glowSide = artSidePx + glowExpand * 2f
                    val glowCorner = (artCornerPx + glowExpand * 0.85f).coerceAtMost(glowSide * 0.5f)
                    drawRoundRect(
                        brush = Brush.sweepGradient(
                            listOf(artColors.vibrant, artColors.accentGlow, artColors.dominant, artColors.vibrant),
                            center = center,
                        ),
                        topLeft = Offset(center.x - glowSide / 2f, center.y - glowSide / 2f),
                        size = Size(glowSide, glowSide),
                        cornerRadius = CornerRadius(glowCorner, glowCorner),
                        alpha = (0.10f + bassEnergy * 0.16f + beatPulse * 0.14f).coerceIn(0f, 0.36f),
                    )

                    // Outer pulsing rounded-square beat ring
                    val outerExpand = 5.dp.toPx() + bassEnergy * 8.dp.toPx() + beatPulse * 14.dp.toPx()
                    val outerSide = artSidePx + outerExpand * 2f
                    val outerCorner = (artCornerPx + outerExpand * 0.85f).coerceAtMost(outerSide * 0.5f)
                    drawRoundRect(
                        brush = Brush.sweepGradient(
                            listOf(artColors.vibrant, artColors.accentGlow, artColors.dominant, artColors.vibrant),
                            center = center,
                        ),
                        topLeft = Offset(center.x - outerSide / 2f, center.y - outerSide / 2f),
                        size = Size(outerSide, outerSide),
                        cornerRadius = CornerRadius(outerCorner, outerCorner),
                        alpha = (0.22f + beatPulse * 0.52f).coerceIn(0f, 0.78f),
                        style = Stroke(width = 2.5.dp.toPx() + beatPulse * 2.5.dp.toPx()),
                    )

                    // Inner tight rounded-square bass contour
                    val innerExpand = 1.5.dp.toPx() + bassEnergy * 5.dp.toPx()
                    val innerSide = artSidePx + innerExpand * 2f
                    val innerCorner = (artCornerPx + innerExpand * 0.85f).coerceAtMost(innerSide * 0.5f)
                    drawRoundRect(
                        color = artColors.accentGlow.copy(alpha = (0.16f + bassEnergy * 0.34f).coerceIn(0f, 0.54f)),
                        topLeft = Offset(center.x - innerSide / 2f, center.y - innerSide / 2f),
                        size = Size(innerSide, innerSide),
                        cornerRadius = CornerRadius(innerCorner, innerCorner),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )

                    // Square-perimeter spectrum bars evenly distributed around the rounded cover art
                    val barGap = 4.dp.toPx()
                    val pHalf = halfArt + barGap
                    val pCorner = (artCornerPx + barGap * 0.85f).coerceIn(0f, pHalf)
                    val innerSpan = (pHalf - pCorner).coerceAtLeast(0f)
                    val flatLen = innerSpan * 2f
                    val arcLen = (PI.toFloat() / 2f) * pCorner
                    val sideTotal = flatLen + arcLen
                    val totalPerimeter = sideTotal * 4f

                    for (i in 0 until count) {
                        val band = spectrumBands[i]
                        val dist = (i.toFloat() / count) * totalPerimeter
                        val sideIdx = ((dist / sideTotal).toInt()).coerceIn(0, 3)
                        val sideOffset = dist - sideIdx * sideTotal

                        var px = 0f
                        var py = 0f
                        var nx = 0f
                        var ny = 0f

                        if (sideOffset <= flatLen || arcLen <= 0.001f) {
                            val t = if (flatLen > 0f) (sideOffset / flatLen).coerceIn(0f, 1f) else 0f
                            val along = -innerSpan + t * flatLen
                            when (sideIdx) {
                                0 -> { px = along; py = -pHalf; nx = 0f; ny = -1f }
                                1 -> { px = pHalf; py = along; nx = 1f; ny = 0f }
                                2 -> { px = -along; py = pHalf; nx = 0f; ny = 1f }
                                else -> { px = -pHalf; py = -along; nx = -1f; ny = 0f }
                            }
                        } else {
                            val arcT = ((sideOffset - flatLen) / arcLen).coerceIn(0f, 1f)
                            val startAngle = when (sideIdx) {
                                0 -> -(PI.toFloat() / 2f)
                                1 -> 0f
                                2 -> PI.toFloat() / 2f
                                else -> PI.toFloat()
                            }
                            val angle = startAngle + arcT * (PI.toFloat() / 2f)
                            val cxCorner = when (sideIdx) {
                                0, 1 -> innerSpan
                                else -> -innerSpan
                            }
                            val cyCorner = when (sideIdx) {
                                1, 2 -> innerSpan
                                else -> -innerSpan
                            }
                            nx = cos(angle)
                            ny = sin(angle)
                            px = cxCorner + nx * pCorner
                            py = cyCorner + ny * pCorner
                        }

                        val barLen = 4.dp.toPx() + band * 20.dp.toPx() * (if (isPlaying) 1f else 0.18f)
                        val start = Offset(center.x + px, center.y + py)
                        val end = Offset(start.x + nx * barLen, start.y + ny * barLen)
                        drawLine(
                            color = lerp(artColors.vibrant, artColors.accentGlow, i / count.toFloat())
                                .copy(alpha = (0.34f + band * 0.62f).coerceIn(0f, 0.94f)),
                            start = start,
                            end = end,
                            strokeWidth = 3.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        val effectiveCorner = if (vinylSpinEnabled) 150.dp else cornerRadiusDp.dp
        val artShape = if (vinylSpinEnabled) CircleShape else RoundedCornerShape(effectiveCorner)
        val canvasOverlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? =
            if (canvasSource == null) {
                null
            } else {
                { CanvasVideo(source = canvasSource, playing = isPlaying, modifier = Modifier.matchParentSize()) }
            }
        TrackArtwork(
            url = thumbnailUrl,
            fallbackUrl = fallbackUrl,
            overlay = canvasOverlay,
            contentDescription = title,
            size = artworkSize,
            cornerRadius = effectiveCorner,
            isCircle = vinylSpinEnabled,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = combinedScale
                    scaleY = combinedScale
                    translationY = artworkLiftY
                    rotationZ = activeTilt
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
    onSaveQueue: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.queue_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            if (playbackState.queue.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.queue_save),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSaveQueue() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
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

    var offsetMs by remember(playbackState.currentSong?.id) { mutableStateOf(0L) }
    val activeIndex = playbackState.lyrics.indexOfLast { it.timeMs != null && it.timeMs <= playbackState.positionMs + offsetMs }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    // Apple Music Sing-inspired large bold left-aligned synced lyrics + bass pulse
    Column(modifier = Modifier.fillMaxSize()) {
    if (playbackState.lyrics.any { it.timeMs != null }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "-0.5s",
                color = accentColor,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { offsetMs -= 500L }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = "Sync ${"%+.1f".format(offsetMs / 1000f)}s",
                color = mutedColor,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = "+0.5s",
                color = accentColor,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { offsetMs += 500L }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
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
}

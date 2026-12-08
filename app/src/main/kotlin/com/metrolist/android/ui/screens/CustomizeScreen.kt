package com.metrolist.android.ui.screens

import android.os.Build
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.AccentPreset
import com.metrolist.android.data.MiniPlayerStyle
import com.metrolist.android.data.NavBarStyle
import com.metrolist.android.data.ThemeMode
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.ui.components.AudioFxBottomSheet

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizeScreen(
    preferences: UserPreferences,
    bassEnergy: Float,
    beatPulse: Float,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetPureBlack: (Boolean) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAccentPreset: (AccentPreset) -> Unit,
    onSetRichPlayer: (Boolean) -> Unit,
    onSetBassBounceIntensity: (Float) -> Unit,
    onSetArtworkCornerRadius: (Float) -> Unit,
    onSetVinylSpin: (Boolean) -> Unit,
    onSetMiniPlayerStyle: (MiniPlayerStyle) -> Unit,
    onSetNavBarStyle: (NavBarStyle) -> Unit,
    onSetCompactDensity: (Boolean) -> Unit,
    onSetSkipSilence: (Boolean) -> Unit,
    onSetCanvasEnabled: (Boolean) -> Unit,
    onSetHideExplicit: (Boolean) -> Unit,
    onSetListenBrainzToken: (String) -> Unit,
    lastFmConfigured: Boolean,
    lastFmStatus: String?,
    onLastFmLogin: (String, String) -> Unit,
    onLastFmLogout: () -> Unit,
    onApplyAudioFx: (Float, Float, Float) -> Unit,
) {
    var showAudioFx by remember { mutableStateOf(false) }

    val demoTransition = rememberInfiniteTransition(label = "previewPulse")
    val demoPulse by demoTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "demoBeat",
    )
    val effectiveBeat = if (isPlaying) (bassEnergy * 0.6f + beatPulse * 0.6f) else (demoPulse * 0.45f)
    val previewScale by animateFloatAsState(
        targetValue = if (preferences.richPlayerEnabled) {
            1f + effectiveBeat * 0.14f * preferences.bassBounceIntensity
        } else {
            1f
        },
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "previewScale",
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customize_screen"),
        contentPadding = PaddingValues(top = 10.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "customize_header") {
            Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                Text(
                    text = stringResource(R.string.action_customize),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Tune AsukaMusic glass surfaces, colors, and bass bounce physics.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Live Rich Player Preview Card
        item(key = "rich_preview_card") {
            val previewBg = if (preferences.richPlayerEnabled) {
                Brush.linearGradient(
                    listOf(
                        preferences.accentPreset.seedColor.copy(alpha = 0.85f),
                        Color(0xFF28121E),
                        Color(0xFF0E0E12),
                    ),
                )
            } else {
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(previewBg)
                        .padding(18.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .graphicsLayer {
                                scaleX = previewScale
                                scaleY = previewScale
                            }
                            .clip(
                                if (preferences.vinylSpinEnabled) {
                                    CircleShape
                                } else {
                                    RoundedCornerShape((preferences.artworkCornerRadiusDp * 0.55f).dp)
                                },
                            )
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (preferences.richPlayerEnabled) Color.White else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (preferences.richPlayerEnabled) "Rich Player Active" else "Minimal Player",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (preferences.richPlayerEnabled) Color.White else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (preferences.richPlayerEnabled) {
                                "Bouncy bass physics • Dynamic aura • Spectrum halo"
                            } else {
                                "Clean translucent Apple Music player"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (preferences.richPlayerEnabled) {
                                Color.White.copy(alpha = 0.84f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        item(key = "rich_player_section") {
            StudioSectionCard(title = "RICH PLAYER & PHYSICS") {
                SettingSwitchRow(
                    title = stringResource(R.string.rich_player_title),
                    subtitle = stringResource(R.string.rich_player_subtitle),
                    checked = preferences.richPlayerEnabled,
                    onCheckedChange = onSetRichPlayer,
                    testTag = "switch_rich_player",
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${stringResource(R.string.bass_bounce_intensity)}: ${"%.0f%%".format(preferences.bassBounceIntensity * 100)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = preferences.bassBounceIntensity,
                    onValueChange = onSetBassBounceIntensity,
                    valueRange = 0.2f..1.8f,
                    enabled = preferences.richPlayerEnabled,
                )
                Text(
                    text = "${stringResource(R.string.artwork_corner_radius)}: ${preferences.artworkCornerRadiusDp.toInt()} dp",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = preferences.artworkCornerRadiusDp,
                    onValueChange = onSetArtworkCornerRadius,
                    valueRange = 8f..140f,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                SettingSwitchRow(
                    title = stringResource(R.string.vinyl_spin_mode),
                    subtitle = "Spin artwork like a vinyl record while playing",
                    checked = preferences.vinylSpinEnabled,
                    onCheckedChange = onSetVinylSpin,
                    testTag = "switch_vinyl_spin",
                )
            }
        }

        item(key = "theme_section") {
            StudioSectionCard(title = "APPEARANCE & ACCENTS") {
                Text(
                    text = stringResource(R.string.theme_mode),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                SettingSwitchRow(
                    title = stringResource(R.string.pure_black),
                    subtitle = "Pitch black surfaces in Dark mode",
                    checked = preferences.pureBlack,
                    onCheckedChange = onSetPureBlack,
                    testTag = "switch_pure_black",
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SettingSwitchRow(
                        title = stringResource(R.string.dynamic_color),
                        subtitle = "Match system wallpaper palette (Android 12+)",
                        checked = preferences.useDynamicColor,
                        onCheckedChange = onSetDynamicColor,
                        testTag = "switch_dynamic_color",
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                Text(
                    text = stringResource(R.string.accent_preset),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = !preferences.useDynamicColor && preferences.accentPreset == preset
                        Surface(
                            shape = CircleShape,
                            color = preset.seedColor,
                            border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onSetDynamicColor(false)
                                    onSetAccentPreset(preset)
                                }
                                .testTag("accent_swatch_${preset.name}"),
                        ) {
                            if (selected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = preset.label,
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "layout_section") {
            StudioSectionCard(title = "CHROME & LAYOUT") {
                Text(
                    text = stringResource(R.string.miniplayer_style),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniPlayerStyle.entries.forEach { style ->
                        FilterChip(
                            selected = preferences.miniPlayerStyle == style,
                            onClick = { onSetMiniPlayerStyle(style) },
                            label = { Text(style.label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.nav_style),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NavBarStyle.entries.forEach { style ->
                        FilterChip(
                            selected = preferences.navBarStyle == style,
                            onClick = { onSetNavBarStyle(style) },
                            label = { Text(style.label) },
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                SettingSwitchRow(
                    title = "Compact track rows",
                    subtitle = "Fit more songs on screen at once",
                    checked = preferences.compactDensity,
                    onCheckedChange = onSetCompactDensity,
                    testTag = "switch_compact_density",
                )
            }
        }

        item(key = "canvas_card") {
            StudioSectionCard(title = "PLAYER") {
                SettingSwitchRow(
                    title = "Animated canvas",
                    subtitle = "Play a looping video in the player when a canvas source has one for the track",
                    checked = preferences.canvasEnabled,
                    onCheckedChange = onSetCanvasEnabled,
                    testTag = "switch_canvas",
                )
                SettingSwitchRow(
                    title = "Hide explicit songs",
                    subtitle = "Remove songs marked explicit from search and album results",
                    checked = preferences.hideExplicit,
                    onCheckedChange = onSetHideExplicit,
                    testTag = "switch_hide_explicit",
                )
            }
        }

        item(key = "audio_fx_card") {
            StudioSectionCard(title = "AUDIO ENGINE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.action_fx),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Bass ${(preferences.bassBoostStrength * 100).toInt()}% • ${"%.2fx".format(preferences.playbackSpeed)} speed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = { showAudioFx = true }) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tune FX")
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                SettingSwitchRow(
                    title = "Skip silence",
                    subtitle = "Automatically jump over silent parts of a track",
                    checked = preferences.skipSilence,
                    onCheckedChange = onSetSkipSilence,
                    testTag = "switch_skip_silence",
                )
            }
        }

        item(key = "scrobble_card") {
            StudioSectionCard(title = "SCROBBLING") {
                var tokenDraft by remember(preferences.listenBrainzToken) {
                    mutableStateOf(preferences.listenBrainzToken)
                }
                Text(
                    text = "ListenBrainz user token",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Paste the token from listenbrainz.org/settings. Leave empty to turn scrobbling off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tokenDraft,
                    onValueChange = { tokenDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("field_listenbrainz_token"),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onSetListenBrainzToken(tokenDraft) },
                    enabled = tokenDraft.trim() != preferences.listenBrainzToken,
                ) {
                    Text("Save token")
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
                Text(
                    text = "Last.fm",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!lastFmConfigured) {
                    Text(
                        text = "Add LASTFM_API_KEY and LASTFM_SECRET to local.properties and rebuild to enable Last.fm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (preferences.lastFmSessionKey.isNotBlank()) {
                    Text(
                        text = "Scrobbling as ${preferences.lastFmUsername}. Liked songs are loved on Last.fm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onLastFmLogout) { Text("Sign out") }
                } else {
                    var fmUser by remember { mutableStateOf("") }
                    var fmPass by remember { mutableStateOf("") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = fmUser,
                        onValueChange = { fmUser = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("field_lastfm_user"),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = fmPass,
                        onValueChange = { fmPass = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("field_lastfm_pass"),
                    )
                    if (lastFmStatus != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = lastFmStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onLastFmLogin(fmUser, fmPass); fmPass = "" },
                        enabled = fmUser.isNotBlank() && fmPass.isNotBlank(),
                    ) { Text("Sign in") }
                }
            }
        }
    }

    if (showAudioFx) {
        AudioFxBottomSheet(
            preferences = preferences,
            onDismiss = { showAudioFx = false },
            onApply = onApplyAudioFx,
        )
    }
}

@Composable
private fun StudioSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 18.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

package com.metrolist.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.android.data.UserPreferences
import com.metrolist.android.model.AudioFxPreset
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioFxBottomSheet(
    preferences: UserPreferences,
    onDismiss: () -> Unit,
    onApply: (Float, Float, Float) -> Unit,
) {
    var bass by remember(preferences.bassBoostStrength) { mutableFloatStateOf(preferences.bassBoostStrength) }
    var speed by remember(preferences.playbackSpeed) { mutableFloatStateOf(preferences.playbackSpeed) }
    var pitch by remember(preferences.playbackPitch) { mutableFloatStateOf(preferences.playbackPitch) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.action_fx),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.fx_presets),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(AudioFxPreset.entries.size) { index ->
                    val preset = AudioFxPreset.entries[index]
                    val selected = abs(speed - preset.speed) < 0.03f &&
                        abs(bass - preset.bassBoost) < 0.06f
                    FilterChip(
                        selected = selected,
                        onClick = {
                            bass = preset.bassBoost
                            speed = preset.speed
                            pitch = preset.pitch
                            onApply(bass, speed, pitch)
                        },
                        label = { Text(preset.label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "${stringResource(R.string.fx_bass_boost)}: ${(bass * 100).toInt()}%",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = bass,
                onValueChange = {
                    bass = it
                    onApply(bass, speed, pitch)
                },
                valueRange = 0f..1f,
            )

            Text(
                text = "${stringResource(R.string.fx_speed)}: ${"%.2fx".format(speed)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = speed,
                onValueChange = {
                    speed = it
                    onApply(bass, speed, pitch)
                },
                valueRange = 0.6f..1.6f,
            )

            Text(
                text = "${stringResource(R.string.fx_pitch)}: ${"%.2fx".format(pitch)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = pitch,
                onValueChange = {
                    pitch = it
                    onApply(bass, speed, pitch)
                },
                valueRange = 0.75f..1.35f,
            )
        }
    }
}

@Composable
fun SleepTimerDialog(
    remainingMs: Long?,
    onDismiss: () -> Unit,
    onSelectMinutes: (Int?) -> Unit,
) {
    val options = listOf(
        null to stringResource(R.string.sleep_timer_off),
        -1 to "End of track",
        10 to "10 min",
        15 to "15 min",
        30 to "30 min",
        45 to "45 min",
        60 to "60 min",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_timer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                remainingMs?.let {
                    Text(
                        text = "Remaining: ${formatDuration(it)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                options.forEach { (mins, label) ->
                    TextButton(
                        onClick = { onSelectMinutes(mins) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(label, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

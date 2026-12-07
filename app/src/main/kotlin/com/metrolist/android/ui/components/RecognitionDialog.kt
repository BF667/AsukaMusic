package com.metrolist.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.metrolist.android.recognition.RecognitionResult
import com.metrolist.android.recognition.RecognitionStatus

@Composable
fun RecognitionDialog(
    status: RecognitionStatus,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onPlay: (RecognitionResult) -> Unit,
) {
    if (status is RecognitionStatus.Idle) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (status) {
                    is RecognitionStatus.Listening -> "Listening…"
                    is RecognitionStatus.Processing -> "Identifying…"
                    is RecognitionStatus.Success -> "Found it"
                    is RecognitionStatus.NoMatch -> "No match"
                    is RecognitionStatus.Error -> "Couldn't identify"
                    else -> ""
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (status) {
                    is RecognitionStatus.Listening, is RecognitionStatus.Processing -> {
                        CircularProgressIndicator(modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (status is RecognitionStatus.Listening) {
                                "Hold your phone near the music for about 12 seconds."
                            } else {
                                "Matching the recording…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    is RecognitionStatus.Success -> {
                        TrackArtwork(
                            url = status.result.coverArtUrl,
                            contentDescription = status.result.title,
                            size = 120.dp,
                            cornerRadius = 14.dp,
                        )
                        Text(
                            text = status.result.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = listOfNotNull(status.result.artist, status.result.album).joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    is RecognitionStatus.NoMatch -> Text(status.message, textAlign = TextAlign.Center)
                    is RecognitionStatus.Error -> Text(status.message, textAlign = TextAlign.Center)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (status) {
                is RecognitionStatus.Success -> TextButton(onClick = { onPlay(status.result) }) { Text("Play") }
                is RecognitionStatus.NoMatch, is RecognitionStatus.Error -> TextButton(onClick = onRetry) { Text("Try again") }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (status is RecognitionStatus.Success) "Close" else "Cancel")
            }
        },
    )
}

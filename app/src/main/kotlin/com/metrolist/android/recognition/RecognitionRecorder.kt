package com.metrolist.android.recognition

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Records 16 kHz mono 16-bit PCM from the microphone, the format the Shazam signature expects. */
object RecognitionRecorder {
    const val SAMPLE_RATE = 16_000
    const val DURATION_MS = 12_000L

    /** Caller must hold RECORD_AUDIO. Throws [RecognitionUserException] if the mic can't start. */
    @SuppressLint("MissingPermission")
    suspend fun record(durationMs: Long = DURATION_MS): ByteArray = withContext(Dispatchers.IO) {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) throw RecognitionUserException("Microphone is not available")
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, SAMPLE_RATE),
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw RecognitionUserException("Microphone is not available")
        }
        val totalBytes = (SAMPLE_RATE * 2L * durationMs / 1000L).toInt()
        val out = ByteArray(totalBytes)
        try {
            recorder.startRecording()
            var filled = 0
            while (filled < totalBytes) {
                coroutineContext.ensureActive()
                val read = recorder.read(out, filled, minOf(4096, totalBytes - filled))
                if (read <= 0) throw RecognitionUserException("Microphone stopped unexpectedly")
                filled += read
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        out
    }
}

package com.metrolist.android.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
class BassReactiveAudioProcessor : BaseAudioProcessor() {

    private val _bassEnergy = MutableStateFlow(0f)
    val bassEnergy: StateFlow<Float> = _bassEnergy.asStateFlow()

    private val _beatPulse = MutableStateFlow(0f)
    val beatPulse: StateFlow<Float> = _beatPulse.asStateFlow()

    private val _spectrumBands = MutableStateFlow(List(16) { 0f })
    val spectrumBands: StateFlow<List<Float>> = _spectrumBands.asStateFlow()

    @Volatile
    var bassBoostStrength: Float = 0.15f

    private var sampleRate = 44100
    private var channelCount = 2

    // 1st-order low-pass filter state per channel (~140 Hz bass isolation)
    private var lpAlpha = 0.02f
    private var lpState = FloatArray(8)

    // Envelope & beat tracking
    private var smoothedBass = 0f
    private var runningAvgBass = 0.05f
    private var currentBeatPulse = 0f

    // 16-band visualizer accumulators
    private val bandAccum = FloatArray(16)
    private val bandPrev = FloatArray(16)
    private val bandSmoothed = FloatArray(16)
    private var sampleCounter = 0

    // Precomputed Goertzel-like bandpass coefficients for 16 musical bands
    private val bandFreqs = floatArrayOf(
        45f, 70f, 100f, 140f, 200f, 300f, 450f, 650f,
        950f, 1400f, 2000f, 2900f, 4200f, 6000f, 8500f, 12000f,
    )
    private var goertzelCoeff = FloatArray(16)
    private var gS1 = FloatArray(16)
    private var gS2 = FloatArray(16)
    private var windowCount = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channelCount = inputAudioFormat.channelCount.coerceIn(1, 8)
        lpState = FloatArray(channelCount)

        val cutoffHz = 145f
        val rc = 1.0f / (2.0f * PI.toFloat() * cutoffHz)
        val dt = 1.0f / sampleRate
        lpAlpha = (dt / (rc + dt)).coerceIn(0.001f, 0.5f)

        for (i in bandFreqs.indices) {
            val w = 2.0 * PI * (bandFreqs[i].coerceAtMost(sampleRate * 0.45f) / sampleRate.toDouble())
            goertzelCoeff[i] = (2.0 * cos(w)).toFloat()
        }
        gS1.fill(0f)
        gS2.fill(0f)
        windowCount = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val out = replaceOutputBuffer(remaining)
        val boost = bassBoostStrength.coerceIn(0f, 1f)
        val bytesPerFrame = 2 * channelCount
        val frameCount = remaining / bytesPerFrame

        var frameBassSumSq = 0f
        val analysisStep = (sampleRate / 22050).coerceAtLeast(1)

        var frame = 0
        while (frame < frameCount) {
            var monoSample = 0f
            var monoBass = 0f
            for (ch in 0 until channelCount) {
                val raw = inputBuffer.short
                val norm = raw / 32768f
                val lp = lpState[ch] + lpAlpha * (norm - lpState[ch])
                lpState[ch] = lp

                monoSample += norm
                monoBass += lp

                val boosted = if (boost > 0.01f) {
                    val gain = boost * 1.15f
                    val mixed = norm + lp * gain
                    // Soft-clip to prevent harsh digital distortion
                    (mixed / (1f + 0.18f * abs(mixed))).coerceIn(-1f, 1f)
                } else {
                    norm
                }
                out.putShort((boosted * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            }

            monoSample /= channelCount
            monoBass /= channelCount
            frameBassSumSq += monoBass * monoBass

            if (sampleCounter % analysisStep == 0) {
                for (b in 0 until 16) {
                    val s0 = monoSample + goertzelCoeff[b] * gS1[b] - gS2[b]
                    gS2[b] = gS1[b]
                    gS1[b] = s0
                }
                windowCount++
                if (windowCount >= 256) {
                    val invN = 1f / windowCount
                    for (b in 0 until 16) {
                        val c = goertzelCoeff[b]
                        val p = gS1[b] * gS1[b] + gS2[b] * gS2[b] - c * gS1[b] * gS2[b]
                        val mag = sqrt(p.coerceAtLeast(0f)) * invN * 4.5f
                        val clamped = mag.coerceIn(0f, 1f)
                        bandAccum[b] = bandSmoothed[b] * 0.55f + clamped * 0.45f
                        bandSmoothed[b] = bandAccum[b]
                        gS1[b] = 0f
                        gS2[b] = 0f
                    }
                    windowCount = 0
                    _spectrumBands.value = bandAccum.toList()
                }
            }
            sampleCounter++
            frame++
        }

        if (frameCount > 0) {
            val rmsBass = sqrt(frameBassSumSq / frameCount)
            val normalizedBass = (rmsBass * 4.2f).coerceIn(0f, 1f)

            val attack = 0.65f
            val release = 0.14f
            val coeff = if (normalizedBass > smoothedBass) attack else release
            smoothedBass += coeff * (normalizedBass - smoothedBass)

            // Beat onset detection: trigger pulse when bass jumps cleanly above moving baseline
            runningAvgBass = runningAvgBass * 0.94f + smoothedBass * 0.06f
            val delta = smoothedBass - runningAvgBass
            if (delta > 0.075f && smoothedBass > 0.18f) {
                currentBeatPulse = (0.55f + delta * 2.2f).coerceIn(0f, 1f)
            } else {
                currentBeatPulse *= exp(-frameCount / (sampleRate * 0.12f))
            }

            _bassEnergy.value = smoothedBass
            _beatPulse.value = currentBeatPulse.coerceIn(0f, 1f)
        }

        // Copy any trailing partial frame if present
        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }

    override fun onFlush() {
        lpState.fill(0f)
        gS1.fill(0f)
        gS2.fill(0f)
        windowCount = 0
        smoothedBass = 0f
        currentBeatPulse = 0f
        _bassEnergy.value = 0f
        _beatPulse.value = 0f
        _spectrumBands.value = List(16) { 0f }
    }

    override fun onReset() {
        onFlush()
    }

    fun resetVisualizer() {
        _bassEnergy.value = 0f
        _beatPulse.value = 0f
        _spectrumBands.value = List(16) { 0f }
    }
}

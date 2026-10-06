package com.joel.wjol

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Global toggles. @Volatile because the audio pipeline runs on its own
// thread - Compose flips these from the UI thread, DSP reads them per buffer.
// ---------------------------------------------------------------------------
object RadioEffects {
    @Volatile var staticEnabled: Boolean = true
    @Volatile var loFiEnabled: Boolean = true

    private const val PREFS = "wjol_prefs"
    private const val KEY_STATIC = "fx_static"
    private const val KEY_LOFI = "fx_lofi"

    fun loadFromPrefs(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        staticEnabled = p.getBoolean(KEY_STATIC, true)
        loFiEnabled = p.getBoolean(KEY_LOFI, true)
    }

    fun setStatic(context: Context, enabled: Boolean) {
        staticEnabled = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_STATIC, enabled).apply()
    }

    fun setLoFi(context: Context, enabled: Boolean) {
        loFiEnabled = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_LOFI, enabled).apply()
    }
}

// ---------------------------------------------------------------------------
// Static interference: random white-noise bursts mixed over the signal.
// The scheduler runs on its own sample-clock and is never reset by onFlush,
// so it keeps firing across station changes - "even if the channel is
// skipped" per spec. Bypasses to a raw copy when disabled, so toggling is
// effectively instant (next audio buffer, a few ms).
// ---------------------------------------------------------------------------
class StaticAudioProcessor : BaseAudioProcessor() {

    private var sampleRateHz = 0
    private var samplesUntilNextBurst = -1L
    private var samplesRemainingInBurst = 0L
    private val random = Random(System.nanoTime())

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRateHz = inputAudioFormat.sampleRate
        if (samplesUntilNextBurst < 0) scheduleNextBurst()
        return inputAudioFormat
    }

    private fun scheduleNextBurst() {
        val seconds = 20.0 + random.nextDouble() * 70.0 // 20-90s
        samplesUntilNextBurst = (seconds * sampleRateHz).toLong()
    }

    private fun nextBurstLength(): Long {
        val seconds = 0.3 + random.nextDouble() * 2.2 // 0.3-2.5s
        return (seconds * sampleRateHz).toLong()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        if (!RadioEffects.staticEnabled) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        // Process per 16-bit sample regardless of channel count - burst state
        // just needs to tick down once per PCM frame's worth of samples.
        while (inputBuffer.remaining() >= 2) {
            if (samplesRemainingInBurst <= 0 && samplesUntilNextBurst <= 0) {
                samplesRemainingInBurst = nextBurstLength()
            }
            val sample = inputBuffer.short
            val out: Short = if (samplesRemainingInBurst > 0) {
                val noise = (random.nextInt(65536) - 32768)
                val mixed = (sample * 0.30 + noise * 0.70).toInt()
                mixed.coerceIn(-32768, 32767).toShort()
            } else {
                sample
            }
            outputBuffer.putShort(out)

            if (samplesRemainingInBurst > 0) {
                samplesRemainingInBurst--
                if (samplesRemainingInBurst <= 0) scheduleNextBurst()
            } else {
                samplesUntilNextBurst--
            }
        }
        // Odd trailing byte (shouldn't normally happen with 16-bit PCM, but be safe).
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onFlush() {
        // Deliberately NOT resetting the scheduler here - flush fires on every
        // station change, and static should keep running on its own clock.
    }

    override fun onReset() {
        samplesUntilNextBurst = -1
        samplesRemainingInBurst = 0
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Lo-fi radio tone: bandpass (300Hz-3.4kHz, old-speaker/AM range) + bit
// crush + light drive. Bypasses to a raw copy when disabled.
// ---------------------------------------------------------------------------
class LoFiAudioProcessor : BaseAudioProcessor() {

    private var channelCount = 0
    private lateinit var hpPrevIn: DoubleArray
    private lateinit var hpPrevOut: DoubleArray
    private lateinit var lpPrevOut: DoubleArray
    private var hpCoeff = 0.0
    private var lpCoeff = 0.0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount
        hpPrevIn = DoubleArray(channelCount)
        hpPrevOut = DoubleArray(channelCount)
        lpPrevOut = DoubleArray(channelCount)

        val dt = 1.0 / inputAudioFormat.sampleRate
        val rcHigh = 1.0 / (2 * Math.PI * 300.0)   // high-pass cutoff
        hpCoeff = rcHigh / (rcHigh + dt)
        val rcLow = 1.0 / (2 * Math.PI * 3400.0)   // low-pass cutoff
        lpCoeff = dt / (rcLow + dt)

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        if (!RadioEffects.loFiEnabled) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        var channel = 0
        while (inputBuffer.remaining() >= 2) {
            val sample = inputBuffer.short.toDouble()

            val hpOut = hpCoeff * (hpPrevOut[channel] + sample - hpPrevIn[channel])
            hpPrevIn[channel] = sample
            hpPrevOut[channel] = hpOut

            val lpOut = lpPrevOut[channel] + lpCoeff * (hpOut - lpPrevOut[channel])
            lpPrevOut[channel] = lpOut

            val crushed = Math.round(lpOut / 384.0) * 384.0  // bit-crush step
            val driven = (crushed * 1.15).coerceIn(-32768.0, 32767.0)

            outputBuffer.putShort(driven.toInt().toShort())
            channel = (channel + 1) % channelCount
        }
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onReset() {
        if (::hpPrevIn.isInitialized) {
            hpPrevIn.fill(0.0); hpPrevOut.fill(0.0); lpPrevOut.fill(0.0)
        }
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Wires the two processors into ExoPlayer's audio pipeline.
// ---------------------------------------------------------------------------
class EffectsRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(
            StaticAudioProcessor(),
            LoFiAudioProcessor()
        )
        return DefaultAudioSink.Builder(context)
            .setAudioProcessorChain(chain)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }
}

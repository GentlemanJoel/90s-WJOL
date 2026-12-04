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
// Global effect settings. @Volatile because the audio pipeline runs on its
// own thread - Compose flips these from the UI thread, DSP reads them per
// buffer, so changes land within a few ms without needing a restart.
// ---------------------------------------------------------------------------
object RadioEffects {
    @Volatile var staticEnabled: Boolean = true
    @Volatile var loFiEnabled: Boolean = true

    // 0f..1f dry/wet blend for the lo-fi filter.
    @Volatile var loFiIntensity: Float = 0.7f

    // 0f..1f - how loud the noise burst is mixed in (additive overlay, so
    // the song stays audible underneath even at high settings).
    @Volatile var staticVolume: Float = 0.3f

    // 0f..1f - how often bursts fire. 0 = rare (~every 3 min), 1 = frequent (~every 8s).
    @Volatile var staticFrequency: Float = 0.3f

    @Volatile var staticMinDurationSec: Float = 0.3f
    @Volatile var staticMaxDurationSec: Float = 2.5f

    // Commercials: 0f..0.5f chance to interject after a song ends, up to
    // maxConsecutive in a row, played back at commercialVolume (independent
    // of song volume, which is always 1.0).
    @Volatile var commercialFrequency: Float = 0.15f
    @Volatile var commercialMaxConsecutive: Int = 1
    @Volatile var commercialVolume: Float = 1.0f

    private const val PREFS = "wjol_prefs"
    private const val KEY_STATIC = "fx_static"
    private const val KEY_LOFI = "fx_lofi"
    private const val KEY_LOFI_INTENSITY = "fx_lofi_intensity"
    private const val KEY_STATIC_VOLUME = "fx_static_volume"
    private const val KEY_STATIC_FREQ = "fx_static_freq"
    private const val KEY_STATIC_MIN_DUR = "fx_static_min_dur"
    private const val KEY_STATIC_MAX_DUR = "fx_static_max_dur"
    private const val KEY_COMM_FREQ = "fx_comm_freq"
    private const val KEY_COMM_MAX_CONSEC = "fx_comm_max_consec"
    private const val KEY_COMM_VOLUME = "fx_comm_volume"

    fun loadFromPrefs(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        staticEnabled = p.getBoolean(KEY_STATIC, true)
        loFiEnabled = p.getBoolean(KEY_LOFI, true)
        loFiIntensity = p.getFloat(KEY_LOFI_INTENSITY, 0.7f)
        staticVolume = p.getFloat(KEY_STATIC_VOLUME, 0.3f)
        staticFrequency = p.getFloat(KEY_STATIC_FREQ, 0.3f)
        staticMinDurationSec = p.getFloat(KEY_STATIC_MIN_DUR, 0.3f)
        staticMaxDurationSec = p.getFloat(KEY_STATIC_MAX_DUR, 2.5f)
        commercialFrequency = p.getFloat(KEY_COMM_FREQ, 0.15f)
        commercialMaxConsecutive = p.getInt(KEY_COMM_MAX_CONSEC, 1)
        commercialVolume = p.getFloat(KEY_COMM_VOLUME, 1.0f)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called on the main thread when Static or Lo-Fi is switched on/off (keeps Android Auto's buttons in sync). */
    @Volatile var onTogglesChanged: (() -> Unit)? = null

    fun setStatic(context: Context, v: Boolean) {
        staticEnabled = v
        prefs(context).edit().putBoolean(KEY_STATIC, v).apply()
        onTogglesChanged?.invoke()
    }

    fun setLoFi(context: Context, v: Boolean) {
        loFiEnabled = v
        prefs(context).edit().putBoolean(KEY_LOFI, v).apply()
        onTogglesChanged?.invoke()
    }
    fun setLoFiIntensity(context: Context, v: Float) { loFiIntensity = v; prefs(context).edit().putFloat(KEY_LOFI_INTENSITY, v).apply() }
    fun setStaticVolume(context: Context, v: Float) { staticVolume = v; prefs(context).edit().putFloat(KEY_STATIC_VOLUME, v).apply() }
    fun setStaticFrequency(context: Context, v: Float) { staticFrequency = v; prefs(context).edit().putFloat(KEY_STATIC_FREQ, v).apply() }
    fun setStaticMinDuration(context: Context, v: Float) { staticMinDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MIN_DUR, v).apply() }
    fun setStaticMaxDuration(context: Context, v: Float) { staticMaxDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MAX_DUR, v).apply() }
    fun setCommercialFrequency(context: Context, v: Float) { commercialFrequency = v; prefs(context).edit().putFloat(KEY_COMM_FREQ, v).apply() }
    fun setCommercialMaxConsecutive(context: Context, v: Int) { commercialMaxConsecutive = v; prefs(context).edit().putInt(KEY_COMM_MAX_CONSEC, v).apply() }
    fun setCommercialVolume(context: Context, v: Float) { commercialVolume = v; prefs(context).edit().putFloat(KEY_COMM_VOLUME, v).apply() }
}

// ---------------------------------------------------------------------------
// Static interference: random noise bursts ADDED ON TOP of the signal (not
// a crossfade replace) so the song stays audible underneath, loudness set
// by staticVolume. Scheduler runs on its own sample-clock, never reset by
// onFlush, so it keeps firing across station changes. Bypasses to a raw
// copy when disabled - toggling is effectively instant.
// ---------------------------------------------------------------------------
class StaticAudioProcessor : BaseAudioProcessor() {

    private var sampleRateHz = 0
    private var samplesUntilNextBurst = -1L
    private var samplesRemainingInBurst = 0L
    private var currentBurstLength = 0L
    private var noiseLpState = 0.0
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
        val freq = RadioEffects.staticFrequency.coerceIn(0f, 1f)
        val minIntervalSec = 8.0
        val maxIntervalSec = 180.0
        val baseInterval = maxIntervalSec - freq * (maxIntervalSec - minIntervalSec)
        val jitter = 0.7 + random.nextDouble() * 0.6 // +/-30% jitter so it's not metronomic
        val seconds = (baseInterval * jitter).coerceAtLeast(2.0)
        samplesUntilNextBurst = (seconds * sampleRateHz).toLong()
    }

    private fun nextBurstLength(): Long {
        val minSec = RadioEffects.staticMinDurationSec.coerceAtLeast(0.05f)
        val maxSec = RadioEffects.staticMaxDurationSec.coerceAtLeast(minSec)
        val seconds = minSec + random.nextDouble() * (maxSec - minSec)
        return (seconds * sampleRateHz).toLong().coerceAtLeast(1)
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

        val volume = RadioEffects.staticVolume.coerceIn(0f, 1f)
        // ~20ms fade in/out so bursts don't click/pop at the edges, and a
        // light low-pass so the noise reads as hiss rather than harsh
        // full-spectrum static.
        val fadeSamples = (0.02 * sampleRateHz).toLong().coerceAtLeast(1)
        val lpCoeff = 0.35

        while (inputBuffer.remaining() >= 2) {
            if (samplesRemainingInBurst <= 0 && samplesUntilNextBurst <= 0) {
                currentBurstLength = nextBurstLength()
                samplesRemainingInBurst = currentBurstLength
            }
            val sample = inputBuffer.short
            val out: Short = if (samplesRemainingInBurst > 0 && volume > 0f) {
                val rawNoise = (random.nextInt(65536) - 32768).toDouble()
                noiseLpState += (rawNoise - noiseLpState) * lpCoeff

                val elapsed = currentBurstLength - samplesRemainingInBurst
                val fadeIn = (elapsed.toDouble() / fadeSamples).coerceIn(0.0, 1.0)
                val fadeOut = (samplesRemainingInBurst.toDouble() / fadeSamples).coerceIn(0.0, 1.0)
                val envelope = minOf(fadeIn, fadeOut)

                val noise = (noiseLpState * volume * envelope).toInt()
                (sample + noise).coerceIn(-32768, 32767).toShort()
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
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onFlush() {
        // Deliberately NOT resetting the scheduler - flush fires on every
        // station change, and static should keep running on its own clock.
    }

    override fun onReset() {
        samplesUntilNextBurst = -1
        samplesRemainingInBurst = 0
        currentBurstLength = 0
        noiseLpState = 0.0
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Lo-fi radio tone: bandpass (300Hz-3.4kHz) + bit crush + light drive,
// dry/wet blended by loFiIntensity so the effect strength is adjustable
// rather than all-or-nothing.
// ---------------------------------------------------------------------------
class LoFiAudioProcessor : BaseAudioProcessor() {

    private var channelCount = 0
    private var sampleRateHz = 0
    private lateinit var hpPrevIn: DoubleArray
    private lateinit var hpPrevOut: DoubleArray
    private lateinit var lpPrevOut: DoubleArray
    private lateinit var holdValue: DoubleArray
    private lateinit var holdCounter: IntArray

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount
        sampleRateHz = inputAudioFormat.sampleRate
        hpPrevIn = DoubleArray(channelCount)
        hpPrevOut = DoubleArray(channelCount)
        lpPrevOut = DoubleArray(channelCount)
        holdValue = DoubleArray(channelCount)
        holdCounter = IntArray(channelCount)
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

        val wet = RadioEffects.loFiIntensity.coerceIn(0f, 1f).toDouble()
        val dt = 1.0 / sampleRateHz

        // Band narrows as intensity rises - a worse and worse "radio speaker".
        val highCutoff = 300.0 + wet * 500.0
        val lowCutoff = 3400.0 - wet * 1500.0
        val rcHigh = 1.0 / (2 * Math.PI * highCutoff)
        val hpCoeff = rcHigh / (rcHigh + dt)
        val rcLow = 1.0 / (2 * Math.PI * lowCutoff)
        val lpCoeff = dt / (rcLow + dt)

        // Bit-depth crush, sample-and-hold downsample, and tanh soft-clip drive -
        // all scale with intensity so the slider has real range from "barely
        // there" to "crushed AM speaker".
        val crushStep = 24.0 + wet * 1800.0
        val holdSamples = 1 + (wet * 3.0).toInt() // 1..4
        val drive = 1.0 + wet * 3.5

        var channel = 0
        while (inputBuffer.remaining() >= 2) {
            val sample = inputBuffer.short.toDouble()

            val hpOut = hpCoeff * (hpPrevOut[channel] + sample - hpPrevIn[channel])
            hpPrevIn[channel] = sample
            hpPrevOut[channel] = hpOut

            val lpOut = lpPrevOut[channel] + lpCoeff * (hpOut - lpPrevOut[channel])
            lpPrevOut[channel] = lpOut

            val crushed = Math.round(lpOut / crushStep) * crushStep
            val driven = Math.tanh((crushed / 32768.0) * drive) * 32768.0

            if (holdCounter[channel] <= 0) {
                holdValue[channel] = driven
                holdCounter[channel] = holdSamples
            }
            holdCounter[channel]--

            val processed = holdValue[channel].coerceIn(-32768.0, 32767.0)
            val blended = (sample * (1.0 - wet) + processed * wet).coerceIn(-32768.0, 32767.0)

            outputBuffer.putShort(blended.toInt().toShort())
            channel = (channel + 1) % channelCount
        }
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onReset() {
        if (::hpPrevIn.isInitialized) {
            hpPrevIn.fill(0.0); hpPrevOut.fill(0.0); lpPrevOut.fill(0.0)
            holdValue.fill(0.0); holdCounter.fill(0)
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

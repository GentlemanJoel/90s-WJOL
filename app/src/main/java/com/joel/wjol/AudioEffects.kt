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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Global effect settings. @Volatile because the audio pipeline runs on its
// own thread - Compose flips these from the UI thread, DSP reads them per
// buffer, so changes land within a few ms without needing a restart.
// ---------------------------------------------------------------------------
object RadioEffects {
    @Volatile var staticEnabled: Boolean = true
    @Volatile var loFiEnabled: Boolean = true
    @Volatile var commercialsEnabled: Boolean = true
    @Volatile var toneEnabled: Boolean = false

    // 0f..1f dry/wet blend for the lo-fi filter. The general setting: stations
    // that have been given their own value below ignore it.
    @Volatile var loFiIntensity: Float = 0.7f

    // Per-station lo-fi. A station with `custom` set uses its own intensity;
    // the rest follow the general slider. Plain arrays rather than volatiles:
    // a float or boolean element write is atomic here, and the worst case is
    // the DSP reading a one-buffer-old intensity, which is inaudible.
    val loFiStationIntensity = FloatArray(STATIONS.size) { 0.7f }
    val loFiStationCustom = BooleanArray(STATIONS.size) { false }

    /** Which station's audio is in the pipeline, so the DSP can pick its setting. */
    @Volatile var currentStation: Int = 0

    fun effectiveLoFiIntensity(): Float {
        val i = currentStation
        return if (i >= 0 && i < loFiStationCustom.size && loFiStationCustom[i]) {
            loFiStationIntensity[i]
        } else {
            loFiIntensity
        }
    }

    /** True while every station carries its own setting - the general slider then does nothing. */
    fun allStationsCustom(): Boolean = loFiStationCustom.all { it }

    // 0f..1f - how loud the noise burst is mixed in (additive overlay, so
    // the song stays audible underneath even at high settings).
    @Volatile var staticVolume: Float = 0.3f

    /**
     * Set while the Static volume slider is being dragged in Setup. Hiss then
     * plays continuously instead of waiting for its next scheduled burst, so
     * the level can be heard against the song that's playing.
     */
    @Volatile var staticPreview: Boolean = false

    // Static is scheduled by count, not by probability: somewhere between these
    // two many bursts land in every five minutes of playback, at random points.
    // "At least once, no more than three times" reads more usefully than a
    // percentage when you're deciding how beaten-up the signal should sound.
    @Volatile var staticMinPer5Min: Int = 1
    @Volatile var staticMaxPer5Min: Int = 3

    @Volatile var staticMinDurationSec: Float = 0.3f
    @Volatile var staticMaxDurationSec: Float = 2.5f

    // Commercials: a break lands after a run of songs somewhere between these
    // two, then the count restarts. Up to maxConsecutive spots play per break.
    @Volatile var commercialMinSongs: Int = 3
    @Volatile var commercialMaxSongs: Int = 6
    @Volatile var commercialMaxConsecutive: Int = 1

    /**
     * Commercials are louder than songs, the way they always were on real radio.
     * The player cannot go above 1.0, so the gap is made by sitting songs a
     * little below full scale and letting ads have all of it.
     */
    const val SONG_VOLUME = 0.82f
    const val COMMERCIAL_VOLUME = 1.0f

    // Tone: shelf trims applied last in the chain, after static and lo-fi, so
    // they shape everything the car hears. Bass cut is the point of them - a
    // car's own speakers add far more low end than a 90s dash radio had.
    @Volatile var bassDb: Float = 0f
    @Volatile var trebleDb: Float = 0f

    private const val PREFS = "wjol_prefs"
    private const val KEY_STATIC = "fx_static"
    private const val KEY_LOFI = "fx_lofi"
    private const val KEY_COMMERCIALS = "fx_commercials"
    private const val KEY_TONE = "fx_tone"
    private const val KEY_LOFI_INTENSITY = "fx_lofi_intensity"
    private const val KEY_LOFI_STATION_INTENSITY = "fx_lofi_st_i_"
    private const val KEY_LOFI_STATION_CUSTOM = "fx_lofi_st_c_"
    private const val KEY_STATIC_VOLUME = "fx_static_volume"
    private const val KEY_STATIC_MIN_PER_5 = "fx_static_min_per5"
    private const val KEY_STATIC_MAX_PER_5 = "fx_static_max_per5"
    private const val KEY_STATIC_MIN_DUR = "fx_static_min_dur"
    private const val KEY_STATIC_MAX_DUR = "fx_static_max_dur"
    private const val KEY_COMM_MIN_SONGS = "fx_comm_min_songs"
    private const val KEY_COMM_MAX_SONGS = "fx_comm_max_songs"
    private const val KEY_COMM_MAX_CONSEC = "fx_comm_max_consec"
    private const val KEY_BASS_DB = "fx_bass_db"
    private const val KEY_TREBLE_DB = "fx_treble_db"

    fun loadFromPrefs(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        staticEnabled = p.getBoolean(KEY_STATIC, true)
        loFiEnabled = p.getBoolean(KEY_LOFI, true)
        commercialsEnabled = p.getBoolean(KEY_COMMERCIALS, true)
        toneEnabled = p.getBoolean(KEY_TONE, false)
        loFiIntensity = p.getFloat(KEY_LOFI_INTENSITY, 0.7f)
        for (i in loFiStationIntensity.indices) {
            loFiStationIntensity[i] = p.getFloat("$KEY_LOFI_STATION_INTENSITY$i", loFiIntensity)
            loFiStationCustom[i] = p.getBoolean("$KEY_LOFI_STATION_CUSTOM$i", false)
        }
        staticVolume = p.getFloat(KEY_STATIC_VOLUME, 0.3f)
        staticMinPer5Min = p.getInt(KEY_STATIC_MIN_PER_5, 1)
        staticMaxPer5Min = p.getInt(KEY_STATIC_MAX_PER_5, 3)
        staticMinDurationSec = p.getFloat(KEY_STATIC_MIN_DUR, 0.3f)
        staticMaxDurationSec = p.getFloat(KEY_STATIC_MAX_DUR, 2.5f)
        commercialMinSongs = p.getInt(KEY_COMM_MIN_SONGS, 3)
        commercialMaxSongs = p.getInt(KEY_COMM_MAX_SONGS, 6)
        commercialMaxConsecutive = p.getInt(KEY_COMM_MAX_CONSEC, 1)
        bassDb = p.getFloat(KEY_BASS_DB, 0f)
        trebleDb = p.getFloat(KEY_TREBLE_DB, 0f)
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

    fun setCommercials(context: Context, v: Boolean) {
        commercialsEnabled = v
        prefs(context).edit().putBoolean(KEY_COMMERCIALS, v).apply()
    }

    fun setTone(context: Context, v: Boolean) {
        toneEnabled = v
        prefs(context).edit().putBoolean(KEY_TONE, v).apply()
    }

    fun setLoFiIntensity(context: Context, v: Float) { loFiIntensity = v; prefs(context).edit().putFloat(KEY_LOFI_INTENSITY, v).apply() }

    fun setLoFiStationIntensity(context: Context, station: Int, v: Float) {
        if (station !in loFiStationIntensity.indices) return
        loFiStationIntensity[station] = v
        prefs(context).edit().putFloat("$KEY_LOFI_STATION_INTENSITY$station", v).apply()
    }

    fun setLoFiStationCustom(context: Context, station: Int, v: Boolean) {
        if (station !in loFiStationCustom.indices) return
        loFiStationCustom[station] = v
        prefs(context).edit().putBoolean("$KEY_LOFI_STATION_CUSTOM$station", v).apply()
    }

    fun setStaticVolume(context: Context, v: Float) { staticVolume = v; prefs(context).edit().putFloat(KEY_STATIC_VOLUME, v).apply() }
    fun setStaticMinPer5Min(context: Context, v: Int) { staticMinPer5Min = v; prefs(context).edit().putInt(KEY_STATIC_MIN_PER_5, v).apply() }
    fun setStaticMaxPer5Min(context: Context, v: Int) { staticMaxPer5Min = v; prefs(context).edit().putInt(KEY_STATIC_MAX_PER_5, v).apply() }
    fun setStaticMinDuration(context: Context, v: Float) { staticMinDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MIN_DUR, v).apply() }
    fun setStaticMaxDuration(context: Context, v: Float) { staticMaxDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MAX_DUR, v).apply() }
    fun setCommercialMinSongs(context: Context, v: Int) { commercialMinSongs = v; prefs(context).edit().putInt(KEY_COMM_MIN_SONGS, v).apply() }
    fun setCommercialMaxSongs(context: Context, v: Int) { commercialMaxSongs = v; prefs(context).edit().putInt(KEY_COMM_MAX_SONGS, v).apply() }
    fun setCommercialMaxConsecutive(context: Context, v: Int) { commercialMaxConsecutive = v; prefs(context).edit().putInt(KEY_COMM_MAX_CONSEC, v).apply() }
    fun setBassDb(context: Context, v: Float) { bassDb = v; prefs(context).edit().putFloat(KEY_BASS_DB, v).apply() }
    fun setTrebleDb(context: Context, v: Float) { trebleDb = v; prefs(context).edit().putFloat(KEY_TREBLE_DB, v).apply() }
}

// ---------------------------------------------------------------------------
// Static interference: random noise bursts ADDED ON TOP of the signal (not
// a crossfade replace) so the song stays audible underneath, loudness set
// by staticVolume.
//
// Scheduling works in five-minute windows. At the start of each window the
// processor draws how many bursts it will play (between staticMinPer5Min and
// staticMaxPer5Min) and scatters them at random points inside it. That makes
// the setting mean exactly what it says on the slider, which a probability
// roll never quite did. The window clock is never reset by onFlush, so it
// keeps running across station changes.
// ---------------------------------------------------------------------------
class StaticAudioProcessor : BaseAudioProcessor() {

    private companion object {
        const val WINDOW_SECONDS = 300.0
        const val MAX_BURSTS_PER_WINDOW = 12
    }

    private var sampleRateHz = 0
    private var channelCount = 1

    // Everything below counts SHORTS (one sample per channel), which is what
    // the buffer loop walks - frames would need a divide in the inner loop.
    private var windowLengthShorts = 0L
    private var shortsIntoWindow = 0L
    private val burstOffsets = LongArray(MAX_BURSTS_PER_WINDOW)
    private var burstCount = 0
    private var nextBurstIndex = 0

    private var shortsRemainingInBurst = 0L
    private var currentBurstLength = 0L
    private var noiseLpState = 0.0
    private val random = Random(System.nanoTime())

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRateHz = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        windowLengthShorts = (WINDOW_SECONDS * sampleRateHz * channelCount).toLong()
        planWindow()
        return inputAudioFormat
    }

    /** Draws this window's burst count and scatters them through it. */
    private fun planWindow() {
        val lo = RadioEffects.staticMinPer5Min.coerceIn(0, MAX_BURSTS_PER_WINDOW)
        val hi = RadioEffects.staticMaxPer5Min.coerceIn(lo, MAX_BURSTS_PER_WINDOW)
        burstCount = if (hi <= lo) lo else lo + random.nextInt(hi - lo + 1)
        for (i in 0 until burstCount) {
            burstOffsets[i] = (random.nextDouble() * windowLengthShorts).toLong()
        }
        // Insertion sort - at most twelve entries, once every five minutes.
        for (i in 1 until burstCount) {
            val v = burstOffsets[i]
            var j = i - 1
            while (j >= 0 && burstOffsets[j] > v) {
                burstOffsets[j + 1] = burstOffsets[j]
                j--
            }
            burstOffsets[j + 1] = v
        }
        nextBurstIndex = 0
        shortsIntoWindow = 0
    }

    private fun nextBurstLength(): Long {
        val minSec = RadioEffects.staticMinDurationSec.coerceAtLeast(0.05f)
        val maxSec = RadioEffects.staticMaxDurationSec.coerceAtLeast(minSec)
        val seconds = minSec + random.nextDouble() * (maxSec - minSec)
        return (seconds * sampleRateHz * channelCount).toLong().coerceAtLeast(1)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        val preview = RadioEffects.staticPreview
        if (!RadioEffects.staticEnabled && !preview) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val volume = RadioEffects.staticVolume.coerceIn(0f, 1f)
        // ~20ms fade in/out so bursts don't click/pop at the edges, and a
        // light low-pass so the noise reads as hiss rather than harsh
        // full-spectrum static.
        val fadeShorts = (0.02 * sampleRateHz * channelCount).toLong().coerceAtLeast(1)
        val lpCoeff = 0.35

        while (inputBuffer.remaining() >= 2) {
            shortsIntoWindow++
            if (windowLengthShorts > 0 && shortsIntoWindow >= windowLengthShorts) planWindow()

            if (shortsRemainingInBurst <= 0 &&
                nextBurstIndex < burstCount &&
                shortsIntoWindow >= burstOffsets[nextBurstIndex]
            ) {
                nextBurstIndex++
                currentBurstLength = nextBurstLength()
                shortsRemainingInBurst = currentBurstLength
            }

            val sample = inputBuffer.short
            val hissing = preview || shortsRemainingInBurst > 0
            val out: Short = if (hissing && volume > 0f) {
                val rawNoise = (random.nextInt(65536) - 32768).toDouble()
                noiseLpState += (rawNoise - noiseLpState) * lpCoeff

                // While previewing the level, hiss runs flat out with no
                // envelope - the point is to hear the setting, not a burst.
                val envelope = if (preview) {
                    1.0
                } else {
                    val elapsed = currentBurstLength - shortsRemainingInBurst
                    val fadeIn = (elapsed.toDouble() / fadeShorts).coerceIn(0.0, 1.0)
                    val fadeOut = (shortsRemainingInBurst.toDouble() / fadeShorts).coerceIn(0.0, 1.0)
                    minOf(fadeIn, fadeOut)
                }

                val noise = (noiseLpState * volume * envelope).toInt()
                (sample + noise).coerceIn(-32768, 32767).toShort()
            } else {
                sample
            }
            outputBuffer.putShort(out)

            if (shortsRemainingInBurst > 0) shortsRemainingInBurst--
        }
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onFlush() {
        // Deliberately NOT resetting the window clock - flush fires on every
        // station change, and static should keep running on its own clock.
    }

    override fun onReset() {
        shortsIntoWindow = 0
        shortsRemainingInBurst = 0
        currentBurstLength = 0
        burstCount = 0
        nextBurstIndex = 0
        noiseLpState = 0.0
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Lo-fi radio tone: bandpass (300Hz-3.4kHz) + bit crush + light drive,
// dry/wet blended by the intensity for the station currently playing, so
// one station can sound rougher than the next.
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

        // Read once per buffer, not per sample: the station cannot change
        // mid-buffer, and this keeps the inner loop free of branching.
        val wet = RadioEffects.effectiveLoFiIntensity().coerceIn(0f, 1f).toDouble()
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
// Tone: a low shelf and a high shelf, the bass/treble knobs a dash radio had.
//
// This runs LAST, after static and lo-fi, so it trims everything the car is
// handed - which is the point. A car's own speakers and amp add far more low
// end than a 90s dash unit ever produced, and pulling the bass back down here
// is the only place the app can do it (nothing on the phone can reach the
// vehicle's own equalizer over Android Auto).
//
// Standard RBJ shelving biquads, Direct Form I, coefficients recomputed only
// when a slider actually moves.
// ---------------------------------------------------------------------------
class ToneAudioProcessor : BaseAudioProcessor() {

    private companion object {
        const val BASS_HZ = 130.0
        const val TREBLE_HZ = 3000.0
    }

    /** One shelving biquad with its own per-channel history. */
    private class Shelf {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        private var x1 = DoubleArray(0)
        private var x2 = DoubleArray(0)
        private var y1 = DoubleArray(0)
        private var y2 = DoubleArray(0)

        fun prepare(channels: Int) {
            x1 = DoubleArray(channels); x2 = DoubleArray(channels)
            y1 = DoubleArray(channels); y2 = DoubleArray(channels)
        }

        fun reset() {
            x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0)
        }

        fun process(ch: Int, x: Double): Double {
            val y = b0 * x + b1 * x1[ch] + b2 * x2[ch] - a1 * y1[ch] - a2 * y2[ch]
            x2[ch] = x1[ch]; x1[ch] = x
            y2[ch] = y1[ch]; y1[ch] = y
            return y
        }

        fun setShelf(sampleRate: Int, f0: Double, gainDb: Double, low: Boolean) {
            val a = Math.pow(10.0, gainDb / 40.0)
            val w0 = 2.0 * Math.PI * f0 / sampleRate
            val cosW = cos(w0)
            // Shelf slope S = 1, which reduces alpha to this.
            val alpha = sin(w0) / 2.0 * sqrt(2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val nb0: Double; val nb1: Double; val nb2: Double
            val na0: Double; val na1: Double; val na2: Double
            if (low) {
                nb0 = a * ((a + 1) - (a - 1) * cosW + twoSqrtAAlpha)
                nb1 = 2 * a * ((a - 1) - (a + 1) * cosW)
                nb2 = a * ((a + 1) - (a - 1) * cosW - twoSqrtAAlpha)
                na0 = (a + 1) + (a - 1) * cosW + twoSqrtAAlpha
                na1 = -2 * ((a - 1) + (a + 1) * cosW)
                na2 = (a + 1) + (a - 1) * cosW - twoSqrtAAlpha
            } else {
                nb0 = a * ((a + 1) + (a - 1) * cosW + twoSqrtAAlpha)
                nb1 = -2 * a * ((a - 1) + (a + 1) * cosW)
                nb2 = a * ((a + 1) + (a - 1) * cosW - twoSqrtAAlpha)
                na0 = (a + 1) - (a - 1) * cosW + twoSqrtAAlpha
                na1 = 2 * ((a - 1) - (a + 1) * cosW)
                na2 = (a + 1) - (a - 1) * cosW - twoSqrtAAlpha
            }
            b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0
            a1 = na1 / na0; a2 = na2 / na0
        }
    }

    private var channelCount = 0
    private var sampleRateHz = 0
    private val bass = Shelf()
    private val treble = Shelf()
    private var appliedBassDb = Float.NaN
    private var appliedTrebleDb = Float.NaN
    private var wasBypassed = true

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRateHz = inputAudioFormat.sampleRate
        bass.prepare(channelCount)
        treble.prepare(channelCount)
        appliedBassDb = Float.NaN
        appliedTrebleDb = Float.NaN
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        val bassDb = RadioEffects.bassDb
        val trebleDb = RadioEffects.trebleDb
        val bypass = !RadioEffects.toneEnabled || (bassDb == 0f && trebleDb == 0f)

        if (bypass) {
            // Clear the history on the way out so re-engaging starts clean
            // instead of ringing on two samples of stale state.
            if (!wasBypassed) {
                bass.reset(); treble.reset()
                wasBypassed = true
            }
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }
        wasBypassed = false

        if (bassDb != appliedBassDb) {
            bass.setShelf(sampleRateHz, BASS_HZ, bassDb.toDouble(), low = true)
            appliedBassDb = bassDb
        }
        if (trebleDb != appliedTrebleDb) {
            treble.setShelf(sampleRateHz, TREBLE_HZ, trebleDb.toDouble(), low = false)
            appliedTrebleDb = trebleDb
        }

        var channel = 0
        while (inputBuffer.remaining() >= 2) {
            val x = inputBuffer.short.toDouble()
            val y = treble.process(channel, bass.process(channel, x))
            outputBuffer.putShort(y.coerceIn(-32768.0, 32767.0).toInt().toShort())
            channel = (channel + 1) % channelCount
        }
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun onReset() {
        bass.reset()
        treble.reset()
        appliedBassDb = Float.NaN
        appliedTrebleDb = Float.NaN
        wasBypassed = true
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Wires the processors into ExoPlayer's audio pipeline. Order matters: tone
// sits last so the bass trim shapes the hiss and the lo-fi crush too, not
// just the song underneath them.
// ---------------------------------------------------------------------------
class EffectsRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(
            StaticAudioProcessor(),
            LoFiAudioProcessor(),
            ToneAudioProcessor()
        )
        return DefaultAudioSink.Builder(context)
            .setAudioProcessorChain(chain)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }
}

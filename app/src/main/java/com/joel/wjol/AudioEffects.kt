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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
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
    fun allStationsCustom(): Boolean = (0 until VISIBLE_STATIONS).all { loFiStationCustom[it] }

    // 0f..1f - how loud a noise burst is mixed in (additive overlay, so the
    // song stays audible underneath). Each burst draws its own level between
    // these two, so the interference doesn't arrive at one fixed loudness.
    @Volatile var staticMinVolume: Float = 0.2f
    @Volatile var staticMaxVolume: Float = 0.45f

    /**
     * Set while the Static volume slider is being dragged in Setup. Hiss then
     * plays continuously instead of waiting for its next scheduled burst, so
     * the level can be heard against the song that's playing. It previews at
     * the **loudest** end of the range, which is the one worth judging.
     */
    @Volatile var staticPreview: Boolean = false

    /**
     * Static is scheduled as a share of airtime, not as a burst count: in
     * every five minutes of playback, somewhere between these two percentages
     * of the time is static. How many bursts that works out to falls out of
     * the burst length below, which is the way it actually behaves on a weak
     * signal - a budget of interference, chopped up at random.
     */
    @Volatile var staticMinCoveragePct: Int = 4
    @Volatile var staticMaxCoveragePct: Int = 10

    @Volatile var staticMinDurationSec: Float = 0.3f
    @Volatile var staticMaxDurationSec: Float = 2.5f

    /**
     * Set while the seek button is held. The static processor ducks whatever
     * is playing right down and runs noise over the top, so riding the dial
     * sounds like riding the dial.
     */
    @Volatile var scanning: Boolean = false

    /**
     * Set while the hidden station is tuned. There is no programme material
     * at all there - the player loops silence and this fills it with static,
     * loud, whether or not Static Interference is switched on in Setup.
     */
    @Volatile var deadAir: Boolean = false

    /**
     * True while the CD changer is the source. Static and Lo-Fi step aside
     * completely: a disc is clean, full range, and has no interference.
     */
    @Volatile var cdMode: Boolean = false

    // CD damage ("scratched disc"): same shape as the static settings. In every
    // five minutes of playback, between min and max percent of the time is
    // damaged, in events between min and max seconds long. Severity picks the
    // mix: low = ticks and short mutes, high = skipping loops and digital hash.
    @Volatile var cdDamageEnabled: Boolean = false
    @Volatile var cdDamageMinCoveragePct: Int = 1
    @Volatile var cdDamageMaxCoveragePct: Int = 3
    @Volatile var cdDamageMinDurationSec: Float = 0.15f
    @Volatile var cdDamageMaxDurationSec: Float = 1.2f
    @Volatile var cdDamageSeverity: Float = 0.5f

    /** True while a commercial is on air, so the boost stage knows to engage. */
    @Volatile var commercialPlaying: Boolean = false

    // Commercials: a break lands after a run of songs somewhere between these
    // two, then the count restarts. Up to maxConsecutive spots play per break.
    @Volatile var commercialMinSongs: Int = 3
    @Volatile var commercialMaxSongs: Int = 6
    @Volatile var commercialMaxConsecutive: Int = 1

    /**
     * Commercials are louder than songs, the way they always were on real
     * radio - and the gap has to be big enough to actually notice in a moving
     * car. It is made in two places, because the player alone cannot go above
     * full scale:
     *  - songs sit a little under full scale (about 2.9 dB down),
     *  - and an ad gets a further boost in the audio chain itself, soft-
     *    limited so the extra level never hard-clips (see CommercialGainProcessor).
     * Together that is roughly a 6 dB jump, which is unmistakable without
     * dropping the songs so far that the car's volume knob has to make it up.
     */
    const val SONG_VOLUME = 0.72f
    const val COMMERCIAL_VOLUME = 1.0f
    /** Extra gain applied to an ad inside the chain, on top of the volume gap. */
    const val COMMERCIAL_BOOST_DB = 3.5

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
    private const val KEY_STATIC_MIN_VOLUME = "fx_static_min_volume"
    private const val KEY_STATIC_MAX_VOLUME = "fx_static_max_volume"
    private const val KEY_STATIC_MIN_COVERAGE = "fx_static_min_coverage"
    private const val KEY_STATIC_MAX_COVERAGE = "fx_static_max_coverage"
    private const val KEY_STATIC_MIN_DUR = "fx_static_min_dur"
    private const val KEY_STATIC_MAX_DUR = "fx_static_max_dur"
    private const val KEY_COMM_MIN_SONGS = "fx_comm_min_songs"
    private const val KEY_COMM_MAX_SONGS = "fx_comm_max_songs"
    private const val KEY_COMM_MAX_CONSEC = "fx_comm_max_consec"
    private const val KEY_CD_DMG = "fx_cd_dmg"
    private const val KEY_CD_DMG_MIN_COV = "fx_cd_dmg_min_cov"
    private const val KEY_CD_DMG_MAX_COV = "fx_cd_dmg_max_cov"
    private const val KEY_CD_DMG_MIN_DUR = "fx_cd_dmg_min_dur"
    private const val KEY_CD_DMG_MAX_DUR = "fx_cd_dmg_max_dur"
    private const val KEY_CD_DMG_SEV = "fx_cd_dmg_sev"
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
        staticMinVolume = p.getFloat(KEY_STATIC_MIN_VOLUME, 0.2f)
        staticMaxVolume = p.getFloat(KEY_STATIC_MAX_VOLUME, 0.45f)
        staticMinCoveragePct = p.getInt(KEY_STATIC_MIN_COVERAGE, 4)
        staticMaxCoveragePct = p.getInt(KEY_STATIC_MAX_COVERAGE, 10)
        staticMinDurationSec = p.getFloat(KEY_STATIC_MIN_DUR, 0.3f)
        staticMaxDurationSec = p.getFloat(KEY_STATIC_MAX_DUR, 2.5f)
        commercialMinSongs = p.getInt(KEY_COMM_MIN_SONGS, 3)
        commercialMaxSongs = p.getInt(KEY_COMM_MAX_SONGS, 6)
        commercialMaxConsecutive = p.getInt(KEY_COMM_MAX_CONSEC, 1)
        cdDamageEnabled = p.getBoolean(KEY_CD_DMG, false)
        cdDamageMinCoveragePct = p.getInt(KEY_CD_DMG_MIN_COV, 1)
        cdDamageMaxCoveragePct = p.getInt(KEY_CD_DMG_MAX_COV, 3)
        cdDamageMinDurationSec = p.getFloat(KEY_CD_DMG_MIN_DUR, 0.15f)
        cdDamageMaxDurationSec = p.getFloat(KEY_CD_DMG_MAX_DUR, 1.2f)
        cdDamageSeverity = p.getFloat(KEY_CD_DMG_SEV, 0.5f)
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

    fun setStaticMinVolume(context: Context, v: Float) { staticMinVolume = v; prefs(context).edit().putFloat(KEY_STATIC_MIN_VOLUME, v).apply() }
    fun setStaticMaxVolume(context: Context, v: Float) { staticMaxVolume = v; prefs(context).edit().putFloat(KEY_STATIC_MAX_VOLUME, v).apply() }
    fun setStaticMinCoverage(context: Context, v: Int) { staticMinCoveragePct = v; prefs(context).edit().putInt(KEY_STATIC_MIN_COVERAGE, v).apply() }
    fun setStaticMaxCoverage(context: Context, v: Int) { staticMaxCoveragePct = v; prefs(context).edit().putInt(KEY_STATIC_MAX_COVERAGE, v).apply() }
    fun setStaticMinDuration(context: Context, v: Float) { staticMinDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MIN_DUR, v).apply() }
    fun setStaticMaxDuration(context: Context, v: Float) { staticMaxDurationSec = v; prefs(context).edit().putFloat(KEY_STATIC_MAX_DUR, v).apply() }
    fun setCommercialMinSongs(context: Context, v: Int) { commercialMinSongs = v; prefs(context).edit().putInt(KEY_COMM_MIN_SONGS, v).apply() }
    fun setCommercialMaxSongs(context: Context, v: Int) { commercialMaxSongs = v; prefs(context).edit().putInt(KEY_COMM_MAX_SONGS, v).apply() }
    fun setCommercialMaxConsecutive(context: Context, v: Int) { commercialMaxConsecutive = v; prefs(context).edit().putInt(KEY_COMM_MAX_CONSEC, v).apply() }
    fun setCdDamage(context: Context, v: Boolean) { cdDamageEnabled = v; prefs(context).edit().putBoolean(KEY_CD_DMG, v).apply() }
    fun setCdDamageMinCoverage(context: Context, v: Int) { cdDamageMinCoveragePct = v; prefs(context).edit().putInt(KEY_CD_DMG_MIN_COV, v).apply() }
    fun setCdDamageMaxCoverage(context: Context, v: Int) { cdDamageMaxCoveragePct = v; prefs(context).edit().putInt(KEY_CD_DMG_MAX_COV, v).apply() }
    fun setCdDamageMinDuration(context: Context, v: Float) { cdDamageMinDurationSec = v; prefs(context).edit().putFloat(KEY_CD_DMG_MIN_DUR, v).apply() }
    fun setCdDamageMaxDuration(context: Context, v: Float) { cdDamageMaxDurationSec = v; prefs(context).edit().putFloat(KEY_CD_DMG_MAX_DUR, v).apply() }
    fun setCdDamageSeverity(context: Context, v: Float) { cdDamageSeverity = v; prefs(context).edit().putFloat(KEY_CD_DMG_SEV, v).apply() }
    fun setBassDb(context: Context, v: Float) { bassDb = v; prefs(context).edit().putFloat(KEY_BASS_DB, v).apply() }
    fun setTrebleDb(context: Context, v: Float) { trebleDb = v; prefs(context).edit().putFloat(KEY_TREBLE_DB, v).apply() }
}

// ---------------------------------------------------------------------------
// Static interference: random noise bursts ADDED ON TOP of the signal (not
// a crossfade replace) so the song stays audible underneath.
//
// Scheduling works in five-minute windows, and what the slider sets is a
// SHARE OF AIRTIME, not a count: "6-12% of the time". At the start of each
// window the processor draws a percentage inside that range, turns it into a
// budget of samples, and chops the budget into bursts whose lengths come from
// the Burst Length range - so the two sliders together decide "a few long
// ones" or "lots of short ones" without either of them having to say so.
// Gaps between bursts are randomised, so the interference is scattered rather
// than evenly spaced. The window clock is never reset by onFlush, so it keeps
// running across station changes.
//
// Two modes override all of that:
//  - SCANNING: the seek button is held, so whatever is playing ducks right
//    down and noise runs over it.
//  - DEAD AIR: the hidden station is tuned. The player is looping silence,
//    and this fills it with loud static whether or not the effect is on.
// ---------------------------------------------------------------------------
class StaticAudioProcessor : BaseAudioProcessor() {

    private companion object {
        const val WINDOW_SECONDS = 300.0
        const val MAX_BURSTS_PER_WINDOW = 48
        const val NOISE_LP_COEFF = 0.35

        /** Hidden station: static at full tilt, a little past unity so it bites. */
        const val DEAD_AIR_LEVEL = 1.3
        /** Riding the dial: noise over the top, programme material pushed right down. */
        const val SCAN_NOISE_LEVEL = 0.9
        const val SCAN_DUCK = 0.08
    }

    private var sampleRateHz = 0
    private var channelCount = 1

    // Everything below counts SHORTS (one sample per channel), which is what
    // the buffer loop walks - frames would need a divide in the inner loop.
    private var windowLengthShorts = 0L
    private var shortsIntoWindow = 0L
    private val burstOffsets = LongArray(MAX_BURSTS_PER_WINDOW)
    private val burstLengths = LongArray(MAX_BURSTS_PER_WINDOW)
    private var burstCount = 0
    private var nextBurstIndex = 0

    private var shortsRemainingInBurst = 0L
    private var currentBurstLength = 0L
    private var currentBurstVolume = 0.0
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

    /**
     * Lays out one five-minute window: draws the coverage percentage, turns it
     * into a sample budget, splits the budget into bursts, and scatters them
     * with random gaps. Offsets come out already in order, so nothing needs
     * sorting afterwards.
     */
    private fun planWindow() {
        shortsIntoWindow = 0
        nextBurstIndex = 0
        burstCount = 0

        val lo = RadioEffects.staticMinCoveragePct.coerceIn(0, 100)
        val hi = RadioEffects.staticMaxCoveragePct.coerceIn(lo, 100)
        val pct = if (hi <= lo) lo else lo + random.nextInt(hi - lo + 1)
        if (pct <= 0 || windowLengthShorts <= 0) return

        val budget = (windowLengthShorts * pct / 100.0).toLong().coerceAtLeast(1)

        val minSec = RadioEffects.staticMinDurationSec.coerceAtLeast(0.05f).toDouble()
        val maxSec = RadioEffects.staticMaxDurationSec.toDouble().coerceAtLeast(minSec)
        val perSecond = sampleRateHz.toDouble() * channelCount
        val minLen = (minSec * perSecond).toLong().coerceAtLeast(1)
        val maxLen = (maxSec * perSecond).toLong().coerceAtLeast(minLen)
        val avgLen = ((minLen + maxLen) / 2).coerceAtLeast(1)

        // How many bursts that budget buys. If it would buy more than the cap,
        // the bursts simply get longer rather than being dropped, so the share
        // of airtime the slider promises is still what happens.
        var count = (budget / avgLen).toInt()
        if (count < 1) count = 1
        if (count > MAX_BURSTS_PER_WINDOW) count = MAX_BURSTS_PER_WINDOW
        burstCount = count

        // Split the budget across the bursts, jittered, exact to the sample.
        var left = budget
        for (i in 0 until count) {
            val slotsLeft = count - i
            burstLengths[i] = if (slotsLeft == 1) {
                left.coerceAtLeast(1)
            } else {
                val target = left / slotsLeft
                val jitter = 0.6 + random.nextDouble() * 0.8
                (target * jitter).toLong().coerceIn(1, left - (slotsLeft - 1))
            }
            left -= burstLengths[i]
            if (left < 0) left = 0
        }

        // Spread the silence between them as count+1 random gaps, which places
        // the bursts in order without any of them overlapping.
        val free = (windowLengthShorts - budget).coerceAtLeast(0)
        var weightSum = 0.0
        val weights = DoubleArray(count + 1) { (random.nextDouble() + 0.15).also { w -> weightSum += w } }
        var cursor = 0L
        for (i in 0 until count) {
            cursor += (free * weights[i] / weightSum).toLong()
            burstOffsets[i] = cursor
            cursor += burstLengths[i]
        }
    }

    /** Each burst arrives at its own loudness, somewhere in the slider's range. */
    private fun drawBurstVolume(): Double {
        val lo = RadioEffects.staticMinVolume.coerceIn(0f, 1f).toDouble()
        val hi = RadioEffects.staticMaxVolume.coerceIn(0f, 1f).toDouble().coerceAtLeast(lo)
        return if (hi <= lo) lo else lo + random.nextDouble() * (hi - lo)
    }

    private fun nextNoise(): Double {
        val rawNoise = (random.nextInt(65536) - 32768).toDouble()
        noiseLpState += (rawNoise - noiseLpState) * NOISE_LP_COEFF
        return noiseLpState
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        // A disc has no interference at all.
        if (RadioEffects.cdMode) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        // ---- Dead air / scanning: noise replaces the programme entirely ----
        val deadAir = RadioEffects.deadAir
        val scanning = RadioEffects.scanning
        if (deadAir || scanning) {
            val level = if (deadAir) DEAD_AIR_LEVEL else SCAN_NOISE_LEVEL
            val duck = if (deadAir) 0.0 else SCAN_DUCK
            while (inputBuffer.remaining() >= 2) {
                val sample = inputBuffer.short.toDouble()
                val out = (sample * duck + nextNoise() * level).coerceIn(-32768.0, 32767.0)
                outputBuffer.putShort(out.toInt().toShort())
            }
            while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
            outputBuffer.flip()
            return
        }

        val preview = RadioEffects.staticPreview
        if (!RadioEffects.staticEnabled && !preview) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        // Previewing judges the loudest the bursts can get, which is the end
        // of the range worth setting by ear.
        val previewVolume = RadioEffects.staticMaxVolume.coerceIn(0f, 1f).toDouble()
        // ~20ms fade in/out so bursts don't click/pop at the edges.
        val fadeShorts = (0.02 * sampleRateHz * channelCount).toLong().coerceAtLeast(1)

        while (inputBuffer.remaining() >= 2) {
            shortsIntoWindow++
            if (windowLengthShorts > 0 && shortsIntoWindow >= windowLengthShorts) planWindow()

            if (shortsRemainingInBurst <= 0 &&
                nextBurstIndex < burstCount &&
                shortsIntoWindow >= burstOffsets[nextBurstIndex]
            ) {
                currentBurstLength = burstLengths[nextBurstIndex]
                shortsRemainingInBurst = currentBurstLength
                currentBurstVolume = drawBurstVolume()
                nextBurstIndex++
            }

            val sample = inputBuffer.short
            val hissing = preview || shortsRemainingInBurst > 0
            // NR key (model faceplates): bursts come through much quieter.
            val volume = if (preview) previewVolume else currentBurstVolume * FaceFx.nrFactor
            val out: Short = if (hissing && volume > 0.0) {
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
                val noise = (nextNoise() * volume * envelope).toInt()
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
        currentBurstVolume = 0.0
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

        if (!RadioEffects.loFiEnabled || RadioEffects.cdMode) {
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
// Commercials, louder.
//
// The player's own volume cannot go above full scale, so holding songs below
// it is the only way to make a gap there - and holding them far enough below
// to really notice would mean giving up a lot of level. This makes up the
// rest of the gap from the other direction: while an ad is on air it adds
// gain here, with a soft knee near the top so the extra level rounds off
// instead of clipping square. Bypassed completely the rest of the time, which
// is almost all of the time.
//
// It sits LAST in the chain, so its knee also catches anything the bass shelf
// pushed over the top.
// ---------------------------------------------------------------------------
class CommercialGainProcessor : BaseAudioProcessor() {

    private companion object {
        /** Where the soft knee starts, in full scale. Below this it is linear. */
        const val KNEE = 0.70
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    /** Linear up to the knee, then tanh-shaped - so |out| never reaches 1.0. */
    private fun softClip(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        val range = 1.0 - KNEE
        val shaped = KNEE + range * tanh((a - KNEE) / range)
        return if (x < 0) -shaped else shaped
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val outputBuffer = replaceOutputBuffer(remaining)

        if (!RadioEffects.commercialPlaying) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val gain = Math.pow(10.0, RadioEffects.COMMERCIAL_BOOST_DB / 20.0)
        while (inputBuffer.remaining() >= 2) {
            val x = inputBuffer.short.toDouble() / 32768.0 * gain
            val y = softClip(x) * 32767.0
            outputBuffer.putShort(y.coerceIn(-32768.0, 32767.0).toInt().toShort())
        }
        while (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer.get())
        outputBuffer.flip()
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Wires the processors into ExoPlayer's audio pipeline. Order matters: tone
// sits after static and lo-fi so the bass trim shapes the hiss and the crush
// too, then the model faceplates' MONO/LOUD/EQ stage (AudioExtras.kt), and the
// commercial boost comes after those so its soft knee is also the chain's
// safety net. The spectrum tap only listens, so it goes last.
// ---------------------------------------------------------------------------
class EffectsRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(
            CdDamageProcessor(),
            StaticAudioProcessor(),
            LoFiAudioProcessor(),
            ToneAudioProcessor(),
            FaceEqProcessor(),
            CommercialGainProcessor(),
            SpectrumTapProcessor()
        )
        return DefaultAudioSink.Builder(context)
            .setAudioProcessorChain(chain)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
    }
}

// ---------------------------------------------------------------------------
// Scratched-disc effect, CD changer only. Keeps the last half second of audio
// and, during a damage event, does one of four things to it:
//  - TICKS: short clicks scattered over the event (light surface scratch)
//  - GATE: the sound chops in and out (laser losing the track)
//  - SKIP: the last fraction of a second repeats (the classic stuck CD)
//  - CRUNCH: the music dissolves into digital hash
// Events are planned per five-minute window as a share of airtime, exactly
// like the static bursts, so the same sliders make sense.
// ---------------------------------------------------------------------------
class CdDamageProcessor : BaseAudioProcessor() {

    private companion object {
        const val WINDOW_SECONDS = 300.0
        const val MAX_EVENTS = 40
        const val HISTORY_SECONDS = 0.5
    }

    private var rate = 44100
    private var ch = 2
    private var windowFrames = 0L
    private var frameInWindow = 0L
    private val evOffset = LongArray(MAX_EVENTS)
    private val evLength = LongArray(MAX_EVENTS)
    private var evCount = 0
    private var evNext = 0
    private val random = Random(System.nanoTime())

    private var history = ShortArray(0)
    private var histPos = 0
    private var loop = ShortArray(0)
    private var loopFrames = 0
    private var loopPos = 0

    private var remaining = 0L
    private var type = 0
    private var gateOn = true
    private var gateLeft = 0
    private var tickLeft = 0
    private var tickGap = 0
    private var sevNow = 0.5

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(inputAudioFormat)
        rate = inputAudioFormat.sampleRate
        ch = inputAudioFormat.channelCount.coerceAtLeast(1)
        windowFrames = (WINDOW_SECONDS * rate).toLong()
        history = ShortArray((HISTORY_SECONDS * rate).toInt() * ch)
        loop = ShortArray((0.2 * rate).toInt() * ch)
        histPos = 0
        remaining = 0
        planWindow()
        return inputAudioFormat
    }

    private fun planWindow() {
        frameInWindow = 0
        evNext = 0
        evCount = 0
        val lo = RadioEffects.cdDamageMinCoveragePct.coerceIn(0, 100)
        val hi = RadioEffects.cdDamageMaxCoveragePct.coerceIn(lo, 100)
        val pct = if (hi <= lo) lo else lo + random.nextInt(hi - lo + 1)
        if (pct <= 0 || windowFrames <= 0) return
        val budget = (windowFrames * pct / 100.0).toLong().coerceAtLeast(1)
        val minLen = (RadioEffects.cdDamageMinDurationSec.coerceAtLeast(0.03f) * rate).toLong()
        val maxLen = (RadioEffects.cdDamageMaxDurationSec * rate).toLong().coerceAtLeast(minLen)
        val avg = ((minLen + maxLen) / 2).coerceAtLeast(1)
        val count = (budget / avg).toInt().coerceIn(1, MAX_EVENTS)
        val each = budget / count
        val slot = windowFrames / count
        for (i in 0 until count) {
            val len = (each * (0.6 + random.nextDouble() * 0.8)).toLong().coerceIn(minLen, maxLen).coerceAtMost(slot / 2)
            evLength[i] = len.coerceAtLeast(1)
            evOffset[i] = i * slot + (random.nextDouble() * (slot - len)).toLong().coerceAtLeast(0)
        }
        evCount = count
    }

    private fun startEvent(len: Long) {
        remaining = len
        val sev = RadioEffects.cdDamageSeverity.coerceIn(0f, 1f).toDouble()
        sevNow = sev
        val r = random.nextDouble()
        // Weights shift from ticks/gates (mild) to skips/hash (harsh) with severity.
        val wTick = 0.6 - 0.5 * sev
        val wGate = 0.4 - 0.15 * sev
        val wSkip = 0.1 + 0.45 * sev
        val total = wTick + wGate + wSkip + 0.05 + 0.25 * sev
        val x = r * total
        type = when {
            x < wTick -> 0
            x < wTick + wGate -> 1
            x < wTick + wGate + wSkip -> 2
            else -> 3
        }
        gateOn = true
        gateLeft = 0
        tickLeft = 0
        tickGap = 0
        if (type == 2) {
            val frames = ((0.03 + random.nextDouble() * (0.05 + 0.10 * sev)) * rate).toInt()
                .coerceIn(64, loop.size / ch)
            loopFrames = frames
            loopPos = 0
            // Copy the most recent frames out of the ring.
            val total = history.size / ch
            for (f in 0 until frames) {
                val src = ((histPos / ch - frames + f).mod(total)) * ch
                for (c in 0 until ch) loop[f * ch + c] = history[src + c]
            }
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        if (!RadioEffects.cdMode || !RadioEffects.cdDamageEnabled || history.isEmpty()) {
            remaining = 0
            out.put(inputBuffer)
            out.flip()
            return
        }
        val frame = ShortArray(ch)
        while (inputBuffer.remaining() >= 2 * ch) {
            for (c in 0 until ch) frame[c] = inputBuffer.short
            frameInWindow++
            if (windowFrames > 0 && frameInWindow >= windowFrames) planWindow()
            if (remaining <= 0 && evNext < evCount && frameInWindow >= evOffset[evNext]) {
                startEvent(evLength[evNext])
                evNext++
            }
            // The clean frame goes into history first, whatever happens to it.
            for (c in 0 until ch) history[histPos + c] = frame[c]
            histPos = (histPos + ch) % history.size

            if (remaining > 0) {
                remaining--
                when (type) {
                    0 -> { // ticks
                        if (tickLeft > 0) {
                            tickLeft--
                            val a = (6000 + sevNow * 14000).toInt()
                            for (c in 0 until ch) {
                                frame[c] = (frame[c] + random.nextInt(-a, a)).coerceIn(-32768, 32767).toShort()
                            }
                        } else if (--tickGap <= 0) {
                            tickLeft = (0.002 * rate).toInt() + random.nextInt((0.003 * rate).toInt() + 1)
                            tickGap = ((0.03 + random.nextDouble() * 0.12) * rate).toInt()
                        }
                    }
                    1 -> { // gate
                        if (--gateLeft <= 0) {
                            gateOn = !gateOn
                            gateLeft = ((0.02 + random.nextDouble() * 0.05) * rate).toInt()
                        }
                        if (!gateOn) for (c in 0 until ch) frame[c] = 0
                    }
                    2 -> { // skip: repeat the captured fragment
                        for (c in 0 until ch) frame[c] = loop[loopPos * ch + c]
                        if (++loopPos >= loopFrames) loopPos = 0
                    }
                    else -> { // crunch
                        for (c in 0 until ch) {
                            val n = random.nextInt(-14000, 14000)
                            val crushed = (frame[c] / 2048) * 2048
                            frame[c] = (crushed * 0.3 + n * (0.4 + 0.5 * sevNow)).toInt().coerceIn(-32768, 32767).toShort()
                        }
                    }
                }
            }
            for (c in 0 until ch) out.putShort(frame[c])
        }
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }

    override fun onReset() {
        remaining = 0
        histPos = 0
        if (history.isNotEmpty()) history.fill(0)
    }

    override fun isActive(): Boolean = true
}

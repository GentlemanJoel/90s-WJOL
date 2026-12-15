package com.joel.wjol

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

// ---------------------------------------------------------------------------
// What the extra keys on the model faceplates do to the sound.
//
//   MONO  - folds the two channels together (a weak FM signal drops to mono).
//   LOUD  - the "loudness" key: more bass and treble, the way a quiet radio
//           sounds balanced.
//   EQ    - FLAT / ROCK / POPS / JAZZ / NEWS / CLASSIC presets.
//   NR    - noise reduction: the static bursts come through much quieter.
//
// Same arrangement as RadioEffects: volatile settings the UI flips and the
// audio thread reads once per buffer.
// ---------------------------------------------------------------------------
object FaceFx {
    @Volatile var mono: Boolean = false
    @Volatile var loud: Boolean = false
    @Volatile var nr: Boolean = false
    @Volatile var eqPreset: Int = 0

    /** True while a spectrum display is on screen, so the audio thread only does the sums when someone is looking. */
    @Volatile var spectrumWanted: Boolean = false

    const val SPECTRUM_BANDS = 12

    /** Band levels 0..1, written by the audio thread about 20 times a second. */
    val spectrum = FloatArray(SPECTRUM_BANDS)

    val EQ_NAMES = listOf("FLAT", "ROCK", "POPS", "JAZZ", "NEWS", "CLASSIC")

    /** How much of a static burst survives with NR on. */
    val nrFactor: Float get() = if (nr) 0.35f else 1f

    private const val PREFS = "wjol_prefs"
    private const val KEY_MONO = "fxf_mono"
    private const val KEY_LOUD = "fxf_loud"
    private const val KEY_NR = "fxf_nr"
    private const val KEY_EQ = "fxf_eq"

    fun loadFromPrefs(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mono = p.getBoolean(KEY_MONO, false)
        loud = p.getBoolean(KEY_LOUD, false)
        nr = p.getBoolean(KEY_NR, false)
        eqPreset = p.getInt(KEY_EQ, 0).coerceIn(0, EQ_NAMES.size - 1)
    }

    private fun edit(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()

    fun setMono(context: Context, v: Boolean) { mono = v; edit(context).putBoolean(KEY_MONO, v).apply() }
    fun setLoud(context: Context, v: Boolean) { loud = v; edit(context).putBoolean(KEY_LOUD, v).apply() }
    fun setNr(context: Context, v: Boolean) { nr = v; edit(context).putBoolean(KEY_NR, v).apply() }
    fun setEq(context: Context, v: Int) {
        eqPreset = v.coerceIn(0, EQ_NAMES.size - 1)
        edit(context).putInt(KEY_EQ, eqPreset).apply()
    }
}

// ---------------------------------------------------------------------------
// MONO + five-band EQ (LOUD and the presets).
//
// Bands: 80 Hz low shelf, 300 Hz / 1 kHz / 3.5 kHz peaking, 10 kHz high shelf.
// RBJ biquads, Direct Form I, coefficients rebuilt only when the preset or the
// loudness key changes. Bypassed outright (a plain copy) when nothing is on.
// A little trim goes in ahead of the boost and a soft knee comes after it, so a
// loud master pushed by the bass does not clip square.
// ---------------------------------------------------------------------------
class FaceEqProcessor : BaseAudioProcessor() {

    private companion object {
        val FREQS = doubleArrayOf(80.0, 300.0, 1000.0, 3500.0, 10000.0)

        // dB per band for each preset, in EQ_NAMES order.
        val PRESETS = arrayOf(
            doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0),        // FLAT
            doubleArrayOf(4.0, 1.5, -1.5, 2.5, 3.5),       // ROCK
            doubleArrayOf(1.5, 0.0, 2.0, 2.0, 0.5),        // POPS
            doubleArrayOf(3.0, 2.0, -1.5, 1.0, 3.0),       // JAZZ
            doubleArrayOf(-5.0, -2.0, 3.0, 3.0, -3.0),     // NEWS
            doubleArrayOf(3.0, 1.0, -0.5, 1.5, 3.5)        // CLASSIC
        )
        const val LOUD_BASS_DB = 4.0
        const val LOUD_TREBLE_DB = 3.0
        const val KNEE = 0.70
    }

    private class Biquad {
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

        fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
            b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0
            a1 = na1 / na0; a2 = na2 / na0
        }

        fun peaking(fs: Int, f0: Double, gainDb: Double) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f0 / fs
            val alpha = sin(w0) / (2.0 * 1.0)
            val c = cos(w0)
            set(1 + alpha * a, -2 * c, 1 - alpha * a, 1 + alpha / a, -2 * c, 1 - alpha / a)
        }

        fun shelf(fs: Int, f0: Double, gainDb: Double, low: Boolean) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * f0 / fs
            val c = cos(w0)
            val alpha = sin(w0) / 2.0 * sqrt(2.0)
            val t = 2.0 * sqrt(a) * alpha
            if (low) {
                set(
                    a * ((a + 1) - (a - 1) * c + t), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - t),
                    (a + 1) + (a - 1) * c + t, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - t
                )
            } else {
                set(
                    a * ((a + 1) + (a - 1) * c + t), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - t),
                    (a + 1) - (a - 1) * c + t, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - t
                )
            }
        }
    }

    private var channelCount = 0
    private var sampleRateHz = 0
    private val bands = Array(5) { Biquad() }
    private var appliedKey = -1
    private var trim = 1.0
    private var frame = DoubleArray(2)
    private var wasBypassed = true

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRateHz = inputAudioFormat.sampleRate
        frame = DoubleArray(channelCount)
        for (b in bands) b.prepare(channelCount)
        appliedKey = -1
        wasBypassed = true
        return inputAudioFormat
    }

    private fun softClip(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        val range = 1.0 - KNEE
        val shaped = KNEE + range * tanh((a - KNEE) / range)
        return if (x < 0) -shaped else shaped
    }

    private fun rebuild(preset: Int, loud: Boolean) {
        val gains = PRESETS[preset.coerceIn(0, PRESETS.size - 1)].copyOf()
        if (loud) {
            gains[0] += LOUD_BASS_DB
            gains[4] += LOUD_TREBLE_DB
        }
        val nyq = sampleRateHz * 0.45
        for (i in 0 until 5) {
            val f = minOf(FREQS[i], nyq)
            when (i) {
                0 -> bands[i].shelf(sampleRateHz, f, gains[i], low = true)
                4 -> bands[i].shelf(sampleRateHz, f, gains[i], low = false)
                else -> bands[i].peaking(sampleRateHz, f, gains[i])
            }
        }
        val maxBoost = gains.maxOrNull() ?: 0.0
        trim = 10.0.pow(-(maxBoost.coerceAtLeast(0.0) * 0.6) / 20.0)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)

        val foldMono = FaceFx.mono && channelCount >= 2
        val key = FaceFx.eqPreset * 2 + (if (FaceFx.loud) 1 else 0)
        val eqOn = key != 0
        if (!foldMono && !eqOn) {
            if (!wasBypassed) {
                for (b in bands) b.reset()
                wasBypassed = true
            }
            out.put(inputBuffer)
            out.flip()
            return
        }
        wasBypassed = false
        if (eqOn && key != appliedKey) {
            rebuild(FaceFx.eqPreset, FaceFx.loud)
            appliedKey = key
        }

        val frameBytes = 2 * channelCount
        var frames = remaining / frameBytes
        while (frames > 0) {
            for (ch in 0 until channelCount) frame[ch] = inputBuffer.short.toDouble()
            if (foldMono) {
                val m = (frame[0] + frame[1]) * 0.5
                frame[0] = m
                frame[1] = m
            }
            for (ch in 0 until channelCount) {
                var y = frame[ch]
                if (eqOn) {
                    y *= trim
                    for (b in bands) y = b.process(ch, y)
                    y = softClip(y / 32768.0) * 32767.0
                }
                out.putShort(y.coerceIn(-32768.0, 32767.0).toInt().toShort())
            }
            frames--
        }
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }

    override fun onReset() {
        for (b in bands) b.reset()
        appliedKey = -1
        wasBypassed = true
    }

    override fun isActive(): Boolean = true
}

// ---------------------------------------------------------------------------
// Spectrum tap. Passes the audio through untouched and, only while a spectrum
// display is showing, measures 12 bands (Goertzel over 2048-sample blocks, Hann
// windowed) and leaves the result in FaceFx.spectrum for the display to read.
// ---------------------------------------------------------------------------
class SpectrumTapProcessor : BaseAudioProcessor() {

    private companion object {
        const val N = 2048
        val FREQS = doubleArrayOf(60.0, 100.0, 160.0, 250.0, 400.0, 630.0, 1000.0, 1600.0, 2500.0, 4000.0, 6300.0, 10000.0)
    }

    private val block = FloatArray(N)
    private val window = FloatArray(N) { i -> (0.5 - 0.5 * cos(2.0 * PI * i / (N - 1))).toFloat() }
    private val coeff = DoubleArray(FaceFx.SPECTRUM_BANDS)
    private var fill = 0
    private var channelCount = 2

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        val fs = inputAudioFormat.sampleRate
        for (i in coeff.indices) {
            val f = minOf(FREQS[i], fs * 0.45)
            coeff[i] = 2.0 * cos(2.0 * PI * f / fs)
        }
        fill = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
        if (!FaceFx.spectrumWanted) {
            fill = 0
            return
        }
        // Read the copy by absolute position, so byte order and the output's
        // own position never matter.
        val frameBytes = 2 * channelCount
        var pos = 0
        val end = out.limit() - (frameBytes - 1)
        while (pos < end) {
            var s = out.getShort(pos).toInt()
            if (channelCount >= 2) s = (s + out.getShort(pos + 2).toInt()) / 2
            block[fill++] = s / 32768f
            if (fill == N) {
                analyze()
                fill = 0
            }
            pos += frameBytes
        }
    }

    private fun analyze() {
        for (b in coeff.indices) {
            var s1 = 0.0
            var s2 = 0.0
            val c = coeff[b]
            for (i in 0 until N) {
                val s0 = block[i] * window[i] + c * s1 - s2
                s2 = s1
                s1 = s0
            }
            val power = s1 * s1 + s2 * s2 - c * s1 * s2
            val amp = sqrt(power.coerceAtLeast(0.0)) * 4.0 / N
            val db = 20.0 * log10(amp + 1e-9)
            val tilt = 3.0 * ln(FREQS[b] / 1000.0) / ln(2.0)
            FaceFx.spectrum[b] = ((db + tilt + 72.0) / 52.0).toFloat().coerceIn(0f, 1f)
        }
    }

    override fun onReset() {
        fill = 0
    }

    override fun isActive(): Boolean = true
}

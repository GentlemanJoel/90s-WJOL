package com.joel.wjol

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// The model faceplates (v2.11.0).
//
// Each model is a set of PICTURES drawn by tools/build_models.py - the powered-off
// chassis (base), an additive glow layer (lit) that the ILLUM key tints, and a
// glare layer (glass) - plus this description of where everything sits. All
// numbers are PICTURE pixels; ModelFaceplate scales them to the screen.
// The real controls are invisible boxes over the pictured ones, and the
// displays, lamps, tape reels and lever caps are drawn live on top.
// ---------------------------------------------------------------------------

/** Rectangle in picture pixels. */
class FpRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w: Float get() = r - l
    val h: Float get() = b - t
    val cx: Float get() = (l + r) / 2f
    val cy: Float get() = (t + b) / 2f
}

/** A small indicator lamp: centre and half-width, in picture pixels. */
class FpLed(val x: Float, val y: Float, val r: Float)

/** One pictured control. [fn] says what it does (see ModelFaceplate). */
class FpCtl(val fn: String, val rect: FpRect, val round: Boolean, val led: FpLed?)

/** A vertical slide control (TREB / BASS): the slot the cap rides in and the cap's size. */
class FpLever(val name: String, val rect: FpRect, val slot: FpRect, val capW: Float, val capH: Float)

class FpReel(val x: Float, val y: Float, val r: Float)

/** A see-through cassette door whose two reels turn while the radio plays. */
class FpCassette(
    val tape: FpRect,
    val left: FpReel,
    val right: FpReel,
    val hub: Float,
    val packMin: Float,
    val packMax: Float
)

/** What the glass shows: SEG7, GFX, LCD7, DOT, SPEC or VFD (see FpDisplays.kt). */
class FpDisp(val kind: String, val rect: FpRect) {
    /** Kinds that draw the audio spectrum (the audio chain only does that maths while one is on screen). */
    val hasSpectrum: Boolean get() = kind == "GFX" || kind == "LCD7" || kind == "DOT" || kind == "SPEC" || kind == "VFD"
}

class FpModel(
    val id: String,
    val brand: String,
    val model: String,
    val blurb: String,
    val imgW: Float,
    val imgH: Float,
    val base: Int,
    val lit: Int,
    val glass: Int,
    val thumb: Int,
    val mount: Int,
    val unit: FpRect,
    val tintIndex: Int,
    val disp: FpDisp,
    val ctls: List<FpCtl>,
    val levers: List<FpLever>,
    val cassette: FpCassette?
) {
    val title: String get() = "$brand $model"
    fun ctl(fn: String): FpCtl? = ctls.firstOrNull { it.fn == fn }

    /**
     * Scale and position that make the UNIT (not the whole picture) fill the
     * screen width and sit centered, so every plate nearly touches both edges.
     * The picture's margin around the unit may run off screen.
     */
    fun fit(wPx: Float, hPx: Float, pad: Float = 0f): FpFit {
        val sc = minOf((wPx - 2f * pad) / unit.w, (hPx - 2f * pad) / unit.h)
        return FpFit(sc, (wPx - unit.w * sc) / 2f - unit.l * sc, (hPx - unit.h * sc) / 2f - unit.t * sc)
    }
}

class FpFit(val sc: Float, val left: Float, val top: Float)

/** Illumination colors the ILLUM key steps through. */
object FpTints {
    val names = listOf("Ember", "Amber", "Green", "Cyan", "Blue", "Violet", "Pink", "White")
    val colors = listOf(
        Color(0xFFFF5A1F), Color(0xFFFFB000), Color(0xFF35E06A), Color(0xFF2FD9E8),
        Color(0xFF3C8CFF), Color(0xFFB45CFF), Color(0xFFFF3D9A), Color(0xFFF2F2F2)
    )
}

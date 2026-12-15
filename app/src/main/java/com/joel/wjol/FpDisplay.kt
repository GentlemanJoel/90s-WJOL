package com.joel.wjol

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Live drawing for the model faceplates: 7-segment digits, 5x7 dot-matrix
// text, the cassette reels, lamps and lever caps. Everything draws in PICTURE
// pixels (the caller scales the canvas), and nothing here needs a font file.
// ---------------------------------------------------------------------------

// ---- 7-segment -------------------------------------------------------------

/** Segment masks, bit 0 = A (top) ... bit 6 = G (middle), for 0-9. */
private val SEG_DIGITS = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F)

private val segPath = Path()
private val segPts = FloatArray(12)

private fun maskFor(ch: Char): Int = when (ch) {
    in '0'..'9' -> SEG_DIGITS[ch - '0']
    '-' -> 0x40
    else -> 0
}

/** Builds segment [i] of the cell at (x0, y0), w x h, into [segPath]. [lean] slants it like italics. */
private fun buildSeg(i: Int, x0: Float, y0: Float, w: Float, h: Float, t: Float, lean: Float) {
    val ht = t / 2f
    val e = t * 0.14f
    val p = segPts
    when (i) {
        0, 3, 6 -> {
            val yc = when (i) {
                0 -> ht
                6 -> h / 2f
                else -> h - ht
            }
            val xa = ht + e
            val xb = w - ht - e
            p[0] = xa; p[1] = yc
            p[2] = xa + ht; p[3] = yc - ht
            p[4] = xb - ht; p[5] = yc - ht
            p[6] = xb; p[7] = yc
            p[8] = xb - ht; p[9] = yc + ht
            p[10] = xa + ht; p[11] = yc + ht
        }
        else -> {
            val xc = if (i == 1 || i == 2) w - ht else ht
            val upper = (i == 1 || i == 5)
            val ya = if (upper) ht + e else h / 2f + e
            val yb = if (upper) h / 2f - e else h - ht - e
            p[0] = xc; p[1] = ya
            p[2] = xc + ht; p[3] = ya + ht
            p[4] = xc + ht; p[5] = yb - ht
            p[6] = xc; p[7] = yb
            p[8] = xc - ht; p[9] = yb - ht
            p[10] = xc - ht; p[11] = ya + ht
        }
    }
    segPath.reset()
    for (k in 0 until 6) {
        val px = p[k * 2]
        val py = p[k * 2 + 1]
        val sx = x0 + px + lean * (h - py)
        val sy = y0 + py
        if (k == 0) segPath.moveTo(sx, sy) else segPath.lineTo(sx, sy)
    }
    segPath.close()
}

/** One digit cell. [off] (if given) draws the unlit segments as a faint ghost. */
internal fun DrawScope.seg7Digit(
    x: Float, y: Float, w: Float, h: Float, t: Float, lean: Float,
    mask: Int, on: Color, off: Color?, halo: Boolean
) {
    for (i in 0 until 7) {
        val lit = ((mask shr i) and 1) == 1
        if (!lit && off == null) continue
        buildSeg(i, x, y, w, h, t, lean)
        if (lit) {
            if (halo) {
                drawPath(segPath, on.copy(alpha = on.alpha * 0.20f), style = Stroke(width = t * 0.60f, join = StrokeJoin.Round))
            }
            drawPath(segPath, on)
        } else if (off != null) {
            drawPath(segPath, off)
        }
    }
}

/**
 * Digits right-aligned in [cells] cells. A '.' lights the decimal point of the
 * digit before it. Every cell also shows its ghost "8." in [off] when given.
 */
internal fun DrawScope.seg7Text(
    text: String, cells: Int,
    x: Float, y: Float, w: Float, h: Float, t: Float, gap: Float, lean: Float,
    on: Color, off: Color?, halo: Boolean
) {
    val masks = ArrayList<Int>()
    val dps = ArrayList<Boolean>()
    for (ch in text) {
        if (ch == '.') {
            if (dps.isNotEmpty()) dps[dps.lastIndex] = true
        } else {
            masks.add(maskFor(ch))
            dps.add(false)
        }
    }
    val start = cells - masks.size
    for (c in 0 until cells) {
        val idx = c - start
        val m = if (idx >= 0 && idx < masks.size) masks[idx] else 0
        val dp = idx >= 0 && idx < dps.size && dps[idx]
        val cx = x + c * (w + gap)
        seg7Digit(cx, y, w, h, t, lean, m, on, off, halo)
        val dpC = Offset(cx + w + gap * 0.45f + lean * t * 0.3f, y + h - t * 0.5f)
        if (dp) {
            if (halo) drawCircle(on.copy(alpha = 0.20f), t * 0.95f, dpC)
            drawCircle(on, t * 0.55f, dpC)
        } else if (off != null) {
            drawCircle(off, t * 0.55f, dpC)
        }
    }
}

/** The two dots of a clock colon, [h] being the height of the digits beside it. */
internal fun DrawScope.seg7Colon(x: Float, y: Float, h: Float, t: Float, lean: Float, on: Color, halo: Boolean) {
    for (f in floatArrayOf(0.30f, 0.70f)) {
        val c = Offset(x + lean * h * (1f - f), y + h * f)
        if (halo) drawCircle(on.copy(alpha = 0.20f), t * 0.95f, c)
        drawCircle(on, t * 0.55f, c)
    }
}

// ---- 5x7 dot matrix --------------------------------------------------------

/**
 * Draws [vis] columns of dot-matrix text starting at column [first] of [cols].
 * With [wrap] the columns repeat (for a scrolling line); otherwise the text just
 * ends. [ghost] (if given) paints the unlit dots of the grid behind it.
 */
internal fun DrawScope.dotRow(
    cols: IntArray, first: Int, vis: Int, wrap: Boolean,
    x: Float, y: Float, pitch: Float, on: Color, ghost: Color?,
    flat: Boolean = false
) {
    // flat = LCD ink: square pixels, no glow
    val dot = pitch * (if (flat) 0.84f else 0.80f)
    val cap = if (flat) StrokeCap.Square else StrokeCap.Round
    val lit = ArrayList<Offset>(vis * 4)
    val dim: ArrayList<Offset>? = if (ghost != null) ArrayList(vis * 7) else null
    for (c in 0 until vis) {
        val idx = first + c
        val v = when {
            cols.isEmpty() -> 0
            wrap -> cols[Math.floorMod(idx, cols.size)]
            idx >= 0 && idx < cols.size -> cols[idx]
            else -> 0
        }
        val px = x + c * pitch + pitch / 2f
        for (r in 0 until 7) {
            val py = y + r * pitch + pitch / 2f
            if (((v shr r) and 1) == 1) lit.add(Offset(px, py)) else dim?.add(Offset(px, py))
        }
    }
    if (dim != null && ghost != null && dim.isNotEmpty()) {
        drawPoints(dim, PointMode.Points, ghost, strokeWidth = dot, cap = cap)
    }
    if (lit.isNotEmpty()) {
        if (!flat) {
            drawPoints(lit, PointMode.Points, on.copy(alpha = on.alpha * 0.22f), strokeWidth = dot * 1.75f, cap = cap)
        }
        drawPoints(lit, PointMode.Points, on, strokeWidth = dot, cap = cap)
    }
}

/** Short text at a fixed spot, no scrolling, no ghost grid. */
internal fun DrawScope.dotLabel(text: String, x: Float, y: Float, pitch: Float, color: Color, flat: Boolean = false) {
    val cols = DotFont.columns(text)
    dotRow(cols, 0, cols.size, false, x, y, pitch, color, null, flat)
}

// ---- Cassette --------------------------------------------------------------

private val PACK = Color(0xFF1C130D)
private val PACK_RIM = Color(0xFF4A3526)
private val HUB = Color(0xFFE0E0DB)
private val HUB_EDGE = Color(0xFF8C8C88)
private val HUB_HOLE = Color(0xFF08080A)

/** Tape pack radius on the take-up (right) reel; [p] is how far through the side the tape is (0..1). */
internal fun tapeRadiusRight(c: FpCassette, p: Float): Float =
    c.packMin + (c.packMax - c.packMin) * p.coerceIn(0f, 1f)

/** The supply reel shrinks as the take-up one grows, so the tape's total area stays the same. */
internal fun tapeRadiusLeft(c: FpCassette, p: Float): Float {
    val total = c.packMin * c.packMin + c.packMax * c.packMax
    val rr = tapeRadiusRight(c, p)
    return sqrt((total - rr * rr).coerceAtLeast(c.packMin * c.packMin))
}

/** Both reels: tape packs, then the spinning hubs. */
internal fun DrawScope.drawCassette(c: FpCassette, angL: Float, angR: Float, p: Float) {
    drawReel(c.left, tapeRadiusLeft(c, p), c.hub, angL)
    drawReel(c.right, tapeRadiusRight(c, p), c.hub, angR)
}

private fun DrawScope.drawReel(reel: FpReel, pack: Float, hub: Float, angle: Float) {
    val ctr = Offset(reel.x, reel.y)
    drawCircle(PACK, pack, ctr)
    drawCircle(PACK_RIM, pack, ctr, style = Stroke(width = 1.8f))
    drawCircle(HUB, hub, ctr)
    drawCircle(HUB_EDGE, hub, ctr, style = Stroke(width = 1.6f))
    drawCircle(HUB_HOLE, hub * 0.5f, ctr)
    rotate(angle, ctr) {
        for (k in 0 until 6) {
            val a = Math.toRadians((60 * k + 30).toDouble())
            val tx = reel.x + (cos(a) * hub * 0.46).toFloat()
            val ty = reel.y + (sin(a) * hub * 0.46).toFloat()
            drawRect(HUB, Offset(tx - 3.2f, ty - 3.2f), Size(6.4f, 6.4f))
        }
    }
}

// ---- Lamps, lever caps -----------------------------------------------------

/** A key's indicator lamp. Off is the dark slot already in the picture, so only "on" draws. */
internal fun DrawScope.drawLed(led: FpLed, tint: Color) {
    val ctr = Offset(led.x, led.y)
    val halfW = led.r + 2.5f
    drawCircle(tint.copy(alpha = 0.14f), led.r * 2.8f, ctr)
    drawCircle(tint.copy(alpha = 0.22f), led.r * 1.6f, ctr)
    drawRoundRect(tint, Offset(led.x - halfW, led.y - 2f), Size(halfW * 2f, 4f), CornerRadius(2f))
    drawRoundRect(
        Color.White.copy(alpha = 0.55f),
        Offset(led.x - halfW * 0.6f, led.y - 0.9f), Size(halfW * 1.2f, 1.8f), CornerRadius(0.9f)
    )
}

/** The moving cap of a slide lever at [db] (+6 at the top of its slot, -6 at the bottom). */
internal fun DrawScope.drawLeverCap(lv: FpLever, db: Float, tint: Color?) {
    val f = ((db + 6f) / 12f).coerceIn(0f, 1f)
    val cy = lv.slot.b - lv.capH / 2f - f * (lv.slot.h - lv.capH)
    val cx = lv.slot.cx
    val tl = Offset(cx - lv.capW / 2f, cy - lv.capH / 2f)
    val size = Size(lv.capW, lv.capH)
    val rad = CornerRadius(7f)
    drawRoundRect(Color.Black.copy(alpha = 0.50f), Offset(tl.x + 2f, tl.y + 4f), size, rad)
    drawRoundRect(
        Brush.verticalGradient(
            listOf(Color(0xFFEDEFF2), Color(0xFFA3A8B0), Color(0xFF666B73)),
            startY = tl.y, endY = tl.y + lv.capH
        ),
        tl, size, rad
    )
    drawRoundRect(Color(0xFF2A2D32), tl, size, rad, style = Stroke(width = 1.4f))
    for (k in -1..1) {
        drawLine(
            Color(0xFF3A3E44),
            Offset(tl.x + 7f, cy + k * 6f), Offset(tl.x + lv.capW - 7f, cy + k * 6f), 1.8f
        )
    }
    if (tint != null) {
        drawRoundRect(tint.copy(alpha = 0.85f), Offset(cx - 5f, cy - 1f), Size(10f, 2f), CornerRadius(1f))
    }
}

package com.joel.wjol

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// The glass of each model faceplate. ModelFaceplate hands every kind of display
// the same [DispCtx]; what each one does with it is its own business.
//
//   SEG7  red/orange LED digits + dot-matrix line (KORVAN)
//   GFX   pixel graphic display: big dot digits, a sunset scene with a spectrum (ZENTRIX)
//   LCD7  positive LCD: dark ink on a lit background, with a small analyzer (AURALINE)
//   DOT   two-line dot-matrix: big frequency and call letters, tags, a message line (HALOTEK)
//   SPEC  big spectrum analyzer beside the frequency (KYOTEX, the double-DIN)
//   VFD   multicolor vacuum-fluorescent look: tuner or CD changer info + analyzer (SONARA)
//
// Every position is written for a reference size and scaled to the glass.
// ---------------------------------------------------------------------------

/** Everything a display might show, gathered once per frame. */
internal class DispCtx(
    val tint: Color,
    val freq: String,
    val call: String,
    val genre: String,
    val year: String,
    val mode: Int,
    val clock: String,
    val rowText: String?,
    val marquee: Float,
    val mono: Boolean,
    val loud: Boolean,
    val nr: Boolean,
    val eq: Int,
    val bars: FloatArray,
    val peaks: FloatArray,
    // CD changer (SONARA)
    val cd: Boolean = false,
    val preset: Int = 0,
    val disc: Int = 0,
    val loaded: BooleanArray = BooleanArray(6),
    val track: Int = 0,
    val trackCount: Int = 0,
    val posSec: Int = 0,
    val search: Int = 0,
    val rpt: Int = 0,
    val rdm: Boolean = false
)

internal fun DrawScope.drawDisplay(d: FpDisp, c: DispCtx) {
    when (d.kind) {
        "SEG7" -> drawSeg7Display(d.rect, c)
        "GFX" -> drawGfxDisplay(d.rect, c)
        "LCD7" -> drawLcdDisplay(d.rect, c)
        "DOT" -> drawDotDisplay(d.rect, c)
        "SPEC" -> drawSpecDisplay(d.rect, c)
        "VFD" -> drawVfdDisplay(d.rect, c)
        else -> Unit
    }
}

/** Frequency / clock text as dot columns, with '.' and ':' squeezed to a narrow cell. */
internal fun bigDigitColumns(text: String): IntArray {
    val out = ArrayList<Int>()
    for (ch in text) {
        val g = DotFont.columns(ch.toString())
        if (ch == '.' || ch == ':') {
            out.add(g[1]); out.add(g[2]); out.add(0)
        } else {
            for (v in g) out.add(v)
        }
    }
    return out.toIntArray()
}

private fun sideTextFor(c: DispCtx): String = when {
    c.mode == 3 -> "TIME"
    c.mode == 1 -> if (c.genre.length <= 10) c.genre else c.call
    else -> c.call
}

/** Draws the row-3 text: still when it fits, scrolling when it does not. */
private fun DrawScope.messageRow(
    text: String, x: Float, y: Float, pitch: Float, vis: Int, marquee: Float, tint: Color, ghost: Color?,
    flat: Boolean = false
) {
    val cols = DotFont.columns(text)
    if (cols.size <= vis) {
        dotRow(cols, 0, vis, false, x, y, pitch, tint, ghost, flat)
    } else {
        val tape = IntArray(cols.size + 2 * DotFont.PITCH_COLS)
        System.arraycopy(cols, 0, tape, 0, cols.size)
        val first = marquee.toInt().mod(tape.size)
        dotRow(tape, first, vis, true, x, y, pitch, tint, ghost, flat)
    }
}

// ---------------------------------------------------------------------------
// SEG7: tags along the top, big digits with the call letters beside them, and a
// dot-matrix line underneath.
// ---------------------------------------------------------------------------
internal fun DrawScope.drawSeg7Display(r: FpRect, c: DispCtx) {
    val tint = c.tint
    val dh = r.h
    val dw = r.w
    val pad = dh * 0.075f
    val ghost = tint.copy(alpha = 0.07f)
    val dimTag = tint.copy(alpha = 0.14f)

    // ---- Row 1: status tags, year on the right ----
    val tagPitch = dh * 0.0150f
    val tagY = r.t + dh * 0.070f
    var tx = r.l + pad
    val tags = listOf(
        "FM" to true,
        (if (c.mono) "MONO" else "ST") to true,
        "LOUD" to c.loud,
        "NR" to c.nr,
        "EQ" to (c.eq != 0)
    )
    for ((label, lit) in tags) {
        dotLabel(label, tx, tagY, tagPitch, if (lit) tint else dimTag)
        tx += (label.length * DotFont.PITCH_COLS + 3) * tagPitch
    }
    val yearW = c.year.length * DotFont.PITCH_COLS * tagPitch
    dotLabel(c.year, r.r - pad - yearW, tagY, tagPitch, tint.copy(alpha = 0.75f))

    // ---- Row 2: digits, with the call letters (or genre, or "TIME") beside them ----
    val cellH = dh * 0.43f
    val cellW = cellH * 0.52f
    val thick = cellH * 0.125f
    val gap = thick * 1.45f
    val lean = 0.14f
    val digitsX = r.l + pad + dh * 0.02f
    val digitsY = r.t + dh * 0.215f
    if (c.mode == 3) {
        val digits = c.clock.replace(":", "")
        seg7Text(digits, 4, digitsX, digitsY, cellW, cellH, thick, gap, lean, tint, ghost, true)
        seg7Colon(digitsX + 2 * (cellW + gap) - gap * 0.5f, digitsY, cellH, thick, lean, tint, true)
    } else {
        seg7Text(c.freq, 4, digitsX, digitsY, cellW, cellH, thick, gap, lean, tint, ghost, true)
        dotLabel(
            "MHZ", digitsX + 4 * (cellW + gap) + gap * 0.2f,
            digitsY + cellH - 7f * tagPitch, tagPitch, tint.copy(alpha = 0.75f)
        )
    }

    val sideText = sideTextFor(c)
    val sideX0 = r.l + dw * 0.695f
    val sideW = r.r - pad - sideX0
    val sideCols = DotFont.columns(sideText)
    val sidePitch = minOf(dh * 0.027f, sideW / (sideText.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
    val sideY = digitsY + (cellH - 7f * sidePitch) / 2f
    val sideX = r.r - pad - sideCols.size * sidePitch + sidePitch
    dotRow(sideCols, 0, sideCols.size, false, sideX, sideY, sidePitch, tint, ghost)

    // ---- Row 3: messages, and the scrolling song in the full mode ----
    val rowPitch = dh * 0.028f
    val vis = ((dw - 2f * pad) / rowPitch).toInt()
    messageRow(c.rowText ?: "", r.l + pad, r.t + dh * 0.725f, rowPitch, vis, c.marquee, tint, ghost)
}

// ---------------------------------------------------------------------------
// GFX: a low-resolution pixel display. Left: tags, big dot digits, call letters,
// a message line. Right: a retro sunset scene with the spectrum analyzer in
// front of it, seen through a pixel grid. Reference size 1100 x 308.
// ---------------------------------------------------------------------------
private val sceneLinePts = ArrayList<Offset>()

internal fun DrawScope.drawGfxDisplay(r: FpRect, c: DispCtx) {
    val u = r.w / 1100f
    val tint = c.tint
    val ghost = tint.copy(alpha = 0.06f)
    val dimTag = tint.copy(alpha = 0.14f)
    translate(r.l, r.t) {
        scale(u, u, Offset.Zero) {
            // ---- tags + year ----
            val tagP = 6f
            var tx = 20f
            val tags = listOf(
                "FM1" to true,
                (if (c.mono) "MONO" else "ST") to true,
                "LOUD" to c.loud,
                "NR" to c.nr,
                "EQ" to (c.eq != 0)
            )
            for ((label, lit) in tags) {
                dotLabel(label, tx, 14f, tagP, if (lit) tint else dimTag)
                tx += (label.length * DotFont.PITCH_COLS + 3) * tagP
            }
            val yearW = c.year.length * DotFont.PITCH_COLS * tagP
            dotLabel(c.year, 785f - yearW, 14f, tagP, tint.copy(alpha = 0.75f))

            // ---- big digits ----
            val big = bigDigitColumns(if (c.mode == 3) c.clock else c.freq)
            val bigP = 19.5f
            // right-aligned in a 27-column field, the width of "100.9", so MHZ never moves
            val bigX = 20f + (27 - big.size).coerceAtLeast(0) * bigP
            dotRow(big, 0, big.size, false, bigX, 76f, bigP, tint, null)
            if (c.mode != 3) dotLabel("MHZ", 24f + 27 * bigP, 76f + 7f * bigP - 7f * 5f, 5f, tint.copy(alpha = 0.75f))

            // ---- call letters / genre, right-aligned under the year ----
            val side = sideTextFor(c)
            val sideCols = DotFont.columns(side)
            val sidePitch = minOf(7.5f, 175f / (side.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
            val sideY = 76f + (7f * bigP - 7f * sidePitch) / 2f - 14f
            dotRow(sideCols, 0, sideCols.size, false, 785f - sideCols.size * sidePitch + sidePitch, sideY, sidePitch, tint, ghost)

            // ---- message line ----
            messageRow(c.rowText ?: "", 20f, 236f, 8f, 90, c.marquee, tint, ghost)

            // ---- the scene ----
            drawGfxScene(800f, 12f, 280f, 284f, c)
        }
    }
}

private fun DrawScope.drawGfxScene(x: Float, y: Float, w: Float, h: Float, c: DispCtx) {
    val tint = c.tint
    val horizon = y + h * 0.56f
    // sky: four bands, brighter toward the horizon
    val bandH = (horizon - y) / 4f
    val bandA = floatArrayOf(0.07f, 0.13f, 0.21f, 0.30f)
    for (i in 0 until 4) {
        drawRect(tint.copy(alpha = bandA[i]), Offset(x, y + i * bandH), Size(w, bandH + 0.5f))
    }
    // sun: a disc sitting on the horizon; its lower half is cut into strips whose gaps widen downward
    val sunR = h * 0.21f
    val sunX = x + w * 0.70f
    val sunY = horizon - sunR * 0.95f
    val strips = 14
    val d = 2f * sunR / strips
    for (k in 0 until strips) {
        val top = sunY - sunR + k * d
        val cut = if (k < 6) 0f else d * (k - 5) / 9f
        val bottom = top + d - cut
        if (bottom <= top || top >= horizon) continue
        val mid = (top + bottom) / 2f - sunY
        val half = sqrt((sunR * sunR - mid * mid).coerceAtLeast(0f))
        if (half > 0f) {
            drawRect(tint.copy(alpha = 0.70f), Offset(sunX - half, top), Size(half * 2f, minOf(bottom, horizon) - top))
        }
    }
    // mountains
    val mt = Path()
    mt.moveTo(x, horizon)
    mt.lineTo(x, horizon - h * 0.12f)
    mt.lineTo(x + w * 0.14f, horizon - h * 0.21f)
    mt.lineTo(x + w * 0.26f, horizon - h * 0.10f)
    mt.lineTo(x + w * 0.40f, horizon - h * 0.27f)
    mt.lineTo(x + w * 0.52f, horizon - h * 0.12f)
    mt.lineTo(x + w * 0.70f, horizon - h * 0.07f)
    mt.lineTo(x + w * 0.86f, horizon - h * 0.19f)
    mt.lineTo(x + w, horizon - h * 0.11f)
    mt.lineTo(x + w, horizon)
    mt.close()
    drawPath(mt, Color(0xFF02040A))
    drawPath(mt, tint.copy(alpha = 0.10f))
    // ground
    drawRect(Color(0xFF02040A), Offset(x, horizon), Size(w, y + h - horizon))
    sceneLinePts.clear()
    var gy = horizon + 7f
    var step = 5f
    while (gy < y + h) {
        sceneLinePts.add(Offset(x, gy)); sceneLinePts.add(Offset(x + w, gy))
        gy += step
        step *= 1.35f
    }
    for (k in -6..6) {
        sceneLinePts.add(Offset(x + w / 2f + k * 14f, horizon))
        sceneLinePts.add(Offset(x + w / 2f + k * 62f, y + h))
    }
    drawPoints(sceneLinePts, PointMode.Lines, tint.copy(alpha = 0.22f), strokeWidth = 1.2f)

    // spectrum: 12 segmented bars standing on the bottom edge
    val barW = 18f
    val gapX = (w - 12f * barW) / 11f
    val segH = 8f
    val segGap = 3.5f
    val maxSeg = 13
    for (i in 0 until 12) {
        val bx = x + i * (barW + gapX)
        val lit = (c.bars[i] * maxSeg).toInt().coerceIn(0, maxSeg)
        for (s in 0 until lit) {
            val top = y + h - (s + 1) * (segH + segGap)
            val a = 0.55f + 0.45f * s / maxSeg
            drawRect(tint.copy(alpha = a), Offset(bx, top), Size(barW, segH))
        }
        val pk = (c.peaks[i] * maxSeg).toInt().coerceIn(0, maxSeg - 1)
        if (pk >= lit && pk > 0) {
            drawRect(Color.White.copy(alpha = 0.9f), Offset(bx, y + h - (pk + 1) * (segH + segGap)), Size(barW, segH * 0.6f))
        }
    }

    // pixel grid over the whole scene
    sceneLinePts.clear()
    var gx = x
    while (gx <= x + w) {
        sceneLinePts.add(Offset(gx, y)); sceneLinePts.add(Offset(gx, y + h))
        gx += 5f
    }
    var gyy = y
    while (gyy <= y + h) {
        sceneLinePts.add(Offset(x, gyy)); sceneLinePts.add(Offset(x + w, gyy))
        gyy += 5f
    }
    drawPoints(sceneLinePts, PointMode.Lines, Color.Black.copy(alpha = 0.30f), strokeWidth = 1.1f)
    drawRoundRect(tint.copy(alpha = 0.35f), Offset(x, y), Size(w, h), CornerRadius(3f), style = Stroke(width = 1.5f))
}

// ---------------------------------------------------------------------------
// LCD7: a positive LCD. The picture's lit layer paints the backlight (so ILLUM
// changes its color); everything here is dark ink on top. Reference 910 x 260.
// ---------------------------------------------------------------------------
private val LCD_INK = Color(0xFF0A1822)

internal fun DrawScope.drawLcdDisplay(r: FpRect, c: DispCtx) {
    val u = r.w / 910f
    val ink = LCD_INK
    val ghost = ink.copy(alpha = 0.07f)
    val dimTag = ink.copy(alpha = 0.11f)
    translate(r.l, r.t) {
        scale(u, u, Offset.Zero) {
            // ---- tags + year ----
            val tagP = 4.6f
            var tx = 26f
            val tags = listOf(
                "FM" to true,
                (if (c.mono) "MONO" else "ST") to true,
                "LOUD" to c.loud,
                "NR" to c.nr,
                "EQ" to (c.eq != 0)
            )
            for ((label, lit) in tags) {
                dotLabel(label, tx, 18f, tagP, if (lit) ink.copy(alpha = 0.90f) else dimTag, true)
                tx += (label.length * DotFont.PITCH_COLS + 3) * tagP
            }
            val yearW = c.year.length * DotFont.PITCH_COLS * tagP
            dotLabel(c.year, 884f - yearW, 18f, tagP, ink.copy(alpha = 0.75f), true)

            // ---- digits ----
            val cellH = 116f
            val cellW = cellH * 0.52f
            val thick = cellH * 0.112f
            val gap = thick * 1.5f
            val lean = 0.12f
            val dx = 30f
            val dy = 62f
            if (c.mode == 3) {
                seg7Text(c.clock.replace(":", ""), 4, dx, dy, cellW, cellH, thick, gap, lean, ink.copy(alpha = 0.90f), ghost, false)
                seg7Colon(dx + 2 * (cellW + gap) - gap * 0.5f, dy, cellH, thick, lean, ink.copy(alpha = 0.90f), false)
            } else {
                seg7Text(c.freq, 4, dx, dy, cellW, cellH, thick, gap, lean, ink.copy(alpha = 0.90f), ghost, false)
                dotLabel("MHZ", dx + 4 * (cellW + gap) + 2f, dy + cellH - 7f * 4.4f, 4.4f, ink.copy(alpha = 0.75f), true)
            }

            // ---- call letters / genre ----
            val side = sideTextFor(c)
            val sideCols = DotFont.columns(side)
            val sideP = minOf(8f, 230f / (side.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
            val sideY = dy + (cellH - 7f * sideP) / 2f
            dotRow(sideCols, 0, sideCols.size, false, 640f - sideCols.size * sideP + sideP, sideY, sideP, ink.copy(alpha = 0.90f), ghost, true)

            // ---- analyzer ----
            val barW = 13f
            val gapX = (226f - 12f * barW) / 11f
            val segH = 10.5f
            val pitchY = 14.1f
            val bottom = 198f
            for (i in 0 until 12) {
                val bx = 658f + i * (barW + gapX)
                val lit = (c.bars[i] * 10f).toInt().coerceIn(0, 10)
                val pk = (c.peaks[i] * 10f).toInt().coerceIn(0, 9)
                for (sg in 0 until 10) {
                    val on = sg < lit || (sg == pk && pk >= lit && pk > 0)
                    drawRect(
                        if (on) ink.copy(alpha = 0.88f) else ghost,
                        Offset(bx, bottom - (sg + 1) * pitchY + 3.6f), Size(barW, segH)
                    )
                }
            }

            // ---- divider + message line ----
            drawRect(ink.copy(alpha = 0.40f), Offset(26f, 208f), Size(858f, 1.6f))
            messageRow(c.rowText ?: "", 26f, 214f, 5.6f, 152, c.marquee, ink.copy(alpha = 0.90f), ghost, true)
        }
    }
}

// ---------------------------------------------------------------------------
// DOT: two lines of dot-matrix. Top line: the frequency and the call letters,
// with the status tags in a block at the right. Bottom line: messages and the
// scrolling song. Reference 1170 x 200.
// ---------------------------------------------------------------------------
internal fun DrawScope.drawDotDisplay(r: FpRect, c: DispCtx) {
    val u = r.w / 1170f
    val tint = c.tint
    val ghost = tint.copy(alpha = 0.06f)
    val dim = tint.copy(alpha = 0.14f)
    translate(r.l, r.t) {
        scale(u, u, Offset.Zero) {
            val bigP = 12f
            val big = bigDigitColumns(if (c.mode == 3) c.clock else c.freq)
            dotRow(big, 0, big.size, false, 30f + (27 - big.size).coerceAtLeast(0) * bigP, 14f, bigP, tint, null)
            if (c.mode != 3) dotLabel("MHZ", 34f + 27 * bigP, 14f + 7f * bigP - 7f * 5f, 5f, tint.copy(alpha = 0.75f))

            val side = sideTextFor(c)
            val sideCols = DotFont.columns(side)
            val sideP = minOf(bigP, 380f / (side.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
            dotRow(sideCols, 0, sideCols.size, false, 480f, 14f + (7f * bigP - 7f * sideP) / 2f, sideP, tint, ghost)

            // status tags, three rows at the right
            val tp = 4.6f
            val x0 = 890f
            dotLabel("FM1", x0, 14f, tp, tint)
            val yearW = c.year.length * DotFont.PITCH_COLS * tp
            dotLabel(c.year, 1146f - yearW, 14f, tp, tint.copy(alpha = 0.75f))
            dotLabel(if (c.mono) "MONO" else "ST", x0, 52f, tp, tint)
            dotLabel("LOUD", x0 + 30 * tp, 52f, tp, if (c.loud) tint else dim)
            dotLabel("NR", x0, 90f, tp, if (c.nr) tint else dim)
            dotLabel("EQ", x0 + 30 * tp, 90f, tp, if (c.eq != 0) tint else dim)

            messageRow(c.rowText ?: "", 30f, 130f, 8.4f, 131, c.marquee, tint, ghost)
        }
    }
}

// ---------------------------------------------------------------------------
// SPEC: the tall unit's glass. Frequency and station on the left, a big
// 12-band analyzer on the right, a message line underneath. Reference 1290 x 390.
// ---------------------------------------------------------------------------
internal fun DrawScope.drawSpecDisplay(r: FpRect, c: DispCtx) {
    val u = r.w / 1290f
    val tint = c.tint
    val ghost = tint.copy(alpha = 0.06f)
    val dim = tint.copy(alpha = 0.14f)
    val hot = Color(
        red = tint.red + (1f - tint.red) * 0.55f,
        green = tint.green + (1f - tint.green) * 0.55f,
        blue = tint.blue + (1f - tint.blue) * 0.55f
    )
    translate(r.l, r.t) {
        scale(u, u, Offset.Zero) {
            // ---- tags + year ----
            val tagP = 6f
            var tx = 30f
            val tags = listOf(
                "FM1" to true,
                (if (c.mono) "MONO" else "ST") to true,
                "LOUD" to c.loud,
                "NR" to c.nr,
                "EQ" to (c.eq != 0)
            )
            for ((label, lit) in tags) {
                dotLabel(label, tx, 16f, tagP, if (lit) tint else dim)
                tx += (label.length * DotFont.PITCH_COLS + 3) * tagP
            }
            val yearW = c.year.length * DotFont.PITCH_COLS * tagP
            dotLabel(c.year, 1262f - yearW, 16f, tagP, tint.copy(alpha = 0.75f))

            // ---- big frequency / clock ----
            val bigP = 14f
            val big = bigDigitColumns(if (c.mode == 3) c.clock else c.freq)
            dotRow(big, 0, big.size, false, 30f + (27 - big.size).coerceAtLeast(0) * bigP, 66f, bigP, tint, null)
            if (c.mode != 3) dotLabel("MHZ", 36f + 27 * bigP, 66f + 7f * bigP - 7f * 5.5f, 5.5f, tint.copy(alpha = 0.75f))

            // ---- station ----
            val side = sideTextFor(c)
            val sideCols = DotFont.columns(side)
            val sideP = minOf(10f, 480f / (side.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
            dotRow(sideCols, 0, sideCols.size, false, 30f, 190f, sideP, tint, ghost)

            // ---- analyzer ----
            val bw = 44f
            val gx = (700f - 12f * bw) / 11f
            val segs = 16
            val segH = 11.5f
            val pitchY = 15.25f
            val bottom = 66f + 244f
            for (i in 0 until 12) {
                val bx = 560f + i * (bw + gx)
                val lit = (c.bars[i] * segs).toInt().coerceIn(0, segs)
                val pk = (c.peaks[i] * segs).toInt().coerceIn(0, segs - 1)
                for (sg in 0 until segs) {
                    val on = sg < lit
                    val peak = !on && sg == pk && pk > 0
                    val col = when {
                        peak -> hot
                        !on -> ghost
                        sg >= 13 -> hot
                        else -> tint.copy(alpha = 0.50f + 0.50f * sg / 12f)
                    }
                    drawRect(col, Offset(bx, bottom - (sg + 1) * pitchY + 3.75f), Size(bw, segH))
                }
            }

            // ---- message line ----
            drawRect(tint.copy(alpha = 0.30f), Offset(30f, 314f), Size(1232f, 1.6f))
            messageRow(c.rowText ?: "", 30f, 326f, 8.0f, 153, c.marquee, tint, ghost)
        }
    }
}

// ---------------------------------------------------------------------------
// VFD: the CD changer's glass. Multicolor like a vacuum-fluorescent tube: the
// main text follows ILLUM, the extras are fixed cyan / yellow / magenta, and the
// analyzer runs green to yellow to red. Reference 1290 x 330.
// ---------------------------------------------------------------------------
private val VFD_YELLOW = Color(0xFFFFE04A)
private val VFD_MAGENTA = Color(0xFFFF5AD2)
private val VFD_GREEN = Color(0xFF4CFF7A)
private val VFD_RED = Color(0xFFFF4A3A)

internal fun DrawScope.drawVfdDisplay(r: FpRect, c: DispCtx) {
    val u = r.w / 1290f
    val tint = c.tint
    val ghost = tint.copy(alpha = 0.06f)
    val dim = tint.copy(alpha = 0.14f)
    translate(r.l, r.t) {
        scale(u, u, Offset.Zero) {
            // ---- tags ----
            val tagP = 5.5f
            var tx = 30f
            val tags = listOf(
                (if (c.cd) "CD" else "TUNER") to true,
                (if (c.rpt == 2) "RPT1" else "RPT") to (c.rpt != 0),
                "RDM" to c.rdm,
                "LOUD" to c.loud,
                "EQ" to (c.eq != 0),
                "MONO" to c.mono
            )
            for ((label, lit) in tags) {
                dotLabel(label, tx, 14f, tagP, if (lit) (if (label == "CD" || label == "TUNER") VFD_YELLOW else tint) else dim)
                tx += (label.length * DotFont.PITCH_COLS + 3) * tagP
            }
            val yearW = c.year.length * DotFont.PITCH_COLS * tagP
            if (!c.cd) dotLabel(c.year, 1262f - yearW, 14f, tagP, VFD_MAGENTA.copy(alpha = 0.85f))

            // ---- main line ----
            val bigP = 14f
            if (c.cd) {
                val hasDisc = c.trackCount > 0
                val trk = if (hasDisc) String.format(java.util.Locale.US, "%02d", c.track + 1) else "--"
                val t = if (hasDisc) String.format(java.util.Locale.US, "%d:%02d", c.posSec / 60, c.posSec % 60) else "-:--"
                val big = bigDigitColumns(if (c.mode == 3) c.clock else "$trk $t")
                dotRow(big, 0, big.size, false, 30f, 60f, bigP, tint, null)
                dotLabel("TRK", 30f, 170f, 5f, VFD_GREEN.copy(alpha = 0.8f))
                val side = if (c.search != 0) (if (c.search > 0) "FF >>" else "<< REW") else "DISC ${c.disc + 1}"
                val sc = DotFont.columns(side)
                dotRow(sc, 0, sc.size, false, 520f, 60f + (7f * bigP - 7f * 9f) / 2f, 9f, VFD_YELLOW, ghost)
            } else {
                val big = bigDigitColumns(if (c.mode == 3) c.clock else c.freq)
                dotRow(big, 0, big.size, false, 30f + (27 - big.size).coerceAtLeast(0) * bigP, 60f, bigP, tint, null)
                if (c.mode != 3) dotLabel("MHZ", 36f + 27 * bigP, 60f + 7f * bigP - 7f * 5f, 5f, tint.copy(alpha = 0.75f))
                val side = sideTextFor(c)
                val sc = DotFont.columns(side)
                val sp = minOf(9f, 250f / (side.length.coerceAtLeast(1) * DotFont.PITCH_COLS))
                dotRow(sc, 0, sc.size, false, 520f, 60f + (7f * bigP - 7f * sp) / 2f, sp, VFD_YELLOW, ghost)
            }

            // ---- six disc / preset boxes ----
            for (i in 0 until 6) {
                val x = 30f + i * 118f
                val sel = if (c.cd) i == c.disc else i == c.preset
                val have = if (c.cd) c.loaded[i] else true
                val col = when {
                    sel -> VFD_MAGENTA
                    have -> tint.copy(alpha = 0.55f)
                    else -> dim
                }
                drawRoundRect(col, Offset(x, 196f), Size(100f, 4f), CornerRadius(2f))
                dotLabel((i + 1).toString(), x + 6f, 205f, 6f, col)
                if (sel) drawRoundRect(VFD_MAGENTA.copy(alpha = 0.16f), Offset(x, 196f), Size(100f, 46f), CornerRadius(4f))
            }

            // ---- analyzer ----
            val bw = 28f
            val gx = 5f
            val segs = 12
            val pitchY = 15f
            val bottom = 160f
            for (i in 0 until 12) {
                val bx = 790f + i * (bw + gx)
                val lit = (c.bars[i] * segs).toInt().coerceIn(0, segs)
                val pk = (c.peaks[i] * segs).toInt().coerceIn(0, segs - 1)
                for (sg in 0 until segs) {
                    val on = sg < lit
                    val peak = !on && sg == pk && pk > 0
                    val col = when {
                        peak -> tint
                        !on -> ghost
                        sg >= 10 -> VFD_RED
                        sg >= 7 -> VFD_YELLOW
                        else -> VFD_GREEN
                    }
                    drawRect(col, Offset(bx, bottom - (sg + 1) * pitchY + 2f), Size(bw, 11f))
                }
            }

            // ---- message line ----
            drawRect(tint.copy(alpha = 0.30f), Offset(30f, 252f), Size(1232f, 1.6f))
            messageRow(c.rowText ?: "", 30f, 266f, 8.0f, 153, c.marquee, VFD_GREEN, ghost)
        }
    }
}

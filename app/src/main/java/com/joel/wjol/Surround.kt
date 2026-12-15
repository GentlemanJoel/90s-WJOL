package com.joel.wjol

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath

/** The trim around the faceplate. Works with every faceplate. */
enum class Surround(val label: String) {
    GLOSSY("Glossy black"), GRAY("Gray vinyl"), DARK("Dark gray vinyl"), DASH("Dash panel")
}

const val KEY_SURROUND = "surround"

object SurroundState {
    var current by mutableStateOf(Surround.GLOSSY)
        private set

    fun load(context: Context) {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SURROUND, null)
        current = Surround.values().firstOrNull { it.name == id } ?: Surround.GLOSSY
    }

    fun choose(context: Context, s: Surround) {
        current = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SURROUND, s.name).apply()
    }
}

/** A small repeating grain: random light and dark specks, made once. */
private fun grainTile(): ImageBitmap {
    val n = 96
    val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    val rnd = java.util.Random(7)
    for (y in 0 until n) for (x in 0 until n) {
        val v = rnd.nextInt(100)
        val argb = when {
            v < 22 -> (rnd.nextInt(46) shl 24) or 0x000000
            v < 40 -> (rnd.nextInt(34) shl 24) or 0xFFFFFF
            else -> 0
        }
        bmp.setPixel(x, y, argb)
    }
    return bmp.asImageBitmap()
}

/**
 * Draws the chosen surround over everything OUTSIDE the faceplate: the screen is
 * covered except a rounded hole where the unit is. (imgW, imgH) is the picture,
 * (unit) the faceplate's rectangle in picture pixels. Glossy black draws nothing,
 * since the faceplate screens already sit on black.
 */
@Composable
fun SurroundOverlay(
    surround: Surround,
    imgW: Float, imgH: Float,
    unitL: Float, unitT: Float, unitR: Float, unitB: Float,
    cornerPx: Float,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    if (surround == Surround.GLOSSY) return
    val tile = remember { grainTile() }
    BoxWithConstraints(modifier) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val sc = minOf(wPx / imgW, hPx / imgH)
        val left = (wPx - imgW * sc) / 2f
        val top = (hPx - imgH * sc) / 2f
        val ux0 = left + unitL * sc; val uy0 = top + unitT * sc
        val ux1 = left + unitR * sc; val uy1 = top + unitB * sc
        Canvas(Modifier.fillMaxSize()) {
            val base = when (surround) {
                Surround.GRAY -> Color(0xFF4B4D52)
                Surround.DARK -> Color(0xFF26282B)
                else -> Color(0xFF1B1D20)
            }
            val hole = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                addRoundRect(RoundRect(ux0, uy0, ux1, uy1, CornerRadius(cornerPx * sc)))
            }
            clipPath(hole) {
                drawRect(base)
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent, Color.Black.copy(alpha = 0.25f))))
                drawRect(ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)))
            }
            // thin shadow line where the unit meets the surround
            drawRoundRect(
                Color.Black.copy(alpha = 0.55f), Offset(ux0 - 2f, uy0 - 2f), Size(ux1 - ux0 + 4f, uy1 - uy0 + 4f),
                CornerRadius(cornerPx * sc + 2f), style = Stroke(width = 3f)
            )
            if (surround == Surround.DASH) drawDash(ux0, ux1, uy1)
        }
    }
}

/** Heating/cooling buttons and a vent slot in the band under the unit. */
private fun DrawScope.drawDash(ux0: Float, ux1: Float, unitBottom: Float) {
    val band = size.height - unitBottom
    if (band < 36f) return
    val cy = unitBottom + band / 2f
    val cx = size.width / 2f
    val slotH = minOf(26f, band * 0.34f)
    val slotW = size.width * 0.26f
    drawRoundRect(Color(0xFF0A0B0C), Offset(cx - slotW / 2, cy - slotH / 2), Size(slotW, slotH), CornerRadius(slotH / 2))
    val slats = 3
    for (i in 1..slats) {
        val y = cy - slotH / 2 + slotH * i / (slats + 1)
        drawLine(Color(0xFF3A3D42), Offset(cx - slotW / 2 + slotH * 0.5f, y), Offset(cx + slotW / 2 - slotH * 0.5f, y), 2f)
    }
    val r = minOf(15f, band * 0.22f)
    fun btn(x: Float, kind: Int) {
        drawCircle(Color(0xFF0C0D0E), r + 3f, Offset(x, cy))
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF4A4D52), Color(0xFF2B2D31)), cy - r, cy + r), r, Offset(x, cy))
        val g = Color(0xFFB9BEC6)
        when (kind) {
            0 -> drawLine(g, Offset(x - r * 0.45f, cy), Offset(x + r * 0.45f, cy), 2.4f)               // minus
            1 -> { drawLine(g, Offset(x - r * 0.45f, cy), Offset(x + r * 0.45f, cy), 2.4f); drawLine(g, Offset(x, cy - r * 0.45f), Offset(x, cy + r * 0.45f), 2.4f) }
            2 -> drawCircle(g, r * 0.32f, Offset(x, cy), style = Stroke(2.2f))                          // fan / recirculate
        }
    }
    val gap = r * 3.0f
    // left of the vent: fan - / fan + / A/C ; right of the vent: temp - / temp +
    val lx = cx - slotW / 2 - r * 3.2f
    btn(lx, 2); btn(lx - gap, 1); btn(lx - gap * 2, 0)
    val rx = cx + slotW / 2 + r * 3.2f
    btn(rx, 0); btn(rx + gap, 1)
    // little blue / red marks above the temperature keys
    drawCircle(Color(0xFF4A90D9), 2.6f, Offset(rx, cy - r - 8f))
    drawCircle(Color(0xFFE0553C), 2.6f, Offset(rx + gap, cy - r - 8f))
}

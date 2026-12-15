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
    GLOSSY("Glossy black"), GRAY("Gray vinyl"), DARK("Dark gray vinyl"), ROUND("Rounded inset"), STEP("Stepped bezel")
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

/** Free space (px) the unit is shrunk by on every side so a rounded surround has room to show. */
fun surroundPad(s: Surround, screenW: Float): Float = when (s) {
    Surround.ROUND -> screenW * 0.028f
    Surround.STEP -> screenW * 0.045f
    else -> 0f
}

/**
 * Draws the chosen surround over everything OUTSIDE the faceplate: the screen is
 * covered except a rounded hole where the unit is. (imgW, imgH) is the picture,
 * (unit) the faceplate's rectangle in picture pixels. Glossy black draws nothing,
 * since the faceplate screens already sit on black. [fit] gives the model
 * faceplates' scale and position; without it the picture is fitted whole.
 * ROUND and STEP carve a recessed, rounded pocket around the unit.
 */
@Composable
fun SurroundOverlay(
    surround: Surround,
    imgW: Float, imgH: Float,
    unitL: Float, unitT: Float, unitR: Float, unitB: Float,
    cornerPx: Float,
    modifier: Modifier = Modifier.fillMaxSize(),
    fit: ((Float, Float) -> FpFit)? = null
) {
    if (surround == Surround.GLOSSY) return
    val tile = remember { grainTile() }
    BoxWithConstraints(modifier) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val f = fit?.invoke(wPx, hPx) ?: minOf(wPx / imgW, hPx / imgH).let { FpFit(it, (wPx - imgW * it) / 2f, (hPx - imgH * it) / 2f) }
        val sc = f.sc
        val ux0 = f.left + unitL * sc; val uy0 = f.top + unitT * sc
        val ux1 = f.left + unitR * sc; val uy1 = f.top + unitB * sc
        val rounded = surround == Surround.ROUND || surround == Surround.STEP
        val m = if (rounded) minOf(surroundPad(surround, wPx), ux0, uy0, wPx - ux1, hPx - uy1).coerceAtLeast(0f) else 0f
        Canvas(Modifier.fillMaxSize()) {
            val base = when (surround) {
                Surround.GRAY -> Color(0xFF4B4D52)
                Surround.DARK -> Color(0xFF26282B)
                Surround.ROUND -> Color(0xFF34363A)
                Surround.STEP -> Color(0xFF3F4146)
                else -> Color(0xFF1B1D20)
            }
            val screen = androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)
            val unitR = CornerRadius(cornerPx * sc)
            val unitRect = androidx.compose.ui.geometry.Rect(ux0, uy0, ux1, uy1)
            val outsideUnit = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(screen); addRoundRect(RoundRect(unitRect, unitR))
            }
            if (!rounded || m < 4f) {
                clipPath(outsideUnit) {
                    drawRect(base)
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent, Color.Black.copy(alpha = 0.25f))))
                    drawRect(ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)))
                }
                drawRoundRect(
                    Color.Black.copy(alpha = 0.55f), Offset(ux0 - 2f, uy0 - 2f), Size(ux1 - ux0 + 4f, uy1 - uy0 + 4f),
                    CornerRadius(cornerPx * sc + 2f), style = Stroke(width = 3f)
                )
                return@Canvas
            }
            // Rounded pocket: the vinyl has a big rounded opening, and a dark recess sits between it and the unit.
            val oRect = androidx.compose.ui.geometry.Rect(ux0 - m, uy0 - m, ux1 + m, uy1 + m)
            val oRad = CornerRadius(cornerPx * sc + m * 1.1f)
            val outsideOuter = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(screen); addRoundRect(RoundRect(oRect, oRad))
            }
            val outerPath = Path().apply { addRoundRect(RoundRect(oRect, oRad)) }
            clipPath(outsideOuter) {
                drawRect(base)
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.28f))))
                drawRect(ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)))
            }
            clipPath(outsideUnit) {
                clipPath(outerPath) {
                    drawRect(Color(0xFF070809))
                    // light falls from the top: the top and left of the recess are darker, the bottom catches a little light
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent, Color.White.copy(alpha = 0.07f)), oRect.top, oRect.bottom))
                }
            }
            // lip of the opening: dark line on top, thin highlight below it
            drawRoundRect(Color.Black.copy(alpha = 0.7f), oRect.topLeft, oRect.size, oRad, style = Stroke(width = 3f))
            drawRoundRect(Color.White.copy(alpha = 0.16f), Offset(oRect.left, oRect.top + 3f), oRect.size, oRad, style = Stroke(width = 1.5f))
            if (surround == Surround.STEP) {
                // a second, shallower step inside the first
                val m2 = m * 0.5f
                val sRect = androidx.compose.ui.geometry.Rect(ux0 - m2, uy0 - m2, ux1 + m2, uy1 + m2)
                val sRad = CornerRadius(cornerPx * sc + m2 * 1.1f)
                clipPath(outsideUnit) {
                    clipPath(Path().apply { addRoundRect(RoundRect(sRect, sRad)) }) {
                        drawRect(Color(0xFF17181A))
                        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent, Color.White.copy(alpha = 0.10f)), sRect.top, sRect.bottom))
                    }
                }
                drawRoundRect(Color.Black.copy(alpha = 0.6f), sRect.topLeft, sRect.size, sRad, style = Stroke(width = 2f))
                drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(sRect.left, sRect.top + 2.5f), sRect.size, sRad, style = Stroke(width = 1.2f))
            }
            drawRoundRect(
                Color.Black.copy(alpha = 0.55f), Offset(ux0 - 2f, uy0 - 2f), Size(ux1 - ux0 + 4f, uy1 - uy0 + 4f),
                CornerRadius(cornerPx * sc + 2f), style = Stroke(width = 3f)
            )
        }
    }
}

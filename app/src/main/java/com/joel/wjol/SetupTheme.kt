package com.joel.wjol

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// The Setup screen's 90s look, taken from the app icon: near-black ground,
// banner purple, hot yellow, hot pink and teal. Only Setup uses this; the
// faceplates and the drawn themes keep their own colors.
// ---------------------------------------------------------------------------
object Pal90s {
    val bgTop = Color(0xFF0D0A1F)
    val bgBottom = Color(0xFF1C0F3D)
    val panel = Color(0xFF1A1236)
    val cardHead = Color(0xFF2B1363)
    val cardBody = Color(0xFF211447)
    val chip = Color(0xFF120B2B)
    val chipOff = Color(0xFF33226B)

    val yellow = Color(0xFFFFE62E)
    val pink = Color(0xFFFF2E9F)
    val teal = Color(0xFF2FD9C5)
    val violet = Color(0xFF7B3FE4)
    val violetDeep = Color(0xFF4B2C95)
    val lavender = Color(0xFFC9B8F5)
    val white = Color(0xFFFFFFFF)

    val backdrop: Brush = Brush.verticalGradient(listOf(bgTop, bgBottom))

    /** For Material pieces inside Setup (menus, slider ticks, ripples). */
    val scheme = darkColorScheme(
        primary = yellow, onPrimary = Color.Black,
        secondary = pink, onSecondary = Color.Black,
        tertiary = teal, onTertiary = Color.Black,
        background = bgTop, onBackground = white,
        surface = panel, onSurface = white,
        surfaceVariant = cardBody, onSurfaceVariant = lavender,
        outline = violet
    )
}

/** "90s" in yellow with a pink drop shadow, "WJOL" in white with violet - the icon's lettering. */
@Composable
fun SetupLogo() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "90s",
            color = Pal90s.yellow,
            fontSize = 32.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            style = TextStyle(shadow = Shadow(Pal90s.pink, Offset(3f, 3f), 0f))
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = "WJOL",
            color = Pal90s.white,
            fontSize = 32.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            style = TextStyle(shadow = Shadow(Pal90s.violet, Offset(3f, 3f), 0f))
        )
    }
}

/** Thin yellow - pink - teal stripe that sits under the header. */
@Composable
fun StripeBar() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Brush.horizontalGradient(listOf(Pal90s.yellow, Pal90s.pink, Pal90s.teal)))
    )
}

/** One selectable option in the left column (glass style, dash, preset style). */
@Composable
fun SetupChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 9.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Pal90s.chip)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Pal90s.pink else Pal90s.violetDeep,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 10.dp)
    ) {
        Text(
            label,
            color = if (selected) Pal90s.yellow else Pal90s.white,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

/** A faceplate in the model picker: its picture, name and one line about it. */
@Composable
fun FaceplateTile(title: String, subtitle: String, thumb: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 9.dp)
            .clip(shape)
            .background(Pal90s.chip)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Pal90s.pink else Pal90s.violetDeep,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Image(
            painter = painterResource(thumb),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
        )
        Spacer(Modifier.height(5.dp))
        Text(
            title,
            color = if (selected) Pal90s.yellow else Pal90s.white,
            fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
        Text(subtitle, color = Pal90s.lavender, fontSize = 10.sp, maxLines = 2)
    }
}

@Composable
fun setupSliderColors() = SliderDefaults.colors(
    thumbColor = Pal90s.yellow,
    activeTrackColor = Pal90s.pink,
    inactiveTrackColor = Pal90s.violetDeep,
    activeTickColor = Pal90s.chip,
    inactiveTickColor = Pal90s.violet
)

@Composable
fun setupSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Pal90s.pink,
    checkedTrackColor = Pal90s.chip,
    checkedBorderColor = Pal90s.pink,
    uncheckedThumbColor = Color(0xFFB4B2C0),
    uncheckedTrackColor = Pal90s.chip,
    uncheckedBorderColor = Pal90s.violet
)

/** Compact toggle: the stock switch scaled down, laid out at its smaller size. */
@Composable
fun SetupSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Box(Modifier.size(width = 38.dp, height = 22.dp), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = setupSwitchColors(),
            modifier = Modifier.requiredSize(52.dp, 32.dp).scale(0.72f)
        )
    }
}

/**
 * Faint Memphis confetti in the lower right of a panel: a zigzag, an outlined
 * triangle, a lightning bolt, dots and a plus sign in the icon's colors. It is
 * drawn behind the controls, so whatever sits on top simply covers it.
 */
fun Modifier.memphisConfetti(): Modifier = this.drawBehind {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    if (w < 150f * u || h < 130f * u) return@drawBehind
    val line = 2.5f * u

    // Triangle, teal outline.
    val cx = w - 38f * u
    val cy = h - 46f * u
    val r = 18f * u
    val tri = Path()
    tri.moveTo(cx, cy - r)
    tri.lineTo(cx + r * 0.9f, cy + r * 0.7f)
    tri.lineTo(cx - r * 0.9f, cy + r * 0.7f)
    tri.close()
    drawPath(tri, Pal90s.teal.copy(alpha = 0.30f), style = Stroke(width = line))

    // Zigzag, pink.
    val zx = w - 128f * u
    val zy = h - 20f * u
    val zig = Path()
    zig.moveTo(zx, zy)
    for (i in 1..8) {
        zig.lineTo(zx + i * 8f * u, zy - (if (i % 2 == 1) 7f * u else 0f))
    }
    drawPath(zig, Pal90s.pink.copy(alpha = 0.34f), style = Stroke(width = line))

    // Lightning bolt, yellow.
    val bx = w - 92f * u
    val by = h - 88f * u
    val bolt = Path()
    bolt.moveTo(bx + 5f * u, by)
    bolt.lineTo(bx, by + 10f * u)
    bolt.lineTo(bx + 4f * u, by + 10f * u)
    bolt.lineTo(bx + 1f * u, by + 20f * u)
    bolt.lineTo(bx + 10f * u, by + 7f * u)
    bolt.lineTo(bx + 5.5f * u, by + 7f * u)
    bolt.lineTo(bx + 9f * u, by)
    bolt.close()
    drawPath(bolt, Pal90s.yellow.copy(alpha = 0.30f))

    // Dots and a plus sign.
    drawCircle(Pal90s.yellow.copy(alpha = 0.30f), 3f * u, Offset(w - 16f * u, h - 92f * u))
    drawCircle(Pal90s.violet.copy(alpha = 0.40f), 5f * u, Offset(w - 66f * u, h - 36f * u))
    drawCircle(Pal90s.pink.copy(alpha = 0.30f), 3f * u, Offset(w - 118f * u, h - 58f * u))
    val px = w - 22f * u
    val py = h - 18f * u
    drawLine(Pal90s.teal.copy(alpha = 0.34f), Offset(px - 5f * u, py), Offset(px + 5f * u, py), line)
    drawLine(Pal90s.teal.copy(alpha = 0.34f), Offset(px, py - 5f * u), Offset(px, py + 5f * u), line)
}

/**
 * A field of Saved-by-the-Bell style shapes (triangles, squiggles, bolts, rings,
 * plus signs, dots, squares) scattered over the whole area, dim enough to stay
 * behind the controls. One shape per jittered grid cell, seeded so it never
 * moves. Drawn once per size change; nothing animates.
 */
fun Modifier.bellBackdrop(seed: Int = 1, cell: Float = 62f, strength: Float = 1f): Modifier = this.drawBehind {
    val u = 1.dp.toPx()
    val rnd = java.util.Random(seed.toLong() * 7919L)
    val cols = (size.width / (cell * u)).toInt() + 1
    val rows = (size.height / (cell * u)).toInt() + 1
    val palette = listOf(Pal90s.teal, Pal90s.pink, Pal90s.yellow, Pal90s.violet, Pal90s.lavender)
    for (gy in 0 until rows) for (gx in 0 until cols) {
        val cx = (gx + 0.2f + rnd.nextFloat() * 0.6f) * cell * u
        val cy = (gy + 0.2f + rnd.nextFloat() * 0.6f) * cell * u
        val kind = rnd.nextInt(8)
        val col = palette[rnd.nextInt(palette.size)].copy(alpha = (0.10f + rnd.nextFloat() * 0.07f) * strength)
        val ang = rnd.nextFloat() * 360f
        val s = (9f + rnd.nextFloat() * 9f) * u
        val line = 2.2f * u
        rotate(ang, Offset(cx, cy)) {
            when (kind) {
                0 -> { // triangle outline
                    val p = Path()
                    p.moveTo(cx, cy - s); p.lineTo(cx + s * 0.9f, cy + s * 0.7f); p.lineTo(cx - s * 0.9f, cy + s * 0.7f); p.close()
                    drawPath(p, col, style = Stroke(width = line))
                }
                1 -> { // squiggle
                    val p = Path()
                    p.moveTo(cx - s * 1.4f, cy)
                    for (i in 1..6) p.lineTo(cx - s * 1.4f + i * s * 0.47f, cy + (if (i % 2 == 1) -s * 0.45f else 0f))
                    drawPath(p, col, style = Stroke(width = line))
                }
                2 -> { // lightning bolt
                    val p = Path()
                    p.moveTo(cx + s * 0.3f, cy - s); p.lineTo(cx - s * 0.5f, cy + s * 0.1f); p.lineTo(cx, cy + s * 0.1f)
                    p.lineTo(cx - s * 0.3f, cy + s); p.lineTo(cx + s * 0.6f, cy - s * 0.2f); p.lineTo(cx + s * 0.1f, cy - s * 0.2f); p.close()
                    drawPath(p, col)
                }
                3 -> drawCircle(col, s * 0.8f, Offset(cx, cy), style = Stroke(width = line))   // ring
                4 -> drawCircle(col, s * 0.4f, Offset(cx, cy))                                  // dot
                5 -> { // plus
                    drawLine(col, Offset(cx - s * 0.6f, cy), Offset(cx + s * 0.6f, cy), line)
                    drawLine(col, Offset(cx, cy - s * 0.6f), Offset(cx, cy + s * 0.6f), line)
                }
                6 -> drawRect(col, Offset(cx - s * 0.6f, cy - s * 0.6f), androidx.compose.ui.geometry.Size(s * 1.2f, s * 1.2f), style = Stroke(width = line)) // square
                else -> { // half moon arc
                    drawArc(col, 0f, 180f, false, Offset(cx - s, cy - s * 0.5f), androidx.compose.ui.geometry.Size(s * 2f, s * 1.4f), style = Stroke(width = line))
                }
            }
        }
    }
}

/** Thin vertical divider used between the header sections. */
@Composable
fun HeaderDivider() {
    Box(Modifier.width(1.dp).height(20.dp).background(Pal90s.violetDeep))
}


/** Thick rounded "<" caret, drawn so it is exactly centered in its box. */
@Composable
fun BackCaret(color: Color, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 22.dp) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = w * 0.17f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.66f, h * 0.12f)
            lineTo(w * 0.28f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.88f)
        }
        drawPath(
            p, color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
    }
}

package com.joel.wjol

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// The photo faceplate.
//
// One picture of a head unit fills the screen, and the app's real controls are
// invisible boxes sitting exactly on top of the pictured ones. Every position
// below is a FRACTION of the source picture, so the same numbers work at any
// screen size - and swapping in a differently-sized picture of the same unit
// only means editing these numbers, nothing else.
//
// Measured against headunit_on.png (2172 x 724).
// ---------------------------------------------------------------------------
object HeadUnitArt {

    const val IMG_W = 2172f
    const val IMG_H = 724f

    /** Fractional rectangle within the picture. */
    data class Spot(val l: Float, val t: Float, val r: Float, val b: Float) {
        val w: Float get() = r - l
        val h: Float get() = b - t
    }

    private fun spot(l: Float, t: Float, r: Float, b: Float) =
        Spot(l / IMG_W, t / IMG_H, r / IMG_W, b / IMG_H)

    /** The green glass. Everything the radio "displays" is drawn in here. */
    val LCD = spot(452f, 262f, 1140f, 512f)

    /** Six preset buttons, top row then bottom row - same order as STATIONS. */
    val PRESETS = listOf(
        spot(1185f, 262f, 1305f, 385f),
        spot(1337f, 262f, 1457f, 385f),
        spot(1490f, 262f, 1610f, 385f),
        spot(1185f, 408f, 1305f, 530f),
        spot(1337f, 408f, 1457f, 530f),
        spot(1490f, 408f, 1610f, 530f),
    )

    val PREV = spot(1655f, 262f, 1890f, 385f)
    val NEXT = spot(1655f, 408f, 1890f, 530f)
    val POWER = spot(1880f, 272f, 2095f, 490f)

    /** Volume knob - pressing it opens Setup, the way a real head unit opens its menu. */
    val KNOB = spot(222f, 302f, 448f, 528f)

    /** The blank plate above the presets, used for the station name badge. */
    val PLATE = spot(1723f, 134f, 2035f, 203f)

    /** The metal unit itself, dimmed as a whole when the radio is off. */
    val UNIT = spot(60f, 60f, 2112f, 664f)
}

private val LCD_BRIGHT = Color(0xFF8CFF96)
private val LCD_DIM = Color(0xFF50B95F)

/**
 * What each photo theme puts on the glass.
 *
 * Faceplate 1 (the default) shows the frequency and the station's **call
 * letters**, the way a set with no RDS would once you knew the dial.
 * Faceplate 2 is the same glass with the genre on the second line instead.
 * Faceplate 3 shows everything the radio knows. The plate in the top-right
 * window always reads 90s WJOL on all three, because double-tapping it is
 * what ejects the unit - the gesture needs the same target either way.
 */
private data class GlassStyle(
    val showYear: Boolean,
    val showTrack: Boolean,
    val useCallLetters: Boolean
)

private fun glassStyleFor(theme: Theme): GlassStyle = when (theme) {
    Theme.HEADUNIT_CALL ->
        GlassStyle(showYear = false, showTrack = false, useCallLetters = true)
    Theme.HEADUNIT ->
        GlassStyle(showYear = false, showTrack = false, useCallLetters = false)
    else ->
        GlassStyle(showYear = true, showTrack = true, useCallLetters = false)
}

/** How long an arrow has to be held before it stops being a tap and starts seeking. */
private const val SEEK_HOLD_MS = 350L

/**
 * Tap steps one station; press and hold rolls the dial instead, and letting
 * go drops onto whatever is nearest. Written as a raw pointer loop rather
 * than detectTapGestures because that one releases its press scope as soon as
 * the long-press timer fires, which would end the scan while the finger is
 * still down.
 */
private fun Modifier.seekButton(
    engine: RadioEngine,
    context: android.content.Context,
    direction: Int
): Modifier = this.pointerInput(direction) {
    coroutineScope {
        val scope = this
        awaitPointerEventScope {
            while (true) {
                awaitFirstDown(requireUnconsumed = false)
                var scanning = false
                val holdJob = scope.launch {
                    delay(SEEK_HOLD_MS)
                    scanning = true
                    engine.startScan(direction)
                }
                val up = waitForUpOrCancellation()
                holdJob.cancel()
                if (scanning) {
                    engine.stopScan()
                } else if (up != null) {
                    // A null here means the gesture was cancelled rather than
                    // released, which should not count as a press.
                    Sfx.click(context)
                    engine.stepStation(direction)
                }
            }
        }
    }
}

/**
 * Full-screen photo faceplate.
 *
 * The picture is 3:1 and the phone is about 2.17:1, so it is fitted to the
 * screen's width and the leftover strips above and below are filled by
 * stretching the picture's own vinyl edges - which makes the seam invisible
 * instead of leaving black bars.
 *
 * The faceplate can also be taken off. Double-tap the 90s WJOL plate and it
 * slides out, leaving the empty mounting cage behind it - the second picture,
 * shot on the same vinyl at the same size so the dash never moves. Tapping the
 * cage slides it back in, unpowered, the way a real detachable face behaves.
 * Ejecting kills the radio, since there is nothing left to control it with.
 */
@Composable
fun HeadUnitFaceplate(
    engine: RadioEngine,
    theme: Theme,
    stationIndex: Int,
    year: String,
    currentSong: Song?,
    isCommercial: Boolean,
    hasFolder: Boolean,
    loading: Boolean,
    isPoweredOn: Boolean,
    isMounted: Boolean,
    onMountedChange: (Boolean) -> Unit,
    onOpenSetup: () -> Unit
) {
    val style = glassStyleFor(theme)
    val context = LocalContext.current

    // The car can turn the radio on without touching the phone. A playing
    // radio with its face off would be a state no real unit can be in, so the
    // faceplate goes back on by itself in that case.
    LaunchedEffect(isPoweredOn) {
        if (isPoweredOn && !isMounted) onMountedChange(true)
    }

    // If the screen goes away with a finger still on a seek button, the scan
    // would otherwise be left running with nothing to end it.
    DisposableEffect(Unit) {
        onDispose { engine.cancelScan() }
    }

    // 0 = fully out of the slot, 1 = seated. Everything the faceplate draws
    // fades and slides on this one value.
    val seated by animateFloatAsState(
        targetValue = if (isMounted) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "faceplateSeated"
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF15171A))
    ) {
        // Fit to width: the picture keeps its shape and no control is cropped.
        val drawnW: Dp = maxWidth
        val drawnH: Dp = maxWidth * (HeadUnitArt.IMG_H / HeadUnitArt.IMG_W)
        val top: Dp = (maxHeight - drawnH) / 2

        // Stretched vinyl above and below, then the picture itself over the seams.
        if (top > 0.dp) {
            VinylEdge(Modifier.fillMaxWidth().size(maxWidth, top + 2.dp), topEdge = true)
            VinylEdge(
                Modifier
                    .offset(y = top + drawnH - 2.dp)
                    .size(maxWidth, maxHeight - top - drawnH + 2.dp),
                topEdge = false
            )
        }

        // The empty cage sits underneath at all times; the faceplate is drawn
        // over it and fades out of the way when ejected.
        Image(
            painter = painterResource(R.drawable.headunit_off_mount),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.offset(y = top).size(drawnW, drawnH)
        )

        if (seated > 0.01f) {
            Image(
                painter = painterResource(R.drawable.headunit_on),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset(x = drawnW * 0.05f * (1f - seated), y = top)
                    .size(drawnW, drawnH)
                    .alpha(seated)
            )
        }

        fun spot(s: HeadUnitArt.Spot): Modifier = Modifier
            .offset(x = drawnW * s.l, y = top + drawnH * s.t)
            .size(drawnW * s.w, drawnH * s.h)

        // ---- Ejected: the only thing that works is putting it back on ----
        if (!isMounted) {
            Box(spot(HeadUnitArt.UNIT).clickable {
                Sfx.click(context)
                onMountedChange(true)
            })
            return@BoxWithConstraints
        }

        // ---- Off: darken the unit, kill the display, dim the power ring ----
        if (!isPoweredOn) {
            Box(spot(HeadUnitArt.UNIT).background(Color.Black.copy(alpha = 0.38f)))
            Box(
                spot(HeadUnitArt.LCD)
                    .clip(RoundedCornerShape(drawnH * 0.012f))
                    .background(Color.Black.copy(alpha = 0.72f))
            )
            Box(
                spot(HeadUnitArt.POWER)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            )
        }

        // ---- The display ----
        if (isPoweredOn) {
            val density = LocalDensity.current
            val lcdH = drawnH * HeadUnitArt.LCD.h
            // While seeking, the glass shows the dial rolling rather than the
            // station it left behind.
            val scanning = engine.scanActive
            val station = STATIONS[stationIndex]
            val freqLine = if (scanning) engine.scanFreqText else station.freq
            val secondLine = when {
                scanning -> "SEEKING"
                style.useCallLetters -> station.call
                else -> station.name.uppercase()
            }
            Column(
                modifier = spot(HeadUnitArt.LCD).padding(
                    horizontal = lcdH * 0.10f,
                    vertical = lcdH * 0.05f
                ),
                verticalArrangement =
                    if (style.showTrack) Arrangement.Top else Arrangement.Center
            ) {
                if (style.showTrack) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = freqLine,
                            color = LCD_BRIGHT,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = with(density) { (lcdH * 0.34f).toSp() },
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.TopStart)
                        )
                        if (style.showYear) {
                            Text(
                                text = year,
                                color = LCD_DIM,
                                fontFamily = FontFamily.Monospace,
                                fontSize = with(density) { (lcdH * 0.15f).toSp() },
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                        }
                    }
                    Text(
                        text = secondLine,
                        color = LCD_BRIGHT,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = with(density) { (lcdH * 0.16f).toSp() },
                        maxLines = 1
                    )
                    MarqueeLine(
                        text = if (scanning) "SEEKING..."
                               else headUnitStatus(hasFolder, loading, currentSong, isCommercial),
                        color = LCD_DIM,
                        fontSize = with(density) { (lcdH * 0.13f).toSp() }
                    )
                } else {
                    // Station only, centred on the glass and sized up to use the
                    // room the year and track line used to take.
                    Text(
                        text = freqLine,
                        color = LCD_BRIGHT,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = with(density) { (lcdH * 0.46f).toSp() },
                        maxLines = 1
                    )
                    Text(
                        text = secondLine,
                        color = LCD_BRIGHT,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = with(density) { (lcdH * 0.22f).toSp() },
                        maxLines = 1
                    )
                }
            }
        }

        // ---- Preset buttons: glow + number on the lit one ----
        HeadUnitArt.PRESETS.forEachIndexed { i, s ->
            val lit = isPoweredOn && i == stationIndex
            Box(
                modifier = spot(s)
                    .clip(RoundedCornerShape(drawnH * 0.022f))
                    .background(
                        if (lit) Color(0xFF46FF78).copy(alpha = 0.32f) else Color.Transparent
                    )
                    .clickable {
                        Sfx.click(context)
                        engine.selectStation(i)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = (i + 1).toString(),
                    color = if (lit) LCD_BRIGHT else Color(0xFF9BA5A5),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = with(LocalDensity.current) { (drawnH * s.h * 0.40f).toSp() }
                )
            }
        }

        // ---- Station up / down (hold to seek), power, and the Setup knob ----
        Box(spot(HeadUnitArt.PREV).seekButton(engine, context, -1))
        Box(spot(HeadUnitArt.NEXT).seekButton(engine, context, 1))
        Box(
            spot(HeadUnitArt.POWER).clip(CircleShape)
                .clickable { Sfx.click(context); engine.togglePower() }
        )
        Box(
            spot(HeadUnitArt.KNOB).clip(CircleShape)
                .clickable { Sfx.click(context); onOpenSetup() }
        )

        // ---- The 90s WJOL plate. Double-tap it to take the faceplate off;
        // the radio goes with it, since nothing is left to work it. ----
        Box(
            spot(HeadUnitArt.PLATE).pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        Sfx.click(context)
                        engine.powerOff()
                        onMountedChange(false)
                    }
                )
            },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "90s WJOL",
                color = if (isPoweredOn) LCD_DIM else Color(0xFF3E4745),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = with(LocalDensity.current) {
                    (drawnH * HeadUnitArt.PLATE.h * 0.46f).toSp()
                },
                maxLines = 1
            )
        }
    }
}

/**
 * A slice of the picture's own vinyl, stretched to cover the strip above or
 * below the fitted picture so the dashboard appears to run off the screen.
 */
@Composable
private fun VinylEdge(modifier: Modifier, topEdge: Boolean) {
    Image(
        painter = painterResource(
            if (topEdge) R.drawable.headunit_edge_top else R.drawable.headunit_edge_bottom
        ),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = modifier
    )
}

private fun headUnitStatus(
    hasFolder: Boolean,
    loading: Boolean,
    song: Song?,
    isCommercial: Boolean
): String = when {
    !hasFolder -> "NO FOLDER - PRESS THE KNOB FOR SETUP"
    loading -> "TUNING..."
    isCommercial -> "ADVERTISEMENT"
    else -> song?.let { "${it.artist} - ${it.title}" } ?: "NO SONGS FOR THIS STATION"
}

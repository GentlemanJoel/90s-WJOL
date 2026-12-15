package com.joel.wjol

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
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
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// The photo faceplate.
//
// One picture of a head unit fills the screen, and the app's real controls are
// invisible boxes sitting exactly on top of the pictured ones. Every position
// is a FRACTION of the picture (see HuLayouts.kt, generated), so the same
// numbers work at any screen size and each faceplate size has its own set.
// ---------------------------------------------------------------------------

private val LCD_BRIGHT = Color(0xFF8CFF96)
private val LCD_DIM = Color(0xFF50B95F)

/**
 * What each photo theme puts on the glass.
 *
 * Faceplate 1 (the default) shows the frequency and the station's **call
 * letters**, the way a set with no RDS would once you knew the dial.
 * Faceplate 2 is the same glass with the genre on the second line instead.
 * Faceplate 3 shows everything the radio knows. The plate in the top-right
 * window always reads 90s WJOL on all of them.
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

/** How long an arrow has to be held before the scan starts (shorter is a tap). */
private const val SEEK_HOLD_MS = 350L

/**
 * Tap steps one station. Press and keep holding and, after a moment, the dial
 * scans on its own to the next station in that direction (wrapping at the
 * ends of the band) without waiting for release. A press while it is scanning
 * stops it.
 */
internal fun Modifier.seekButton(
    engine: RadioEngine,
    context: android.content.Context,
    direction: Int,
    onPress: (Boolean) -> Unit = {}
): Modifier = this.pointerInput(direction) {
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown(requireUnconsumed = false)
            onPress(true)
            // A press while the dial is already rolling just stops it.
            if (engine.scanActive) {
                engine.stopScan()
                waitForUpOrCancellation()
                onPress(false)
                continue
            }
            // Hold long enough and the scan starts right away, finger still
            // down. Let go sooner and it is a tap that steps one station.
            // true = released early, false = cancelled, null = still held.
            val released = withTimeoutOrNull(SEEK_HOLD_MS) {
                waitForUpOrCancellation() != null
            }
            when (released) {
                true -> {
                    Sfx.click(context)
                    engine.stepStation(direction)
                }
                false -> Unit
                null -> {
                    Sfx.click(context)
                    engine.startScan(direction)
                    // Swallow the lift so it does not also count as a press.
                    waitForUpOrCancellation()
                    engine.releaseSeek()
                }
            }
            onPress(false)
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
    sizeIndex: Int,
    alpinePresets: Boolean,
    onMountedChange: (Boolean) -> Unit,
    onOpenSetup: () -> Unit
) {
    val style = glassStyleFor(theme)
    val context = LocalContext.current
    val layout = HuLayouts.get(sizeIndex)

    // The car can turn the radio on without touching the phone. A playing
    // radio with its face off would be a state no real unit can be in, so the
    // faceplate goes back on by itself in that case.
    LaunchedEffect(isPoweredOn) {
        if (isPoweredOn && !isMounted) {
            Sfx.latch(context)
            onMountedChange(true)
        }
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
    // 1 = the powered-off picture (every green glow dimmed to one level) is
    // showing; 0 = the lit picture.
    val offFade by animateFloatAsState(
        targetValue = if (isPoweredOn) 0f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "faceplateOff"
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(if (layout.black) Color.Black else Color(0xFF15171A))
    ) {
        // Fit to width: the picture keeps its shape and is centred vertically.
        val drawnW: Dp = maxWidth
        val drawnH: Dp = maxWidth * (layout.imgH / layout.imgW)
        val top: Dp = (maxHeight - drawnH) / 2

        // Stretched vinyl above and below, then the picture itself over the seams.
        if (top > 0.dp && !layout.black) {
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
            painter = painterResource(layout.mount),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(y = top)
                .size(drawnW, drawnH)
        )

        fun spot(s: HuSpot): Modifier = Modifier
            .offset(x = drawnW * s.l, y = top + drawnH * s.t)
            .size(drawnW * s.w, drawnH * s.h)

        // ---- The faceplate. Picture, glass, key legends and plate all live in
        // ONE layer, so going in or coming out it slides and fades as a single
        // solid piece instead of the parts arriving at different times. ----
        if (seated > 0.01f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = drawnW.toPx() * 0.05f * (1f - seated)
                        alpha = seated
                    }
            ) {
                Image(
                    painter = painterResource(layout.on),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(y = top)
                        .size(drawnW, drawnH)
                )
                if (offFade > 0.01f) {
                    Image(
                        painter = painterResource(layout.off),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .offset(y = top)
                            .size(drawnW, drawnH)
                            .alpha(offFade)
                    )
                }

                // ---- Off: the baked picture above already dims the unit and
                // every green glow to one level; the glass gets blacked out here.
                if (!isPoweredOn) {
                    Box(
                        spot(layout.lcd)
                            .clip(RoundedCornerShape(drawnH * 0.012f))
                            .background(Color.Black.copy(alpha = 0.72f))
                    )
                }

                // ---- The display ----
                if (isPoweredOn) {
                    val density = LocalDensity.current
                    val lcdH = drawnH * layout.lcd.h
                    // While seeking, the glass shows the dial rolling rather than
                    // the station it left behind.
                    val scanning = engine.scanActive
                    val station = STATIONS[stationIndex]
                    val freqLine = if (scanning) engine.scanFreqText else station.freq
                    val secondLine = when {
                        scanning -> "SEEKING"
                        style.useCallLetters -> station.call
                        else -> station.name.uppercase()
                    }
                    Column(
                        modifier = spot(layout.lcd).padding(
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
                            // Station only, centred on the glass and sized up to
                            // use the room the year and track line used to take.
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

                // ---- Preset keys (what they look like; the touch targets are
                // below, outside the layer) ----
                // Classic: only the selected one lights. Alpine: while the radio
                // is on every key is backlit a dim green and the selected one is
                // bright. With the radio off the numbers read as printed legends.
                layout.presets.forEachIndexed { i, s ->
                    val selected = isPoweredOn && i == stationIndex
                    val backlit = isPoweredOn && alpinePresets
                    Box(
                        modifier = spot(s)
                            .clip(RoundedCornerShape(drawnH * 0.022f))
                            .background(
                                when {
                                    // Selected: solid bright green, same as the power icon.
                                    selected -> Color(0xFF2BFF4F).copy(alpha = 0.88f)
                                    backlit -> Color(0xFF1F7A38).copy(alpha = 0.45f)
                                    else -> Color.Transparent
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (i + 1).toString(),
                            color = when {
                                selected -> Color(0xFF04210C)
                                backlit -> Color(0xFF8FD3A1)    // soft lit green
                                isPoweredOn -> Color(0xFF8E9996) // classic, unlit key
                                else -> Color(0xFF6F7A77)       // radio off: printed legend
                            },
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = with(LocalDensity.current) { (drawnH * s.h * 0.40f).toSp() }
                        )
                    }
                }

                // ---- The 90s WJOL plate (a label only; it does not eject) ----
                Box(
                    spot(layout.plate),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "90s WJOL",
                        color = if (isPoweredOn) LCD_BRIGHT else Color(0xFF4B5A57),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = with(LocalDensity.current) {
                            (drawnH * layout.plate.h * 0.66f).toSp()
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // ---- Ejected: the only thing that works is putting it back on ----
        if (!isMounted) {
            Box(spot(layout.unit).clickable {
                Sfx.latch(context)
                onMountedChange(true)
            })
            return@BoxWithConstraints
        }

        // ---- Touch targets: invisible boxes over the pictured controls ----
        layout.presets.forEachIndexed { i, s ->
            Box(
                spot(s)
                    .clip(RoundedCornerShape(drawnH * 0.022f))
                    .clickable {
                        Sfx.click(context)
                        engine.selectStation(i)
                    }
            )
        }

        // Station up / down (hold to seek), power, and the Setup knob
        Box(spot(layout.prev).seekButton(engine, context, -1))
        Box(spot(layout.next).seekButton(engine, context, 1))
        Box(
            spot(layout.power).clip(CircleShape)
                .clickable { Sfx.click(context); engine.togglePower() }
        )
        Box(
            spot(layout.knob).clip(CircleShape)
                .clickable { Sfx.click(context); onOpenSetup() }
        )

        // Eject key (on the plate above the slider). Takes the faceplate off;
        // the radio goes with it, since nothing is left to work it. Tap the
        // empty mount to put it back.
        Box(
            spot(layout.eject)
                .clip(RoundedCornerShape(drawnH * 0.02f))
                .clickable {
                    Sfx.eject(context)
                    engine.powerOff()
                    onMountedChange(false)
                }
        )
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

internal fun headUnitStatus(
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

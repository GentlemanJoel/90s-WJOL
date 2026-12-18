package com.joel.wjol

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// The model faceplate screen (v2.11.0).
//
// Same idea as the original photo faceplate (HeadUnit.kt): one picture fills
// the screen, invisible boxes sit on the pictured controls, and the unit can be
// ejected and put back. What is new is that the picture is only the chassis -
// the display, lamps, tape reels and lever caps are drawn live on top of it,
// and most of the extra keys do something (see act()).
// ---------------------------------------------------------------------------

/** Display modes the DISP key steps through. */
private const val DISP_MODES = 4

/** Preset scan dwell. */
private const val PSCAN_MS = 5000L

/** Plain state the animation loop moves forward (reels, scrolling line). */
internal class FpAnim {
    var reelL = 0f
    var reelR = 0f
    var marquee = 0f

    /** Spectrum bars (0..1) and their falling peak markers. */
    val bars = FloatArray(FaceFx.SPECTRUM_BANDS)
    val peaks = FloatArray(FaceFx.SPECTRUM_BANDS)
    private val hold = IntArray(FaceFx.SPECTRUM_BANDS)

    /** Bars jump up with the audio and fall back slowly; peaks hang a moment, then drop. */
    fun stepBars(live: Boolean) {
        for (i in bars.indices) {
            val v = if (live) FaceFx.spectrum[i] else 0f
            bars[i] = if (v > bars[i]) bars[i] + (v - bars[i]) * 0.7f else maxOf(bars[i] - 0.05f, v)
            if (bars[i] >= peaks[i]) {
                peaks[i] = bars[i]
                hold[i] = 14
            } else if (hold[i] > 0) {
                hold[i]--
            } else {
                peaks[i] = maxOf(peaks[i] - 0.025f, bars[i])
            }
        }
    }

    fun step(dt: Float, speedMul: Float, rev: Boolean, p: Float, cas: FpCassette?) {
        marquee += dt * 14f
        if (cas != null) {
            val dir = if (rev) 1f else -1f
            reelL = (reelL + dir * speedMul * 3900f / tapeRadiusLeft(cas, p) * dt) % 360f
            reelR = (reelR + dir * speedMul * 3900f / tapeRadiusRight(cas, p) * dt) % 360f
        }
    }
}

/** How far through the cassette side the tape is: it creeps from 0 to 1 over 45 minutes, then flips. */
private fun tapeProgress(rev: Boolean): Float {
    val sec = (System.currentTimeMillis() / 1000L) % 2700L
    val p = sec / 2700f
    return if (rev) 1f - p else p
}

private fun clockNow(): String {
    val c = java.util.Calendar.getInstance()
    var h = c.get(java.util.Calendar.HOUR)
    if (h == 0) h = 12
    return String.format(java.util.Locale.US, "%d:%02d", h, c.get(java.util.Calendar.MINUTE))
}

/** A tap that also reports finger-down / finger-up, for the pressed look. */
private fun Modifier.keyTap(onDown: (Boolean) -> Unit, onTap: () -> Unit): Modifier =
    this.pointerInput(Unit) {
        detectTapGestures(
            onPress = {
                onDown(true)
                tryAwaitRelease()
                onDown(false)
            },
            onTap = { onTap() }
        )
    }

@Composable
fun ModelFaceplate(
    engine: RadioEngine,
    model: FpModel,
    stationIndex: Int,
    year: String,
    currentSong: Song?,
    isCommercial: Boolean,
    hasFolder: Boolean,
    loading: Boolean,
    isPoweredOn: Boolean,
    isMounted: Boolean,
    setupOpen: Boolean,
    onMountedChange: (Boolean) -> Unit,
    onOpenSetup: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    // The car can switch the radio on without touching the phone; a playing
    // radio with its face off is not a state a real unit can be in.
    LaunchedEffect(isPoweredOn) {
        if (isPoweredOn && !isMounted) {
            Sfx.latch(context)
            onMountedChange(true)
        }
    }
    DisposableEffect(Unit) {
        onDispose { engine.cancelScan() }
    }

    // ---- What the keys have been set to ----
    var tintIdx by remember(model.id) {
        mutableIntStateOf(
            prefs.getInt("fpm_tint_${model.id}", model.tintIndex).coerceIn(0, FpTints.colors.lastIndex)
        )
    }
    var dispMode by remember(model.id) {
        mutableIntStateOf(prefs.getInt("fpm_disp_${model.id}", 0).coerceIn(0, DISP_MODES - 1))
    }
    var hideYear by remember(model.id) { mutableStateOf(prefs.getBoolean("fpm_noyear_${model.id}", false)) }
    var mono by remember { mutableStateOf(FaceFx.mono) }
    var loud by remember { mutableStateOf(FaceFx.loud) }
    var nr by remember { mutableStateOf(FaceFx.nr) }
    var eq by remember { mutableIntStateOf(FaceFx.eqPreset) }
    var bassDb by remember { mutableFloatStateOf(RadioEffects.bassDb) }
    var trebleDb by remember { mutableFloatStateOf(RadioEffects.trebleDb) }
    var pscan by remember { mutableStateOf(false) }
    var reverse by remember { mutableStateOf(false) }
    var pressedFn by remember { mutableStateOf<String?>(null) }
    var flashText by remember { mutableStateOf<String?>(null) }
    var flashStamp by remember { mutableLongStateOf(0L) }
    var clockText by remember { mutableStateOf(clockNow()) }

    // Setup can change bass and treble too; pick its values up when it closes.
    LaunchedEffect(setupOpen) {
        if (!setupOpen) {
            bassDb = RadioEffects.bassDb
            trebleDb = RadioEffects.trebleDb
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockNow()
            delay(1000)
        }
    }
    LaunchedEffect(flashStamp) {
        if (flashStamp != 0L) {
            delay(1800)
            flashText = null
        }
    }

    // Preset scan: every few seconds on to the next preset until something else is pressed.
    LaunchedEffect(pscan, isPoweredOn) {
        if (!pscan) return@LaunchedEffect
        if (!isPoweredOn) {
            pscan = false
            return@LaunchedEffect
        }
        while (true) {
            delay(PSCAN_MS)
            engine.stepStation(1)
        }
    }

    val tint = FpTints.colors[tintIdx]
    val scanning = engine.scanActive

    // ---- Animation clock ----
    val anim = remember { FpAnim() }
    val tick = remember { mutableLongStateOf(0L) }
    val hasSpectrum = model.disp.hasSpectrum
    val needsTick = isPoweredOn && isMounted && !setupOpen &&
        (model.cassette != null || hasSpectrum || dispMode == 2 || !hasFolder || engine.source == Source.CD)
    // The audio chain only does the spectrum sums while a display is showing it.
    DisposableEffect(hasSpectrum && needsTick) {
        FaceFx.spectrumWanted = hasSpectrum && needsTick
        onDispose { FaceFx.spectrumWanted = false }
    }
    val speedMul by rememberUpdatedState(if (scanning) 6f else 1f)
    val reverseNow by rememberUpdatedState(reverse)
    LaunchedEffect(needsTick) {
        if (!needsTick) {
            tick.longValue = SystemClock.uptimeMillis()
            return@LaunchedEffect
        }
        var last = SystemClock.uptimeMillis()
        while (true) {
            delay(33)
            val now = SystemClock.uptimeMillis()
            val dt = ((now - last) / 1000f).coerceAtMost(0.25f)
            last = now
            anim.step(dt, speedMul, reverseNow, tapeProgress(reverseNow), model.cassette)
            if (hasSpectrum) anim.stepBars(!engine.muted)
            tick.longValue = now
        }
    }
    val statusText = headUnitStatus(hasFolder, loading, currentSong, isCommercial)
    LaunchedEffect(statusText, dispMode) { anim.marquee = 0f }

    // ---- Keys ----
    fun flash(msg: String) {
        flashText = msg
        flashStamp = SystemClock.uptimeMillis()
    }

    fun act(fn: String) {
        if (fn.length == 2 && fn[0] == 'P' && fn[1] in '1'..'6') {
            pscan = false
            Sfx.click(context)
            engine.selectStation(fn[1] - '1')
            return
        }
        when (fn) {
            "PWR" -> {
                pscan = false
                Sfx.click(context)
                engine.togglePower()
            }
            "EJECT" -> {
                pscan = false
                Sfx.eject(context)
                engine.powerOff()
                onMountedChange(false)
            }
            "SETUP" -> {
                Sfx.click(context)
                onOpenSetup()
            }
            "YEAR" -> {
                Sfx.click(context)
                hideYear = !hideYear
                prefs.edit().putBoolean("fpm_noyear_${model.id}", hideYear).apply()
                flash(if (hideYear) "YEAR OFF" else "YEAR ON")
            }
            "ILLUM" -> {
                Sfx.click(context)
                tintIdx = (tintIdx + 1) % FpTints.colors.size
                prefs.edit().putInt("fpm_tint_${model.id}", tintIdx).apply()
                flash("ILLUM " + FpTints.names[tintIdx].uppercase())
            }
            else -> {
                // The rest only work while the radio is on, like the real thing.
                if (!isPoweredOn) return
                Sfx.click(context)
                when (fn) {
                    "BAND" -> {
                        val ny = YEARS[(YEARS.indexOf(year) + 1).mod(YEARS.size)]
                        engine.changeYear(ny)
                        flash("BAND $ny")
                    }
                    "LOUD" -> {
                        loud = !loud
                        FaceFx.setLoud(context, loud)
                        flash(if (loud) "LOUD ON" else "LOUD OFF")
                    }
                    "EQ" -> {
                        eq = (eq + 1) % FaceFx.EQ_NAMES.size
                        FaceFx.setEq(context, eq)
                        flash("EQ " + FaceFx.EQ_NAMES[eq])
                    }
                    "DISP" -> {
                        dispMode = (dispMode + 1) % DISP_MODES
                        prefs.edit().putInt("fpm_disp_${model.id}", dispMode).apply()
                        flash("DISP " + (dispMode + 1))
                    }
                    "MUTE" -> {
                        engine.toggleMute()
                        flash(if (engine.muted) "MUTE" else "MUTE OFF")
                    }
                    "PSCAN" -> {
                        pscan = !pscan
                        flash(if (pscan) "P.SCAN" else "P.SCAN OFF")
                    }
                    "NR" -> {
                        nr = !nr
                        FaceFx.setNr(context, nr)
                        flash(if (nr) "NR ON" else "NR OFF")
                    }
                    "MONO" -> {
                        mono = !mono
                        FaceFx.setMono(context, mono)
                        flash(if (mono) "MONO" else "STEREO")
                    }
                    "REV" -> {
                        reverse = !reverse
                        flash(if (reverse) "REV" else "FWD")
                    }
                    "SRC" -> {
                        if (!engine.cdUnit) {
                            flash("NO CD UNIT")
                        } else {
                            engine.toggleSource()
                            flash(if (engine.source == Source.CD) "CD" else "TUNER")
                        }
                    }
                    "RPT" -> {
                        if (engine.source == Source.CD) {
                            engine.toggleRepeat()
                            flash("RPT " + listOf("OFF", "DISC", "TRACK")[engine.cdRepeat])
                        } else flash("CD ONLY")
                    }
                    "RDM" -> {
                        if (engine.source == Source.CD) {
                            engine.toggleRandom()
                            flash(if (engine.cdRandom) "RANDOM" else "RANDOM OFF")
                        } else flash("CD ONLY")
                    }
                }
            }
        }
    }

    val actNow by rememberUpdatedState<(String) -> Unit>({ fn -> act(fn) })

    // ---- Pictures ----
    val baseImg = ImageBitmap.imageResource(model.base)
    val litImg = ImageBitmap.imageResource(model.lit)
    val glassImg = ImageBitmap.imageResource(model.glass)

    val seated by animateFloatAsState(
        targetValue = if (isMounted) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "faceplateSeated"
    )
    // Off, the illumination does not go fully dark: a dim glow stays, like the
    // original faceplate's dim green.
    val litAlpha by animateFloatAsState(
        targetValue = if (isPoweredOn) 1f else 0.12f,
        animationSpec = tween(durationMillis = 180),
        label = "faceplateLit"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
    ) {
        val density = LocalDensity.current
        // Fit the whole picture on screen (width-limited for the 1-DIN ones,
        // height-limited for a double-DIN).
        val fit = model.fit(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), surroundPad(SurroundState.current, constraints.maxWidth.toFloat()))
        val sc = fit.sc
        val drawnWpx = model.imgW * sc
        val drawnHpx = model.imgH * sc
        val leftPx = fit.left
        val topPx = fit.top
        fun px2dp(v: Float): Dp = with(density) { v.toDp() }

        fun spot(r: FpRect): Modifier = Modifier
            .offset(px2dp(leftPx + r.l * sc), px2dp(topPx + r.t * sc))
            .size(px2dp(r.w * sc), px2dp(r.h * sc))

        val pictureBox: Modifier = Modifier
            .offset(px2dp(leftPx), px2dp(topPx))
            .size(px2dp(drawnWpx), px2dp(drawnHpx))

        // The empty mount sits underneath at all times.
        Image(
            painter = painterResource(model.mount),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .then(pictureBox)
        )

        if (seated > 0.01f) {
            Box(
                // unbounded: the picture is wider than the screen (the unit fills the width), so it must not be clamped
                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).then(pictureBox).graphicsLayer {
                    translationX = drawnWpx * 0.05f * (1f - seated)
                    alpha = seated
                }
            ) {
                // 1. chassis + illumination
                Canvas(Modifier.fillMaxSize()) {
                    val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                    drawImage(baseImg, dstSize = dst, filterQuality = FilterQuality.Medium)
                    val a = litAlpha
                    if (a > 0.01f) {
                        val hazy = FpStyle.isHazy(model.id)
                        drawImage(
                            litImg,
                            dstSize = dst,
                            alpha = if (hazy) a * 0.8f else a,
                            colorFilter = ColorFilter.tint(tint, BlendMode.Modulate),
                            blendMode = BlendMode.Plus,
                            filterQuality = FilterQuality.Medium
                        )
                        if (hazy) {
                            // Aged backlight: the same light bleeds outward in two soft halos.
                            for ((grow, k) in listOf(0.016f to 0.30f, 0.04f to 0.16f)) {
                                val gw = (dst.width * grow).roundToInt()
                                val gh = (dst.height * grow).roundToInt()
                                drawImage(
                                    litImg,
                                    dstOffset = androidx.compose.ui.unit.IntOffset(-gw, -gh),
                                    dstSize = IntSize(dst.width + 2 * gw, dst.height + 2 * gh),
                                    alpha = a * k,
                                    colorFilter = ColorFilter.tint(tint, BlendMode.Modulate),
                                    blendMode = BlendMode.Plus,
                                    filterQuality = FilterQuality.Low
                                )
                            }
                        }
                    }
                }

                // 2. everything that moves or changes
                Canvas(Modifier.fillMaxSize()) {
                    @Suppress("UNUSED_VARIABLE")
                    val frame = tick.longValue
                    scale(sc, sc, Offset.Zero) {
                        model.cassette?.let { cas ->
                            drawCassette(cas, anim.reelL, anim.reelR, tapeProgress(reverse))
                        }

                        if (isPoweredOn) {
                            val station = STATIONS[stationIndex]
                            val seeking = engine.scanActive
                            val cd = engine.source == Source.CD
                            val rowText: String? = when {
                                flashText != null -> flashText
                                !hasFolder -> statusText
                                cd -> when {
                                    loading -> "READING DISC..."
                                    engine.cdAlbums[engine.cdSlot].isEmpty() -> "NO DISC - SET ONE IN SETUP"
                                    engine.cdTrackCount == 0 -> "NO TRACKS ON THIS DISC"
                                    else -> statusText
                                }
                                seeking && dispMode == 2 -> "SEEKING..."
                                dispMode == 2 -> statusText
                                else -> "90s WJOL"
                            }
                            drawDisplay(
                                model.disp,
                                DispCtx(
                                    tint = tint,
                                    freq = if (seeking) engine.scanFreqText else station.freq,
                                    call = if (seeking) "SEEK" else station.call,
                                    genre = if (seeking) "SEEK" else station.name.uppercase(),
                                    year = if (hideYear) "" else year,
                                    mode = dispMode,
                                    clock = clockText,
                                    rowText = rowText,
                                    marquee = anim.marquee,
                                    mono = mono, loud = loud, nr = nr, eq = eq,
                                    bars = anim.bars, peaks = anim.peaks,
                                    cd = cd,
                                    preset = stationIndex,
                                    disc = engine.cdSlot,
                                    loaded = BooleanArray(CD_SLOTS) { engine.cdAlbums[it].isNotEmpty() },
                                    track = engine.cdTrack,
                                    trackCount = engine.cdTrackCount,
                                    posSec = (engine.cdPositionMs() / 1000L).toInt(),
                                    search = engine.cdSearchDir,
                                    rpt = engine.cdRepeat,
                                    rdm = engine.cdRandom
                                )
                            )
                        }

                        // Lamps
                        for (c in model.ctls) {
                            val led = c.led ?: continue
                            val on = isPoweredOn && when (c.fn) {
                                "PWR" -> true
                                "PSCAN" -> pscan
                                "NR" -> nr
                                "MONO" -> mono
                                "REV" -> reverse
                                "RPT" -> engine.source == Source.CD && engine.cdRepeat != 0
                                "RDM" -> engine.source == Source.CD && engine.cdRandom
                                "SRC" -> engine.source == Source.CD
                                "LOUD" -> loud
                                "EQ" -> eq != 0
                                "MUTE" -> engine.muted
                                "BAND", "DISP", "ILLUM" -> pressedFn == c.fn
                                else -> false
                            }
                            if (on) drawLed(led, tint)
                        }

                        // The preset that is playing
                        if (isPoweredOn) {
                            val c = model.ctl("P${(if (engine.source == Source.CD) engine.cdSlot else stationIndex) + 1}")
                            if (c != null) {
                                drawRoundRect(
                                    tint.copy(alpha = 0.55f),
                                    Offset(c.rect.l, c.rect.t), Size(c.rect.w, c.rect.h), CornerRadius(11f)
                                )
                            }
                        }

                        // Lever caps
                        for (lv in model.levers) {
                            drawLeverCap(lv, if (lv.name == "BASS") bassDb else trebleDb, if (isPoweredOn) tint else null)
                        }

                        // Finger down on a key
                        val pf = pressedFn
                        if (pf != null) {
                            val c = model.ctl(pf)
                            if (c != null) {
                                if (c.round) {
                                    drawCircle(Color.White.copy(alpha = 0.12f), c.rect.w / 2f, Offset(c.rect.cx, c.rect.cy))
                                } else {
                                    drawRoundRect(
                                        Color.White.copy(alpha = 0.16f),
                                        Offset(c.rect.l, c.rect.t), Size(c.rect.w, c.rect.h), CornerRadius(10f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. glare over the top of everything
                Canvas(Modifier.fillMaxSize()) {
                    val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                    drawImage(glassImg, dstSize = dst, filterQuality = FilterQuality.Medium)
                }
            }
        }

        // ---- Ejected: the only thing that works is putting it back on ----
        if (!isMounted) {
            Box(spot(model.unit).clickable {
                Sfx.latch(context)
                onMountedChange(true)
            })
            return@BoxWithConstraints
        }

        // ---- Touch targets ----
        androidx.compose.runtime.key(model.id) {
        for (c in model.ctls) {
            when (c.fn) {
                "SEEK_DN", "SEEK_UP" -> {
                    val dir = if (c.fn == "SEEK_DN") -1 else 1
                    Box(
                        spot(c.rect)
                            .clip(RoundedCornerShape(px2dp(10f * sc)))
                            .seekButton(engine, context, dir) { down ->
                                if (down) pscan = false
                                pressedFn = if (down) c.fn else null
                            }
                    )
                }
                else -> {
                    val shape = if (c.round) CircleShape else RoundedCornerShape(px2dp(10f * sc))
                    Box(
                        spot(c.rect)
                            .clip(shape)
                            .keyTap(
                                onDown = { down -> pressedFn = if (down) c.fn else null },
                                onTap = { actNow(c.fn) }
                            )
                    )
                }
            }
        }

        }

        // Slide levers: drag to set, tap to jump, double-tap to centre.
        androidx.compose.runtime.key(model.id) {
        for (lv in model.levers) {
            val topOfTravel = lv.slot.t + lv.capH / 2f
            val travel = lv.slot.h - lv.capH
            fun dbAt(yLocalPx: Float): Float {
                val yPic = lv.rect.t + yLocalPx / sc
                val f = 1f - ((yPic - topOfTravel) / travel).coerceIn(0f, 1f)
                val db = f * 12f - 6f
                return if (abs(db) < 0.7f) 0f else db
            }
            fun live(db: Float) {
                if (lv.name == "BASS") {
                    bassDb = db
                    RadioEffects.bassDb = db
                } else {
                    trebleDb = db
                    RadioEffects.trebleDb = db
                }
                RadioEffects.toneEnabled = true
            }
            fun save() {
                if (lv.name == "BASS") RadioEffects.setBassDb(context, RadioEffects.bassDb)
                else RadioEffects.setTrebleDb(context, RadioEffects.trebleDb)
                RadioEffects.setTone(context, true)
            }
            Box(
                spot(lv.rect)
                    .pointerInput(lv.name, sc) {
                        detectVerticalDragGestures(
                            onDragStart = { o -> live(dbAt(o.y)) },
                            onDragEnd = { save() },
                            onDragCancel = { save() },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                live(dbAt(change.position.y))
                            }
                        )
                    }
                    .pointerInput(lv.name + "/tap", sc) {
                        detectTapGestures(
                            onDoubleTap = { live(0f); save() },
                            onTap = { o -> live(dbAt(o.y)); save() }
                        )
                    }
            )
        }
        }
    }
}

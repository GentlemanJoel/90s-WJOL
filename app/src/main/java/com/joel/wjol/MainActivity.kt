package com.joel.wjol

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// The phone screen. Everything about what's playing lives in the shared
// RadioEngine (RadioEngine.kt) so the phone and Android Auto always agree.
// Stations, songs and commercials are in Library.kt; the Android Auto side
// is RadioService.kt.
class MainActivity : ComponentActivity() {

    private lateinit var engine: RadioEngine
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Some providers don't grant persistable permission; still usable this session.
                }
                engine.changeFolder(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the screen on while the "radio" is up - it lives on a car dash.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Full screen: no status or navigation bar. A radio faceplate shouldn't
        // have a phone's clock and battery sitting on top of it, and hiding them
        // gives the Setup screen back about 48dp of height. Swiping from an edge
        // still brings the bars back temporarily.
        goFullScreen()

        engine = RadioEngine.get(this)

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedThemeName = savedTheme(this).name

        setContent {
            // Menus and other Material popups take their colors from the theme.
            // Without one they come up as white cards with black text, which is
            // jarring over a dark faceplate - this makes them match the app.
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF10B981),
                    onPrimary = Color.Black,
                    surface = Color(0xFF1E293B),
                    onSurface = Color(0xFFF1F5F9),
                    background = Color(0xFF0F172A),
                    onBackground = Color(0xFFF1F5F9)
                )
            ) {
                WjolRadioApp(
                    engine = engine,
                    initialTheme = savedThemeName,
                    appVersion = appVersionName(),
                    onPickFolder = { pickFolder.launch(null) },
                    onThemeChanged = { t -> prefs.edit().putString(KEY_THEME, t).apply() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Connecting to the media service keeps the radio playing in the
        // background (screen off, other apps) - it's the same service
        // Android Auto uses.
        val token = SessionToken(this, ComponentName(this, RadioService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    /** The bars come back after some gestures, so re-hide them when focus returns. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goFullScreen()
    }

    private fun goFullScreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) {
        ""
    }
}

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))

private fun durationLabel(seconds: Float): String =
    if (seconds >= 60f) "60.0s" else "%.1f".format(seconds) + "s"

/** "6-12% of the time", or "Never" when the range sits at zero. */
private fun coverageLabel(min: Float, max: Float): String {
    val lo = min.roundToInt()
    val hi = max.roundToInt().coerceAtLeast(lo)
    if (hi == 0) return "Never"
    return if (lo == hi) "$lo% of the time" else "$lo-$hi% of the time"
}

/** "20% - 45%" for the loudness range a burst can land in. */
private fun volumeRangeLabel(min: Float, max: Float): String =
    "${(min * 100).roundToInt()}% - ${(max * 100).roundToInt()}%"

/** "Every 3-6 songs". */
private fun songsLabel(min: Float, max: Float): String {
    val lo = min.roundToInt().coerceAtLeast(1)
    val hi = max.roundToInt().coerceAtLeast(lo)
    return if (lo == hi) "Every $lo songs" else "Every $lo-$hi songs"
}

/** "-6 dB", "+3 dB", "Flat". */
private fun dbLabel(db: Float): String {
    val rounded = db.roundToInt()
    return when {
        rounded == 0 -> "Flat"
        rounded > 0 -> "+$rounded dB"
        else -> "$rounded dB"
    }
}

// ---------------------------------------------------------------------------
// UI - landscape-only. Left column: faceplate + transport + setup. Right
// column: station grid. Faceplate content varies per theme.
// ---------------------------------------------------------------------------
@Composable
fun WjolRadioApp(
    engine: RadioEngine,
    initialTheme: String,
    appVersion: String,
    onPickFolder: () -> Unit,
    onThemeChanged: (String) -> Unit
) {
    var theme by rememberSaveable {
        mutableStateOf(
            runCatching { Theme.valueOf(initialTheme) }
                .getOrDefault(Theme.DEFAULT)
                .let { if (it.selectable) it else Theme.DEFAULT }
        )
    }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var clockText by remember { mutableStateOf(currentTimeString()) }

    // Whether the faceplate is on its mount. Kept in prefs so a unit left
    // ejected is still ejected next time, the way a real face would be.
    val appContext = LocalContext.current.applicationContext
    var faceplateMounted by rememberSaveable {
        mutableStateOf(
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_FACEPLATE_MOUNTED, true)
        )
    }

    // Dash (0 = vinyl, 1 = black surround, the default) and preset-key style,
    // remembered between launches. A size saved by an older version that no
    // longer exists lands on the black surround.
    var fpSize by rememberSaveable {
        mutableStateOf(
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_FP_SIZE, 1).coerceIn(0, HuLayouts.all.lastIndex)
        )
    }
    var fpAlpine by rememberSaveable {
        mutableStateOf(
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_FP_ALPINE, true)
        )
    }
    // Which faceplate is on the dash: "" is the original 90s WJOL unit, anything
    // else is a model from FpModels (v2.11.0). An id that no longer exists falls
    // back to the original.
    var fpModel by rememberSaveable {
        mutableStateOf(
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_FP_MODEL, "")?.takeIf { FpModels.byId(it) != null } ?: ""
        )
    }

    remember { SurroundState.load(appContext) }

    // What's playing comes from the shared engine (same source Android Auto uses).
    val stationIndex = engine.stationIndex
    val year = engine.year
    val treeUri = engine.treeUri
    val isPoweredOn = engine.isPoweredOn
    val loading = engine.loading

    val bg = Color(0xFF0F172A)
    val panel = Color(0xFF1E293B)
    val accent = Color(0xFF10B981)
    val text = Color(0xFFF1F5F9)
    val muted = Color(0xFF94A3B8)

    LaunchedEffect(Unit) {
        while (true) {
            clockText = currentTimeString()
            delay(1000)
        }
    }

    // The first time the app opens, the radio comes on (same as before).
    LaunchedEffect(Unit) {
        engine.onAppOpened()
    }

    fun step(delta: Int) {
        engine.stepStation(delta)
    }

    // One path for every way of changing the faceplate: Setup tiles, the
    // gallery and the hidden tap zones. It never changes the radio source.
    fun chooseFaceplate(id: String) {
        fpModel = id
        engine.onFaceplateModelChanged(id)
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_FP_MODEL, id).apply()
    }

    Box(modifier = Modifier.fillMaxSize()) {

    // The photo themes replace the whole screen - picture plus real controls
    // sitting on the pictured buttons. The drawn themes keep the layout below.
    if (theme.isPhoto) {
        val onMountedChange: (Boolean) -> Unit = { mounted ->
            faceplateMounted = mounted
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_FACEPLATE_MOUNTED, mounted).apply()
        }
        val fpm = FpModels.byId(fpModel)
        if (fpm != null) {
            ModelFaceplate(
                engine = engine,
                model = fpm,
                stationIndex = stationIndex,
                year = year,
                currentSong = engine.currentSong,
                isCommercial = engine.isCommercial,
                hasFolder = treeUri != null,
                loading = loading,
                isPoweredOn = isPoweredOn,
                isMounted = faceplateMounted,
                setupOpen = showSetup,
                onMountedChange = onMountedChange,
                onOpenSetup = { showSetup = true }
            )
        } else {
        HeadUnitFaceplate(
            engine = engine,
            theme = theme,
            stationIndex = stationIndex,
            year = year,
            currentSong = engine.currentSong,
            isCommercial = engine.isCommercial,
            hasFolder = treeUri != null,
            loading = loading,
            isPoweredOn = isPoweredOn,
            isMounted = faceplateMounted,
            sizeIndex = fpSize,
            alpinePresets = fpAlpine,
            onMountedChange = onMountedChange,
            onOpenSetup = { showSetup = true }
        )
        }
    } else {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(12.dp)
    ) {
        // ---------------- Left: faceplate + transport + setup ----------------
        Column(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "90s WJOL",
                    color = text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isPoweredOn) accent else panel)
                        .border(1.dp, if (isPoweredOn) accent else muted, RoundedCornerShape(50))
                        .clickable { engine.togglePower() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "PWR",
                        color = if (isPoweredOn) Color.Black else muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Faceplate(
                theme = theme,
                station = STATIONS[stationIndex],
                year = year,
                clockText = clockText,
                currentSong = engine.currentSong,
                isCommercial = engine.isCommercial,
                hasFolder = treeUri != null,
                loading = loading,
                isPoweredOn = isPoweredOn,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                bg = bg, panel = panel, accent = accent, text = text, muted = muted
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FaceplateButton("\u25C4 PREV", Modifier.weight(1f), panel, text) { step(-1) }
                FaceplateButton("NEXT \u25BA", Modifier.weight(1f), panel, text) { step(1) }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = theme.settingsLabel,
                    color = muted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { showSetup = true }
                        .padding(8.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // ---------------- Right: station grid (3 columns x 2 rows) ----------------
        Column(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            STATIONS.take(VISIBLE_STATIONS).chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { st ->
                        val i = STATIONS.indexOf(st)
                        PresetButton(
                            station = st,
                            selected = i == stationIndex,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            panel = panel, accent = accent, text = text, muted = muted
                        ) { engine.selectStation(i) }
                    }
                }
            }
        }
    }
    } // end drawn-theme layout

    if (theme.isPhoto && !showSetup) {
        val sFpm = FpModels.byId(fpModel)
        if (sFpm != null) {
            SurroundOverlay(
                SurroundState.current, sFpm.imgW, sFpm.imgH, sFpm.unit.l, sFpm.unit.t, sFpm.unit.r, sFpm.unit.b, 34f,
                fit = { w, h -> sFpm.fit(w, h, surroundPad(SurroundState.current, w)) }
            )
        } else {
            val lay = HuLayouts.all[fpSize.coerceIn(0, HuLayouts.all.size - 1)]
            if (lay.black) SurroundOverlay(
                SurroundState.current, lay.imgW, lay.imgH,
                lay.unit.l * lay.imgW, lay.unit.t * lay.imgH, lay.unit.r * lay.imgW, lay.unit.b * lay.imgH, 34f
            )
        }
        FaceplateTapZones(
            current = if (FpModels.byId(fpModel) != null) fpModel else "",
            model = FpModels.byId(fpModel),
            onPick = { id -> chooseFaceplate(id) },
            modifier = Modifier.fillMaxSize()
        )
    }

    if (showSetup) {
        MaterialTheme(colorScheme = Pal90s.scheme) {
        SetupScreen(
            engine = engine,
            currentYear = year,
            hasFolder = treeUri != null,
            treeUri = treeUri,
            onPickFolder = onPickFolder,
            onYearSelected = { y -> engine.changeYear(y) },
            theme = theme,
            onThemeSelected = { t -> theme = t; onThemeChanged(t.name) },
            fpSize = fpSize,
            onFpSize = { i ->
                fpSize = i
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(KEY_FP_SIZE, i).apply()
            },
            fpAlpine = fpAlpine,
            onFpAlpine = { a ->
                fpAlpine = a
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_FP_ALPINE, a).apply()
            },
            fpModel = if (FpModels.byId(fpModel) != null) fpModel else "",
            onFpModel = { id -> chooseFaceplate(id) },
            appVersion = appVersion,
            onDismiss = { showSetup = false },
            bg = Pal90s.bgTop, panel = Pal90s.panel, text = Pal90s.white,
            accent = Pal90s.yellow, muted = Pal90s.lavender
        )
        }
    }
    } // Box
}

// ---------------------------------------------------------------------------
// Faceplate - visual content differs per theme; layout box is shared.
// ---------------------------------------------------------------------------
@Composable
fun Faceplate(
    theme: Theme,
    station: Station,
    year: String,
    clockText: String,
    currentSong: Song?,
    isCommercial: Boolean,
    hasFolder: Boolean,
    loading: Boolean,
    isPoweredOn: Boolean,
    modifier: Modifier = Modifier,
    bg: Color, panel: Color, accent: Color, text: Color, muted: Color
) {
    val borderColor = if (!isPoweredOn) muted.copy(alpha = 0.3f)
        else if (theme == Theme.ECONOBOX) muted else accent
    val freqColor = if (theme == Theme.ECONOBOX) text else accent

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black)
            .border(2.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(16.dp)
    ) {
        if (!isPoweredOn) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "OFF",
                    color = muted.copy(alpha = 0.4f),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            when (theme) {
                Theme.KENWOOD -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = station.freq,
                            color = freqColor,
                            fontSize = 54.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Theme.ECONOBOX -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = station.freq,
                            color = freqColor,
                            fontSize = 46.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }
                Theme.PANASONIC -> {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(station.freq, color = freqColor, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                            Text(clockText, color = muted, fontSize = 16.sp)
                        }
                        Text(
                            text = station.name,
                            color = text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(text = "YEAR $year", color = muted, fontSize = 12.sp)
                    }
                }
                // The photo faceplates never reach here (they draw their own
                // full screen), but they share Alpine's look if they ever do.
                Theme.ALPINE, Theme.HEADUNIT, Theme.HEADUNIT2, Theme.HEADUNIT_CALL -> {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(station.freq, color = freqColor, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                            Text(year, color = muted, fontSize = 14.sp)
                        }
                        Text(
                            text = station.name,
                            color = text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        MarqueeLine(
                            text = statusLine(hasFolder, loading, currentSong, isCommercial),
                            color = accent
                        )
                    }
                }
            }
        }
    }
}

private fun statusLine(hasFolder: Boolean, loading: Boolean, song: Song?, isCommercial: Boolean): String = when {
    !hasFolder -> "NO FOLDER SELECTED  -  TAP SETUP"
    loading -> "TUNING..."
    isCommercial -> "ADVERTISEMENT"
    else -> song?.let { "${it.artist} - ${it.title}" } ?: "NO SONGS FOUND FOR THIS STATION"
}

@Composable
fun PresetButton(
    station: Station,
    selected: Boolean,
    modifier: Modifier = Modifier,
    panel: Color, accent: Color, text: Color, muted: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent else panel)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                station.freq,
                color = if (selected) Color.Black else text,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(
                station.name,
                color = if (selected) Color.Black else muted,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
fun FaceplateButton(
    label: String,
    modifier: Modifier = Modifier,
    panel: Color,
    text: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(panel)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarqueeLine(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp
) {
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .fillMaxWidth()
            .basicMarquee(iterations = Int.MAX_VALUE)
    )
}

// ---------------------------------------------------------------------------
// Setup screen - full-screen overlay (not a dialog) since the app is
// landscape-only and there's plenty of width to lay options out in columns
// instead of cramming everything into one narrow scrolling box.
// ---------------------------------------------------------------------------
@Composable
fun SetupScreen(
    engine: RadioEngine,
    currentYear: String,
    hasFolder: Boolean,
    treeUri: android.net.Uri?,
    onPickFolder: () -> Unit,
    onYearSelected: (String) -> Unit,
    theme: Theme,
    onThemeSelected: (Theme) -> Unit,
    fpSize: Int,
    onFpSize: (Int) -> Unit,
    fpAlpine: Boolean,
    onFpAlpine: (Boolean) -> Unit,
    fpModel: String,
    onFpModel: (String) -> Unit,
    appVersion: String,
    onDismiss: () -> Unit,
    bg: Color, panel: Color, text: Color, accent: Color, muted: Color
) {
    val context = LocalContext.current
    var galleryOpen by remember { mutableStateOf(false) }
    var cdJump by remember { mutableStateOf(false) }

    var staticFx by remember { mutableStateOf(RadioEffects.staticEnabled) }
    var staticMinVol by remember { mutableStateOf(RadioEffects.staticMinVolume) }
    var staticMaxVol by remember { mutableStateOf(RadioEffects.staticMaxVolume) }
    var staticMinCov by remember { mutableStateOf(RadioEffects.staticMinCoveragePct.toFloat()) }
    var staticMaxCov by remember { mutableStateOf(RadioEffects.staticMaxCoveragePct.toFloat()) }
    var staticMinDur by remember { mutableStateOf(RadioEffects.staticMinDurationSec) }
    var staticMaxDur by remember { mutableStateOf(RadioEffects.staticMaxDurationSec) }
    // Sections start closed so the whole list is visible at a glance; open the
    // one you came for.
    var staticExpanded by remember { mutableStateOf(false) }

    var loFiFx by remember { mutableStateOf(RadioEffects.loFiEnabled) }
    var loFiIntensity by remember { mutableStateOf(RadioEffects.loFiIntensity) }
    var loFiExpanded by remember { mutableStateOf(false) }
    var loFiPerStationExpanded by remember { mutableStateOf(false) }
    // Mirrors of the per-station arrays so Compose sees the edits.
    // Visible stations only - the hidden one plays nothing but static, so a
    // lo-fi setting for it would be meaningless.
    val loFiStationValues = remember {
        mutableStateListOf<Float>().apply {
            addAll(RadioEffects.loFiStationIntensity.toList().take(VISIBLE_STATIONS))
        }
    }
    val loFiStationCustom = remember {
        mutableStateListOf<Boolean>().apply {
            addAll(RadioEffects.loFiStationCustom.toList().take(VISIBLE_STATIONS))
        }
    }

    var commercialsExpanded by remember { mutableStateOf(false) }
    var commercialsFx by remember { mutableStateOf(RadioEffects.commercialsEnabled) }
    var commMinSongs by remember { mutableStateOf(RadioEffects.commercialMinSongs.toFloat()) }
    var commMaxSongs by remember { mutableStateOf(RadioEffects.commercialMaxSongs.toFloat()) }
    var commMaxConsec by remember { mutableStateOf(RadioEffects.commercialMaxConsecutive) }

    var toneExpanded by remember { mutableStateOf(false) }
    var toneFx by remember { mutableStateOf(RadioEffects.toneEnabled) }
    var bassDb by remember { mutableStateOf(RadioEffects.bassDb) }
    var trebleDb by remember { mutableStateOf(RadioEffects.trebleDb) }

    // ---- Commercial preview player - separate one-off ExoPlayer so auditioning
    // an ad doesn't fight the radio engine's own ExoPlayer instance. While one
    // plays, the radio itself is paused (not just ducked) so only the ad is
    // audible; it resumes afterward only if it was actually on before. ----
    val previewPlayer = remember {
        androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
    }
    var previewPlaying by remember { mutableStateOf(false) }
    var previewLoading by remember { mutableStateOf(false) }
    var playingCommercial by remember { mutableStateOf<Song?>(null) }
    var radioWasOnBeforePreview by remember { mutableStateOf(false) }
    var commercialPicker by remember { mutableStateOf(false) }
    var commercials by remember { mutableStateOf<List<Song>>(emptyList()) }
    val previewScope = rememberCoroutineScope()

    fun resumeRadioIfNeeded() {
        if (radioWasOnBeforePreview) engine.powerOn()
        radioWasOnBeforePreview = false
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                previewPlaying = isPlaying
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    previewPlaying = false
                    playingCommercial = null
                    resumeRadioIfNeeded()
                }
            }
        }
        previewPlayer.addListener(listener)
        onDispose {
            previewPlayer.removeListener(listener)
            previewPlayer.release()
            resumeRadioIfNeeded()
            // Belt and braces: if Setup is closed mid-drag, the hiss preview
            // must not be left running over the radio.
            RadioEffects.staticPreview = false
        }
    }

    fun openCommercialPicker() {
        val uri = treeUri ?: return
        previewLoading = true
        previewScope.launch {
            commercials = withContext(Dispatchers.IO) { CommercialCache.load(context, uri) }
            previewLoading = false
            commercialPicker = true
        }
    }

    fun playCommercial(song: Song) {
        commercialPicker = false
        radioWasOnBeforePreview = engine.isPoweredOn
        engine.powerOff()
        playingCommercial = song
        previewPlayer.volume = RadioEffects.COMMERCIAL_VOLUME
        previewPlayer.setMediaItem(androidx.media3.common.MediaItem.fromUri(song.uri))
        previewPlayer.prepare()
        previewPlayer.play()
    }

    fun stopPreview() {
        previewPlayer.stop()
        previewPlaying = false
        playingCommercial = null
        resumeRadioIfNeeded()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Pal90s.backdrop)
            .bellBackdrop(seed = 11, cell = 58f)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {

            // ---- Header: back arrow, logo, then Setup / version / update spread out ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            Sfx.click(context)
                            onDismiss()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BackCaret(Pal90s.pink, size = 24.dp)
                }
                Spacer(Modifier.width(8.dp))
                SetupLogo()
                Spacer(Modifier.weight(1f))
                HeaderDivider()
                Spacer(Modifier.weight(1f))
                Text(text = "Setup", color = muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                HeaderDivider()
                Spacer(Modifier.weight(1f))
                if (appVersion.isNotEmpty()) {
                    Text(text = "v$appVersion", color = muted, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    HeaderDivider()
                    Spacer(Modifier.weight(1f))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(0.5.dp, Pal90s.teal.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .clickable {
                            Sfx.click(context)
                            Updater.onTap(context)
                        }
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(Updater.label(), color = Pal90s.teal, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }

            Spacer(Modifier.height(7.dp))
            StripeBar()
            Spacer(Modifier.height(4.dp))

            // ---- Two columns: a narrow strip for the library and faceplate,
            // and everything audio stacked down one wide column. ----
Box(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {

                // ===== Column 1 (narrow): Folder, Year, Faceplate =====
                // Width is sized to fit "Change Song Folder" at 13sp/SemiBold plus the
                // button's own padding and this panel's padding, with some slack for
                // font-metric differences across devices (ellipsis is the fallback).
                SectionPanel(modifier = Modifier.width(190.dp).fillMaxHeight(), panel = panel) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent)
                            .clickable {
                                Sfx.click(context)
                                onPickFolder()
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            if (hasFolder) "Change Song Folder" else "Choose Song Folder",
                            color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(24.dp))
                    YearDropdown(
                        currentYear = currentYear,
                        onYearSelected = onYearSelected,
                        accent = accent, text = text, muted = muted
                    )

                    // Which head unit is on the dash: a button into the gallery.
                    Spacer(Modifier.height(24.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Pal90s.chip)
                            .border(1.dp, Pal90s.pink, RoundedCornerShape(8.dp))
                            .clickable { Sfx.click(context); galleryOpen = true }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Faceplate", color = Pal90s.pink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("\u25B6", color = Pal90s.pink, fontSize = 13.sp)
                    }
                }

                // ===== Column 2 (wide): every audio section, stacked =====
                SectionPanel(modifier = Modifier.weight(1f).fillMaxHeight(), panel = panel) {
                    if (fpModel == CD_FACEPLATE_ID) {
                        CdChangerCard(engine, text, accent, muted, startOpen = cdJump)
                        Spacer(Modifier.height(7.dp))
                    }
                    SubCard(
                        title = "Static Interference", text = text, accent = accent,
                        expanded = staticExpanded, onExpandToggle = { staticExpanded = !staticExpanded },
                        checked = staticFx,
                        onCheckedChange = { v -> staticFx = v; RadioEffects.setStatic(context, v) }
                    ) {
                        if (staticFx) {
                            // Each burst lands somewhere inside this range, so the
                            // interference doesn't always arrive at one level.
                            // Dragging plays hiss continuously at the loud end, so
                            // the worst case can be judged by ear.
                            LabeledRangeSlider(
                                label = "Volume (drag to hear it)",
                                value = staticMinVol..staticMaxVol,
                                valueRange = 0f..1f,
                                steps = 19,
                                valueText = volumeRangeLabel(staticMinVol, staticMaxVol),
                                onValueChange = { r ->
                                    staticMinVol = r.start
                                    staticMaxVol = r.endInclusive
                                    RadioEffects.setStaticMinVolume(context, r.start)
                                    RadioEffects.setStaticMaxVolume(context, r.endInclusive)
                                    RadioEffects.staticPreview = true
                                },
                                onValueChangeFinished = { RadioEffects.staticPreview = false },
                                accent = accent, text = text, muted = muted
                            )
                            // A share of airtime rather than a burst count: the
                            // burst length below decides whether that share turns
                            // into a few long hits or a lot of short ones.
                            LabeledRangeSlider(
                                label = "Static time",
                                value = staticMinCov..staticMaxCov,
                                valueRange = 0f..30f,
                                steps = 14,
                                valueText = coverageLabel(staticMinCov, staticMaxCov),
                                onValueChange = { r ->
                                    staticMinCov = r.start
                                    staticMaxCov = r.endInclusive
                                    RadioEffects.setStaticMinCoverage(context, r.start.roundToInt())
                                    RadioEffects.setStaticMaxCoverage(context, r.endInclusive.roundToInt())
                                },
                                accent = accent, text = text, muted = muted
                            )
                            // One range slider instead of two sliders - min can no
                            // longer cross max, so the old clamping is gone too.
                            LabeledRangeSlider(
                                label = "Burst Length",
                                value = staticMinDur..staticMaxDur,
                                valueRange = 0.1f..60f,
                                valueText = "${durationLabel(staticMinDur)} - ${durationLabel(staticMaxDur)}",
                                onValueChange = { r ->
                                    staticMinDur = r.start
                                    staticMaxDur = r.endInclusive
                                    RadioEffects.setStaticMinDuration(context, r.start)
                                    RadioEffects.setStaticMaxDuration(context, r.endInclusive)
                                },
                                accent = accent, text = text, muted = muted
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))
                    SubCard(
                        title = "Lo-Fi Radio Tone", text = text, accent = accent,
                        expanded = loFiExpanded, onExpandToggle = { loFiExpanded = !loFiExpanded },
                        checked = loFiFx,
                        onCheckedChange = { v -> loFiFx = v; RadioEffects.setLoFi(context, v) }
                    ) {
                        if (loFiFx) {
                            val allCustom = loFiStationCustom.all { it }
                            LabeledSlider(
                                label = if (allCustom) "Intensity (every station is set below)" else "Intensity",
                                value = loFiIntensity, valueRange = 0f..1f,
                                valueText = "${(loFiIntensity * 100).toInt()}%",
                                enabled = !allCustom,
                                steps = 19,
                                onValueChange = { v -> loFiIntensity = v; RadioEffects.setLoFiIntensity(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                            Spacer(Modifier.height(6.dp))
                            // Per-station overrides. A station switched to Custom
                            // uses its own slider; the rest follow the general one
                            // above, which greys out once all six are set.
                            SubCard(
                                title = "Choose by station", text = text, accent = accent,
                                expanded = loFiPerStationExpanded,
                                onExpandToggle = { loFiPerStationExpanded = !loFiPerStationExpanded }
                            ) {
                                STATIONS.take(VISIBLE_STATIONS).forEachIndexed { i, station ->
                                    val custom = loFiStationCustom[i]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${station.freq} ${station.call}",
                                            color = text, fontSize = 12.sp, maxLines = 1,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (custom) accent else Pal90s.chipOff)
                                                .clickable {
                                                    val v = !custom
                                                    loFiStationCustom[i] = v
                                                    RadioEffects.setLoFiStationCustom(context, i, v)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                if (custom) "Custom" else "General",
                                                color = if (custom) Color.Black else muted,
                                                fontSize = 11.sp, maxLines = 1
                                            )
                                        }
                                    }
                                    LabeledSlider(
                                        label = "",
                                        value = if (custom) loFiStationValues[i] else loFiIntensity,
                                        valueRange = 0f..1f,
                                        valueText =
                                            "${((if (custom) loFiStationValues[i] else loFiIntensity) * 100).toInt()}%",
                                        enabled = custom,
                                        steps = 19,
                                        onValueChange = { v ->
                                            loFiStationValues[i] = v
                                            RadioEffects.setLoFiStationIntensity(context, i, v)
                                        },
                                        accent = accent, text = text, muted = muted
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(7.dp))
                    SubCard(
                        title = "Bass & Treble", text = text, accent = accent,
                        expanded = toneExpanded, onExpandToggle = { toneExpanded = !toneExpanded },
                        checked = toneFx,
                        onCheckedChange = { v -> toneFx = v; RadioEffects.setTone(context, v) }
                    ) {
                        if (toneFx) {
                            Text(
                                "Shapes what leaves the phone - the car's own EQ is out of reach. " +
                                    "Try bass -6, treble +3 for a dash-speaker sound.",
                                color = muted, fontSize = 10.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            LabeledSlider(
                                label = "Bass", value = bassDb, valueRange = -12f..6f,
                                valueText = dbLabel(bassDb),
                                onValueChange = { v -> bassDb = v; RadioEffects.setBassDb(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                            LabeledSlider(
                                label = "Treble", value = trebleDb, valueRange = -6f..12f,
                                valueText = dbLabel(trebleDb),
                                onValueChange = { v -> trebleDb = v; RadioEffects.setTrebleDb(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                        }
                    }

                    Spacer(Modifier.height(7.dp))
                    SubCard(
                        title = "Commercials", text = text, accent = accent,
                        expanded = commercialsExpanded,
                        onExpandToggle = { commercialsExpanded = !commercialsExpanded },
                        checked = commercialsFx,
                        onCheckedChange = { v -> commercialsFx = v; RadioEffects.setCommercials(context, v) }
                    ) {
                    Text(
                        "From your song folder \\ Commercials",
                        color = muted, fontSize = 10.sp, maxLines = 1
                    )
                    Spacer(Modifier.height(10.dp))
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (hasFolder) accent else Pal90s.chipOff)
                                .clickable(enabled = hasFolder) {
                                    Sfx.click(context)
                                    if (playingCommercial != null) stopPreview() else openCommercialPicker()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                when {
                                    previewLoading -> "Loading…"
                                    playingCommercial != null ->
                                        "■ Stop (${playingCommercial?.artist} - ${playingCommercial?.title})"
                                    else -> "▶ Preview a commercial"
                                },
                                color = if (hasFolder) Color.Black else muted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        BrandedMenu(
                            expanded = commercialPicker,
                            onDismiss = { commercialPicker = false }
                        ) {
                            if (commercials.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No commercials found", color = muted, fontSize = 13.sp) },
                                    onClick = { commercialPicker = false }
                                )
                            } else {
                                commercials.forEach { song ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${song.artist} - ${song.title}",
                                                color = text, fontSize = 13.sp, maxLines = 1
                                            )
                                        },
                                        onClick = { playCommercial(song) }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // A break lands after a run of songs somewhere in this range,
                    // then the count starts over - easier to picture than the old
                    // per-song percentage roll.
                    LabeledRangeSlider(
                        label = "Songs between breaks",
                        value = commMinSongs..commMaxSongs,
                        valueRange = 1f..12f,
                        steps = 10,
                        valueText = songsLabel(commMinSongs, commMaxSongs),
                        onValueChange = { r ->
                            commMinSongs = r.start
                            commMaxSongs = r.endInclusive
                            RadioEffects.setCommercialMinSongs(context, r.start.roundToInt())
                            RadioEffects.setCommercialMaxSongs(context, r.endInclusive.roundToInt())
                        },
                        accent = accent, text = text, muted = muted
                    )
                    Spacer(Modifier.height(10.dp))
                    // Label and the 1/2/3 choices sit close together as one group,
                    // instead of the buttons being pushed out to the far edge.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Max in a row", color = text, fontSize = 13.sp)
                        Spacer(Modifier.width(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (1..3).forEach { n ->
                                val selected = n == commMaxConsec
                                Box(
                                    modifier = Modifier
                                        .size(32.dp, 28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) accent else Pal90s.chipOff)
                                        .clickable {
                                            Sfx.click(context)
                                            commMaxConsec = n
                                            RadioEffects.setCommercialMaxConsecutive(context, n)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(n.toString(), color = if (selected) Color.Black else text, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Ads play a little louder than songs, the way they always did.",
                        color = muted, fontSize = 10.sp, maxLines = 1
                    )
                    }
                }
            }
            if (galleryOpen) {
                FaceplateGallery(
                    engine = engine,
                    current = fpModel,
                    theme = theme, onThemeSelected = onThemeSelected,
                    fpSize = fpSize, onFpSize = onFpSize,
                    fpAlpine = fpAlpine, onFpAlpine = onFpAlpine,
                    onBack = { galleryOpen = false },
                    onSelect = { id ->
                        if (id == CD_FACEPLATE_ID && engine.cdAlbums.all { it.isEmpty() }) cdJump = true
                        onFpModel(id)
                        galleryOpen = false
                    }
                )
            }
            }

        }
    }
}

/** Screen Y of the top of the scrolling panel; open cards pin their header there. */
private val LocalPanelTop = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableFloatState?> { null }

@Composable
fun SectionPanel(
    modifier: Modifier = Modifier,
    panel: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    val panelTop = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.CompositionLocalProvider(LocalPanelTop provides panelTop) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .onGloballyPositioned { panelTop.floatValue = it.positionInRoot().y }
            .background(panel)
            .bellBackdrop(seed = 3, cell = 66f, strength = 0.8f)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        content = content
    )
    }
}

/**
 * A nested card grouping one effect's controls.
 *
 * The on/off switch lives in the header row rather than on a row of its own -
 * that alone saves about 40dp per card, which is why all four columns now fit
 * without scrolling. Pass [onExpandToggle] to make the header collapse the
 * card as well (independent of the switch), for tight screens.
 */
// Header strip is the icon's banner purple; the dropped-down body is a shade
// darker, so the card reads as two tones instead of one flat block.
private val SUBCARD_HEADER = Pal90s.cardHead
private val SUBCARD_BODY = Pal90s.cardBody

@Composable
fun SubCard(
    title: String,
    text: Color,
    accent: Color,
    expanded: Boolean = true,
    onExpandToggle: (() -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val panelTop = LocalPanelTop.current
    var cardTop by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var cardH by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var headH by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardTop = it.positionInRoot().y; cardH = it.size.height.toFloat() }
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Pal90s.violet.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .offset {
                    // An open card keeps its header pinned under the stripe while its body scrolls past.
                    val top = panelTop?.floatValue
                    val shift = if (expanded && top != null) (top - cardTop).coerceIn(0f, maxOf(0f, cardH - headH)) else 0f
                    androidx.compose.ui.unit.IntOffset(0, shift.toInt())
                }
                .onSizeChanged { headH = it.height.toFloat() }
                .background(SUBCARD_HEADER)
                // 4dp rather than 8: a fourth card (Bass & Treble) joined this
                // column, and the collapsed stack has to stay inside one screen.
                // Measured at 891x360dp, four collapsed cards leave a little room.
                .then(if (onExpandToggle != null) Modifier.clickable(onClick = onExpandToggle) else Modifier)
                .padding(horizontal = 12.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onExpandToggle != null) Modifier.clickable(onClick = onExpandToggle)
                        else Modifier
                    )
            )
            if (checked != null && onCheckedChange != null) {
                SetupSwitch(checked, onCheckedChange)
            }
            if (onExpandToggle != null) {
                Text(
                    text = if (expanded) "▲" else "▼",
                    color = text,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clickable(onClick = onExpandToggle)
                        .padding(start = 10.dp)
                )
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SUBCARD_BODY)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                content = content
            )
        }
    }
}

/**
 * Compact year picker. The button is only as wide as a year plus its arrow,
 * rather than stretching across the column.
 */
@Composable
fun YearDropdown(
    currentYear: String,
    onYearSelected: (String) -> Unit,
    accent: Color, text: Color, muted: Color
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Pal90s.chip)
                .border(1.dp, Pal90s.teal.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Songs from", color = muted, fontSize = 12.sp, maxLines = 1)
            Text(currentYear, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("▼", color = muted, fontSize = 10.sp)
        }
        BrandedMenu(expanded = expanded, onDismiss = { expanded = false }, modifier = Modifier.width(84.dp)) {
            YEARS.forEach { y ->
                DropdownMenuItem(
                    text = {
                        Text(
                            y,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (y == currentYear) accent else text,
                            fontSize = 14.sp,
                            fontWeight = if (y == currentYear) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        onYearSelected(y)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * A dropdown in the app's colors. Material's default menu is a white card with
 * black text, which looks like a different app on top of a dark faceplate.
 */
@Composable
fun BrandedMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier
            .background(Pal90s.panel)
            .border(1.dp, Pal90s.pink.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
        content = content
    )
}

@Composable
fun SectionHeader(text: String, muted: Color) {
    Text(
        text = text,
        color = muted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
fun FxToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: Color, accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = text, fontSize = 14.sp)
        SetupSwitch(checked, onCheckedChange)
    }
}

// A Material slider reserves 48dp of height for its touch target. With seven of
// them on this screen that was 336dp of a roughly 280dp-tall column, which is
// what forced the scrolling. 34dp still gives a comfortable thumb.
private val SLIDER_HEIGHT = 34.dp

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    accent: Color, text: Color, muted: Color,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    // 0 = continuous. Bass/Treble and Burst Length stay continuous - everything
    // else snaps to round numbers, which reads better than a stray "63%".
    steps: Int = 0
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // An empty label means the value alone carries the row (the per-station
        // lo-fi sliders, which are named by the row above them).
        if (label.isNotEmpty() || valueText.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    label,
                    color = if (enabled) text else muted,
                    fontSize = 12.sp, maxLines = 1
                )
                Text(valueText, color = muted, fontSize = 12.sp, maxLines = 1)
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            colors = setupSliderColors(),
            modifier = Modifier.fillMaxWidth().height(SLIDER_HEIGHT)
        )
    }
}

/** Two-handle version, for a min/max pair that used to need two sliders. */
@Composable
fun LabeledRangeSlider(
    label: String,
    value: ClosedFloatingPointRange<Float>,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    accent: Color, text: Color, muted: Color,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = text, fontSize = 12.sp, maxLines = 1)
            Text(valueText, color = muted, fontSize = 12.sp, maxLines = 1)
        }
        // steps snaps the handles to whole numbers for the counts (songs
        // between breaks, bursts per five minutes); 0 leaves it continuous
        // for the burst-length range, which is in fractional seconds.
        RangeSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            colors = setupSliderColors(),
            modifier = Modifier.fillMaxWidth().height(SLIDER_HEIGHT)
        )
    }
}

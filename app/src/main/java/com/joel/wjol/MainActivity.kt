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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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

        engine = RadioEngine.get(this)

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedThemeName = prefs.getString(KEY_THEME, null) ?: Theme.ALPINE.name

        setContent {
            WjolRadioApp(
                engine = engine,
                initialTheme = savedThemeName,
                appVersion = appVersionName(),
                onPickFolder = { pickFolder.launch(null) },
                onThemeChanged = { t -> prefs.edit().putString(KEY_THEME, t).apply() }
            )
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
        mutableStateOf(runCatching { Theme.valueOf(initialTheme) }.getOrDefault(Theme.ALPINE))
    }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var clockText by remember { mutableStateOf(currentTimeString()) }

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

    Box(modifier = Modifier.fillMaxSize()) {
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
            STATIONS.chunked(3).forEach { row ->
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

    if (showSetup) {
        SetupScreen(
            currentYear = year,
            hasFolder = treeUri != null,
            onPickFolder = onPickFolder,
            onYearSelected = { y -> engine.changeYear(y) },
            theme = theme,
            onThemeSelected = { t -> theme = t; onThemeChanged(t.name) },
            appVersion = appVersion,
            onDismiss = { showSetup = false },
            bg = bg, panel = panel, text = text, accent = accent, muted = muted
        )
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
                Theme.ALPINE -> {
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
fun MarqueeLine(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 16.sp,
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
    currentYear: String,
    hasFolder: Boolean,
    onPickFolder: () -> Unit,
    onYearSelected: (String) -> Unit,
    theme: Theme,
    onThemeSelected: (Theme) -> Unit,
    appVersion: String,
    onDismiss: () -> Unit,
    bg: Color, panel: Color, text: Color, accent: Color, muted: Color
) {
    val context = LocalContext.current

    var staticFx by remember { mutableStateOf(RadioEffects.staticEnabled) }
    var staticVolume by remember { mutableStateOf(RadioEffects.staticVolume) }
    var staticFreq by remember { mutableStateOf(RadioEffects.staticFrequency) }
    var staticMinDur by remember { mutableStateOf(RadioEffects.staticMinDurationSec) }
    var staticMaxDur by remember { mutableStateOf(RadioEffects.staticMaxDurationSec) }

    var loFiFx by remember { mutableStateOf(RadioEffects.loFiEnabled) }
    var loFiIntensity by remember { mutableStateOf(RadioEffects.loFiIntensity) }

    var commFreq by remember { mutableStateOf(RadioEffects.commercialFrequency) }
    var commMaxConsec by remember { mutableStateOf(RadioEffects.commercialMaxConsecutive) }
    var commVolume by remember { mutableStateOf(RadioEffects.commercialVolume) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {

            // ---- Header ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SETUP",
                    color = text,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (appVersion.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Text(text = "v$appVersion", color = muted, fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(panel)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text("CLOSE", color = accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(14.dp))

            // ---- Three-column body ----
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                // ===== Column 1: Folder, Year, Faceplate =====
                SectionPanel(modifier = Modifier.weight(1f).fillMaxHeight(), panel = panel) {
                    SectionHeader("Song Folder", muted)
                    Text(
                        if (hasFolder) "Folder selected." else "No folder selected yet.",
                        color = muted, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onPickFolder,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text(
                            if (hasFolder) "Change Song Folder" else "Choose Song Folder",
                            color = Color.Black, fontSize = 14.sp
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    SectionHeader("Year", muted)
                    (1990..1999).toList().chunked(5).forEach { rowYears ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowYears.forEach { y ->
                                val yStr = y.toString()
                                val selected = yStr == currentYear
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) accent else Color(0xFF0F172A))
                                        .clickable { onYearSelected(yStr) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(yStr, color = if (selected) Color.Black else text, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    SectionHeader("Faceplate", muted)
                    Theme.values().forEach { t ->
                        val selected = t == theme
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) accent else Color(0xFF0F172A))
                                .clickable { onThemeSelected(t) }
                                .padding(vertical = 12.dp, horizontal = 12.dp)
                        ) {
                            Text(t.label, color = if (selected) Color.Black else text, fontSize = 14.sp)
                        }
                    }
                }

                // ===== Column 2: Static Interference =====
                SectionPanel(modifier = Modifier.weight(1f).fillMaxHeight(), panel = panel) {
                    SubCard(title = "Static Interference", text = text, accent = accent) {
                        FxToggleRow(
                            label = "Enabled",
                            checked = staticFx,
                            onCheckedChange = { v -> staticFx = v; RadioEffects.setStatic(context, v) },
                            text = text, accent = accent
                        )
                        if (staticFx) {
                            Spacer(Modifier.height(4.dp))
                            LabeledSlider(
                                label = "Volume", value = staticVolume, valueRange = 0f..1f,
                                valueText = "${(staticVolume * 100).toInt()}%",
                                onValueChange = { v -> staticVolume = v; RadioEffects.setStaticVolume(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                            LabeledSlider(
                                label = "Frequency", value = staticFreq, valueRange = 0f..1f,
                                valueText = "${(staticFreq * 100).toInt()}%",
                                onValueChange = { v -> staticFreq = v; RadioEffects.setStaticFrequency(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                            LabeledSlider(
                                label = "Min Duration", value = staticMinDur, valueRange = 0.1f..60f,
                                valueText = durationLabel(staticMinDur),
                                onValueChange = { v ->
                                    staticMinDur = v
                                    if (staticMaxDur < v) { staticMaxDur = v; RadioEffects.setStaticMaxDuration(context, v) }
                                    RadioEffects.setStaticMinDuration(context, v)
                                },
                                accent = accent, text = text, muted = muted
                            )
                            LabeledSlider(
                                label = "Max Duration", value = staticMaxDur, valueRange = 0.1f..60f,
                                valueText = durationLabel(staticMaxDur),
                                onValueChange = { v ->
                                    staticMaxDur = v
                                    if (staticMinDur > v) { staticMinDur = v; RadioEffects.setStaticMinDuration(context, v) }
                                    RadioEffects.setStaticMaxDuration(context, v)
                                },
                                accent = accent, text = text, muted = muted
                            )
                        }
                    }
                }

                // ===== Column 3: Lo-Fi + Commercials =====
                SectionPanel(modifier = Modifier.weight(1f).fillMaxHeight(), panel = panel) {
                    SectionHeader("Lo-Fi & Commercials", muted)
                    SubCard(title = "Lo-Fi Radio Tone", text = text, accent = accent) {
                        FxToggleRow(
                            label = "Enabled",
                            checked = loFiFx,
                            onCheckedChange = { v -> loFiFx = v; RadioEffects.setLoFi(context, v) },
                            text = text, accent = accent
                        )
                        if (loFiFx) {
                            Spacer(Modifier.height(4.dp))
                            LabeledSlider(
                                label = "Intensity", value = loFiIntensity, valueRange = 0f..1f,
                                valueText = "${(loFiIntensity * 100).toInt()}%",
                                onValueChange = { v -> loFiIntensity = v; RadioEffects.setLoFiIntensity(context, v) },
                                accent = accent, text = text, muted = muted
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    SubCard(title = "Commercials", text = text, accent = accent) {
                    Text(
                        "Reads from a \"Commercials\" folder at the top level of your song folder.",
                        color = muted, fontSize = 11.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    LabeledSlider(
                        label = "Frequency", value = commFreq, valueRange = 0f..0.5f,
                        valueText = "${(commFreq * 100).toInt()}%",
                        onValueChange = { v -> commFreq = v; RadioEffects.setCommercialFrequency(context, v) },
                        accent = accent, text = text, muted = muted
                    )
                    Text("Max Consecutive", color = text, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..3).forEach { n ->
                            val selected = n == commMaxConsec
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (selected) accent else Color(0xFF1E293B))
                                    .clickable {
                                        commMaxConsec = n
                                        RadioEffects.setCommercialMaxConsecutive(context, n)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(n.toString(), color = if (selected) Color.Black else text, fontSize = 13.sp)
                            }
                        }
                    }
                    LabeledSlider(
                        label = "Volume", value = commVolume, valueRange = 0f..1f,
                        valueText = "${(commVolume * 100).toInt()}%",
                        onValueChange = { v -> commVolume = v; RadioEffects.setCommercialVolume(context, v) },
                        accent = accent, text = text, muted = muted
                    )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionPanel(
    modifier: Modifier = Modifier,
    panel: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(panel)
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        content = content
    )
}

/** A nested card used to visually separate one effect's controls from another within the same column. */
@Composable
fun SubCard(
    title: String,
    text: Color,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Text(
            text = title,
            color = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        content()
    }
}

@Composable
fun SectionHeader(text: String, muted: Color) {
    Text(
        text = text,
        color = muted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp)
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = accent)
        )
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    accent: Color, text: Color, muted: Color
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = text, fontSize = 13.sp)
            Text(valueText, color = muted, fontSize = 13.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

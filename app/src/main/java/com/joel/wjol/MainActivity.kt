package com.joel.wjol

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Stations. Frequencies are cosmetic. `folder` is what maps to disk.
// ---------------------------------------------------------------------------
data class Station(val freq: String, val name: String, val folder: String)

val STATIONS = listOf(
    Station("92.3", "Country", "Country"),
    Station("94.7", "Pop", "Pop"),
    Station("98.1", "Alt Rock", "Alternative Rock"),
    Station("101.5", "Grunge", "Grunge"),
    Station("104.9", "R&B", "R&B"),
    Station("107.3", "Hip-Hop", "Hip-Hop"),
)

enum class Theme(val label: String, val settingsLabel: String) {
    ALPINE("Alpine", "SETUP"),
    KENWOOD("Kenwood", "FUNC"),
    PANASONIC("Panasonic", "MENU"),
    ECONOBOX("Econobox", "\u2022")
}

const val PREFS = "wjol_prefs"
const val KEY_TREE_URI = "tree_uri"
const val KEY_YEAR = "year"
const val KEY_THEME = "theme"
const val COMMERCIALS_FOLDER = "Commercials"

data class Song(val uri: Uri, val artist: String, val title: String)

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer
    private val treeUriState = mutableStateOf<Uri?>(null)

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
                getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_TREE_URI, uri.toString()).apply()
                SongCache.clear()
                CommercialCache.clear()
                treeUriState.value = uri
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the screen on while the "radio" is up - it lives on a car dash.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        RadioEffects.loadFromPrefs(this)

        player = ExoPlayer.Builder(this, EffectsRenderersFactory(this)).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            setWakeMode(C.WAKE_MODE_LOCAL)
        }

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_TREE_URI, null)?.let { treeUriState.value = Uri.parse(it) }
        val savedYear = prefs.getString(KEY_YEAR, null) ?: "1995"
        val savedTheme = prefs.getString(KEY_THEME, null) ?: Theme.ALPINE.name

        setContent {
            WjolRadioApp(
                player = player,
                treeUri = treeUriState.value,
                initialYear = savedYear,
                initialTheme = savedTheme,
                onPickFolder = { pickFolder.launch(null) },
                onYearChanged = { y -> prefs.edit().putString(KEY_YEAR, y).apply() },
                onThemeChanged = { t -> prefs.edit().putString(KEY_THEME, t).apply() }
            )
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

// ---------------------------------------------------------------------------
// Song library. SAF directory listing is slow, so results are cached per
// year+genre - otherwise every station press re-walks the tree on the UI thread.
// ---------------------------------------------------------------------------
object SongCache {
    private val cache = mutableMapOf<String, List<Song>>()

    fun clear() = cache.clear()

    suspend fun get(context: Context, treeUri: Uri, year: String, genreFolder: String): List<Song> {
        val key = "$year/$genreFolder"
        cache[key]?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            loadSongs(context, treeUri, year, genreFolder)
        }
        cache[key] = loaded
        return loaded
    }
}

fun loadSongs(context: Context, treeUri: Uri, year: String, genreFolder: String): List<Song> {
    return try {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val yearDir = root.listFiles()
            .firstOrNull { it.isDirectory && it.name == year } ?: return emptyList()
        val genreDir = yearDir.listFiles()
            .firstOrNull { it.isDirectory && it.name == genreFolder } ?: return emptyList()
        parseSongDir(genreDir, defaultArtist = "Unknown Artist")
    } catch (_: Exception) {
        emptyList()
    }
}

// ---------------------------------------------------------------------------
// Commercials: one flat folder at the root (not per-year/genre) - e.g.
// <chosen folder>/Commercials/*.mp3. Cached once per folder selection.
// ---------------------------------------------------------------------------
object CommercialCache {
    private var cached: List<Song>? = null
    private var cachedForUri: Uri? = null

    fun clear() {
        cached = null
        cachedForUri = null
    }

    suspend fun get(context: Context, treeUri: Uri): List<Song> {
        if (cachedForUri == treeUri && cached != null) return cached!!
        val loaded = withContext(Dispatchers.IO) { loadCommercials(context, treeUri) }
        cached = loaded
        cachedForUri = treeUri
        return loaded
    }
}

fun loadCommercials(context: Context, treeUri: Uri): List<Song> {
    return try {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val adsDir = root.listFiles()
            .firstOrNull { it.isDirectory && it.name == COMMERCIALS_FOLDER } ?: return emptyList()
        parseSongDir(adsDir, defaultArtist = "Commercial")
    } catch (_: Exception) {
        emptyList()
    }
}

private fun parseSongDir(dir: DocumentFile, defaultArtist: String): List<Song> {
    return dir.listFiles()
        .filter { it.isFile && it.name?.endsWith(".mp3", ignoreCase = true) == true }
        .mapNotNull { f ->
            val name = f.name ?: return@mapNotNull null
            val base = name.dropLast(4) // strip ".mp3"
            val parts = base.split(" - ", limit = 2)
            if (parts.size == 2) Song(f.uri, parts[0].trim(), parts[1].trim())
            else Song(f.uri, defaultArtist, base.trim())
        }
}

// ---------------------------------------------------------------------------
// Radio engine - each station keeps its own virtual timeline (song + elapsed
// position) running on the real clock, even while you're tuned to a
// different one. Switching back resumes logically instead of rerolling.
//
// Commercials interject between songs (not mid-song): after a song ends,
// the engine rolls against commercialFrequency, up to commercialMaxConsecutive
// in a row, played at commercialVolume. They don't touch station continuity -
// the station's virtual timeline keeps advancing in the background exactly
// as if you'd stepped away to another station.
// ---------------------------------------------------------------------------
class RadioEngine(private val player: ExoPlayer) {

    var currentSong by mutableStateOf<Song?>(null)
        private set
    var isCommercial by mutableStateOf(false)
        private set

    private data class StationState(
        var song: Song,
        var anchorRealtimeMs: Long,
        var anchorPositionMs: Long,
        var durationMs: Long
    )

    private sealed class PendingSeek {
        data class Percent(val pct: Double) : PendingSeek()
        data class Absolute(val ms: Long) : PendingSeek()
    }

    private val states = HashMap<Int, StationState>()
    private val durationCache = HashMap<Uri, Long>()
    private var activeStationIndex = -1
    private var activePool: List<Song> = emptyList()
    private var commercialPool: List<Song> = emptyList()
    private var consecutiveCommercials = 0
    private var lastYear: String? = null
    private var pendingSeek: PendingSeek? = null
    private var consecutiveErrors = 0

    companion object {
        private const val MIN_ASSUMED_DURATION_MS = 150_000L
        private const val MAX_ASSUMED_DURATION_MS = 240_000L
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> {
                        consecutiveErrors = 0
                        val dur = player.duration
                        if (dur > 0 && dur != C.TIME_UNSET) {
                            if (!isCommercial) currentSong?.let { durationCache[it.uri] = dur }
                            if (activeStationIndex >= 0 && !isCommercial) {
                                states[activeStationIndex]?.durationMs = dur
                            }
                            pendingSeek?.let { ps ->
                                val target = when (ps) {
                                    is PendingSeek.Percent -> (dur * ps.pct).toLong()
                                    is PendingSeek.Absolute -> ps.ms.coerceIn(0, (dur - 250).coerceAtLeast(0))
                                }
                                player.seekTo(target)
                                if (!isCommercial) states[activeStationIndex]?.anchorPositionMs = target
                                pendingSeek = null
                            }
                        }
                    }
                    Player.STATE_ENDED -> handleTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                consecutiveErrors++
                if (isCommercial) {
                    isCommercial = false
                    player.volume = 1f
                }
                if (consecutiveErrors < 5) advance() else player.stop()
            }
        })
    }

    fun setCommercialPool(pool: List<Song>) {
        commercialPool = pool
    }

    /** Called whenever the UI wants station [stationIndex] (for [year]) to be live. */
    fun tuneToStation(stationIndex: Int, pool: List<Song>, year: String) {
        if (isCommercial) {
            isCommercial = false
            player.volume = 1f
            consecutiveCommercials = 0
        }

        if (year != lastYear) {
            // A different year is effectively a different set of broadcasts -
            // continuity only makes sense within the same year's song pool.
            states.clear()
            activeStationIndex = -1
            lastYear = year
        }

        // Snapshot the station we're leaving so it keeps "running" while away.
        if (activeStationIndex >= 0 && activeStationIndex != stationIndex) {
            currentSong?.let { leaving ->
                val dur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                    ?: states[activeStationIndex]?.durationMs?.takeIf { it > 0 }
                    ?: durationCache[leaving.uri]
                    ?: randomAssumedDuration()
                states[activeStationIndex] = StationState(
                    song = leaving,
                    anchorRealtimeMs = android.os.SystemClock.elapsedRealtime(),
                    anchorPositionMs = player.currentPosition.coerceAtLeast(0),
                    durationMs = dur
                )
            }
        }

        activeStationIndex = stationIndex
        activePool = pool
        consecutiveErrors = 0

        if (pool.isEmpty()) {
            currentSong = null
            pendingSeek = null
            player.stop()
            player.clearMediaItems()
            return
        }

        val existing = states[stationIndex]
        if (existing == null || pool.none { it.uri == existing.song.uri }) {
            startSong(pickRandom(pool, exclude = null), PendingSeek.Percent(Random.nextDouble(0.10, 0.70)))
            return
        }

        // Fast-forward through whatever would have played while we were away.
        val now = android.os.SystemClock.elapsedRealtime()
        var elapsed = existing.anchorPositionMs + (now - existing.anchorRealtimeMs)
        var song = existing.song
        var duration = existing.durationMs.takeIf { it > 0 } ?: durationCache[song.uri] ?: randomAssumedDuration()

        var guard = 0
        while (elapsed >= duration && guard < 50) {
            elapsed -= duration
            song = pickRandom(pool, exclude = song)
            duration = durationCache[song.uri] ?: randomAssumedDuration()
            guard++
        }

        states[stationIndex] = StationState(song, now, elapsed.coerceAtLeast(0), duration)
        startSong(song, PendingSeek.Absolute(elapsed.coerceAtLeast(0)))
    }

    private fun handleTrackEnded() {
        if (isCommercial) {
            isCommercial = false
            player.volume = 1f
        }
        maybeInterjectOrAdvance()
    }

    private fun maybeInterjectOrAdvance() {
        val shouldInterject = commercialPool.isNotEmpty() &&
            RadioEffects.commercialFrequency > 0f &&
            consecutiveCommercials < RadioEffects.commercialMaxConsecutive &&
            Random.nextFloat() < RadioEffects.commercialFrequency

        if (shouldInterject) {
            consecutiveCommercials++
            isCommercial = true
            player.volume = RadioEffects.commercialVolume.coerceIn(0f, 1f)
            val ad = commercialPool[Random.nextInt(commercialPool.size)]
            currentSong = ad
            pendingSeek = null
            player.setMediaItem(MediaItem.fromUri(ad.uri))
            player.prepare()
            player.playWhenReady = true
            return
        }

        consecutiveCommercials = 0
        advance()
    }

    private fun advance() {
        if (activePool.isEmpty()) return
        val next = pickRandom(activePool, exclude = currentSong)
        states[activeStationIndex] = StationState(
            song = next,
            anchorRealtimeMs = android.os.SystemClock.elapsedRealtime(),
            anchorPositionMs = 0L,
            durationMs = durationCache[next.uri] ?: randomAssumedDuration()
        )
        startSong(next, pendingSeek = null)
    }

    private fun startSong(song: Song, pendingSeek: PendingSeek?) {
        currentSong = song
        this.pendingSeek = pendingSeek
        player.setMediaItem(MediaItem.fromUri(song.uri))
        player.prepare()
        player.playWhenReady = true
    }

    private fun pickRandom(pool: List<Song>, exclude: Song?): Song {
        if (pool.size == 1) return pool[0]
        var pick = pool[Random.nextInt(pool.size)]
        var guard = 0
        while (pick.uri == exclude?.uri && guard < 10) {
            pick = pool[Random.nextInt(pool.size)]
            guard++
        }
        return pick
    }

    private fun randomAssumedDuration(): Long =
        Random.nextLong(MIN_ASSUMED_DURATION_MS, MAX_ASSUMED_DURATION_MS)
}

private fun currentTimeString(): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))

// ---------------------------------------------------------------------------
// UI - landscape-only. Left column: faceplate + transport + setup. Right
// column: station grid. Faceplate content varies per theme.
// ---------------------------------------------------------------------------
@Composable
fun WjolRadioApp(
    player: ExoPlayer,
    treeUri: Uri?,
    initialYear: String,
    initialTheme: String,
    onPickFolder: () -> Unit,
    onYearChanged: (String) -> Unit,
    onThemeChanged: (String) -> Unit
) {
    val context = LocalContext.current
    val engine = remember { RadioEngine(player) }

    var year by rememberSaveable { mutableStateOf(initialYear) }
    var theme by rememberSaveable {
        mutableStateOf(runCatching { Theme.valueOf(initialTheme) }.getOrDefault(Theme.ALPINE))
    }
    var stationIndex by rememberSaveable { mutableStateOf(0) }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf(currentTimeString()) }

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

    LaunchedEffect(treeUri, year, stationIndex) {
        if (treeUri == null) return@LaunchedEffect
        loading = true
        val pool = SongCache.get(context, treeUri, year, STATIONS[stationIndex].folder)
        loading = false
        engine.tuneToStation(stationIndex, pool, year)
    }

    LaunchedEffect(treeUri) {
        if (treeUri != null) {
            engine.setCommercialPool(CommercialCache.get(context, treeUri))
        }
    }

    fun step(delta: Int) {
        stationIndex = (stationIndex + delta).mod(STATIONS.size)
    }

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
            Text(
                text = "90s WJOL",
                color = text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Faceplate(
                theme = theme,
                station = STATIONS[stationIndex],
                year = year,
                clockText = clockText,
                currentSong = engine.currentSong,
                isCommercial = engine.isCommercial,
                hasFolder = treeUri != null,
                loading = loading,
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
                        ) { stationIndex = i }
                    }
                }
            }
        }
    }

    if (showSetup) {
        SetupDialog(
            currentYear = year,
            hasFolder = treeUri != null,
            onPickFolder = onPickFolder,
            onYearSelected = { y -> year = y; onYearChanged(y) },
            theme = theme,
            onThemeSelected = { t -> theme = t; onThemeChanged(t.name) },
            onDismiss = { showSetup = false },
            bg = panel, text = text, accent = accent, muted = muted
        )
    }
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
    modifier: Modifier = Modifier,
    bg: Color, panel: Color, accent: Color, text: Color, muted: Color
) {
    val borderColor = if (theme == Theme.ECONOBOX) muted else accent
    val freqColor = if (theme == Theme.ECONOBOX) text else accent

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black)
            .border(2.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(16.dp)
    ) {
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
// Setup dialog - folder, year, theme, and all tunable effect parameters.
// Scrollable since landscape screens are short on vertical room.
// ---------------------------------------------------------------------------
@Composable
fun SetupDialog(
    currentYear: String,
    hasFolder: Boolean,
    onPickFolder: () -> Unit,
    onYearSelected: (String) -> Unit,
    theme: Theme,
    onThemeSelected: (Theme) -> Unit,
    onDismiss: () -> Unit,
    bg: Color, text: Color, accent: Color, muted: Color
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bg,
        title = { Text("Setup", color = text) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    if (hasFolder) "Song folder selected." else "No song folder selected yet.",
                    color = muted, fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onPickFolder,
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text(
                        if (hasFolder) "Change Song Folder" else "Choose Song Folder",
                        color = Color.Black, fontSize = 14.sp
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text("Year", color = muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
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

                Spacer(Modifier.height(16.dp))
                Text("Faceplate", color = muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Theme.values().forEach { t ->
                        val selected = t == theme
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) accent else Color(0xFF0F172A))
                                .clickable { onThemeSelected(t) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(t.label, color = if (selected) Color.Black else text, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Static Interference", color = muted, fontSize = 13.sp)
                FxToggleRow(
                    label = "Enabled",
                    checked = staticFx,
                    onCheckedChange = { v -> staticFx = v; RadioEffects.setStatic(context, v) },
                    text = text, accent = accent
                )
                if (staticFx) {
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
                        label = "Min Duration", value = staticMinDur, valueRange = 0.1f..5f,
                        valueText = "${"%.1f".format(staticMinDur)}s",
                        onValueChange = { v ->
                            staticMinDur = v
                            if (staticMaxDur < v) { staticMaxDur = v; RadioEffects.setStaticMaxDuration(context, v) }
                            RadioEffects.setStaticMinDuration(context, v)
                        },
                        accent = accent, text = text, muted = muted
                    )
                    LabeledSlider(
                        label = "Max Duration", value = staticMaxDur, valueRange = 0.1f..5f,
                        valueText = "${"%.1f".format(staticMaxDur)}s",
                        onValueChange = { v ->
                            staticMaxDur = v
                            if (staticMinDur > v) { staticMinDur = v; RadioEffects.setStaticMinDuration(context, v) }
                            RadioEffects.setStaticMaxDuration(context, v)
                        },
                        accent = accent, text = text, muted = muted
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text("Lo-Fi Radio Tone", color = muted, fontSize = 13.sp)
                FxToggleRow(
                    label = "Enabled",
                    checked = loFiFx,
                    onCheckedChange = { v -> loFiFx = v; RadioEffects.setLoFi(context, v) },
                    text = text, accent = accent
                )
                if (loFiFx) {
                    LabeledSlider(
                        label = "Intensity", value = loFiIntensity, valueRange = 0f..1f,
                        valueText = "${(loFiIntensity * 100).toInt()}%",
                        onValueChange = { v -> loFiIntensity = v; RadioEffects.setLoFiIntensity(context, v) },
                        accent = accent, text = text, muted = muted
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text("Commercials", color = muted, fontSize = 13.sp)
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
                                .background(if (selected) accent else Color(0xFF0F172A))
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = accent) }
        }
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

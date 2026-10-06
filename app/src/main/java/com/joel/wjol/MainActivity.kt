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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.withContext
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

const val PREFS = "wjol_prefs"
const val KEY_TREE_URI = "tree_uri"
const val KEY_YEAR = "year"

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

        setContent {
            WjolRadioApp(
                player = player,
                treeUri = treeUriState.value,
                initialYear = savedYear,
                onPickFolder = { pickFolder.launch(null) },
                onYearChanged = { y -> prefs.edit().putString(KEY_YEAR, y).apply() }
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

        genreDir.listFiles()
            .filter { it.isFile && it.name?.endsWith(".mp3", ignoreCase = true) == true }
            .mapNotNull { f ->
                val name = f.name ?: return@mapNotNull null
                val base = name.dropLast(4) // strip ".mp3"
                val parts = base.split(" - ", limit = 2)
                if (parts.size == 2) Song(f.uri, parts[0].trim(), parts[1].trim())
                else Song(f.uri, "Unknown Artist", base.trim())
            }
    } catch (_: Exception) {
        emptyList()
    }
}

// ---------------------------------------------------------------------------
// Radio engine - each station keeps its own virtual timeline (song + elapsed
// position) running on the real clock, even while you're tuned to a
// different one. Switching back resumes logically instead of rerolling,
// same as walking back to a real radio that never stopped broadcasting.
//
// Durations are only known for certain once a song has actually been played
// (ExoPlayer reports it on STATE_READY) - cached per song URI from then on.
// A song that's never been played yet uses an assumed 2.5-4 minute length
// for simulation purposes; once it's actually loaded, playback self-corrects
// to the real duration.
// ---------------------------------------------------------------------------
class RadioEngine(private val player: ExoPlayer) {

    var currentSong by mutableStateOf<Song?>(null)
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
                            currentSong?.let { durationCache[it.uri] = dur }
                            states[activeStationIndex]?.durationMs = dur

                            pendingSeek?.let { ps ->
                                val target = when (ps) {
                                    is PendingSeek.Percent -> (dur * ps.pct).toLong()
                                    is PendingSeek.Absolute -> ps.ms.coerceIn(0, (dur - 250).coerceAtLeast(0))
                                }
                                player.seekTo(target)
                                states[activeStationIndex]?.anchorPositionMs = target
                                pendingSeek = null
                            }
                        }
                    }
                    Player.STATE_ENDED -> advance()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Bad/unreadable file - move on, but don't spin forever if they're all bad.
                consecutiveErrors++
                if (consecutiveErrors < 5) advance() else player.stop()
            }
        })
    }

    /** Called whenever the UI wants station [stationIndex] (for [year]) to be live. */
    fun tuneToStation(stationIndex: Int, pool: List<Song>, year: String) {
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
            // Never tuned before this session (or the saved song vanished
            // from the pool) - fresh join, like walking up to a real radio.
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

// ---------------------------------------------------------------------------
// UI - Alpine theme: frequency + station name + scrolling artist/song.
// ---------------------------------------------------------------------------
@Composable
fun WjolRadioApp(
    player: ExoPlayer,
    treeUri: Uri?,
    initialYear: String,
    onPickFolder: () -> Unit,
    onYearChanged: (String) -> Unit
) {
    val context = LocalContext.current
    val engine = remember { RadioEngine(player) }

    var year by rememberSaveable { mutableStateOf(initialYear) }
    var stationIndex by rememberSaveable { mutableStateOf(0) }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var staticFx by remember { mutableStateOf(RadioEffects.staticEnabled) }
    var loFiFx by remember { mutableStateOf(RadioEffects.loFiEnabled) }

    val bg = Color(0xFF0F172A)
    val panel = Color(0xFF1E293B)
    val accent = Color(0xFF10B981)
    val text = Color(0xFFF1F5F9)
    val muted = Color(0xFF94A3B8)

    // Single source of truth for tuning. Re-pressing the current station is a
    // no-op (like a real radio) because the key set doesn't change.
    LaunchedEffect(treeUri, year, stationIndex) {
        if (treeUri == null) return@LaunchedEffect
        loading = true
        val pool = SongCache.get(context, treeUri, year, STATIONS[stationIndex].folder)
        loading = false
        engine.tuneToStation(stationIndex, pool, year)
    }

    fun step(delta: Int) {
        stationIndex = (stationIndex + delta).mod(STATIONS.size)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            Text(
                text = "90s WJOL",
                color = text,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // ---------------- Faceplate ----------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .border(2.dp, accent, RoundedCornerShape(10.dp))
                    .padding(16.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = STATIONS[stationIndex].freq,
                            color = accent,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = year, color = muted, fontSize = 14.sp)
                    }
                    Text(
                        text = STATIONS[stationIndex].name,
                        color = text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    MarqueeLine(
                        text = when {
                            treeUri == null -> "NO FOLDER SELECTED  -  TAP SETUP"
                            loading -> "TUNING..."
                            else -> engine.currentSong
                                ?.let { "${it.artist} - ${it.title}" }
                                ?: "NO SONGS FOUND FOR THIS STATION"
                        },
                        color = accent
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FaceplateButton("\u25C4 PREV", Modifier.weight(1f), panel, text) { step(-1) }
                FaceplateButton("NEXT \u25BA", Modifier.weight(1f), panel, text) { step(1) }
            }

            Spacer(Modifier.height(16.dp))

            // ---------------- Presets (plain rows, not lazy - only 6 items) --
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                STATIONS.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { st ->
                            val i = STATIONS.indexOf(st)
                            PresetButton(
                                station = st,
                                selected = i == stationIndex,
                                modifier = Modifier.weight(1f),
                                panel = panel, accent = accent, text = text, muted = muted
                            ) { stationIndex = i }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "SETUP",
                    color = muted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { showSetup = true }
                        .padding(8.dp)
                )
            }
        }
    }

    if (showSetup) {
        SetupDialog(
            currentYear = year,
            hasFolder = treeUri != null,
            onPickFolder = onPickFolder,
            onYearSelected = { y ->
                year = y
                onYearChanged(y)
            },
            staticFx = staticFx,
            onStaticFxChanged = { v ->
                staticFx = v
                RadioEffects.setStatic(context, v)
            },
            loFiFx = loFiFx,
            onLoFiFxChanged = { v ->
                loFiFx = v
                RadioEffects.setLoFi(context, v)
            },
            onDismiss = { showSetup = false },
            bg = panel, text = text, accent = accent, muted = muted
        )
    }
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
            .height(70.dp)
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
            .height(48.dp)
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

@Composable
fun SetupDialog(
    currentYear: String,
    hasFolder: Boolean,
    onPickFolder: () -> Unit,
    onYearSelected: (String) -> Unit,
    staticFx: Boolean,
    onStaticFxChanged: (Boolean) -> Unit,
    loFiFx: Boolean,
    onLoFiFxChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    bg: Color, text: Color, accent: Color, muted: Color
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bg,
        title = { Text("Setup", color = text) },
        text = {
            Column {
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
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
                                Text(
                                    yStr,
                                    color = if (selected) Color.Black else text,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Audio Effects", color = muted, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))

                FxToggleRow(
                    label = "Static Interference",
                    checked = staticFx,
                    onCheckedChange = onStaticFxChanged,
                    text = text, accent = accent
                )
                FxToggleRow(
                    label = "Lo-Fi Radio Tone",
                    checked = loFiFx,
                    onCheckedChange = onLoFiFxChanged,
                    text = text, accent = accent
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = text, fontSize = 14.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = accent
            )
        )
    }
}

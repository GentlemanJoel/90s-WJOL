package com.joel.wjol

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Stations. Frequencies are cosmetic (generic 90s-radio-style numbers) -
// the folder name under each year is what actually maps to content.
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

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_TREE_URI, uri.toString()).apply()
            treeUriState.value = uri
        }
    }

    private val treeUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_TREE_URI, null)?.let { treeUriState.value = Uri.parse(it) }
        val savedYear = prefs.getString(KEY_YEAR, null) ?: "1995"

        setContent {
            WJOLRadioApp(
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
// Song library: walks the SAF tree for <root>/<year>/<genreFolder>/*.mp3
// ---------------------------------------------------------------------------
data class Song(val uri: Uri, val artist: String, val title: String)

fun loadSongs(context: Context, treeUri: Uri, year: String, genreFolder: String): List<Song> {
    val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
    val yearDir = root.listFiles().firstOrNull { it.isDirectory && it.name == year } ?: return emptyList()
    val genreDir = yearDir.listFiles().firstOrNull { it.isDirectory && it.name == genreFolder } ?: return emptyList()

    return genreDir.listFiles()
        .filter { it.isFile && (it.name?.endsWith(".mp3", ignoreCase = true) == true) }
        .map { f ->
            val base = f.name!!.removeSuffix(".mp3").removeSuffix(".MP3")
            val parts = base.split(" - ", limit = 2)
            if (parts.size == 2) Song(f.uri, parts[0].trim(), parts[1].trim())
            else Song(f.uri, "Unknown Artist", base)
        }
}

// ---------------------------------------------------------------------------
// Radio engine: owns ExoPlayer, picks random songs, does the mid-song seek-in
// on station change, and auto-advances to a fresh random song on completion.
// ---------------------------------------------------------------------------
class RadioEngine(private val player: ExoPlayer) {

    var currentSong by mutableStateOf<Song?>(null)
        private set
    var currentPool: List<Song> = emptyList()

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    playRandomFromPool(seekIn = false)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                // Bad file / network hiccup - just skip to another random track.
                playRandomFromPool(seekIn = false)
            }
        })
    }

    fun tuneToStation(pool: List<Song>) {
        currentPool = pool
        playRandomFromPool(seekIn = true)
    }

    private fun playRandomFromPool(seekIn: Boolean) {
        if (currentPool.isEmpty()) {
            currentSong = null
            player.stop()
            return
        }
        val song = currentPool[Random.nextInt(currentPool.size)]
        currentSong = song
        player.setMediaItem(MediaItem.fromUri(song.uri))
        player.prepare()
        player.playWhenReady = true

        if (seekIn) {
            // Random seek-in happens once duration is known.
            player.addListener(object : Player.Listener {
                override fun onEvents(p: Player, events: Player.Events) {
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED) && p.duration > 0) {
                        val dur = p.duration
                        val pct = Random.nextDouble(0.10, 0.70)
                        p.seekTo((dur * pct).toLong())
                        player.removeListener(this)
                    }
                }
            })
        }
    }
}

// ---------------------------------------------------------------------------
// UI - Alpine theme: frequency + station name, scrolling "Artist - Song" marquee.
// ---------------------------------------------------------------------------
@Composable
fun WJOLRadioApp(
    player: ExoPlayer,
    treeUri: Uri?,
    initialYear: String,
    onPickFolder: () -> Unit,
    onYearChanged: (String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val engine = remember { RadioEngine(player) }

    var year by remember { mutableStateOf(initialYear) }
    var stationIndex by remember { mutableStateOf(0) }
    var showSetup by remember { mutableStateOf(false) }

    val bg = Color(0xFF0F172A)
    val panel = Color(0xFF1E293B)
    val accent = Color(0xFF10B981)
    val text = Color(0xFFF1F5F9)
    val muted = Color(0xFF94A3B8)

    fun tune(index: Int) {
        stationIndex = ((index % STATIONS.size) + STATIONS.size) % STATIONS.size
        val st = STATIONS[stationIndex]
        if (treeUri != null) {
            val pool = loadSongs(context, treeUri, year, st.folder)
            engine.tuneToStation(pool)
        }
    }

    // Re-tune whenever the folder or year becomes available/changes.
    LaunchedEffect(treeUri, year) {
        if (treeUri != null) tune(stationIndex)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ---------------- Faceplate display ----------------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
                    .border(2.dp, accent, RoundedCornerShape(10.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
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
                        Text(
                            text = "YEAR $year",
                            color = muted,
                            fontSize = 14.sp
                        )
                    }
                    Text(
                        text = STATIONS[stationIndex].name,
                        color = text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    MarqueeText(
                        text = engine.currentSong?.let { "${it.artist} - ${it.title}" }
                            ?: if (treeUri == null) "NO FOLDER SELECTED - TAP SETUP"
                               else "NO SONGS FOUND FOR THIS STATION",
                        color = accent,
                        fontSize = 16.sp
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------------- Skip back / forward ----------------
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FaceplateButton(
                    label = "\u25C4 PREV",
                    modifier = Modifier.weight(1f),
                    panel = panel, text = text
                ) { tune(stationIndex - 1) }
                FaceplateButton(
                    label = "NEXT \u25BA",
                    modifier = Modifier.weight(1f),
                    panel = panel, text = text
                ) { tune(stationIndex + 1) }
            }

            Spacer(Modifier.height(16.dp))

            // ---------------- Station presets ----------------
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(STATIONS.size) { i ->
                    val st = STATIONS[i]
                    val selected = i == stationIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(70.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accent else panel)
                            .clickable { tune(i) }
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                st.freq,
                                color = if (selected) Color.Black else text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                st.name,
                                color = if (selected) Color.Black else muted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---------------- SETUP (blends into faceplate, bottom corner) ----------------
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
            onDismiss = { showSetup = false },
            bg = panel, text = text, accent = accent, muted = muted
        )
    }
}

@Composable
fun FaceplateButton(label: String, modifier: Modifier = Modifier, panel: Color, text: Color, onClick: () -> Unit) {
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

@Composable
fun MarqueeText(text: String, color: Color, fontSize: androidx.compose.ui.unit.TextUnit) {
    var containerWidth by remember { mutableStateOf(0f) }
    var textWidth by remember { mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "marquee")
    val offset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (text.length * 180).coerceAtLeast(4000), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "marqueeOffset"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .onGloballyPositioned { containerWidth = it.size.width.toFloat() }
    ) {
        val needsScroll = textWidth > containerWidth && containerWidth > 0
        val xOffset = if (needsScroll) -(offset * (textWidth - containerWidth + 60f)) else 0f
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .onGloballyPositioned { textWidth = it.size.width.toFloat() }
                .offset(x = xOffset.dp)
        )
    }
}

@Composable
fun SetupDialog(
    currentYear: String,
    hasFolder: Boolean,
    onPickFolder: () -> Unit,
    onYearSelected: (String) -> Unit,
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
                ) { Text(if (hasFolder) "Change Song Folder" else "Choose Song Folder", color = Color.Black) }

                Spacer(Modifier.height(16.dp))
                Text("Year", color = muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.height(90.dp)
                ) {
                    items((1990..1999).toList()) { y ->
                        val yStr = y.toString()
                        val selected = yStr == currentYear
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) accent else Color(0xFF0F172A))
                                .clickable { onYearSelected(yStr) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(yStr, color = if (selected) Color.Black else text, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = accent) }
        }
    )
}

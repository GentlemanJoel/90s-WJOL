package com.joel.wjol

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------------------
// Stations. Frequencies and call letters are cosmetic. `folder` is the only
// field that maps to disk, and it has not changed - renumbering the dial
// leaves the song library exactly where it is.
// ---------------------------------------------------------------------------
data class Station(val freq: String, val name: String, val folder: String, val call: String)

val STATIONS = listOf(
    // Preset order is dial order, low to high.
    Station("89.7", "Grunge", "Grunge", "WFLN"),
    Station("93.3", "R&B", "R&B", "WJAM"),
    Station("97.9", "Hip-Hop", "Hip-Hop", "WFLO"),
    Station("100.9", "Country", "Country", "WKIX"),
    Station("102.7", "Pop", "Pop", "WFLY"),
    Station("105.5", "Alt Rock", "Alternative Rock", "WXRX"),

    // Hidden. No preset button, no entry in Setup, nothing in Android Auto's
    // station list, and the arrow buttons step straight past it. The only way
    // to it is to hold a seek button and let the scan land on it (down from the
    // lowest preset, or up past the top of the band and around). It carries no
    // songs and no commercials - just dead air.
    Station("66.6", "All Michael All The Time", "", "WHEL"),
)

/** How many stations have preset buttons. The hidden one sits past the end. */
const val VISIBLE_STATIONS = 6

/** Index of the hidden station in [STATIONS]. */
const val HIDDEN_STATION = 6

/** The hidden station carries no folder, so it can never load songs. */
val Station.isHidden: Boolean get() = folder.isEmpty()

/** Dial limits for the seek scan. The hidden station is the floor of the band. */
const val BAND_TOP = 107.9
const val BAND_BOTTOM = 66.6

val YEARS: List<String> = (1990..1999).map { it.toString() }

enum class Theme(val label: String, val settingsLabel: String) {
    ALPINE("Alpine", "SETUP"),
    KENWOOD("Kenwood", "FUNC"),
    PANASONIC("Panasonic", "MENU"),
    ECONOBOX("Econobox", "•"),

    /**
     * Photo faceplate, stripped-back glass: frequency and **call letters** -
     * no genre, no year, no artist or song. The default. Unlike the four
     * drawn themes, this one replaces the whole phone screen with the head
     * unit picture and puts the real controls on top of the pictured buttons
     * (see HeadUnit.kt). Press the volume knob for Setup.
     */
    HEADUNIT_CALL("Faceplate 1", "SETUP"),

    /** Same picture and glass, but the second line is the genre. */
    HEADUNIT("Faceplate 2", "SETUP"),

    /**
     * Same picture, full glass: frequency, year, station and the scrolling
     * artist/song line.
     */
    HEADUNIT2("Faceplate 3", "SETUP");

    /** True for themes drawn as a full-screen picture rather than the standard layout. */
    val isPhoto: Boolean get() = this == HEADUNIT || this == HEADUNIT2 || this == HEADUNIT_CALL

    /**
     * Only the photo faceplates are offered in Setup now. The four drawn ones
     * stay in the code as the fallback if a picture ever fails to load, and so
     * they can be brought back by flipping this.
     */
    val selectable: Boolean get() = isPhoto

    companion object {
        val DEFAULT = HEADUNIT_CALL

        /** Selectable themes, in the order Setup lists them. */
        val choices: List<Theme> get() = values().filter { it.selectable }
    }
}

const val PREFS = "wjol_prefs"
const val KEY_TREE_URI = "tree_uri"
const val KEY_YEAR = "year"
const val KEY_THEME = "theme"
const val KEY_STATION = "station"
/** Dash (0 = vinyl, 1 = black surround; see HuLayouts) and whether the preset keys use the Alpine glow. */
const val KEY_FP_SIZE = "faceplate_size"
const val KEY_FP_ALPINE = "faceplate_alpine"
/** Which model faceplate is on the dash; empty = the original 90s WJOL unit (see FpModels). */
const val KEY_FP_MODEL = "faceplate_model"
/** Whether the photo faceplate is sitting on its mount, or has been ejected. */
const val KEY_FACEPLATE_MOUNTED = "faceplate_mounted"
/** One-time flag: moves an existing install onto the new call-letter default. */
const val KEY_FACEPLATE_CALL_MIGRATED = "faceplate_call_migrated"
/** One-time flag: remaps saved per-station settings after the dial was reordered. */
const val KEY_STATION_ORDER_V25 = "station_order_v25"
const val COMMERCIALS_FOLDER = "Commercials"
const val DEFAULT_YEAR = "1995"
/** Where the "Check for update" button in Setup sends you. */
const val GITHUB_ACTIONS_URL = "https://github.com/GentlemanJoel/90s-WJOL/actions"

/**
 * v2.5.0 put the presets in dial order. Anything saved by station position
 * (the last station, per-station Lo-Fi) is moved to the station's new slot once.
 * Old order: Country, Pop, Alt Rock, Grunge, R&B, Hip-Hop.
 */
fun migrateStationOrder(context: Context) {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KEY_STATION_ORDER_V25, false)) return
    val newIndexOfOld = intArrayOf(3, 4, 5, 0, 1, 2)
    val ed = prefs.edit()
    ed.putBoolean(KEY_STATION_ORDER_V25, true)
    val oldStation = prefs.getInt(KEY_STATION, 0)
    if (oldStation in newIndexOfOld.indices) ed.putInt(KEY_STATION, newIndexOfOld[oldStation])
    for (old in newIndexOfOld.indices) {
        val n = newIndexOfOld[old]
        val iKey = "fx_lofi_st_i_"
        val cKey = "fx_lofi_st_c_"
        if (prefs.contains("$iKey$old")) ed.putFloat("$iKey$n", prefs.getFloat("$iKey$old", 0.7f))
        else ed.remove("$iKey$n")
        if (prefs.contains("$cKey$old")) ed.putBoolean("$cKey$n", prefs.getBoolean("$cKey$old", false))
        else ed.remove("$cKey$n")
    }
    ed.apply()
}

data class Song(val uri: Uri, val artist: String, val title: String)

fun savedTheme(context: Context): Theme {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // The call-letter faceplate arrived as the new Faceplate 1. An install
    // that already had a faceplate saved would otherwise keep the old one and
    // never see it, so it is moved across once and left alone after that.
    if (!prefs.getBoolean(KEY_FACEPLATE_CALL_MIGRATED, false)) {
        prefs.edit()
            .putBoolean(KEY_FACEPLATE_CALL_MIGRATED, true)
            .putString(KEY_THEME, Theme.DEFAULT.name)
            .apply()
        return Theme.DEFAULT
    }

    val name = prefs.getString(KEY_THEME, null)
    // A theme saved before it stopped being offered falls back to the default,
    // rather than leaving the phone on a faceplate Setup can no longer show.
    return Theme.values().firstOrNull { it.name == name && it.selectable } ?: Theme.DEFAULT
}

// ---------------------------------------------------------------------------
// Song library. SAF directory listing is slow, so results are cached per
// year+genre. load() blocks - the engine always calls it on a worker thread.
// ---------------------------------------------------------------------------
object SongCache {
    private val cache = ConcurrentHashMap<String, List<Song>>()

    fun clear() = cache.clear()

    fun peek(year: String, genreFolder: String): List<Song>? = cache["$year/$genreFolder"]

    fun load(context: Context, treeUri: Uri, year: String, genreFolder: String): List<Song> {
        val key = "$year/$genreFolder"
        cache[key]?.let { return it }
        val loaded = loadSongs(context, treeUri, year, genreFolder)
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
    @Volatile private var cached: List<Song>? = null
    @Volatile private var cachedForUri: Uri? = null

    fun clear() {
        cached = null
        cachedForUri = null
    }

    fun load(context: Context, treeUri: Uri): List<Song> {
        val hit = cached
        if (cachedForUri == treeUri && hit != null) return hit
        val loaded = loadCommercials(context, treeUri)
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
// CD changer (v2.12.0). Albums live in <chosen folder>/CDs/<album>/*.mp3, one
// subfolder per album. A slot (disc 1-6) is assigned an album folder NAME in
// Setup. Tracks play in file-name order, like a real disc.
// ---------------------------------------------------------------------------
const val CDS_FOLDER = "CDs"
const val CD_SLOTS = 6
/** The only faceplate model that has the CD changer (see FpModels). */
const val CD_FACEPLATE_ID = "sonara"
const val KEY_SOURCE = "source"
const val KEY_CD_SLOT = "cd_slot"

object CdCache {
    private val tracks = ConcurrentHashMap<String, List<Song>>()
    @Volatile private var albums: List<String>? = null

    fun clear() {
        tracks.clear()
        albums = null
    }

    fun albums(context: Context, treeUri: Uri): List<String> {
        albums?.let { return it }
        val loaded = try {
            val root = DocumentFile.fromTreeUri(context, treeUri)
            root?.listFiles()?.firstOrNull { it.isDirectory && it.name == CDS_FOLDER }
                ?.listFiles()?.filter { it.isDirectory }?.mapNotNull { it.name }
                ?.sortedWith(naturalOrder) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        albums = loaded
        return loaded
    }

    fun tracks(context: Context, treeUri: Uri, album: String): List<Song> {
        tracks[album]?.let { return it }
        val loaded = try {
            val root = DocumentFile.fromTreeUri(context, treeUri)
            val dir = root?.listFiles()?.firstOrNull { it.isDirectory && it.name == CDS_FOLDER }
                ?.listFiles()?.firstOrNull { it.isDirectory && it.name == album }
            if (dir == null) emptyList() else {
                val albumArtist = album.substringBefore(" - ", "").trim().ifEmpty { "Unknown Artist" }
                dir.listFiles()
                    .filter { it.isFile && it.name?.endsWith(".mp3", ignoreCase = true) == true }
                    .sortedWith { a, b -> naturalOrder.compare(a.name ?: "", b.name ?: "") }
                    .mapNotNull { f ->
                        val name = f.name ?: return@mapNotNull null
                        val base = name.dropLast(4).replace(TRACK_PREFIX, "").trim()
                        val parts = base.split(" - ", limit = 2)
                        if (parts.size == 2) Song(f.uri, parts[0].trim(), parts[1].trim())
                        else Song(f.uri, albumArtist, base)
                    }
            }
        } catch (_: Exception) {
            emptyList()
        }
        tracks[album] = loaded
        return loaded
    }
}

private val TRACK_PREFIX = Regex("^\\s*(?:\\d{1,3}\\s*[-._)]+\\s*|0\\d\\s+)")

/** Compares names so "2" sorts before "10". */
private val naturalOrder = Comparator<String> { a, b ->
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            var ei = i
            while (ei < a.length && a[ei].isDigit()) ei++
            var ej = j
            while (ej < b.length && b[ej].isDigit()) ej++
            val na = a.substring(i, ei).trimStart('0')
            val nb = b.substring(j, ej).trimStart('0')
            if (na.length != nb.length) return@Comparator na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return@Comparator c
            i = ei
            j = ej
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return@Comparator c
            i++
            j++
        }
    }
    (a.length - i) - (b.length - j)
}

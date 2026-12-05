package com.joel.wjol

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.util.concurrent.ConcurrentHashMap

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

val YEARS: List<String> = (1990..1999).map { it.toString() }

enum class Theme(val label: String, val settingsLabel: String) {
    ALPINE("Alpine", "SETUP"),
    KENWOOD("Kenwood", "FUNC"),
    PANASONIC("Panasonic", "MENU"),
    ECONOBOX("Econobox", "•"),

    /**
     * Photo faceplate, stripped-back glass: station and genre only - no year,
     * no artist or song - and the plate always reads 90s WJOL. The default.
     * Unlike the four drawn themes, this one replaces the whole phone screen
     * with the head unit picture and puts the real controls on top of the
     * pictured buttons (see HeadUnit.kt). Press the volume knob for Setup.
     */
    HEADUNIT("Faceplate 1", "SETUP"),

    /**
     * Same picture, full glass: frequency, year, station and the scrolling
     * artist/song line.
     */
    HEADUNIT2("Faceplate 2", "SETUP");

    /** True for themes drawn as a full-screen picture rather than the standard layout. */
    val isPhoto: Boolean get() = this == HEADUNIT || this == HEADUNIT2

    /**
     * Only the photo faceplates are offered in Setup now. The four drawn ones
     * stay in the code as the fallback if a picture ever fails to load, and so
     * they can be brought back by flipping this.
     */
    val selectable: Boolean get() = isPhoto

    companion object {
        val DEFAULT = HEADUNIT

        /** Selectable themes, in the order Setup lists them. */
        val choices: List<Theme> get() = values().filter { it.selectable }
    }
}

const val PREFS = "wjol_prefs"
const val KEY_TREE_URI = "tree_uri"
const val KEY_YEAR = "year"
const val KEY_THEME = "theme"
const val KEY_STATION = "station"
/** Whether the photo faceplate is sitting on its mount, or has been ejected. */
const val KEY_FACEPLATE_MOUNTED = "faceplate_mounted"
const val COMMERCIALS_FOLDER = "Commercials"
const val DEFAULT_YEAR = "1995"
/** Where the "Check for update" button in Setup sends you. */
const val GITHUB_ACTIONS_URL = "https://github.com/GentlemanJoel/90s-WJOL/actions"

data class Song(val uri: Uri, val artist: String, val title: String)

fun savedTheme(context: Context): Theme {
    val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_THEME, null)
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

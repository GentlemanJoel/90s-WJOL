package com.joel.wjol

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

// Media IDs shared with RadioEngine.
const val MEDIA_ROOT = "root"
const val MEDIA_STATIONS = "stations"
const val MEDIA_YEARS = "years"
const val MEDIA_SETUP = "setup"
const val MEDIA_CDS = "cds"
const val CD_PREFIX = "cd:"
const val STATION_PREFIX = "station:"
const val YEAR_PREFIX = "year:"

fun stationMediaId(index: Int) = "$STATION_PREFIX$index"
fun yearMediaId(year: String) = "$YEAR_PREFIX$year"

private const val ACTION_TOGGLE_STATIC = "com.joel.wjol.TOGGLE_STATIC"
private const val ACTION_TOGGLE_LOFI = "com.joel.wjol.TOGGLE_LOFI"

private val STATION_TILES = intArrayOf(
    R.drawable.station_tile_0,
    R.drawable.station_tile_1,
    R.drawable.station_tile_2,
    R.drawable.station_tile_3,
    R.drawable.station_tile_4,
    R.drawable.station_tile_5,
)

// ---------------------------------------------------------------------------
// The media service Android Auto connects to. It wraps the shared RadioEngine:
//
//  Browse tabs:   Stations (6 preset tiles)  |  Year (1990-1999)
//  Now playing:   song + artist, station line, faceplate artwork
//  Buttons:       station down / PWR / station up, plus Static and Lo-Fi toggles
//  Voice:         "play grunge on 90s WJOL", "play 104.9 from 1994 on 90s WJOL"
//
// It also keeps playback alive in the background (screen off, other apps open).
// ---------------------------------------------------------------------------
class RadioService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private lateinit var engine: RadioEngine

    private val staticCommand = SessionCommand(ACTION_TOGGLE_STATIC, Bundle.EMPTY)
    private val loFiCommand = SessionCommand(ACTION_TOGGLE_LOFI, Bundle.EMPTY)

    override fun onCreate() {
        super.onCreate()
        engine = RadioEngine.get(this)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaLibrarySession.Builder(this, StationPlayer(engine), LibraryCallback())
            .setSessionActivity(openApp)
            .setCustomLayout(buildLayout())
            .build()

        // Keep the car's Static / Lo-Fi buttons in sync when they're flipped on the phone.
        RadioEffects.onTogglesChanged = { session?.setCustomLayout(buildLayout()) }

        // Year or folder changed: have Android Auto reload its lists.
        engine.onLibraryChanged = {
            session?.let {
                it.notifyChildrenChanged(MEDIA_STATIONS, VISIBLE_STATIONS, null)
                it.notifyChildrenChanged(MEDIA_YEARS, YEARS.size, null)
                it.notifyChildrenChanged(MEDIA_CDS, CD_SLOTS, null)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        RadioEffects.onTogglesChanged = null
        engine.onLibraryChanged = null
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun buildLayout(): List<CommandButton> = listOf(
        CommandButton.Builder()
            .setDisplayName(if (RadioEffects.staticEnabled) "Static: On" else "Static: Off")
            .setIconResId(if (RadioEffects.staticEnabled) R.drawable.ic_static_on else R.drawable.ic_static_off)
            .setSessionCommand(staticCommand)
            .build(),
        CommandButton.Builder()
            .setDisplayName(if (RadioEffects.loFiEnabled) "Lo-Fi: On" else "Lo-Fi: Off")
            .setIconResId(if (RadioEffects.loFiEnabled) R.drawable.ic_lofi_on else R.drawable.ic_lofi_off)
            .setSessionCommand(loFiCommand)
            .build()
    )

    // -----------------------------------------------------------------------
    // Browse tree
    // -----------------------------------------------------------------------

    private fun rootItem(): MediaItem =
        folderItem(MEDIA_ROOT, "90s WJOL", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, null)

    private fun stationsFolder(): MediaItem =
        folderItem(
            MEDIA_STATIONS, "Stations", "Year ${engine.year}",
            MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        )

    private fun yearsFolder(): MediaItem =
        folderItem(
            MEDIA_YEARS, "Year", engine.year,
            MediaMetadata.MEDIA_TYPE_FOLDER_YEARS,
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        )

    private fun folderItem(
        id: String,
        title: String,
        subtitle: String?,
        mediaType: Int,
        playableStyle: Int?
    ): MediaItem {
        val extras = Bundle()
        if (playableStyle != null) {
            extras.putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, playableStyle)
        }
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(mediaType)
            .setExtras(extras)
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta).build()
    }

    private fun stationItem(index: Int): MediaItem {
        val i = index.coerceIn(0, VISIBLE_STATIONS - 1)
        val st = STATIONS[i]
        val label = "${st.freq} ${st.call} ${st.name}"
        val meta = MediaMetadata.Builder()
            .setTitle(label)
            .setDisplayTitle(label)
            .setSubtitle(engine.year)
            .setStation(label)
            .setArtworkUri(resourceUri(STATION_TILES[i]))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .build()
        return MediaItem.Builder().setMediaId(stationMediaId(i)).setMediaMetadata(meta).build()
    }

    private fun cdsFolder(): MediaItem =
        folderItem(
            MEDIA_CDS, "CD Changer", "6 discs",
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        )

    private fun cdItem(slot: Int): MediaItem {
        val s = slot.coerceIn(0, CD_SLOTS - 1)
        val album = engine.cdAlbums[s]
        val title = "Disc ${s + 1}"
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setSubtitle(if (album.isEmpty()) "Empty" else album)
            .setIsBrowsable(false)
            .setIsPlayable(album.isNotEmpty())
            .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
            .build()
        return MediaItem.Builder().setMediaId("$CD_PREFIX$s").setMediaMetadata(meta).build()
    }

    private fun yearItem(year: String): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(year)
            .setDisplayTitle(year)
            .setSubtitle(if (year == engine.year) "Tuned in" else "Switch all stations to $year")
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
            .build()
        return MediaItem.Builder().setMediaId(yearMediaId(year)).setMediaMetadata(meta).build()
    }

    /** Shown in place of the stations until a song folder is picked on the phone. */
    private fun setupItem(): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle("Pick your song folder")
            .setDisplayTitle("Pick your song folder")
            .setSubtitle("Open 90s WJOL on your phone, then Setup")
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
            .build()
        return MediaItem.Builder().setMediaId(MEDIA_SETUP).setMediaMetadata(meta).build()
    }

    private fun itemFor(mediaId: String): MediaItem? = when {
        mediaId == MEDIA_ROOT -> rootItem()
        mediaId == MEDIA_STATIONS -> stationsFolder()
        mediaId == MEDIA_YEARS -> yearsFolder()
        mediaId == MEDIA_SETUP -> setupItem()
        mediaId == MEDIA_CDS -> cdsFolder()
        mediaId.startsWith(CD_PREFIX) ->
            mediaId.removePrefix(CD_PREFIX).toIntOrNull()?.takeIf { it in 0 until CD_SLOTS }?.let { cdItem(it) }
        mediaId.startsWith(STATION_PREFIX) ->
            mediaId.removePrefix(STATION_PREFIX).substringBefore('@').toIntOrNull()
                // Visible stations only - the hidden one is not browsable.
                ?.takeIf { it in 0 until VISIBLE_STATIONS }
                ?.let { stationItem(it) }
        mediaId.startsWith(YEAR_PREFIX) ->
            mediaId.removePrefix(YEAR_PREFIX).takeIf { it in YEARS }?.let { yearItem(it) }
        else -> null
    }

    private fun resourceUri(resId: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(resources.getResourcePackageName(resId))
        .appendPath(resources.getResourceTypeName(resId))
        .appendPath(resources.getResourceEntryName(resId))
        .build()

    /** Turns a request from the car (tap, voice search, resume) into a station or year item. */
    private fun resolve(item: MediaItem): MediaItem {
        val query = item.requestMetadata.searchQuery
        if (query != null) {
            val index = engine.stationForQuery(query)
            val requestedYear = engine.yearForQuery(query)
            val id = if (requestedYear != null) "${stationMediaId(index)}@$requestedYear" else stationMediaId(index)
            return stationItem(index).buildUpon().setMediaId(id).build()
        }
        return itemFor(item.mediaId) ?: stationItem(engine.stationIndex)
    }

    private fun <T> pageOf(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page <= 0 || pageSize <= 0) return items
        val from = page.toLong() * pageSize.toLong()
        if (from >= items.size) return emptyList()
        val to = minOf(items.size.toLong(), from + pageSize.toLong())
        return items.subList(from.toInt(), to.toInt())
    }

    // -----------------------------------------------------------------------
    // Session callback
    // -----------------------------------------------------------------------

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(staticCommand)
                .add(loFiCommand)
                .remove(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH)
                .remove(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setCustomLayout(buildLayout())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_TOGGLE_STATIC -> RadioEffects.setStatic(this@RadioService, !RadioEffects.staticEnabled)
                ACTION_TOGGLE_LOFI -> RadioEffects.setLoFi(this@RadioService, !RadioEffects.loFiEnabled)
                else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { resolve(it) }.toMutableList())

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    listOf(stationItem(engine.stationIndex)), 0, C.TIME_UNSET
                )
            )

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val extras = Bundle().apply {
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                )
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                )
            }
            val rootParams = LibraryParams.Builder().setExtras(extras).build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem(), rootParams))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = itemFor(mediaId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(item, null))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val children: List<MediaItem> = when (parentId) {
                MEDIA_ROOT ->
                    if (engine.cdUnit) listOf(stationsFolder(), yearsFolder(), cdsFolder())
                    else listOf(stationsFolder(), yearsFolder())
                MEDIA_CDS -> (0 until CD_SLOTS).map { cdItem(it) }
                MEDIA_STATIONS ->
                    if (engine.treeUri == null) listOf(setupItem())
                    else (0 until VISIBLE_STATIONS).map { stationItem(it) }
                MEDIA_YEARS -> YEARS.map { yearItem(it) }
                else -> return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(pageOf(children, page, pageSize), params))
        }
    }
}

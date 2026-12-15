package com.joel.wjol

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.random.Random

// ---------------------------------------------------------------------------
// The radio itself. There is exactly one per app process, shared by the phone
// screen and the media service that Android Auto talks to, so both always
// show and control the same station. Use it from the main thread only.
//
// Each station keeps its own virtual timeline (song + elapsed position)
// running on the real clock, even while you're tuned to a different one or
// the radio is off. Switching back resumes logically instead of rerolling.
//
// Commercials interject between songs (not mid-song): the engine counts songs
// and takes a break after a run of them somewhere between commercialMinSongs
// and commercialMaxSongs, playing one to commercialMaxConsecutive spots, then
// starts counting again. Ads play louder than songs (see RadioEffects volume
// constants). They don't touch station continuity.
//
// Power: OFF pauses the player (so Android Auto shows a proper play/pause
// state). The station keeps "broadcasting" on the real clock while off, so
// turning it back on lands at the live position, just like a real radio.
// ---------------------------------------------------------------------------
class RadioEngine private constructor(private val appContext: Context) {

    companion object {
        @Volatile
        private var instance: RadioEngine? = null

        fun get(context: Context): RadioEngine =
            instance ?: synchronized(this) {
                instance ?: RadioEngine(context.applicationContext).also { instance = it }
            }

        private const val MIN_ASSUMED_DURATION_MS = 150_000L
        private const val MAX_ASSUMED_DURATION_MS = 240_000L

        /** Seek: how far the dial moves per tick, and how often it ticks. */
        private const val SCAN_STEP_MHZ = 0.2
        private const val SCAN_TICK_MS = 40L
    }

    val player: ExoPlayer = ExoPlayer.Builder(appContext, EffectsRenderersFactory(appContext))
        .setLooper(Looper.getMainLooper())
        .setHandleAudioBecomingNoisy(true) // car / Bluetooth disconnects = radio off
        .build()
        .apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            setWakeMode(C.WAKE_MODE_LOCAL)
        }

    // ---- State the phone screen observes ----
    var stationIndex by mutableStateOf(0)
        private set
    var year by mutableStateOf(DEFAULT_YEAR)
        private set
    var treeUri by mutableStateOf<Uri?>(null)
        private set
    var isPoweredOn by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var currentSong by mutableStateOf<Song?>(null)
        private set
    var isCommercial by mutableStateOf(false)
        private set

    /**
     * MUTE key on the model faceplates. Silences the player without pausing it,
     * so the station keeps broadcasting underneath. Like a real unit, it lets go
     * when the radio is switched off.
     */
    var muted by mutableStateOf(false)
        private set

    /** True while the seek button is held and the dial is rolling. */
    var scanActive by mutableStateOf(false)
        private set

    /** The number the glass shows while scanning, e.g. "94.3". */
    var scanFreqText by mutableStateOf("")
        private set

    /** Called on the main thread when the year or song folder changes (Android Auto refreshes its lists). */
    var onLibraryChanged: (() -> Unit)? = null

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

    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val states = HashMap<Int, StationState>()
    private val durationCache = HashMap<Uri, Long>()
    private var activeStationIndex = -1
    private var activePool: List<Song> = emptyList()
    private var commercialPool: List<Song> = emptyList()

    // Break scheduling: how many songs have played since the last break, how
    // many this run is meant to last, and how many spots are left in a break
    // that's currently running.
    private var songsSinceBreak = 0
    private var songsUntilBreak = -1
    private var adsRemainingInBreak = 0
    private var lastYear: String? = null
    private var pendingSeek: PendingSeek? = null
    private var consecutiveErrors = 0
    private var tuneGeneration = 0
    private var everStarted = false

    // Seek / scan
    private var scanFreq = 0.0
    private var scanDir = 0
    private var scanTick: Runnable? = null

    /** True while the hidden station is tuned: looping silence under loud static. */
    private var deadAir = false

    init {
        migrateStationOrder(appContext)
        RadioEffects.loadFromPrefs(appContext)
        FaceFx.loadFromPrefs(appContext)
        stationIndex = prefs.getInt(KEY_STATION, 0).coerceIn(0, STATIONS.size - 1)
        RadioEffects.currentStation = stationIndex
        year = prefs.getString(KEY_YEAR, null)?.takeIf { it in YEARS } ?: DEFAULT_YEAR
        treeUri = prefs.getString(KEY_TREE_URI, null)?.let { Uri.parse(it) }

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> onReady()
                    Player.STATE_ENDED -> handleTrackEnded()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    isPoweredOn = true
                } else {
                    // Paused from anywhere (PWR, Android Auto, the car shutting off,
                    // another app taking the audio) = radio off. Freeze the station
                    // so it keeps "broadcasting" on the real clock while off.
                    snapshotActiveStation()
                    isPoweredOn = false
                    tuneGeneration++
                    loading = false
                    if (muted) setMuted(false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                consecutiveErrors++
                if (isCommercial) {
                    isCommercial = false
                    applyVolume()
                }
                if (consecutiveErrors < 5) advance() else player.stop()
            }
        })
        applyVolume()
        reloadCommercials()
    }

    // -----------------------------------------------------------------------
    // Controls (phone screen, Android Auto, steering wheel, voice)
    // -----------------------------------------------------------------------

    /** The phone app turns the radio on the first time it opens in this process, as before. */
    fun onAppOpened() {
        if (!everStarted) powerOn()
    }

    fun powerOn() {
        everStarted = true
        if (isPoweredOn && (loading || isTunedToSelection())) return
        Sfx.crackle(appContext)
        isPoweredOn = true
        requestTune()
    }

    fun powerOff() {
        cancelScan()
        if (isPoweredOn) Sfx.crackle(appContext)
        if (muted) setMuted(false)
        isPoweredOn = false
        tuneGeneration++
        loading = false
        player.pause()
    }

    fun togglePower() {
        if (isPoweredOn) powerOff() else powerOn()
    }

    fun setMuted(m: Boolean) {
        if (muted == m) return
        muted = m
        applyVolume()
    }

    fun toggleMute() = setMuted(!muted)

    fun selectStation(index: Int) = tune(index, null)

    fun stepStation(delta: Int) = tune(stationIndex + delta, null)

    // -----------------------------------------------------------------------
    // Seek. Press and hold an arrow for a moment, then let go: the dial rolls
    // on its own with static over the top and stops on the next station in
    // that direction. It wraps at either end of the band, and the hidden
    // station sits at the bottom of the band, so a scan passing 66.6 lands on
    // it. Pressing either arrow mid-scan stops it where it is.
    // -----------------------------------------------------------------------

    fun startScan(direction: Int) {
        if (scanActive || direction == 0) return
        // Seeking on a radio that is off does nothing, same as the real thing.
        if (!isPoweredOn) return

        scanDir = if (direction > 0) 1 else -1
        scanFreq = STATIONS[stationIndex].freq.toDoubleOrNull() ?: BAND_BOTTOM
        scanFreqText = formatFreq(scanFreq)
        scanActive = true
        RadioEffects.scanning = true

        val tick = object : Runnable {
            override fun run() {
                if (!scanActive) return
                val from = scanFreq
                var next = from + scanDir * SCAN_STEP_MHZ
                // A station anywhere between where the dial was and where it is
                // about to be is a hit, so a step can never jump over one.
                val hit = stationBetween(from, next, scanDir)
                if (hit >= 0) {
                    scanFreq = STATIONS[hit].freq.toDoubleOrNull() ?: next
                    scanFreqText = formatFreq(scanFreq)
                    lockOnto(hit)
                    return
                }
                var wrapped = false
                if (next > BAND_TOP + 1e-6) { next = BAND_BOTTOM; wrapped = true }
                else if (next < BAND_BOTTOM - 1e-6) { next = BAND_TOP; wrapped = true }
                if (wrapped) {
                    // Coming around the end of the band can land right on a station.
                    val landed = STATIONS.indexOfFirst {
                        kotlin.math.abs((it.freq.toDoubleOrNull() ?: -1.0) - next) < 0.05
                    }
                    if (landed >= 0) {
                        scanFreq = next
                        scanFreqText = formatFreq(scanFreq)
                        lockOnto(landed)
                        return
                    }
                }
                scanFreq = next
                scanFreqText = formatFreq(scanFreq)
                main.postDelayed(this, SCAN_TICK_MS)
            }
        }
        scanTick = tick
        main.postDelayed(tick, SCAN_TICK_MS)
    }

    /** Index of the first station in (from, to] going the scan's way, or -1. */
    private fun stationBetween(from: Double, to: Double, dir: Int): Int {
        var best = -1
        var bestDistance = Double.MAX_VALUE
        STATIONS.forEachIndexed { i, station ->
            val f = station.freq.toDoubleOrNull() ?: return@forEachIndexed
            val ahead = (f - from) * dir
            val reach = (to - from) * dir
            if (ahead > 1e-6 && ahead <= reach + 1e-6 && ahead < bestDistance) {
                bestDistance = ahead
                best = i
            }
        }
        return best
    }

    private fun lockOnto(target: Int) {
        scanActive = false
        RadioEffects.scanning = false
        scanTick?.let { main.removeCallbacks(it) }
        scanTick = null
        if (target == stationIndex) return
        Sfx.stationBlip(appContext)
        stationIndex = target
        prefs.edit().putInt(KEY_STATION, target).apply()
        requestTune()
    }

    /** Pressing an arrow mid-scan stops it on the nearest station to where the dial is. */
    fun stopScan() {
        if (!scanActive) return
        lockOnto(nearestStationTo(scanFreq))
    }

    /** Stops a scan without tuning anywhere - for the screen going away mid-hold. */
    fun cancelScan() {
        if (!scanActive) return
        scanActive = false
        RadioEffects.scanning = false
        scanTick?.let { main.removeCallbacks(it) }
        scanTick = null
    }

    private fun nearestStationTo(freq: Double): Int {
        var best = stationIndex
        var bestDistance = Double.MAX_VALUE
        STATIONS.forEachIndexed { i, station ->
            val f = station.freq.toDoubleOrNull() ?: return@forEachIndexed
            val d = kotlin.math.abs(f - freq)
            if (d < bestDistance) {
                bestDistance = d
                best = i
            }
        }
        return best
    }

    private fun formatFreq(mhz: Double): String =
        String.format(java.util.Locale.US, "%.1f", mhz)

    fun changeYear(newYear: String) {
        if (newYear !in YEARS || newYear == year) return
        year = newYear
        prefs.edit().putString(KEY_YEAR, newYear).apply()
        onLibraryChanged?.invoke()
        if (isPoweredOn) requestTune()
    }

    /** Selects a station (and optionally a year) in one step, so voice requests only tune once. */
    fun tune(index: Int, newYear: String?) {
        // Wrapping over the VISIBLE stations only, so stepping with the arrows
        // can never land on the hidden one - and stepping off it drops back
        // into the normal band.
        val target = index.mod(VISIBLE_STATIONS)
        val yearChanges = newYear != null && newYear in YEARS && newYear != year
        if (!yearChanges && target == stationIndex && isPoweredOn && (loading || isTunedToSelection())) return
        if (yearChanges && newYear != null) {
            year = newYear
            prefs.edit().putString(KEY_YEAR, newYear).apply()
            onLibraryChanged?.invoke()
        }
        if (target != stationIndex) {
            if (isPoweredOn) Sfx.stationBlip(appContext)
            stationIndex = target
            prefs.edit().putInt(KEY_STATION, target).apply()
        }
        if (isPoweredOn) requestTune()
    }

    /** New song folder from the phone's folder picker. Starts playing right away. */
    fun changeFolder(uri: Uri) {
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
        SongCache.clear()
        CommercialCache.clear()
        states.clear()
        activeStationIndex = -1
        treeUri = uri
        reloadCommercials()
        onLibraryChanged?.invoke()
        everStarted = true
        isPoweredOn = true
        requestTune()
    }

    /** Handles a station or year picked in Android Auto (see RadioService media IDs). */
    fun handleMediaRequest(mediaId: String) {
        when {
            mediaId.startsWith(STATION_PREFIX) -> {
                val body = mediaId.removePrefix(STATION_PREFIX)
                val index = body.substringBefore('@').toIntOrNull() ?: return
                val requestedYear = body.substringAfter('@', "").takeIf { it in YEARS }
                tune(index, requestedYear)
            }
            mediaId.startsWith(YEAR_PREFIX) -> changeYear(mediaId.removePrefix(YEAR_PREFIX))
        }
    }

    /** Best station match for a spoken request like "play grunge" or "play 104.9". */
    fun stationForQuery(query: String?): Int {
        val q = query?.lowercase()?.trim().orEmpty()
        if (q.isEmpty()) return stationIndex
        // Visible stations only: the hidden one cannot be asked for by name.
        STATIONS.take(VISIBLE_STATIONS).forEachIndexed { i, st ->
            if (q.contains(st.freq) || q.contains(st.call.lowercase())) return i
        }
        // Most specific words first so "grunge rock" doesn't land on Alt Rock.
        val keywords = listOf(
            3 to listOf("grunge"),
            5 to listOf("hip hop", "hip-hop", "hiphop", "rap"),
            4 to listOf("r&b", "r and b", "rnb", "r n b", "rhythm and blues", "soul"),
            0 to listOf("country"),
            2 to listOf("alternative", "alt rock", "alt-rock", "rock"),
            1 to listOf("pop"),
        )
        for ((index, words) in keywords) {
            if (words.any { q.contains(it) }) return index
        }
        return stationIndex
    }

    /** A 1990-1999 year mentioned in a spoken request, if any. */
    fun yearForQuery(query: String?): String? {
        val q = query.orEmpty()
        return YEARS.firstOrNull { q.contains(it) }
    }

    // -----------------------------------------------------------------------
    // Tuning
    // -----------------------------------------------------------------------

    private fun isTunedToSelection(): Boolean =
        activeStationIndex == stationIndex &&
            lastYear == year &&
            player.mediaItemCount > 0 &&
            player.playWhenReady &&
            player.playbackState != Player.STATE_IDLE

    private fun requestTune() {
        // The hidden station has no library behind it at all - it plays dead
        // air, and it does that with or without a song folder selected.
        if (stationIndex == HIDDEN_STATION) {
            tuneToDeadAir()
            return
        }

        val uri = treeUri
        if (uri == null) {
            loading = false
            return
        }
        val index = stationIndex
        val tuneYear = year
        val gen = ++tuneGeneration

        // Leaving a station that's playing: freeze it so it keeps running.
        if (activeStationIndex >= 0 && activeStationIndex != index && player.playWhenReady) {
            snapshotActiveStation()
        }

        val folder = STATIONS[index].folder
        val cached = SongCache.peek(tuneYear, folder)
        if (cached != null) {
            loading = false
            tuneToStation(index, cached, tuneYear)
            return
        }

        loading = true
        io.execute {
            val pool = SongCache.load(appContext, uri, tuneYear, folder)
            main.post {
                if (gen != tuneGeneration) return@post
                loading = false
                if (isPoweredOn) tuneToStation(index, pool, tuneYear)
            }
        }
    }

    private fun tuneToStation(index: Int, pool: List<Song>, tuneYear: String) {
        leaveDeadAir()
        if (isCommercial) {
            isCommercial = false
            adsRemainingInBreak = 0
            applyVolume()
        }
        // Lets the lo-fi processor pick up this station's own intensity.
        RadioEffects.currentStation = index

        if (tuneYear != lastYear) {
            // A different year is effectively a different set of broadcasts -
            // continuity only makes sense within the same year's song pool.
            states.clear()
            lastYear = tuneYear
        }

        activeStationIndex = index
        activePool = pool
        consecutiveErrors = 0

        if (pool.isEmpty()) {
            currentSong = null
            pendingSeek = null
            player.stop()
            player.clearMediaItems()
            return
        }

        val existing = states[index]
        if (existing == null || pool.none { it.uri == existing.song.uri }) {
            startSong(pickRandom(pool, exclude = null), PendingSeek.Percent(Random.nextDouble(0.10, 0.70)))
            return
        }

        // Fast-forward through whatever would have played while we were away.
        val now = SystemClock.elapsedRealtime()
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
        if (elapsed >= duration) elapsed %= duration // away for hours - land somewhere in this song

        val start = elapsed.coerceAtLeast(0)
        states[index] = StationState(song, now, start, duration)
        startSong(song, PendingSeek.Absolute(start))
    }

    // -----------------------------------------------------------------------
    // The hidden station. No songs, no commercials, no continuity - the
    // player loops a silent file and the static processor fills it, which is
    // how "nothing is broadcasting here" is made audible.
    // -----------------------------------------------------------------------
    private fun tuneToDeadAir() {
        if (activeStationIndex >= 0 && activeStationIndex != HIDDEN_STATION && player.playWhenReady) {
            snapshotActiveStation()
        }
        if (isCommercial) {
            isCommercial = false
            adsRemainingInBreak = 0
        }
        deadAir = true
        RadioEffects.deadAir = true
        RadioEffects.currentStation = HIDDEN_STATION
        activeStationIndex = HIDDEN_STATION
        activePool = emptyList()
        currentSong = null
        pendingSeek = null
        loading = false
        consecutiveErrors = 0
        applyVolume()
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.setMediaItem(buildDeadAirItem())
        player.prepare()
        player.playWhenReady = true
    }

    private fun leaveDeadAir() {
        if (!deadAir) return
        deadAir = false
        RadioEffects.deadAir = false
        player.repeatMode = Player.REPEAT_MODE_OFF
    }

    private fun buildDeadAirItem(): MediaItem {
        val station = STATIONS[HIDDEN_STATION]
        val label = "${station.freq} ${station.call}"
        val art = Artwork.nowPlaying(
            appContext, station, HIDDEN_STATION, year, savedTheme(appContext), isAd = false
        )
        val meta = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist(label)
            .setAlbumTitle(label)
            .setStation(label)
            .setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder()
            .setMediaId(stationMediaId(HIDDEN_STATION))
            .setUri(Uri.parse("android.resource://${appContext.packageName}/${R.raw.silence_loop}"))
            .setMediaMetadata(meta)
            .build()
    }

    /** Freezes the active station's position so its timeline keeps running while away/off. */
    private fun snapshotActiveStation() {
        val index = activeStationIndex
        if (index < 0 || isCommercial || deadAir || pendingSeek != null) return
        if (player.mediaItemCount == 0) return
        val song = currentSong ?: return
        val dur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
            ?: states[index]?.durationMs?.takeIf { it > 0 }
            ?: durationCache[song.uri]
            ?: randomAssumedDuration()
        states[index] = StationState(
            song = song,
            anchorRealtimeMs = SystemClock.elapsedRealtime(),
            anchorPositionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = dur
        )
    }

    private fun onReady() {
        consecutiveErrors = 0
        // Dead air has no duration worth remembering and no timeline to keep.
        if (deadAir) return
        val dur = player.duration
        if (dur <= 0 || dur == C.TIME_UNSET) return
        if (!isCommercial) {
            currentSong?.let { durationCache[it.uri] = dur }
            if (activeStationIndex >= 0) states[activeStationIndex]?.durationMs = dur
        }
        val seek = pendingSeek ?: return
        val target = when (seek) {
            is PendingSeek.Percent -> (dur * seek.pct).toLong()
            is PendingSeek.Absolute -> seek.ms.coerceIn(0, (dur - 250).coerceAtLeast(0))
        }
        pendingSeek = null
        player.seekTo(target)
        if (!isCommercial && activeStationIndex >= 0) {
            states[activeStationIndex]?.let {
                it.anchorPositionMs = target
                it.anchorRealtimeMs = SystemClock.elapsedRealtime()
            }
        }
    }

    private fun handleTrackEnded() {
        // The silent loop repeats rather than ending, but if it ever does end
        // there is nothing to advance to.
        if (deadAir) return
        if (isCommercial) {
            isCommercial = false
            applyVolume()
            // Still in a break? Roll straight into the next spot.
            if (adsRemainingInBreak > 0 && RadioEffects.commercialsEnabled) {
                playCommercialSpot()
                return
            }
            drawSongsUntilBreak()
            advance()
            return
        }

        // A song finished. Count it, and take a break if this run is up.
        songsSinceBreak++
        if (songsUntilBreak < 0) drawSongsUntilBreak()

        val breakDue = RadioEffects.commercialsEnabled &&
            commercialPool.isNotEmpty() &&
            songsSinceBreak >= songsUntilBreak

        if (breakDue) {
            val maxAds = RadioEffects.commercialMaxConsecutive.coerceAtLeast(1)
            adsRemainingInBreak = if (maxAds <= 1) 1 else 1 + Random.nextInt(maxAds)
            playCommercialSpot()
            return
        }
        advance()
    }

    /** Picks how many songs run before the next break, and restarts the count. */
    private fun drawSongsUntilBreak() {
        val lo = RadioEffects.commercialMinSongs.coerceAtLeast(1)
        val hi = RadioEffects.commercialMaxSongs.coerceAtLeast(lo)
        songsUntilBreak = if (hi <= lo) lo else lo + Random.nextInt(hi - lo + 1)
        songsSinceBreak = 0
        adsRemainingInBreak = 0
    }

    private fun playCommercialSpot() {
        if (commercialPool.isEmpty()) {
            drawSongsUntilBreak()
            advance()
            return
        }
        adsRemainingInBreak--
        isCommercial = true
        applyVolume()
        val spot = commercialPool[Random.nextInt(commercialPool.size)]
        currentSong = spot
        pendingSeek = null
        player.setMediaItem(buildItem(spot, isAd = true))
        player.prepare()
        player.playWhenReady = true
    }

    private fun advance() {
        if (activePool.isEmpty() || activeStationIndex < 0) return
        val next = pickRandom(activePool, exclude = currentSong)
        states[activeStationIndex] = StationState(
            song = next,
            anchorRealtimeMs = SystemClock.elapsedRealtime(),
            anchorPositionMs = 0L,
            durationMs = durationCache[next.uri] ?: randomAssumedDuration()
        )
        startSong(next, null)
    }

    private fun startSong(song: Song, seek: PendingSeek?) {
        currentSong = song
        pendingSeek = seek
        player.setMediaItem(buildItem(song, isAd = false))
        player.prepare()
        player.playWhenReady = true
    }

    /** The item Android Auto shows: song + artist, station line, faceplate artwork. */
    private fun buildItem(song: Song, isAd: Boolean): MediaItem {
        val index = activeStationIndex.coerceIn(0, STATIONS.size - 1)
        val station = STATIONS[index]
        val itemYear = lastYear ?: year
        val stationLabel = "${station.freq} ${station.call} ${station.name}"
        val art = Artwork.nowPlaying(appContext, station, index, itemYear, savedTheme(appContext), isAd)
        val meta = MediaMetadata.Builder()
            .setTitle(if (isAd) "Advertisement" else song.title)
            .setArtist(if (isAd) stationLabel else song.artist)
            .setAlbumTitle("$stationLabel · $itemYear")
            .setStation(stationLabel)
            .setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder()
            .setMediaId(stationMediaId(index))
            .setUri(song.uri)
            .setMediaMetadata(meta)
            .build()
    }

    private fun applyVolume() {
        // The boost stage in the audio chain reads this flag; the gap between
        // ads and songs is made in both places (see RadioEffects).
        RadioEffects.commercialPlaying = isCommercial
        player.volume = when {
            muted -> 0f
            // Dead air is static and nothing else, so it gets all the level.
            deadAir -> 1.0f
            isCommercial -> RadioEffects.COMMERCIAL_VOLUME
            else -> RadioEffects.SONG_VOLUME
        }
    }

    private fun reloadCommercials() {
        val uri = treeUri ?: return
        io.execute {
            val pool = CommercialCache.load(appContext, uri)
            main.post { if (treeUri == uri) commercialPool = pool }
        }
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

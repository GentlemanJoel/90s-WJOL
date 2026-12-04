package com.joel.wjol

import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/**
 * What Android Auto (and the phone's media controls) see instead of the raw
 * player. It turns the standard media buttons into radio controls:
 *
 *  - Skip next / previous (screen buttons and steering wheel) = station up / down
 *  - Play / pause = PWR on / off
 *  - Picking a station or year in the car = tune to it
 *  - No seek bar, no scrubbing, no queue - it's the radio, songs aren't skippable
 */
class StationPlayer(private val engine: RadioEngine) : ForwardingPlayer(engine.player) {

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon()
            .removeAll(
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_GET_TIMELINE
            )
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
            )
            .build()

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    // ---- Power ----
    override fun play() = engine.powerOn()

    override fun pause() = engine.powerOff()

    override fun stop() = engine.powerOff()

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) engine.powerOn() else engine.powerOff()
    }

    /** The engine prepares each song itself when it tunes. */
    override fun prepare() {}

    // ---- Station up / down ----
    override fun seekToNext() = engine.stepStation(1)

    override fun seekToNextMediaItem() = engine.stepStation(1)

    override fun seekToPrevious() = engine.stepStation(-1)

    override fun seekToPreviousMediaItem() = engine.stepStation(-1)

    // ---- No scrubbing ----
    override fun seekTo(positionMs: Long) {}

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {}

    override fun seekBack() {}

    override fun seekForward() {}

    override fun seekToDefaultPosition() {}

    override fun seekToDefaultPosition(mediaItemIndex: Int) {}

    // Live radio: no song length shown, so no progress bar in the car.
    override fun getDuration(): Long = C.TIME_UNSET

    override fun getContentDuration(): Long = C.TIME_UNSET

    override fun isCurrentMediaItemSeekable(): Boolean = false

    // ---- Picking a station or year in Android Auto ----
    override fun setMediaItems(mediaItems: MutableList<MediaItem>) = route(mediaItems, 0)

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) =
        route(mediaItems, 0)

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) =
        route(mediaItems, startIndex)

    override fun setMediaItem(mediaItem: MediaItem) = route(listOf(mediaItem), 0)

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = route(listOf(mediaItem), 0)

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = route(listOf(mediaItem), 0)

    /** The engine owns the real player for the life of the app. */
    override fun release() {}

    private fun route(items: List<MediaItem>, startIndex: Int) {
        val item = items.getOrNull(startIndex) ?: items.firstOrNull() ?: return
        engine.handleMediaRequest(item.mediaId)
    }
}

package com.joel.wjol

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

// ---------------------------------------------------------------------------
// Tiny one-shot sound effects, layered over whatever the radio is doing
// rather than interrupting it: a subtle click on the transport buttons, a
// crackle/pop when the power toggles, and a brief static blip when the
// station changes. All three are synthesized noise bursts (res/raw), played
// through a single shared SoundPool so repeated taps never stack up extra
// players or leak.
// ---------------------------------------------------------------------------
object Sfx {
    private var pool: SoundPool? = null
    private var idClick = 0
    private var idCrackle = 0
    private var idBlip = 0

    private fun ensureLoaded(context: Context) {
        if (pool != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()
        val app = context.applicationContext
        idClick = p.load(app, R.raw.sfx_click, 1)
        idCrackle = p.load(app, R.raw.sfx_crackle, 1)
        idBlip = p.load(app, R.raw.sfx_station_blip, 1)
        pool = p
    }

    /** Subtle tap sound for the transport controls (PWR, prev/next, presets). */
    fun click(context: Context) = play(context, idClick, volume = 0.45f)

    /** Crackle/pop layered on top of the audio when PWR turns on or off. */
    fun crackle(context: Context) = play(context, idCrackle, volume = 0.6f)

    /** Brief burst of static as the station changes. */
    fun stationBlip(context: Context) = play(context, idBlip, volume = 0.5f)

    private fun play(context: Context, soundId: Int, volume: Float) {
        ensureLoaded(context)
        val id = soundId
        if (id != 0) pool?.play(id, volume, volume, 0, 0, 1f)
    }
}

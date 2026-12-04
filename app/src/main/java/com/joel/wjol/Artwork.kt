package com.joel.wjol

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream

/**
 * Draws the "faceplate" picture Android Auto shows as the album art: the
 * station's frequency on a dark LCD, styled after the faceplate theme picked
 * on the phone, with the six preset buttons underneath and the current one lit.
 * Rendered once per station/year/theme and cached.
 */
object Artwork {

    private const val SIZE = 512

    private const val BG = 0xFF0F172A.toInt()
    private const val PANEL = 0xFF1E293B.toInt()
    private const val ACCENT = 0xFF10B981.toInt()
    private const val TEXT = 0xFFF1F5F9.toInt()
    private const val MUTED = 0xFF94A3B8.toInt()
    private const val LCD = 0xFF000000.toInt()

    private val cache = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 24
    }

    private val mono: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val bold: Typeface = Typeface.DEFAULT_BOLD

    fun nowPlaying(station: Station, index: Int, year: String, theme: Theme, isAd: Boolean): ByteArray? {
        val key = "$index|$year|${theme.name}|$isAd"
        synchronized(cache) { cache[key]?.let { return it } }
        val bytes = try {
            render(station, index, year, theme, isAd)
        } catch (_: Throwable) {
            null
        } ?: return null
        synchronized(cache) { cache[key] = bytes }
        return bytes
    }

    private fun render(station: Station, index: Int, year: String, theme: Theme, isAd: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = SIZE.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        canvas.drawColor(BG)

        // Faceplate body
        paint.style = Paint.Style.FILL
        paint.color = PANEL
        canvas.drawRoundRect(RectF(s * 0.04f, s * 0.04f, s * 0.96f, s * 0.96f), 36f, 36f, paint)

        // Brand label (the faceplate theme) above the display
        paint.typeface = bold
        paint.textAlign = Paint.Align.LEFT
        paint.color = MUTED
        paint.textSize = 30f
        canvas.drawText(theme.label.uppercase(), s * 0.10f, s * 0.15f, paint)
        paint.textAlign = Paint.Align.RIGHT
        paint.color = if (theme == Theme.ECONOBOX) MUTED else ACCENT
        canvas.drawText("FM", s * 0.90f, s * 0.15f, paint)

        // LCD window
        val lcd = RectF(s * 0.09f, s * 0.19f, s * 0.91f, s * 0.74f)
        paint.style = Paint.Style.FILL
        paint.color = LCD
        canvas.drawRoundRect(lcd, 18f, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = if (theme == Theme.ECONOBOX) MUTED else ACCENT
        canvas.drawRoundRect(lcd, 18f, 18f, paint)
        paint.style = Paint.Style.FILL

        val freqColor = if (theme == Theme.ECONOBOX) TEXT else ACCENT
        val cx = lcd.centerX()
        val maxTextWidth = lcd.width() * 0.86f
        paint.textAlign = Paint.Align.CENTER

        when (theme) {
            Theme.KENWOOD, Theme.ECONOBOX -> {
                // Frequency only, big
                paint.typeface = if (theme == Theme.KENWOOD) mono else Typeface.DEFAULT
                paint.color = freqColor
                fitText(paint, station.freq, maxTextWidth, 170f)
                canvas.drawText(station.freq, cx, lcd.centerY() + paint.textSize * 0.36f, paint)
            }
            Theme.ALPINE, Theme.PANASONIC -> {
                paint.typeface = mono
                paint.color = freqColor
                fitText(paint, station.freq, maxTextWidth, 128f)
                canvas.drawText(station.freq, cx, lcd.top + lcd.height() * 0.42f, paint)

                paint.typeface = bold
                paint.color = TEXT
                fitText(paint, station.name.uppercase(), maxTextWidth, 46f)
                canvas.drawText(station.name.uppercase(), cx, lcd.top + lcd.height() * 0.66f, paint)

                paint.color = MUTED
                paint.textSize = 32f
                val yearLine = if (theme == Theme.PANASONIC) "YEAR $year" else year
                canvas.drawText(yearLine, cx, lcd.top + lcd.height() * 0.87f, paint)
            }
        }

        if (isAd) {
            paint.typeface = bold
            paint.textAlign = Paint.Align.LEFT
            paint.color = ACCENT
            paint.textSize = 24f
            canvas.drawText("AD BREAK", lcd.left + 18f, lcd.top + 36f, paint)
        }

        // Six preset buttons, current one lit
        val rowTop = s * 0.79f
        val rowBottom = s * 0.90f
        val left = s * 0.09f
        val gap = s * 0.02f
        val buttonWidth = (s * 0.82f - gap * 5) / 6f
        paint.typeface = bold
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 30f
        for (i in 0 until 6) {
            val x = left + i * (buttonWidth + gap)
            val rect = RectF(x, rowTop, x + buttonWidth, rowBottom)
            val lit = i == index
            paint.color = if (lit) ACCENT else BG
            canvas.drawRoundRect(rect, 10f, 10f, paint)
            paint.color = if (lit) LCD else MUTED
            canvas.drawText((i + 1).toString(), rect.centerX(), rect.centerY() + 11f, paint)
        }

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /** Shrinks the text size until [text] fits [maxWidth]. */
    private fun fitText(paint: Paint, text: String, maxWidth: Float, startSize: Float) {
        paint.textSize = startSize
        while (paint.measureText(text) > maxWidth && paint.textSize > 12f) {
            paint.textSize = paint.textSize - 4f
        }
    }
}

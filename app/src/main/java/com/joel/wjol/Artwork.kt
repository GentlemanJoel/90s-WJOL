package com.joel.wjol

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    // Glass colors for the photo faceplate, matching the phone screen.
    private const val LCD_BRIGHT = 0xFF8CFF96.toInt()
    private const val LCD_SOFT = 0xFF50B95F.toInt()

    private val cache = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 24
    }

    private val mono: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val bold: Typeface = Typeface.DEFAULT_BOLD

    fun nowPlaying(
        context: Context,
        station: Station,
        index: Int,
        year: String,
        theme: Theme,
        isAd: Boolean
    ): ByteArray? {
        val key = "$index|$year|${theme.name}|$isAd"
        synchronized(cache) { cache[key]?.let { return it } }
        val bytes = try {
            if (theme.isPhoto) renderPhoto(
                context, station, index, year, isAd,
                showYear = theme == Theme.HEADUNIT2,
                useCallLetters = theme == Theme.HEADUNIT_CALL
            )
            else render(station, index, year, theme, isAd)
        } catch (_: Throwable) {
            // A missing or unreadable picture should never stop playback.
            try { render(station, index, year, Theme.ALPINE, isAd) } catch (_: Throwable) { null }
        } ?: return null
        synchronized(cache) { cache[key] = bytes }
        return bytes
    }

    // -----------------------------------------------------------------------
    // Photo faceplate art for Android Auto.
    //
    // The car gives a media app one roughly SQUARE picture slot - it does not
    // let the app draw the car screen itself. A 3:1 head unit shrunk into a
    // square leaves the display far too small to read at arm's length in a
    // moving car, so this crops in on the part that carries the information:
    // the knob, the glass and the first presets, blown up large.
    // -----------------------------------------------------------------------

    /** Region of headunit_on to show in the car, in the picture's own pixels. */
    private const val CROP_L = 330f
    private const val CROP_T = 215f
    private const val CROP_R = 1270f
    private const val CROP_B = 560f

    /** The green glass, in those same picture pixels. */
    private const val GLASS_L = 452f
    private const val GLASS_T = 262f
    private const val GLASS_R = 1140f
    private const val GLASS_B = 512f

    private const val SOURCE_SAMPLE = 2

    @Volatile private var strip: Bitmap? = null
    @Volatile private var vinyl: Bitmap? = null

    /** Decodes the picture once and keeps only the two small pieces we draw. */
    private fun ensureParts(context: Context) {
        if (strip != null && vinyl != null) return
        synchronized(this) {
            if (strip != null && vinyl != null) return
            val opts = BitmapFactory.Options().apply { inSampleSize = SOURCE_SAMPLE }
            val full = BitmapFactory.decodeResource(context.resources, R.drawable.headunit_on, opts)
                ?: return
            val s = SOURCE_SAMPLE
            val stripW = (SIZE * 0.98f).toInt()
            val stripH = (stripW * (CROP_B - CROP_T) / (CROP_R - CROP_L)).toInt()
            strip = Bitmap.createScaledBitmap(
                Bitmap.createBitmap(
                    full,
                    (CROP_L / s).toInt(), (CROP_T / s).toInt(),
                    ((CROP_R - CROP_L) / s).toInt(), ((CROP_B - CROP_T) / s).toInt()
                ),
                stripW, stripH, true
            )
            // A band of the dashboard, tiled down the square behind the unit.
            val bandH = (full.height * 0.06f).toInt().coerceAtLeast(2)
            vinyl = Bitmap.createScaledBitmap(
                Bitmap.createBitmap(full, 0, full.height - bandH, full.width, bandH),
                SIZE, (SIZE * bandH / full.width).coerceAtLeast(4), true
            )
            full.recycle()
        }
    }

    private fun renderPhoto(
        context: Context,
        station: Station,
        index: Int,
        year: String,
        isAd: Boolean,
        showYear: Boolean,
        useCallLetters: Boolean
    ): ByteArray? {
        ensureParts(context)
        val stripBmp = strip ?: return null
        val vinylBmp = vinyl ?: return null

        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Dashboard behind everything
        canvas.drawColor(0xFF1A1C1C.toInt())
        var y = 0
        while (y < SIZE) {
            canvas.drawBitmap(vinylBmp, 0f, y.toFloat(), paint)
            y += vinylBmp.height
        }

        val ox = (SIZE - stripBmp.width) / 2f
        val oy = (SIZE - stripBmp.height) / 2f
        canvas.drawBitmap(stripBmp, ox, oy, paint)

        // Where the glass ended up, after the crop and the scale down
        val k = stripBmp.width / (CROP_R - CROP_L)
        val glass = RectF(
            ox + (GLASS_L - CROP_L) * k,
            oy + (GLASS_T - CROP_T) * k,
            ox + (GLASS_R - CROP_L) * k,
            oy + (GLASS_B - CROP_T) * k
        )
        val pad = glass.height() * 0.10f
        val inner = glass.width() - pad * 2f

        paint.typeface = mono
        paint.textAlign = Paint.Align.LEFT
        paint.color = LCD_BRIGHT
        fitText(paint, station.freq, inner * 0.62f, glass.height() * 0.40f)
        canvas.drawText(station.freq, glass.left + pad, glass.top + glass.height() * 0.40f, paint)

        if (showYear) {
            paint.textAlign = Paint.Align.RIGHT
            paint.color = LCD_SOFT
            paint.textSize = glass.height() * 0.16f
            canvas.drawText(year, glass.right - pad, glass.top + glass.height() * 0.26f, paint)
        }

        paint.textAlign = Paint.Align.LEFT
        paint.color = LCD_BRIGHT
        val secondLine = if (useCallLetters) station.call else station.name.uppercase()
        fitText(paint, secondLine, inner, glass.height() * 0.20f)
        canvas.drawText(secondLine, glass.left + pad, glass.top + glass.height() * 0.66f, paint)

        paint.color = LCD_SOFT
        val line = if (isAd) "AD BREAK" else "90s WJOL"
        fitText(paint, line, inner, glass.height() * 0.17f)
        canvas.drawText(line, glass.left + pad, glass.top + glass.height() * 0.90f, paint)

        // JPEG, not PNG: this art is photographic, and the bytes cross a binder
        // to the car with a 1MB ceiling. PNG here would be roughly ten times
        // bigger for no visible gain.
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bitmap.recycle()
        return out.toByteArray()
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
            Theme.ALPINE, Theme.PANASONIC, Theme.HEADUNIT, Theme.HEADUNIT2, Theme.HEADUNIT_CALL -> {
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

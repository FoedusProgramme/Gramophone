/*
 *     Copyright (C) 2026 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.logic.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import java.io.File

/**
 * Renders one page of the recap into a tall PNG that can be shared with any app.
 *
 * Only the page the user is looking at is rendered, so sharing "top songs" shares the top
 * songs card and nothing else. The image is drawn by hand instead of screenshotting the
 * screen, so it always has the same size and layout.
 */
object RecapShareImage {

    const val DIRECTORY_NAME = "RecapShare"

    const val PAGE_HERO = 0
    const val PAGE_SONGS = 1
    const val PAGE_ARTISTS = 2
    const val PAGE_GENRES = 3
    const val PAGE_COUNT = 4

    private const val WIDTH = 1080
    private const val HEIGHT = 1920
    private const val PADDING = 72f

    /**
     * Renders [page] of the recap and returns the content URI of the PNG in the cache.
     */
    suspend fun create(
        context: Context,
        period: RecapPeriod,
        summary: RecapSummary,
        page: Int,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = render(context, period, summary, page)
            val directory = File(context.cacheDir, DIRECTORY_NAME)
            if (!directory.exists() && !directory.mkdirs()) {
                throw IllegalStateException("Could not create the cache directory")
            }
            // Older images are only useful for a short time, keep the cache small.
            val cutoff = System.currentTimeMillis() - 60L * 60L * 1000L
            directory.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
            val file = File(directory, "recap-${System.currentTimeMillis()}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            FileProvider.getUriForFile(
                context,
                context.packageName + ".fileProvider",
                file
            )
        }
    }

    /**
     * The base gradient colors for a recap period.
     */
    fun gradientColors(period: RecapPeriod): IntArray = when (period) {
        RecapPeriod.MONTH -> intArrayOf(0xFF5B2BE0.toInt(), 0xFF1E6BFF.toInt())
        RecapPeriod.QUARTER -> intArrayOf(0xFF00996A.toInt(), 0xFF00544A.toInt())
        RecapPeriod.YEAR -> intArrayOf(0xFFF05A2A.toInt(), 0xFFA8004B.toInt())
        RecapPeriod.ALL_TIME -> intArrayOf(0xFF9B1BEA.toInt(), 0xFF3A0A78.toInt())
    }

    /**
     * The base gradient colors of a page. The first page follows the selected period, the
     * other pages have a fixed palette so that swiping feels like moving through cards.
     */
    fun pageColors(period: RecapPeriod, page: Int): IntArray = when (page) {
        PAGE_HERO -> gradientColors(period)
        PAGE_SONGS -> intArrayOf(0xFF00B36B.toInt(), 0xFF00593F.toInt())
        PAGE_ARTISTS -> intArrayOf(0xFFF0563C.toInt(), 0xFF8E0E4B.toInt())
        else -> intArrayOf(0xFF9B36E8.toInt(), 0xFF3F0A86.toInt())
    }

    private fun render(
        context: Context,
        period: RecapPeriod,
        summary: RecapSummary,
        page: Int,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val colors = pageColors(period, page)

        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val black = Typeface.create("sans-serif-black", Typeface.NORMAL)
        val regular = Typeface.create("sans-serif", Typeface.NORMAL)

        drawBackground(canvas, colors)
        drawHeader(canvas, context, period, bold)

        when (page) {
            PAGE_HERO -> drawHero(canvas, context, period, summary, bold, black, regular)
            PAGE_SONGS -> drawSongs(canvas, context, summary, bold, regular)
            PAGE_ARTISTS -> drawArtists(canvas, context, summary, bold, regular)
            else -> drawGenres(canvas, context, summary, bold, regular)
        }

        drawFooter(canvas, context, regular)
        return bitmap
    }

    /**
     * A rich background: a diagonal multi stop gradient, two soft radial glows and a vignette
     * at the bottom, which is what makes the cards look like the Spotify wrapped screens.
     */
    private fun drawBackground(canvas: Canvas, colors: IntArray) {
        val bottom = darken(colors[1], 0.35f)
        val base = Paint().apply {
            shader = LinearGradient(
                0f, 0f, WIDTH * 0.4f, HEIGHT.toFloat(),
                intArrayOf(colors[0], colors[1], bottom),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), base)

        // Big soft highlight at the top right.
        val highlight = Paint().apply {
            shader = RadialGradient(
                WIDTH * 0.86f, HEIGHT * 0.10f, WIDTH * 1.0f,
                intArrayOf(0x59FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), highlight)

        // Colored glow at the bottom left.
        val accent = lighten(colors[0], 0.55f)
        val glow = Paint().apply {
            shader = RadialGradient(
                WIDTH * 0.05f, HEIGHT * 0.88f, WIDTH * 1.05f,
                intArrayOf((0x55 shl 24) or (accent and 0xFFFFFF), 0x00000000),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glow)

        // Vignette so that the text at the bottom keeps its contrast.
        val vignette = Paint().apply {
            shader = LinearGradient(
                0f, HEIGHT * 0.55f, 0f, HEIGHT.toFloat(),
                0x00000000, 0x70000000,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, HEIGHT * 0.55f, WIDTH.toFloat(), HEIGHT.toFloat(), vignette)
    }

    private fun drawHeader(canvas: Canvas, context: Context, period: RecapPeriod, bold: Typeface) {
        canvas.drawText(
            context.getString(R.string.recap_share_header),
            PADDING, 118f,
            paint(30f, bold, 0xCCFFFFFF.toInt(), letterSpacing = 0.08f)
        )
        canvas.drawText(
            context.getString(period.labelRes()).uppercase(),
            PADDING, 172f,
            paint(34f, bold, 0xFFFFFFFF.toInt(), letterSpacing = 0.04f)
        )
    }

    private fun drawFooter(canvas: Canvas, context: Context, regular: Typeface) {
        canvas.drawText(
            context.getString(R.string.recap_share_made_with),
            PADDING, HEIGHT - 64f,
            paint(28f, regular, 0x99FFFFFF.toInt())
        )
    }

    private fun drawHero(
        canvas: Canvas,
        context: Context,
        period: RecapPeriod,
        summary: RecapSummary,
        bold: Typeface,
        black: Typeface,
        regular: Typeface,
    ) {
        val size = 500f
        val left = (WIDTH - size) / 2f
        val artworkRect = RectF(left, 250f, left + size, 250f + size)
        canvas.drawRoundRect(artworkRect, 40f, 40f, Paint().apply { color = 0x26FFFFFF })
        val artwork = loadArtwork(context, summary.topSongs.firstOrNull()?.artworkUri, 520)
        if (artwork != null) {
            canvas.save()
            canvas.clipPath(
                Path().apply {
                    addRoundRect(artworkRect, 40f, 40f, Path.Direction.CW)
                }
            )
            canvas.drawBitmap(
                artwork, null, artworkRect,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
            )
            canvas.restore()
        }

        var y = artworkRect.bottom + 96f
        canvas.drawText(
            context.getString(period.heroTitleRes()),
            PADDING, y,
            paint(54f, bold, 0xFFFFFFFF.toInt())
        )
        y += 150f
        canvas.drawText(
            formatHours(context, summary.totalHours),
            PADDING, y,
            paint(130f, black, 0xFFFFFFFF.toInt())
        )
        y += 64f
        canvas.drawText(
            context.getString(R.string.recap_total_plays, summary.totalPlays),
            PADDING, y,
            paint(38f, regular, 0xE6FFFFFF.toInt())
        )
        summary.topArtists.firstOrNull()?.let { artist ->
            y += 62f
            drawEllipsized(
                canvas,
                context.getString(
                    R.string.recap_notification_top_artist,
                    artist.name.ifBlank { context.getString(R.string.recap_unknown_artist) }
                ),
                PADDING, y,
                paint(32f, regular, 0xB3FFFFFF.toInt()),
                WIDTH - PADDING * 2
            )
        }
    }

    private fun drawSongs(
        canvas: Canvas,
        context: Context,
        summary: RecapSummary,
        bold: Typeface,
        regular: Typeface,
    ) {
        var y = 300f
        canvas.drawText(
            context.getString(R.string.recap_top_songs),
            PADDING, y,
            paint(58f, bold, 0xFFFFFFFF.toInt())
        )
        y += 120f
        val rows = summary.topSongs.take(5)
        for ((index, song) in rows.withIndex()) {
            canvas.drawText(
                "${index + 1}",
                PADDING, y + 10f,
                paint(40f, bold, 0x80FFFFFF.toInt())
            )
            val artLeft = PADDING + 76f
            val artRect = RectF(artLeft, y - 80f, artLeft + 120f, y + 40f)
            canvas.drawRoundRect(artRect, 22f, 22f, Paint().apply { color = 0x26FFFFFF })
            val artwork = loadArtwork(context, song.artworkUri, 140)
            if (artwork != null) {
                canvas.save()
                canvas.clipPath(
                    Path().apply {
                        addRoundRect(artRect, 22f, 22f, Path.Direction.CW)
                    }
                )
                canvas.drawBitmap(
                    artwork, null, artRect,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
                )
                canvas.restore()
            }
            val textLeft = artLeft + 150f
            val plays = context.getString(R.string.recap_plays, song.plays)
            val playsPaint = paint(28f, bold, 0xE6FFFFFF.toInt())
            drawEllipsized(
                canvas,
                song.title.ifBlank { context.getString(R.string.recap_unknown_title) },
                textLeft, y - 8f,
                paint(38f, bold, 0xFFFFFFFF.toInt()),
                WIDTH - PADDING - playsPaint.measureText(plays) - textLeft - 24f
            )
            drawEllipsized(
                canvas,
                song.artist.ifBlank { context.getString(R.string.recap_unknown_artist) },
                textLeft, y + 36f,
                paint(28f, regular, 0xB3FFFFFF.toInt()),
                WIDTH - PADDING - textLeft
            )
            canvas.drawText(plays, WIDTH - PADDING - playsPaint.measureText(plays), y, playsPaint)
            y += 210f
        }
    }

    private fun drawArtists(
        canvas: Canvas,
        context: Context,
        summary: RecapSummary,
        bold: Typeface,
        regular: Typeface,
    ) {
        var y = 300f
        canvas.drawText(
            context.getString(R.string.recap_top_artists),
            PADDING, y,
            paint(58f, bold, 0xFFFFFFFF.toInt())
        )
        y += 140f
        for ((index, artist) in summary.topArtists.take(5).withIndex()) {
            canvas.drawText(
                "${index + 1}",
                PADDING, y,
                paint(68f, bold, 0x66FFFFFF.toInt())
            )
            val plays = context.getString(R.string.recap_plays, artist.plays)
            val playsPaint = paint(28f, bold, 0xE6FFFFFF.toInt())
            drawEllipsized(
                canvas,
                artist.name.ifBlank { context.getString(R.string.recap_unknown_artist) },
                PADDING + 120f, y,
                paint(46f, bold, 0xFFFFFFFF.toInt()),
                WIDTH - PADDING - playsPaint.measureText(plays) - PADDING - 120f - 24f
            )
            canvas.drawText(plays, WIDTH - PADDING - playsPaint.measureText(plays), y, playsPaint)
            y += 210f
        }
    }

    private fun drawGenres(
        canvas: Canvas,
        context: Context,
        summary: RecapSummary,
        bold: Typeface,
        regular: Typeface,
    ) {
        var y = 300f
        canvas.drawText(
            context.getString(R.string.recap_top_genres),
            PADDING, y,
            paint(58f, bold, 0xFFFFFFFF.toInt())
        )
        y += 110f
        val cardWidth = WIDTH - PADDING * 2
        for (genre in summary.topGenres.take(5)) {
            val top = y
            val bottom = y + 170f
            canvas.drawRoundRect(
                RectF(PADDING, top, PADDING + cardWidth, bottom),
                28f, 28f,
                Paint().apply { color = 0x22FFFFFF }
            )
            canvas.drawText(
                genre.name.ifBlank { context.getString(R.string.recap_unknown_genre) },
                PADDING + 32f, top + 62f,
                paint(42f, bold, 0xFFFFFFFF.toInt())
            )
            val plays = context.getString(R.string.recap_plays, genre.plays)
            val playsPaint = paint(26f, bold, 0xCCFFFFFF.toInt())
            canvas.drawText(
                plays,
                PADDING + cardWidth - 32f - playsPaint.measureText(plays),
                top + 62f,
                playsPaint
            )
            val topSong = genre.topSong
            if (topSong != null) {
                drawEllipsized(
                    canvas,
                    context.getString(
                        R.string.recap_notification_top_song,
                        topSong.title.ifBlank { context.getString(R.string.recap_unknown_title) },
                        topSong.artist.ifBlank { context.getString(R.string.recap_unknown_artist) }
                    ),
                    PADDING + 32f, top + 122f,
                    paint(27f, regular, 0xB3FFFFFF.toInt()),
                    cardWidth - 64f
                )
            }
            y = bottom + 22f
        }
    }

    private fun drawEllipsized(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        paint: Paint,
        maxWidth: Float,
    ) {
        val paintCopy = TextPaint(paint)
        val ellipsized = TextUtils.ellipsize(
            text, paintCopy, maxWidth, TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(ellipsized, x, y, paint)
    }

    private fun paint(
        size: Float,
        typeface: Typeface,
        color: Int,
        letterSpacing: Float = 0f,
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = size
        this.typeface = typeface
        this.color = color
        if (letterSpacing != 0f) {
            this.letterSpacing = letterSpacing
        }
    }

    private fun lighten(color: Int, factor: Float): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (0xFF shl 24) or
                (((r + (255 - r) * factor).toInt().coerceIn(0, 255)) shl 16) or
                (((g + (255 - g) * factor).toInt().coerceIn(0, 255)) shl 8) or
                ((b + (255 - b) * factor).toInt().coerceIn(0, 255))
    }

    private fun darken(color: Int, factor: Float): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (0xFF shl 24) or
                (((r * (1f - factor)).toInt().coerceIn(0, 255)) shl 16) or
                (((g * (1f - factor)).toInt().coerceIn(0, 255)) shl 8) or
                ((b * (1f - factor)).toInt().coerceIn(0, 255))
    }

    private fun loadArtwork(context: Context, uri: Uri?, size: Int): Bitmap? {
        if (uri == null) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > size * 2 || bounds.outHeight / sample > size * 2) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * The title that is shown on the first page of the recap and on the share image.
 */
fun RecapPeriod.heroTitleRes(): Int = when (this) {
    RecapPeriod.MONTH -> R.string.recap_hero_month
    RecapPeriod.QUARTER -> R.string.recap_hero_quarter
    RecapPeriod.YEAR -> R.string.recap_hero_year
    RecapPeriod.ALL_TIME -> R.string.recap_hero_all_time
}

/**
 * The short name of a period, used for the chips and the share image header.
 */
fun RecapPeriod.labelRes(): Int = when (this) {
    RecapPeriod.MONTH -> R.string.recap_period_month
    RecapPeriod.QUARTER -> R.string.recap_period_quarter
    RecapPeriod.YEAR -> R.string.recap_period_year
    RecapPeriod.ALL_TIME -> R.string.recap_period_all_time
}

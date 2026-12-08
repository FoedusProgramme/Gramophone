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
 * Renders the recap into a tall PNG that can be shared with any app.
 *
 * The image is drawn by hand instead of screenshotting the screen, so it always has the same
 * size and layout no matter how the phone is configured.
 */
object RecapShareImage {

    const val DIRECTORY_NAME = "RecapShare"

    private const val WIDTH = 1080
    private const val HEIGHT = 1920
    private const val PADDING = 72f

    /**
     * Renders the recap and returns the content URI of the PNG in the cache.
     */
    suspend fun create(
        context: Context,
        period: RecapPeriod,
        summary: RecapSummary,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = render(context, period, summary)
            val directory = File(context.cacheDir, DIRECTORY_NAME)
            if (!directory.exists() && !directory.mkdirs()) {
                throw IllegalStateException("Could not create the cache directory")
            }
            // Only the newest image has to stay around.
            directory.listFiles()?.forEach { it.delete() }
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
     * The two gradient colors for a recap period.
     */
    fun gradientColors(period: RecapPeriod): IntArray = when (period) {
        RecapPeriod.MONTH -> intArrayOf(0xFF6A3DE8.toInt(), 0xFF2B7FFF.toInt())
        RecapPeriod.QUARTER -> intArrayOf(0xFF00A86B.toInt(), 0xFF00695C.toInt())
        RecapPeriod.YEAR -> intArrayOf(0xFFE8512E.toInt(), 0xFFB0004E.toInt())
        RecapPeriod.ALL_TIME -> intArrayOf(0xFF9B1BEA.toInt(), 0xFF4A148C.toInt())
    }

    private fun render(
        context: Context,
        period: RecapPeriod,
        summary: RecapSummary,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val colors = gradientColors(period)

        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                colors[0], colors[1], Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), background)

        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val black = Typeface.create("sans-serif-black", Typeface.NORMAL)
        val regular = Typeface.create("sans-serif", Typeface.NORMAL)

        var y = 130f
        // Header.
        canvas.drawText(
            context.getString(R.string.recap_share_header),
            PADDING, y,
            paint(30f, bold, 0xCCFFFFFF.toInt(), letterSpacing = 0.12f)
        )
        y += 86f
        // Period title.
        canvas.drawText(
            context.getString(period.heroTitleRes()),
            PADDING, y,
            paint(64f, bold, 0xFFFFFFFF.toInt())
        )
        y += 74f

        // Artwork of the top song on the right.
        val artwork = loadArtwork(context, summary.topSongs.firstOrNull()?.artworkUri, 260)
        if (artwork != null) {
            canvas.drawRoundRect(
                RectF(790f, 176f, 1008f, 394f), 28f, 28f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
            )
            canvas.save()
            val clip = Path().apply {
                addRoundRect(RectF(790f, 176f, 1008f, 394f), 28f, 28f, Path.Direction.CW)
            }
            canvas.clipPath(clip)
            canvas.drawBitmap(
                artwork,
                null,
                RectF(790f, 176f, 1008f, 394f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
            )
            canvas.restore()
        }

        // Big listening time.
        y = 560f
        canvas.drawText(
            formatHours(context, summary.totalHours),
            PADDING, y,
            paint(112f, black, 0xFFFFFFFF.toInt())
        )
        y += 56f
        canvas.drawText(
            context.getString(R.string.recap_total_plays, summary.totalPlays),
            PADDING, y,
            paint(38f, regular, 0xE6FFFFFF.toInt())
        )

        // Top songs.
        y += 104f
        y = sectionTitle(context, canvas, R.string.recap_top_songs, y, bold)
        for ((index, song) in summary.topSongs.take(3).withIndex()) {
            y = songRow(canvas, context, index + 1, song, y, bold, regular)
        }

        // Top artists.
        y += 52f
        y = sectionTitle(context, canvas, R.string.recap_top_artists, y, bold)
        for ((index, artist) in summary.topArtists.take(3).withIndex()) {
            y = artistRow(context, canvas, index + 1, artist, y, bold, regular)
        }

        // Top genres.
        y += 52f
        y = sectionTitle(context, canvas, R.string.recap_top_genres, y, bold)
        for ((index, genre) in summary.topGenres.take(3).withIndex()) {
            y = genreRow(canvas, context, genre, y, bold, regular)
        }

        // Footer.
        canvas.drawText(
            context.getString(R.string.recap_share_made_with),
            PADDING, HEIGHT - 72f,
            paint(28f, regular, 0x99FFFFFF.toInt())
        )

        return bitmap
    }

    private fun sectionTitle(
        context: Context,
        canvas: Canvas,
        textRes: Int,
        y: Float,
        bold: Typeface,
    ): Float {
        canvas.drawText(
            context.getString(textRes),
            PADDING, y,
            paint(44f, bold, 0xFFFFFFFF.toInt())
        )
        return y + 72f
    }

    private fun songRow(
        canvas: Canvas,
        context: Context,
        rank: Int,
        song: RecapSongStat,
        y: Float,
        bold: Typeface,
        regular: Typeface,
    ): Float {
        canvas.drawText("$rank", PADDING, y, paint(34f, bold, 0x99FFFFFF.toInt()))
        val title = song.title.ifBlank { context.getString(R.string.recap_unknown_title) }
        val artist = song.artist.ifBlank { context.getString(R.string.recap_unknown_artist) }
        drawEllipsized(
            canvas, title, PADDING + 62f, y,
            paint(38f, bold, 0xFFFFFFFF.toInt()), 700f
        )
        drawEllipsized(
            canvas, artist, PADDING + 62f, y + 38f,
            paint(28f, regular, 0xB3FFFFFF.toInt()), 700f
        )
        val plays = context.getString(R.string.recap_plays, song.plays)
        canvas.drawText(
            plays,
            WIDTH - PADDING - paint(28f, bold, 0xE6FFFFFF.toInt()).measureText(plays),
            y,
            paint(28f, bold, 0xE6FFFFFF.toInt())
        )
        return y + 96f
    }

    private fun artistRow(
        context: Context,
        canvas: Canvas,
        rank: Int,
        artist: RecapArtistStat,
        y: Float,
        bold: Typeface,
        regular: Typeface,
    ): Float {
        canvas.drawText("$rank", PADDING, y, paint(34f, bold, 0x99FFFFFF.toInt()))
        val name = artist.name.ifBlank { context.getString(R.string.recap_unknown_artist) }
        drawEllipsized(
            canvas, name, PADDING + 62f, y,
            paint(40f, bold, 0xFFFFFFFF.toInt()), 700f
        )
        val plays = context.getString(R.string.recap_plays, artist.plays)
        canvas.drawText(
            plays,
            WIDTH - PADDING - paint(28f, bold, 0xE6FFFFFF.toInt()).measureText(plays),
            y,
            paint(28f, bold, 0xE6FFFFFF.toInt())
        )
        return y + 84f
    }

    private fun genreRow(
        canvas: Canvas,
        context: Context,
        genre: RecapGenreStat,
        y: Float,
        bold: Typeface,
        regular: Typeface,
    ): Float {
        val name = genre.name.ifBlank { context.getString(R.string.recap_unknown_genre) }
        drawEllipsized(
            canvas, name, PADDING, y,
            paint(38f, bold, 0xFFFFFFFF.toInt()), 700f
        )
        val plays = context.getString(R.string.recap_plays, genre.plays)
        canvas.drawText(
            plays,
            WIDTH - PADDING - paint(26f, bold, 0xE6FFFFFF.toInt()).measureText(plays),
            y,
            paint(26f, bold, 0xE6FFFFFF.toInt())
        )
        val topSong = genre.topSong
        if (topSong != null) {
            val title = topSong.title.ifBlank { context.getString(R.string.recap_unknown_title) }
            val artist = topSong.artist.ifBlank { context.getString(R.string.recap_unknown_artist) }
            drawEllipsized(
                canvas,
                context.getString(R.string.recap_notification_top_song, title, artist),
                PADDING, y + 36f,
                paint(26f, regular, 0xB3FFFFFF.toInt()), WIDTH - PADDING * 2
            )
            return y + 98f
        }
        return y + 76f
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

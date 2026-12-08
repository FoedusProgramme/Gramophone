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

package org.akanework.gramophone.logic.metadata

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.ArtworkFactory
import org.nift4.mediastorecompat.MediaStoreCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.logging.Level

/**
 * The editable subset of a song's tags. Empty strings mean "no value" and are written as
 * deletions, so clearing a field in the UI actually removes the tag.
 *
 * [comment] is special: null means "leave the existing comment untouched". That is used when
 * the comment could not be read before the edit (Android 11+ does not allow reading the tags
 * of a file outside a MediaStore write request), so that saving does not silently delete it.
 */
data class SongMetadataDraft(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: String = "",
    val track: String = "",
    val disc: String = "",
    val composer: String = "",
    val comment: String? = null,
)

data class ArtworkPayload(val bytes: ByteArray, val mimeType: String)

/**
 * Reads and writes audio tags without touching the encoded audio stream.
 *
 * Jaudiotagger only rewrites tag/container blocks (ID3v2, Vorbis comments, MP4 atoms, ...),
 * never the encoded audio frames. Replacing this file's bytes through MediaStore is therefore
 * a lossless operation for the audio itself.
 */
object TagManager {

    private const val TAG = "TagManager"
    private const val MAX_ARTWORK_DIMENSION = 1024
    private const val JPEG_QUALITY = 90
    private const val FRONT_COVER_PICTURE_TYPE = 3

    private val supportedExtensions = setOf(
        "mp3", "flac", "ogg", "oga", "opus", "m4a", "mp4", "m4b",
        "wav", "aif", "aiff", "aifc", "wma", "dsf"
    )

    init {
        // Use the Android artwork implementation (android.graphics) instead of the desktop one.
        TagOptionSingleton.getInstance().setAndroid(true)
        java.util.logging.Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun isFormatSupported(fileName: String?): Boolean {
        if (fileName == null) return false
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in supportedExtensions
    }

    /**
     * Reads the current tag values, used to pre-fill the editor without losing fields the app
     * does not display. Returns null when the file cannot be read directly (common on Android
     * 11+ where the app has no path access outside a MediaStore write request).
     */
    suspend fun read(file: File?): SongMetadataDraft? = withContext(Dispatchers.IO) {
        if (file == null || !file.exists()) return@withContext null
        try {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tag ?: return@withContext null
            SongMetadataDraft(
                title = tag.safeFirst(FieldKey.TITLE) ?: "",
                artist = tag.safeFirst(FieldKey.ARTIST) ?: "",
                album = tag.safeFirst(FieldKey.ALBUM) ?: "",
                albumArtist = tag.safeFirst(FieldKey.ALBUM_ARTIST) ?: "",
                genre = tag.safeFirst(FieldKey.GENRE) ?: "",
                year = tag.safeFirst(FieldKey.YEAR) ?: "",
                track = tag.safeFirst(FieldKey.TRACK) ?: "",
                disc = tag.safeFirst(FieldKey.DISC_NO) ?: "",
                composer = tag.safeFirst(FieldKey.COMPOSER) ?: "",
                comment = tag.safeFirst(FieldKey.COMMENT).orEmpty(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "failed to read tags from ${file.path}", e)
            null
        }
    }

    /**
     * Writes the draft to [contentUri].
     *
     * On Android 11+ the caller must already hold a MediaStore write grant for [contentUri]
     * (obtained through MediaStoreCompat.createWriteRequest). When the file path is not directly
     * writable, the file is copied to the cache, tagged, and copied back. The audio stream is
     * copied byte for byte, so quality is unchanged.
     */
    suspend fun write(
        context: Context,
        contentUri: Uri,
        file: File?,
        draft: SongMetadataDraft,
        artwork: ArtworkPayload?,
        removeArtwork: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val extension = file?.extension?.lowercase()?.takeIf { it in supportedExtensions }
            ?: extensionForMime(context.contentResolver.getType(contentUri))
            ?: return@withContext Result.failure(
                IllegalArgumentException("Unsupported or unknown audio format")
            )
        try {
            if (canWriteDirectly(file)) {
                applyDraft(file!!, draft, artwork, removeArtwork)
                updateMediaStore(context, contentUri, draft)
                rescan(context, contentUri, file)
                return@withContext Result.success(Unit)
            }
            val temp = File.createTempFile("gramophone_tag_", ".$extension", context.cacheDir)
            try {
                context.contentResolver.openInputStream(contentUri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext Result.failure(
                    IllegalStateException("Could not open the audio file for reading")
                )
                if (temp.length() == 0L) {
                    return@withContext Result.failure(
                        IllegalStateException("The downloaded copy of the audio file is empty")
                    )
                }
                applyDraft(temp, draft, artwork, removeArtwork)
                context.contentResolver.openOutputStream(contentUri, "wt")?.use { output ->
                    temp.inputStream().use { input -> input.copyTo(output) }
                } ?: return@withContext Result.failure(
                    IllegalStateException("Could not open the audio file for writing")
                )
                updateMediaStore(context, contentUri, draft)
                rescan(context, contentUri, file)
                Result.success(Unit)
            } finally {
                temp.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "failed to write tags to $contentUri", e)
            Result.failure(e)
        }
    }

    /**
     * Decodes, downsizes and re-encodes picked artwork. Only the image is re-encoded; the audio
     * is never touched.
     */
    suspend fun readArtwork(context: Context, uri: Uri): ArtworkPayload? =
        withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val opened = context.contentResolver.openInputStream(uri)
                    ?: return@withContext null
                // decodeStream returns null when inJustDecodeBounds is set, but it still fills
                // the bounds, so the result must not be checked here.
                opened.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (bounds.outWidth / sample > MAX_ARTWORK_DIMENSION * 2 ||
                    bounds.outHeight / sample > MAX_ARTWORK_DIMENSION * 2
                ) {
                    sample *= 2
                }
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                } ?: return@withContext null
                val scaled = if (decoded.width > MAX_ARTWORK_DIMENSION ||
                    decoded.height > MAX_ARTWORK_DIMENSION
                ) {
                    val factor = MAX_ARTWORK_DIMENSION.toFloat() /
                            maxOf(decoded.width, decoded.height).toFloat()
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * factor).toInt().coerceAtLeast(1),
                        (decoded.height * factor).toInt().coerceAtLeast(1),
                        true
                    ).also { if (it !== decoded) decoded.recycle() }
                } else decoded
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (scaled !== decoded) scaled.recycle()
                ArtworkPayload(out.toByteArray(), "image/jpeg")
            } catch (e: Exception) {
                Log.w(TAG, "failed to read artwork $uri", e)
                null
            }
        }

    private fun applyDraft(
        file: File,
        draft: SongMetadataDraft,
        artwork: ArtworkPayload?,
        removeArtwork: Boolean,
    ) {
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.getTagOrCreateAndSetDefault()
        // Title is mandatory and was validated by the UI.
        safeSet(tag, FieldKey.TITLE, draft.title.trim(), deleteWhenEmpty = false)
        safeSet(tag, FieldKey.ARTIST, draft.artist.trim())
        safeSet(tag, FieldKey.ALBUM, draft.album.trim())
        safeSet(tag, FieldKey.ALBUM_ARTIST, draft.albumArtist.trim())
        safeSet(tag, FieldKey.GENRE, draft.genre.trim())
        safeSet(tag, FieldKey.YEAR, draft.year.trim())
        safeSet(tag, FieldKey.TRACK, draft.track.trim())
        safeSet(tag, FieldKey.DISC_NO, draft.disc.trim())
        safeSet(tag, FieldKey.COMPOSER, draft.composer.trim())
        // A null comment means the editor could not read the old value; keep it in that case.
        draft.comment?.let { safeSet(tag, FieldKey.COMMENT, it.trim()) }
        if (removeArtwork) {
            try {
                tag.deleteArtworkField()
            } catch (e: Exception) {
                Log.w(TAG, "failed to remove artwork", e)
            }
        }
        if (artwork != null) {
            val art = ArtworkFactory.getNew().apply {
                binaryData = artwork.bytes
                mimeType = artwork.mimeType
                description = "Cover"
                pictureType = FRONT_COVER_PICTURE_TYPE
            }
            tag.setField(art)
        }
        // Only tag/container blocks are rewritten here, never the audio frames.
        AudioFileIO.write(audioFile)
    }

    private fun safeSet(
        tag: Tag,
        key: FieldKey,
        value: String,
        deleteWhenEmpty: Boolean = true,
    ) {
        try {
            if (value.isEmpty() && deleteWhenEmpty) {
                tag.deleteField(key)
            } else {
                tag.setField(key, value)
            }
        } catch (e: Exception) {
            // Not every container supports every field; keep the rest of the edit.
            Log.w(TAG, "failed to set tag field $key", e)
        }
    }

    private fun updateMediaStore(context: Context, uri: Uri, draft: SongMetadataDraft) {
        // Reflect the new values in MediaStore immediately, so the library, queue and recap
        // resolve them without waiting for a full rescan.
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.TITLE, draft.title.trim())
            put(
                MediaStore.Audio.Media.ARTIST,
                draft.artist.trim().ifEmpty { MediaStore.UNKNOWN_STRING }
            )
            put(
                MediaStore.Audio.Media.ALBUM,
                draft.album.trim().ifEmpty { MediaStore.UNKNOWN_STRING }
            )
            put(MediaStore.Audio.Media.ALBUM_ARTIST, draft.albumArtist.trim().ifEmpty { null })
            put(MediaStore.Audio.Media.YEAR, draft.year.trim().toIntOrNull())
            put(MediaStore.Audio.Media.TRACK, draft.track.trim().toIntOrNull())
            put(MediaStore.Audio.Media.COMPOSER, draft.composer.trim().ifEmpty { null })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                put(MediaStore.Audio.Media.GENRE, draft.genre.trim().ifEmpty { null })
                put(MediaStore.Audio.Media.DISC_NUMBER, draft.disc.trim().toIntOrNull())
            }
        }
        try {
            context.contentResolver.update(uri, values, null, null)
        } catch (e: Exception) {
            // The file tags are already written; MediaStore will re-index on the next scan.
            Log.w(TAG, "failed to update MediaStore row for $uri", e)
        }
    }

    /**
     * Asks MediaStore to re-index the file so that fields we cannot write directly
     * (album artist, comment, embedded artwork) are picked up as well.
     */
    private fun rescan(context: Context, uri: Uri, file: File?) {
        try {
            MediaStoreCompat.scanFile(context, uri, file)
        } catch (e: Exception) {
            Log.w(TAG, "failed to rescan $uri", e)
        }
    }

    private fun canWriteDirectly(file: File?): Boolean {
        if (file == null || !file.exists() || !file.canWrite()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    }

    private fun extensionForMime(mime: String?): String? = when (mime?.lowercase()) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/aiff", "audio/x-aiff" -> "aiff"
        "audio/x-ms-wma" -> "wma"
        "audio/x-dsf", "audio/dsf" -> "dsf"
        else -> null
    }

    private fun Tag.safeFirst(key: FieldKey): String? = try {
        getFirst(key)?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        null
    }
}

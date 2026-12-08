/*
 *     Copyright (C) 2024 Akane Foundation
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

package org.akanework.gramophone.logic.utils

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.edit
import androidx.core.net.toFile
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.Log
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.BuildConfig
import org.akanework.gramophone.logic.getFile
import org.akanework.gramophone.logic.utils.exoplayer.EndedWorkaroundPlayer
import uk.akane.libphonograph.items.EXTRA_ADD_DATE
import uk.akane.libphonograph.items.EXTRA_ALBUM_ID
import uk.akane.libphonograph.items.EXTRA_ARTIST_ID
import uk.akane.libphonograph.items.EXTRA_CD_TRACK_NUMBER
import uk.akane.libphonograph.items.EXTRA_FILE
import uk.akane.libphonograph.items.EXTRA_HD_ARTWORK_URI
import uk.akane.libphonograph.items.EXTRA_MODIFIED_DATE
import uk.akane.libphonograph.items.addDate
import uk.akane.libphonograph.items.albumId
import uk.akane.libphonograph.items.artistId
import uk.akane.libphonograph.items.cdTrackNumber
import uk.akane.libphonograph.items.hdArtworkUri
import uk.akane.libphonograph.items.modifiedDate
import java.nio.charset.StandardCharsets

class LastPlayedManager(
    context: Context,
    private val controller: EndedWorkaroundPlayer
) {

    companion object {
        private const val TAG = "LastPlayedManager"
    }

    var allowSavingState = true
    private var job: Job? = null
    private val prefs by lazy { context.getSharedPreferences("LastPlayedManager", 0) }

    private fun dumpPlaylist(): MediaItemsWithStartPosition {
        val items = mutableListOf<MediaItem>()
        for (i in 0 until controller.mediaItemCount) {
            items.add(controller.getMediaItemAt(i))
        }
        return MediaItemsWithStartPosition(
            items, controller.currentMediaItemIndex, controller.currentPosition
        )
    }

    fun eraseShuffleOrder() {
        prefs.edit(commit = true) {
            putString("shuffle_persist", null)
        }
    }

    /**
     * Everything that has to be read from the player to save the queue. It is captured on the
     * app thread, because the player may only be accessed from there.
     */
    private class Snapshot(
        val data: MediaItemsWithStartPosition,
        val repeatMode: Int,
        val shuffleModeEnabled: Boolean,
        val playbackParameters: PlaybackParameters,
        val persistent: CircularShuffleOrder.Persistent?,
        val ended: Boolean,
        val title: String?,
    )

    fun save() {
        if (!allowSavingState) {
            Log.i(TAG, "skipped save")
            return
        }
        // Reading the player has to happen on the app thread; only the expensive
        // serialization and the preference write are done in the background.
        val snapshot = captureSnapshot() ?: return
        job?.cancel()
        job = CoroutineScope(Dispatchers.Default).launch {
            writeSnapshot(snapshot, commit = false)
        }
    }

    /**
     * Blocking variant of [save] for [android.app.Service.onDestroy], where the process may be
     * killed right after returning. Using apply() there can lose the last queue state.
     */
    fun saveNow() {
        if (!allowSavingState) {
            Log.i(TAG, "skipped save (now)")
            return
        }
        job?.cancel()
        job = null
        val snapshot = captureSnapshot() ?: return
        writeSnapshot(snapshot, commit = true)
    }

    /**
     * Reads the current player state. Must be called on the app thread.
     */
    private fun captureSnapshot(): Snapshot? {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "dumping playlist...")
        }
        return try {
            Snapshot(
                data = dumpPlaylist(),
                repeatMode = controller.repeatMode,
                shuffleModeEnabled = controller.shuffleModeEnabled,
                playbackParameters = controller.playbackParameters,
                persistent = if (controller.shuffleModeEnabled)
                    CircularShuffleOrder.Persistent(
                        controller.exoPlayer.shuffleOrder as CircularShuffleOrder
                    )
                else null,
                ended = controller.playbackState == Player.STATE_ENDED,
                title = controller.currentTitle,
            )
        } catch (e: Exception) {
            // The player is not available (for example because it was already released).
            Log.e(TAG, "failed to read the player state", e)
            null
        }
    }

    /**
     * Serializes a snapshot and writes it to the preferences. This does not touch the player,
     * so it is safe to run on any thread.
     */
    private fun writeSnapshot(snapshot: Snapshot, commit: Boolean) {
        val data = snapshot.data
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG, "saving playlist (${data.mediaItems.size} items, repeat " +
                        "${snapshot.repeatMode}, shuffle ${snapshot.shuffleModeEnabled}, " +
                        "ended ${snapshot.ended})..."
            )
        }
        val lastPlayed = PrefsListUtils.dump(
            data.mediaItems.map {
                val b = SafeDelimitedStringConcat(":")
                // add new entries at the bottom and remember they are null for upgrade path
                b.writeStringUnsafe("ver_" + 3)
                b.writeStringSafe(it.mediaId)
                b.writeUri(it.localConfiguration?.uri)
                b.writeStringSafe(it.localConfiguration?.mimeType)
                b.writeStringSafe(it.mediaMetadata.title)
                b.writeStringSafe(it.mediaMetadata.artist)
                b.writeStringSafe(it.mediaMetadata.albumTitle)
                b.writeStringSafe(it.mediaMetadata.albumArtist)
                b.writeUri(it.mediaMetadata.artworkUri)
                b.writeInt(it.mediaMetadata.trackNumber)
                b.writeInt(it.mediaMetadata.discNumber)
                b.writeInt(it.mediaMetadata.recordingYear)
                b.writeInt(it.mediaMetadata.releaseYear)
                b.writeBool(it.mediaMetadata.isBrowsable)
                b.writeBool(it.mediaMetadata.isPlayable)
                b.writeLong(it.mediaMetadata.addDate)
                b.writeStringSafe(it.mediaMetadata.writer)
                b.writeStringSafe(it.mediaMetadata.compilation)
                b.writeStringSafe(it.mediaMetadata.composer)
                b.writeStringSafe(it.mediaMetadata.genre)
                b.writeInt(it.mediaMetadata.recordingDay)
                b.writeInt(it.mediaMetadata.recordingMonth)
                b.writeLong(it.mediaMetadata.artistId)
                b.writeLong(it.mediaMetadata.albumId)
                b.writeStringSafe(it.mediaMetadata.author)
                b.writeLong(it.mediaMetadata.durationMs)
                b.writeLong(it.mediaMetadata.modifiedDate)
                b.writeStringSafe(it.mediaMetadata.cdTrackNumber)
                b.writeUri(it.mediaMetadata.hdArtworkUri)
                b.writeStringSafe(it.getFile()?.path)
                b.toString()
            })
        prefs.edit(commit = commit) {
            putStringSet("last_played_lst", lastPlayed.first)
            putString("last_played_grp", lastPlayed.second)
            putInt("last_played_idx", data.startIndex)
            putLong("last_played_pos", data.startPositionMs)
            putInt("repeat_mode", snapshot.repeatMode)
            putBoolean("shuffle", snapshot.shuffleModeEnabled)
            putString("shuffle_persist", snapshot.persistent?.toString())
            putBoolean("ended", snapshot.ended)
            putFloat("speed", snapshot.playbackParameters.speed)
            putFloat("pitch", snapshot.playbackParameters.pitch)
            putString("last_played_title", snapshot.title)
        }
    }

    class RestoredPlaylist(
        val items: MediaItemsWithStartPosition, val title: String,
        val seed: CircularShuffleOrder.Persistent?, val isEnded: Boolean, val repeatMode: Int,
        val shuffle: Boolean, val playbackParameters: PlaybackParameters
    )

    suspend fun restore(callback: suspend (RestoredPlaylist?) -> Unit) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "decoding playlist...")
        }
        withContext(Dispatchers.Default) {
            var seed = try {
                CircularShuffleOrder.Persistent.deserialize(
                    prefs.getString(
                        "shuffle_persist",
                        null
                    )
                )
            } catch (e: Exception) {
                eraseShuffleOrder()
                null
            }
            try {
                val lastPlayedLst = prefs.getStringSet("last_played_lst", null)?.toSet()
                val lastPlayedGrp = prefs.getString("last_played_grp", null)
                val lastPlayedIdx = prefs.getInt("last_played_idx", 0)
                val lastPlayedPos = prefs.getLong("last_played_pos", 0)
                if (lastPlayedGrp == null || lastPlayedLst == null) {
                    callback(null)
                    return@withContext
                }
                val repeatMode = prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF)
                val shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                val ended = prefs.getBoolean("ended", false)
                val playbackParameters = PlaybackParameters(
                    prefs.getFloat("speed", 1f),
                    prefs.getFloat("pitch", 1f)
                )
                val rawList = try {
                    PrefsListUtils.parse(lastPlayedLst, lastPlayedGrp)
                } catch (e: Exception) {
                    // The stored set is inconsistent; this is recoverable (queue was saved
                    // before a crash/partial write), so start fresh instead of crashing.
                    Log.e(TAG, Log.getThrowableString(e)!!)
                    callback(null)
                    return@withContext
                }
                if (rawList.isEmpty()) {
                    callback(null)
                    return@withContext
                }
                val startRawIndex = lastPlayedIdx.coerceIn(0, rawList.size - 1)
                // Parse each entry on its own: one deleted/corrupt song must not throw away
                // the whole queue (this used to make the player fall back to library order).
                val parsed = ArrayList<Pair<Int, MediaItem>>(rawList.size)
                var startMediaId: String? = null
                for ((rawIndex, raw) in rawList.withIndex()) {
                    try {
                        val item = parseMediaItem(raw)
                        parsed.add(rawIndex to item)
                        if (rawIndex == startRawIndex) {
                            startMediaId = item.mediaId
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "skipping unreadable queue item at $rawIndex", e)
                    }
                }
                if (parsed.isEmpty()) {
                    Log.w(TAG, "no queue item could be restored")
                    callback(null)
                    return@withContext
                }
                val mediaItems = parsed.map { it.second }
                val startIndex = parsed.indexOfFirst { it.second.mediaId == startMediaId }
                    .takeIf { it >= 0 }
                    ?: parsed.indexOfFirst { it.first >= startRawIndex }
                        .takeIf { it >= 0 }
                    ?: (parsed.size - 1)
                if (seed?.data != null && seed.data!!.size != mediaItems.size) {
                    // A queue edit (add/remove/reorder) changes the shuffle order size. Rather
                    // than dropping the queue, let the player generate a fresh shuffle order.
                    Log.w(
                        TAG, "bad shuffle order size ${seed.data!!.size} for " +
                                "${mediaItems.size} items, regenerating"
                    )
                    seed = null
                    eraseShuffleOrder()
                }
                val data = MediaItemsWithStartPosition(mediaItems, startIndex, lastPlayedPos)
                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "restoring playlist (${data.mediaItems.size} items, repeat $repeatMode, " +
                                "shuffle $shuffleModeEnabled, ended $ended)..."
                    )
                }
                val title = prefs.getString("last_played_title", null)?.ifEmpty { null }
                callback(
                    RestoredPlaylist(
                        data, title ?: "Last played", seed, ended, repeatMode,
                        shuffleModeEnabled, playbackParameters
                    )
                )
                return@withContext
            } catch (e: Exception) {
                try {
                    this@LastPlayedManager.eraseShuffleOrder()
                } catch (_: Exception) {
                }
                Log.e(TAG, Log.getThrowableString(e)!!)
                callback(null)
                return@withContext
            }
        }
    }

    private fun parseMediaItem(it: String): MediaItem {
        val b = SafeDelimitedStringDecat(":", it)
        // add new entries at the bottom and remember they are null for upgrade path
        val versionStr = b.readStringUnsafe()
        val version = versionStr.let {
            if (it?.startsWith("ver_") == true)
                it.substring("ver_".length).toInt()
            else 0
        }
        val mediaId = if (version == 0) {
            "MediaStore:$versionStr" // used to be mediaId
        } else b.readStringSafe()
        var uri = b.readUri()
        if (version == 0 && uri?.toString()?.let {
                it.startsWith("/storage/") || it.startsWith("/mnt/")
                        || (@SuppressLint("SdCardPath")
                it.startsWith("/sdcard/"))
            } == true)
            uri = uri.buildUpon().scheme("file").build()
        val mimeType = b.readStringSafe()
        val title = b.readStringSafe()
        val artist = b.readStringSafe()
        val album = b.readStringSafe()
        val albumArtist = b.readStringSafe()
        val imgUri = b.readUri()
        val trackNumber = b.readInt()
        val discNumber = b.readInt()
        val recordingYear = b.readInt()
        val releaseYear = b.readInt()
        val isBrowsable = b.readBool()
        val isPlayable = b.readBool()
        val addDate = b.readLong()
        val writer = b.readStringSafe()
        val compilation = b.readStringSafe()
        val composer = b.readStringSafe()
        val genre = b.readStringSafe()
        val recordingDay = b.readInt()
        val recordingMonth = b.readInt()
        val artistId = b.readLong()
        val albumId = b.readLong()
        if (version < 1)
            b.skip() // used to be GenreId
        val author = b.readStringSafe()
        if (version < 1)
            b.skip() // used to be CdTrackNumber
        val duration = b.readLong()
        if (version < 1)
            b.skip() // used to be Path
        val modifiedDate = b.readLong()
        val cdTrackNumber = b.readStringSafe()
        if (version < 3)
            b.skip() // used to be AlbumYear
        val hdArtworkUri = b.readUri()
        val file = if (version >= 2) b.readStringSafe() else uri.let {
            uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                mediaId!!.substring("MediaStore:".length).toLong())
            it!!.toFile().path
        }
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(mediaId!!)
            .setMimeType(mimeType)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setWriter(writer)
                    .setAuthor(author)
                    .setComposer(composer)
                    .setGenre(genre)
                    .setCompilation(compilation)
                    .setRecordingDay(recordingDay)
                    .setRecordingMonth(recordingMonth)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    .setArtworkUri(imgUri)
                    .setTrackNumber(trackNumber)
                    .setDiscNumber(discNumber)
                    .setRecordingYear(recordingYear)
                    .setReleaseYear(releaseYear)
                    .setDurationMs(duration)
                    .setIsBrowsable(isBrowsable)
                    .setIsPlayable(isPlayable)
                    .setExtras(Bundle().apply {
                        if (addDate != null) {
                            putLong(EXTRA_ADD_DATE, addDate)
                        }
                        if (artistId != null) {
                            putLong(EXTRA_ARTIST_ID, artistId)
                        }
                        if (albumId != null) {
                            putLong(EXTRA_ALBUM_ID, albumId)
                        }
                        putString(EXTRA_CD_TRACK_NUMBER, cdTrackNumber)
                        if (modifiedDate != null) {
                            putLong(EXTRA_MODIFIED_DATE, modifiedDate)
                        }
                        if (hdArtworkUri != null) {
                            putParcelable(EXTRA_HD_ARTWORK_URI, hdArtworkUri)
                        }
                        if (file != null) {
                            putString(EXTRA_FILE, file)
                        }
                    })
                    .build()
            )
            .build()
    }
}

private class SafeDelimitedStringConcat(private val delimiter: String) {
    private val b = StringBuilder()
    private var hadFirst = false

    private fun append(s: String?) {
        if (s?.contains(delimiter, false) == true) {
            throw IllegalArgumentException("argument must not contain delimiter")
        }
        if (hadFirst) {
            b.append(delimiter)
        } else {
            hadFirst = true
        }
        s?.let { b.append(it) }
    }

    override fun toString(): String {
        return b.toString()
    }

    fun writeStringUnsafe(s: CharSequence?) = append(s?.toString())
    fun writeBase64(b: ByteArray?) = append(b?.let { Base64.encodeToString(it, Base64.DEFAULT) })
    fun writeStringSafe(s: CharSequence?) =
        writeBase64(s?.toString()?.toByteArray(StandardCharsets.UTF_8))

    fun writeInt(i: Int?) = append(i?.toString())
    fun writeLong(i: Long?) = append(i?.toString())
    fun writeBool(b: Boolean?) = append(b?.toString())
    fun writeUri(u: Uri?) = writeStringSafe(u?.toString())
    fun skip() = append(null)
}

private class SafeDelimitedStringDecat(delimiter: String, str: String) {
    private val items = str.split(delimiter)
    private var pos = 0

    private fun read(): String? {
        if (pos == items.size) return null
        return items[pos++].ifEmpty { null }
    }

    fun readStringUnsafe(): String? = read()
    fun readBase64(): ByteArray? = read()?.let { Base64.decode(it, Base64.DEFAULT) }
    fun readStringSafe(): String? = readBase64()?.toString(StandardCharsets.UTF_8)
    fun readInt(): Int? = read()?.toInt()
    fun readLong(): Long? = read()?.toLong()
    fun readBool(): Boolean? = read()?.toBooleanStrict()
    fun readUri(): Uri? = readStringSafe()?.toUri()
    fun skip() {
        read()
    }
}

private object PrefsListUtils {
    fun parse(stringSet: Set<String>, groupStr: String): List<String> {
        if (groupStr.isEmpty()) return emptyList()
        val groups = groupStr.split(",")
        return groups.map { hc ->
            stringSet.firstOrNull { it.hashCode().toString() == hc }
                ?: throw NoSuchElementException(
                    "tried to find \"$hc\" (from \"$groupStr\") in: " +
                            stringSet.joinToString { it.hashCode().toString() })
        }
    }

    fun dump(inList: List<String>): Pair<Set<String>, String> {
        val list = inList.map { it.trim() }
        return Pair(list.toSet(), list.joinToString(",") { it.hashCode().toString() })
    }
}
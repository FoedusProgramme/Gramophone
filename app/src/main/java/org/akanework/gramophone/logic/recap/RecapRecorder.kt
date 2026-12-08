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
import androidx.media3.common.MediaItem
import org.akanework.gramophone.logic.getFile

/**
 * Records the listening history while songs are played.
 *
 * The recorder is fed by the playback service:
 *  - [onMediaItemChanged] starts a new session,
 *  - [onProgress] adds the time that was actually listened to the current session,
 *  - [checkpoint] writes the current session to the database without ending it,
 *  - [finish] writes the session and ends it.
 *
 * Nothing is recorded while the recap is disabled or while the hide mode is on.
 */
class RecapRecorder(private val context: Context) {

    /**
     * All database writes go through this single thread, so that the playback service never
     * blocks on storage and the writes stay in order (a checkpoint is always written before
     * the final version of the same session).
     */
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "recap-writer").apply { isDaemon = true }
    }

    private var currentUuid: String? = null
    private var currentMediaId: String? = null
    private var currentPath: String? = null
    private var currentTitle: String = ""
    private var currentArtist: String = ""
    private var currentAlbum: String = ""
    private var currentGenre: String = ""
    private var currentDurationMs: Long? = null
    private var startedAt: Long = 0L
    private var msPlayed: Long = 0L
    private var completed: Boolean = false

    /**
     * Whether the recorder currently holds a session. Used to avoid writing empty sessions.
     */
    val hasSession: Boolean
        get() = currentUuid != null

    /**
     * Whether the recorder is allowed to write anything at all.
     */
    private fun canRecord(): Boolean =
        RecapSettings.isEnabled(context) && !RecapPrivacy.hideMode

    /**
     * Starts a new session for [mediaItem]. The previous session (if any) is written first.
     */
    fun onMediaItemChanged(mediaItem: MediaItem?, durationMs: Long?) {
        finish()
        if (!canRecord() || mediaItem == null) return
        val metadata = mediaItem.mediaMetadata
        currentUuid = java.util.UUID.randomUUID().toString()
        currentMediaId = mediaItem.mediaId
        currentPath = mediaItem.getFile()?.absolutePath
        currentTitle = metadata.title?.toString().orEmpty()
        currentArtist = metadata.artist?.toString().orEmpty()
        currentAlbum = metadata.albumTitle?.toString().orEmpty()
        currentGenre = metadata.genre?.toString().orEmpty()
        currentDurationMs = durationMs
        startedAt = System.currentTimeMillis()
        msPlayed = 0L
        completed = false
    }

    /**
     * Adds [deltaMs] milliseconds of listened time to the current session.
     */
    fun onProgress(deltaMs: Long) {
        if (deltaMs <= 0L) return
        if (!canRecord()) {
            // The recap was turned off or the hide mode was enabled while playing.
            discard()
            return
        }
        if (currentUuid == null) return
        msPlayed += deltaMs
    }

    /**
     * Marks the current session as finished (the song was played to the end).
     */
    fun onCompleted() {
        if (currentUuid == null) return
        completed = true
    }

    /**
     * Throws the current session away without writing it.
     */
    fun discard() {
        currentUuid = null
        currentMediaId = null
        currentPath = null
        currentTitle = ""
        currentArtist = ""
        currentAlbum = ""
        currentGenre = ""
        currentDurationMs = null
        startedAt = 0L
        msPlayed = 0L
        completed = false
    }

    /**
     * Writes the current session to the database, but keeps it open, so that more listening
     * time can still be added to it. This is used to not lose data if the app is killed.
     */
    fun checkpoint() {
        val session = buildSession() ?: return
        if (!canRecord()) {
            discard()
            return
        }
        if (session.msPlayed < RECAP_MIN_SESSION_MS && !session.completed) return
        persist(session)
    }

    /**
     * Writes the current session to the database and ends it.
     */
    fun finish() {
        val session = buildSession()
        discard()
        if (session == null || !canRecord()) return
        if (session.msPlayed < RECAP_MIN_SESSION_MS && !session.completed) return
        persist(session)
    }

    /**
     * Stops the writer thread. Already queued writes are still executed.
     */
    fun shutdown() {
        writer.shutdown()
    }

    private fun persist(session: RecapSession) {
        try {
            writer.execute {
                try {
                    RecapRepository(context).use { it.saveSession(session) }
                } catch (_: Exception) {
                    // Never let a database error break playback.
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The recorder was already shut down.
        }
    }

    private fun buildSession(): RecapSession? {
        val uuid = currentUuid ?: return null
        return RecapSession(
            uuid = uuid,
            mediaId = currentMediaId,
            path = currentPath,
            title = currentTitle,
            artist = currentArtist,
            album = currentAlbum,
            genre = currentGenre,
            startedAt = startedAt,
            endedAt = System.currentTimeMillis(),
            msPlayed = msPlayed,
            durationMs = currentDurationMs,
            completed = completed,
        )
    }

    companion object {
        /**
         * Sessions shorter than this are not stored. It is a bit below the threshold that
         * makes a play count, so that the total listening time stays accurate.
         */
        const val RECAP_MIN_SESSION_MS = 5_000L
    }
}

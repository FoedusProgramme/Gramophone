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
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Exports and imports the listening history as a JSON file.
 *
 * The file can be sent to another device with the normal system share sheet, and importing it
 * there continues the recap where it left off. Every session has a stable UUID, so importing
 * the same file twice (or importing a file that overlaps with the local history) merges the
 * two histories instead of creating duplicates.
 */
object RecapBackup {

    const val FORMAT_VERSION = 1
    const val FILE_EXTENSION = "json"
    const val MIME_TYPE = "application/json"

    /**
     * The name of the directory in the cache that holds the backup files.
     */
    const val DIRECTORY_NAME = "RecapBackup"

    private const val KEY_VERSION = "version"
    private const val KEY_EXPORTED_AT = "exportedAt"
    private const val KEY_SESSIONS = "sessions"

    private const val SESSION_UUID = "uuid"
    private const val SESSION_MEDIA_ID = "mediaId"
    private const val SESSION_PATH = "path"
    private const val SESSION_TITLE = "title"
    private const val SESSION_ARTIST = "artist"
    private const val SESSION_ALBUM = "album"
    private const val SESSION_GENRE = "genre"
    private const val SESSION_STARTED_AT = "startedAt"
    private const val SESSION_ENDED_AT = "endedAt"
    private const val SESSION_MS_PLAYED = "msPlayed"
    private const val SESSION_DURATION_MS = "durationMs"
    private const val SESSION_COMPLETED = "completed"

    /**
     * Writes the whole history as JSON into [target].
     */
    suspend fun export(context: Context, target: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val sessions = RecapRepository(context).use { it.getAllSessions() }
            val json = toJson(sessions)
            context.contentResolver.openOutputStream(target, "wt")?.use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Could not open the file for writing")
            sessions.size
        }
    }

    /**
     * Writes the whole history as JSON into a file in the cache directory, so that it can be
     * sent to another app with the system share sheet.
     *
     * @return the file that was written.
     */
    suspend fun exportToCache(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val sessions = RecapRepository(context).use { it.getAllSessions() }
            val json = toJson(sessions)
            val directory = File(context.cacheDir, DIRECTORY_NAME).apply {
                if (!exists() && !mkdirs()) {
                    throw IllegalStateException("Could not create the cache directory")
                }
            }
            val file = File(directory, "gramophone-recap-${System.currentTimeMillis()}.$FILE_EXTENSION")
            file.writeText(json, Charsets.UTF_8)
            file
        }
    }

    /**
     * The URI that can be used to share the backup file with other apps.
     */
    fun shareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            context.packageName + ".fileProvider",
            file
        )
    }

    /**
     * Reads a backup file and merges it into the local history.
     *
     * Sessions that are already known (same UUID) are replaced, so importing the same file
     * twice does not create duplicates.
     *
     * @return the number of sessions that were added or updated.
     */
    suspend fun import(context: Context, source: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(source)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            } ?: throw IllegalStateException("Could not open the file for reading")
            val sessions = fromJson(text)
            if (sessions.isEmpty()) throw IllegalArgumentException("The file contains no sessions")
            RecapRepository(context).use { it.saveSessions(sessions) }
            sessions.size
        }
    }

    /**
     * The JSON representation of the given sessions.
     */
    fun toJson(sessions: List<RecapSession>): String {
        val array = JSONArray()
        for (session in sessions) {
            array.put(
                JSONObject().apply {
                    put(SESSION_UUID, session.uuid)
                    put(SESSION_MEDIA_ID, session.mediaId ?: JSONObject.NULL)
                    put(SESSION_PATH, session.path ?: JSONObject.NULL)
                    put(SESSION_TITLE, session.title)
                    put(SESSION_ARTIST, session.artist)
                    put(SESSION_ALBUM, session.album)
                    put(SESSION_GENRE, session.genre)
                    put(SESSION_STARTED_AT, session.startedAt)
                    put(SESSION_ENDED_AT, session.endedAt)
                    put(SESSION_MS_PLAYED, session.msPlayed)
                    put(SESSION_DURATION_MS, session.durationMs ?: JSONObject.NULL)
                    put(SESSION_COMPLETED, session.completed)
                }
            )
        }
        return JSONObject().apply {
            put(KEY_VERSION, FORMAT_VERSION)
            put(KEY_EXPORTED_AT, System.currentTimeMillis())
            put(KEY_SESSIONS, array)
        }.toString(2)
    }

    /**
     * Parses the JSON representation of sessions. Unknown or broken entries are skipped
     * instead of failing the whole import.
     */
    fun fromJson(text: String): List<RecapSession> {
        val root = JSONObject(text)
        val array = root.optJSONArray(KEY_SESSIONS) ?: JSONArray()
        val result = ArrayList<RecapSession>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val uuid = item.optString(SESSION_UUID).takeIf { it.isNotBlank() } ?: continue
            result.add(
                RecapSession(
                    uuid = uuid,
                    mediaId = item.optStringOrNull(SESSION_MEDIA_ID),
                    path = item.optStringOrNull(SESSION_PATH),
                    title = item.optString(SESSION_TITLE),
                    artist = item.optString(SESSION_ARTIST),
                    album = item.optString(SESSION_ALBUM),
                    genre = item.optString(SESSION_GENRE),
                    startedAt = item.optLong(SESSION_STARTED_AT),
                    endedAt = item.optLong(SESSION_ENDED_AT),
                    msPlayed = item.optLong(SESSION_MS_PLAYED),
                    durationMs = if (item.isNull(SESSION_DURATION_MS)) null
                    else item.optLong(SESSION_DURATION_MS),
                    completed = item.optBoolean(SESSION_COMPLETED),
                )
            )
        }
        return result
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key)
        return value.takeIf { it.isNotEmpty() }
    }
}

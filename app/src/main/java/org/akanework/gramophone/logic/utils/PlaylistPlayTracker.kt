/*
 *     Copyright (C) 2027 The Gramophone authors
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

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.edit

object PlaylistPlayTracker {
    private const val PREFERENCES_NAME = "PlaylistPlayStats"
    private const val PLAY_COUNT_PREFIX = "play_count:"
    private const val LAST_PLAYED_PREFIX = "last_played:"
    private val lock = Any()

    @Suppress("deprecation")
    fun mediaStoreUri(playlistId: Long?): Uri? =
        playlistId?.let {
            ContentUris.withAppendedId(MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI, it)
        }

    fun recordStarted(context: Context, playlistUri: Uri) {
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val identifier = playlistUri.toString()
        val playCountKey = PLAY_COUNT_PREFIX + identifier
        val lastPlayedKey = LAST_PLAYED_PREFIX + identifier
        synchronized(lock) {
            preferences.edit {
                putLong(playCountKey, preferences.getLong(playCountKey, 0L) + 1L)
                putLong(lastPlayedKey, System.currentTimeMillis())
            }
        }
    }

    fun getPlayCount(context: Context, playlistUri: Uri): Long =
        preferences(context).getLong(PLAY_COUNT_PREFIX + playlistUri.toString(), 0L)

    fun getLastPlayedTimestamp(context: Context, playlistUri: Uri): Long =
        preferences(context).getLong(LAST_PLAYED_PREFIX + playlistUri.toString(), 0L)

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
}

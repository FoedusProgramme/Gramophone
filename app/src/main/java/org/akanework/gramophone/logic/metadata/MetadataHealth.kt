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

import android.content.Context
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.akanework.gramophone.logic.allowDiskAccessInStrictMode
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.getFile
import org.akanework.gramophone.logic.getLongStrict
import org.akanework.gramophone.logic.getStringSetStrict
import org.akanework.gramophone.logic.toMediaStoreId
import uk.akane.libphonograph.items.addDate

/**
 * Reminds the user about songs that were added to the library without any metadata.
 *
 * The reminder is only shown when the listening recap is turned on. Without the recap the app
 * does not keep track of the songs that were added at all, so nothing is written down and
 * nothing is shown.
 */
object MetadataHealth {

    /**
     * The preference that the recap feature uses to remember whether the user opted in.
     * The reminder is only shown when the recap is enabled.
     */
    const val KEY_RECAP_ENABLED = "recap_enabled"

    /**
     * When the library was checked for new songs the last time. In seconds since the epoch.
     */
    const val KEY_LAST_CHECK = "metadata_health_last_check"

    /**
     * Whether the library was ever checked before. The very first check only remembers the
     * current state of the library, so that songs that were already there before the app was
     * installed are not reported.
     */
    const val KEY_CHECKED_BEFORE = "metadata_health_checked_before"

    /**
     * The media store ids of the songs that are known to be missing metadata.
     */
    const val KEY_PENDING_IDS = "metadata_health_pending_ids"

    /**
     * The media store timestamps have a resolution of one second, so the check overlaps a
     * little to make sure that songs that were added while the check was running are found.
     */
    private const val CHECK_OVERLAP_SECONDS = 2L

    private val _pending = MutableStateFlow<List<IncompleteSong>>(emptyList())

    /**
     * The songs that are currently known to be missing metadata.
     */
    val pending: StateFlow<List<IncompleteSong>> = _pending.asStateFlow()

    /**
     * A song that does not have any metadata.
     */
    data class IncompleteSong(
        val id: Long,
        val mediaId: String,
        val title: String,
        val path: String?,
    )

    fun prefs(context: Context) =
        allowDiskAccessInStrictMode {
            PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        }

    /**
     * Whether the app may keep track of the songs that are missing metadata.
     */
    fun isTrackingEnabled(context: Context): Boolean =
        prefs(context).getBooleanStrict(KEY_RECAP_ENABLED, false)

    /**
     * Looks for songs that were added since the last check and that have no metadata at all.
     *
     * Songs that were reported before stay in the list until they are fixed or the reminder
     * is dismissed.
     *
     * Must be called on the main thread, because it reads and writes preferences.
     */
    fun scan(context: Context, songs: List<MediaItem>): List<IncompleteSong> {
        if (!isTrackingEnabled(context)) {
            // Nothing is tracked when the recap is off.
            clear(context)
            return emptyList()
        }
        val prefs = prefs(context)
        val now = System.currentTimeMillis() / 1000
        val checkedBefore = prefs.getBooleanStrict(KEY_CHECKED_BEFORE, false)
        val lastCheck = prefs.getLongStrict(KEY_LAST_CHECK, 0L)
        val known = prefs.getStringSetStrict(KEY_PENDING_IDS, null).orEmpty()
        val result = LinkedHashMap<Long, IncompleteSong>()
        // Keep the songs that were reported before and that are still incomplete.
        for (song in songs) {
            val id = song.mediaId.toMediaStoreId() ?: continue
            if (id.toString() !in known) continue
            if (isIncomplete(song)) result[id] = describe(song, id)
        }
        // The newest timestamp that was seen in this run. Remembering it makes sure that a
        // song that was dismissed is not reported again by the next run.
        var lastSeen = now - CHECK_OVERLAP_SECONDS
        if (checkedBefore) {
            // Add the songs that were added since the last check.
            for (song in songs) {
                val addedAt = song.mediaMetadata.addDate ?: continue
                if (addedAt <= lastCheck) continue
                if (addedAt > lastSeen) lastSeen = addedAt
                val id = song.mediaId.toMediaStoreId() ?: continue
                if (!isIncomplete(song)) continue
                result[id] = describe(song, id)
            }
        }
        val newIds = result.keys.mapTo(HashSet()) { it.toString() }
        if (!checkedBefore || newIds != known || lastCheck != lastSeen) {
            prefs.edit {
                putBoolean(KEY_CHECKED_BEFORE, true)
                putLong(KEY_LAST_CHECK, lastSeen)
                putStringSet(KEY_PENDING_IDS, newIds)
            }
        }
        val list = result.values.toList()
        _pending.value = list
        return list
    }

    /**
     * Hides the reminder. It comes back when new songs with missing metadata are found.
     */
    fun dismiss(context: Context) {
        prefs(context).edit {
            putStringSet(KEY_PENDING_IDS, emptySet())
        }
        _pending.value = emptyList()
    }

    /**
     * Forgets everything that was tracked. This is used when the recap is turned off, because
     * nothing may be tracked while it is off.
     */
    fun clear(context: Context) {
        if (_pending.value.isEmpty() &&
            prefs(context).getStringSetStrict(KEY_PENDING_IDS, null).isNullOrEmpty()
        ) return
        prefs(context).edit {
            putStringSet(KEY_PENDING_IDS, emptySet())
        }
        _pending.value = emptyList()
    }

    /**
     * Whether the song has no metadata that is worth showing.
     *
     * A song without an artist and without an album does not have any tags that the app
     * could show, so the user probably wants to fill them in.
     */
    fun isIncomplete(song: MediaItem): Boolean {
        val metadata = song.mediaMetadata
        val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() && !it.isUnknown() }
        val album = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() && !it.isUnknown() }
        return artist == null && album == null
    }

    private fun describe(song: MediaItem, id: Long) = IncompleteSong(
        id = id,
        mediaId = song.mediaId,
        title = song.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
            ?: song.getFile()?.name.orEmpty(),
        path = song.getFile()?.path,
    )

    private fun String.isUnknown(): Boolean =
        equals(MediaStore.UNKNOWN_STRING, ignoreCase = true) ||
                equals("unknown", ignoreCase = true)
}

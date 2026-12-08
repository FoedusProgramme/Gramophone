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

import java.util.Calendar

/**
 * One listening session: a single play of a single song.
 *
 * The metadata is stored as a snapshot so that the recap still makes sense on a new device
 * (or after the file was deleted), but the UI always prefers the metadata that is currently
 * in the library, so tag edits are reflected in the recap immediately.
 */
data class RecapSession(
    val uuid: String,
    val mediaId: String?,
    val path: String?,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val startedAt: Long,
    val endedAt: Long,
    val msPlayed: Long,
    val durationMs: Long?,
    val completed: Boolean,
) {
    /**
     * A session counts as a play when it was played to the end, or when at least 30 seconds
     * were listened to and at least half of the song was played.
     */
    fun countsAsPlay(): Boolean {
        // A song that reached its end was clearly played, even if it is shorter than the
        // minimum below.
        if (completed) return true
        if (msPlayed < MIN_PLAY_MS) return false
        val duration = durationMs ?: return false
        if (duration <= 0) return false
        return msPlayed >= duration / 2
    }

    companion object {
        const val MIN_PLAY_MS = 30_000L
    }
}

/**
 * The time ranges the recap can be shown for.
 */
enum class RecapPeriod {
    MONTH, QUARTER, YEAR, ALL_TIME;

    /**
     * Returns the bounds (start inclusive, end exclusive) of the period that contains [now],
     * or null for [ALL_TIME].
     */
    fun bounds(now: Long): LongRange? {
        if (this == ALL_TIME) return null
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val months: Int
        when (this) {
            MONTH -> months = 1
            QUARTER -> {
                calendar.set(Calendar.MONTH, calendar.get(Calendar.MONTH) / 3 * 3)
                months = 3
            }

            YEAR -> {
                calendar.set(Calendar.MONTH, Calendar.JANUARY)
                months = 12
            }

            ALL_TIME -> return null
        }
        val start = calendar.timeInMillis
        calendar.add(Calendar.MONTH, months)
        val end = calendar.timeInMillis
        return start until end
    }

    companion object {
        val DEFAULT = MONTH
    }
}

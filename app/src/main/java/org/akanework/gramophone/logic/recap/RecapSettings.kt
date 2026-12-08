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
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.getLongStrict

/**
 * Everything about the privacy of the listening history.
 */
object RecapSettings {

    /** Whether the user opted in to the recap. */
    const val KEY_ENABLED = "recap_enabled"

    /** Whether the user has already been asked whether they want the recap. */
    const val KEY_PROMPT_SEEN = "recap_prompt_seen"

    /** Whether the recap should be sent as a notification. */
    const val KEY_NOTIFICATIONS = "recap_notifications"

    /** When the user turned the recap off. The data is deleted 7 days later. */
    const val KEY_DISABLED_AT = "recap_disabled_at"

    /** How long the data is kept after the recap was turned off. */
    const val GRACE_PERIOD_MS = 7L * 24 * 60 * 60 * 1000

    fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBooleanStrict(KEY_ENABLED, false)

    /**
     * Whether the recap should be sent as a notification on the 28th of every month and at the
     * end of December.
     */
    fun areNotificationsEnabled(context: Context): Boolean =
        prefs(context).getBooleanStrict(KEY_NOTIFICATIONS, true)

    /**
     * Turns the notifications on or off. When they are turned off, the scheduled alarms are
     * removed, and when they are turned on, they are scheduled again.
     */
    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_NOTIFICATIONS, enabled) }
        updateNotifications(context)
    }

    /**
     * Schedules or removes the notifications, depending on the settings.
     */
    fun updateNotifications(context: Context) {
        if (isEnabled(context) && areNotificationsEnabled(context)) {
            RecapScheduler.schedule(context)
        } else {
            RecapScheduler.cancel(context)
        }
    }

    /**
     * Turns the recap on or off. When it is turned off, the data is kept for 7 days so that
     * the user can change their mind. When it is turned on again, the old data is used again.
     */
    fun setEnabled(context: Context, enabled: Boolean) {
        val prefs = prefs(context)
        prefs.edit { putBoolean(KEY_ENABLED, enabled) }
        onEnabledChanged(context, enabled)
        updateNotifications(context)
    }

    /**
     * Called when the enabled preference was changed by the settings screen.
     *
     * The preference itself is persisted by the preference framework, so only the grace
     * period has to be handled here.
     */
    fun onEnabledChanged(context: Context, enabled: Boolean) {
        val prefs = prefs(context)
        if (enabled) {
            if (prefs.getLongStrict(KEY_DISABLED_AT, 0L) != 0L) {
                prefs.edit { putLong(KEY_DISABLED_AT, 0L) }
            }
        } else if (prefs.getLongStrict(KEY_DISABLED_AT, 0L) <= 0L) {
            // Keep the original timestamp, so that turning the recap off and on again
            // does not extend the grace period.
            prefs.edit { putLong(KEY_DISABLED_AT, System.currentTimeMillis()) }
        }
    }

    fun hasSeenPrompt(context: Context): Boolean =
        prefs(context).getBooleanStrict(KEY_PROMPT_SEEN, false)

    fun markPromptSeen(context: Context) {
        prefs(context).edit { putBoolean(KEY_PROMPT_SEEN, true) }
    }

    /**
     * Returns true when the data has to be deleted because the user kept the recap disabled
     * for longer than the grace period.
     */
    fun shouldPurge(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = prefs(context)
        if (prefs.getBooleanStrict(KEY_ENABLED, false)) return false
        val disabledAt = prefs.getLongStrict(KEY_DISABLED_AT, 0L)
        if (disabledAt <= 0L) return false
        return now - disabledAt >= GRACE_PERIOD_MS
    }

    /**
     * Deletes the listening history if the grace period has passed. Must be called when the
     * app starts.
     */
    fun purgeIfExpired(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (!shouldPurge(context, now)) return false
        RecapRepository(context).use { it.deleteAll() }
        prefs(context).edit { putLong(KEY_DISABLED_AT, 0L) }
        return true
    }

    /**
     * Deletes the listening history right away.
     */
    fun deleteData(context: Context) {
        RecapRepository(context).use { it.deleteAll() }
        prefs(context).edit { putLong(KEY_DISABLED_AT, 0L) }
    }
}

/**
 * The "hide mode" (private listening) is deliberately not persisted: it is reset whenever the
 * app process is restarted, so it can never silently record anything.
 */
object RecapPrivacy {
    @Volatile
    var hideMode: Boolean = false
        private set

    fun setHideMode(enabled: Boolean) {
        hideMode = enabled
    }

    fun toggle(): Boolean {
        hideMode = !hideMode
        return hideMode
    }

    /**
     * Called when the app starts, to make sure the hide mode is never left over from a
     * previous session.
     */
    fun reset() {
        hideMode = false
    }
}

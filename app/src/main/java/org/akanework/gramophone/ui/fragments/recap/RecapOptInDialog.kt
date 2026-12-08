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

package org.akanework.gramophone.ui.fragments.recap

import android.app.Activity
import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.hasNotificationPermission
import org.akanework.gramophone.logic.recap.RecapSettings
import org.akanework.gramophone.logic.supportsNotificationPermission

/**
 * Asks the user once whether they want the listening recap.
 *
 * The dialog is only shown once ever: after the user answered it, it is never shown again,
 * not even after an update. The user can change their mind in the settings at any time.
 */
object RecapOptInDialog {

    /**
     * Shows the dialog if the user has not been asked yet.
     *
     * @return true when the dialog was shown.
     */
    fun showIfNeeded(context: Context): Boolean {
        if (RecapSettings.hasSeenPrompt(context)) return false
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.recap_opt_in_title)
            .setMessage(R.string.recap_opt_in_message)
            .setPositiveButton(R.string.recap_opt_in_yes) { _, _ ->
                // Only remember the answer, so that a dialog that was dismissed by a
                // configuration change is shown again instead of being lost.
                RecapSettings.markPromptSeen(context)
                RecapSettings.setEnabled(context, true)
                // The notification permission can be asked right away, because the user
                // just agreed to the recap.
                (context as? Activity)?.let { showNotificationPermissionDialogIfNeeded(it) }
            }
            .setNegativeButton(R.string.recap_opt_in_no) { _, _ ->
                RecapSettings.markPromptSeen(context)
                RecapSettings.setEnabled(context, false)
            }
            .setCancelable(false)
            .show()
        return true
    }

    /**
     * Asks the user whether the recap may be sent as a notification.
     *
     * This is only asked when the user turned the recap on and the system permission is
     * missing. On older systems the permission is not needed at all.
     *
     * @return true when the dialog was shown.
     */
    fun showNotificationPermissionDialogIfNeeded(activity: Activity): Boolean {
        if (!supportsNotificationPermission()) return false
        if (activity.hasNotificationPermission()) return false
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.recap_notification_permission_title)
            .setMessage(R.string.recap_notification_permission_message)
            .setPositiveButton(R.string.recap_notification_permission_yes) { _, _ ->
                activity.requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    REQUEST_CODE_POST_NOTIFICATIONS
                )
            }
            .setNegativeButton(R.string.recap_notification_permission_no) { _, _ -> }
            .setCancelable(false)
            .show()
        return true
    }

    /**
     * The request code of the notification permission request.
     */
    const val REQUEST_CODE_POST_NOTIFICATIONS = 101
}

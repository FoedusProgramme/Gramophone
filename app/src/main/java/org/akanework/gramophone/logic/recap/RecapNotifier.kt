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

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.hasNotificationPermission
import org.akanework.gramophone.logic.supportsNotificationPermission
import org.akanework.gramophone.ui.fragments.recap.RecapActivity
/**
 * Shows the recap as a notification.
 *
 * A notification is sent on the 28th of every month with the recap of that month, and at the
 * end of December with the recap of the whole year.
 */
object RecapNotifier {

    /**
     * The channel that the recap notifications are shown in.
     */
    const val CHANNEL_ID = "gramophone_recap"

    /**
     * The id of the notification that is shown.
     */
    private const val NOTIFICATION_ID = 4281

    /**
     * Creates the notification channel. Has to be called before a notification is shown.
     */
    fun createChannel(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .apply {
                    setName(context.getString(R.string.recap))
                    setDescription(context.getString(R.string.recap_notification_channel_description))
                    setShowBadge(true)
                }
                .build()
        )
    }

    /**
     * Shows the recap of [period] as a notification.
     *
     * Nothing is shown when the recap is turned off, when the notification permission is
     * missing, or when there is nothing to show.
     */
    fun show(context: Context, period: RecapPeriod, summary: RecapSummary) {
        if (!RecapSettings.isEnabled(context)) return
        if (supportsNotificationPermission() && !context.hasNotificationPermission()) return
        if (summary.totalMs <= 0L) return
        createChannel(context)
        val nm = NotificationManagerCompat.from(context)
        @Suppress("MissingPermission") // the permission is checked above
        nm.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .apply {
                    setSmallIcon(R.drawable.ic_article)
                    setContentTitle(
                        context.getString(
                            when (period) {
                                RecapPeriod.MONTH -> R.string.recap_notification_month_title
                                RecapPeriod.YEAR -> R.string.recap_notification_year_title
                                else -> R.string.recap_notification_title
                            }
                        )
                    )
                    setContentText(summary.notificationText(context))
                    setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText(summary.notificationText(context))
                    )
                    setContentIntent(summary.contentIntent(context, period))
                    setAutoCancel(true)
                    setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    setOnlyAlertOnce(false)
                }
                .build()
        )
    }

    /**
     * The text that is shown in the notification.
     */
    private fun RecapSummary.notificationText(context: Context): String {
        val parts = ArrayList<String>(4)
        parts.add(
            context.getString(
                R.string.recap_notification_hours,
                formatHours(context, totalHours)
            )
        )
        parts.add(context.getString(R.string.recap_total_plays, totalPlays))
        topSongs.firstOrNull()?.let {
            parts.add(
                context.getString(
                    R.string.recap_notification_top_song,
                    it.title.ifBlank { context.getString(R.string.recap_unknown_title) },
                    it.artist.ifBlank { context.getString(R.string.recap_unknown_artist) }
                )
            )
        }
        topArtists.firstOrNull()?.let {
            parts.add(
                context.getString(
                    R.string.recap_notification_top_artist,
                    it.name.ifBlank { context.getString(R.string.recap_unknown_artist) }
                )
            )
        }
        return parts.joinToString(" • ")
    }

    /**
     * The intent that opens the recap screen with the right period when the notification is
     * tapped.
     */
    private fun RecapSummary.contentIntent(context: Context, period: RecapPeriod): PendingIntent {
        val intent = Intent(context, RecapActivity::class.java)
            .putExtra(RecapActivity.EXTRA_PERIOD, period.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            period.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

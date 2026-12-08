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

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.akanework.gramophone.logic.recap.RecapAlarmReceiver.Companion.ACTION_SHOW_MONTHLY
import org.akanework.gramophone.logic.recap.RecapAlarmReceiver.Companion.ACTION_SHOW_YEARLY
import java.util.Calendar

/**
 * Schedules the notifications that show the recap.
 *
 * A monthly recap is shown on the 28th of every month, and a yearly recap is shown at the
 * end of December, when the year is (almost) complete.
 *
 * The alarms are only exact when the system allows it. Otherwise an inexact alarm is used,
 * which is still delivered, only possibly a bit later.
 */
object RecapScheduler {

    /**
     * The day of the month the monthly recap is shown on.
     */
    const val MONTHLY_DAY = 28

    /**
     * The hour of the day the notifications are shown at.
     */
    const val NOTIFICATION_HOUR = 20

    /**
     * The day of December the yearly recap is shown on.
     */
    const val YEARLY_DAY = 31

    private const val REQUEST_MONTHLY = 4282
    private const val REQUEST_YEARLY = 4283

    /**
     * Schedules the next notifications. Does nothing when the recap is turned off.
     */
    fun schedule(context: Context) {
        if (!RecapSettings.isEnabled(context)) {
            cancel(context)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        setAlarm(
            alarmManager,
            context,
            REQUEST_MONTHLY,
            ACTION_SHOW_MONTHLY,
            nextMonthlyTrigger()
        )
        setAlarm(
            alarmManager,
            context,
            REQUEST_YEARLY,
            ACTION_SHOW_YEARLY,
            nextYearlyTrigger()
        )
    }

    /**
     * Removes the scheduled notifications.
     */
    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        alarmManager.cancel(pendingIntent(context, REQUEST_MONTHLY, ACTION_SHOW_MONTHLY))
        alarmManager.cancel(pendingIntent(context, REQUEST_YEARLY, ACTION_SHOW_YEARLY))
    }

    /**
     * The next moment the monthly recap should be shown.
     */
    fun nextMonthlyTrigger(now: Long = System.currentTimeMillis()): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, MONTHLY_DAY)
            set(Calendar.HOUR_OF_DAY, NOTIFICATION_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now) {
            calendar.add(Calendar.MONTH, 1)
        }
        return calendar.timeInMillis
    }

    /**
     * The next moment the yearly recap should be shown.
     */
    fun nextYearlyTrigger(now: Long = System.currentTimeMillis()): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, YEARLY_DAY)
            set(Calendar.HOUR_OF_DAY, NOTIFICATION_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now) {
            calendar.set(Calendar.YEAR, calendar.get(Calendar.YEAR) + 1)
        }
        return calendar.timeInMillis
    }

    private fun setAlarm(
        alarmManager: AlarmManager,
        context: Context,
        requestCode: Int,
        action: String,
        triggerAt: Long,
    ) {
        val intent = pendingIntent(context, requestCode, action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                intent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                intent
            )
        }
    }

    private fun pendingIntent(context: Context, requestCode: Int, action: String): PendingIntent {
        val intent = Intent(context, RecapAlarmReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

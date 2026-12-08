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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.akanework.gramophone.logic.gramophoneApplication

/**
 * Shows the recap as a notification when the scheduled alarm goes off.
 */
class RecapAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val period = when (intent.action) {
            ACTION_SHOW_YEARLY -> RecapPeriod.YEAR
            else -> RecapPeriod.MONTH
        }
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (RecapSettings.isEnabled(appContext)) {
                    val idMap = runCatching {
                        appContext.gramophoneApplication.reader.idMapFlow.first()
                    }.getOrDefault(emptyMap())
                    val pathMap = runCatching {
                        appContext.gramophoneApplication.reader.pathMapFlow.first()
                    }.getOrDefault(emptyMap())
                    val sessions = RecapRepository(appContext).use {
                        it.getSessions(period.bounds(System.currentTimeMillis()))
                    }
                    val summary = RecapRepository.aggregate(
                        sessions,
                        RecapRepository.libraryResolver(idMap, pathMap)
                    )
                    RecapNotifier.show(appContext, period, summary)
                }
            } catch (_: Exception) {
                // Never crash because of a notification.
            } finally {
                // Schedule the next notification.
                RecapScheduler.schedule(appContext)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SHOW_MONTHLY = "org.akanework.gramophone.recap.action.SHOW_MONTHLY"
        const val ACTION_SHOW_YEARLY = "org.akanework.gramophone.recap.action.SHOW_YEARLY"
    }
}

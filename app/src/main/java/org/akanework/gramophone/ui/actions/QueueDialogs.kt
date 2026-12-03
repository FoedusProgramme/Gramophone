/*
 *     Copyright (C) 2026 The Gramophone authors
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

package org.akanework.gramophone.ui.actions

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.defaultPrefs
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.getInactiveQueues
import org.akanework.gramophone.logic.getQueueForUi
import org.akanework.gramophone.logic.setMediaItemsSeamlessly
import org.akanework.gramophone.ui.components.compose.AppDialog
import uk.akane.libphonograph.manipulator.PlaylistSerializer.Entry
import kotlin.time.Duration.Companion.milliseconds

/** The playlist create, rename and add-to-playlist dialogs. */
object QueueDialogs {
    fun addToQueue(env: AppActionEnv, item: MediaItem) = addToQueue(env, listOf(item), false, false)

    /**
     * Asks which queue [items] goes to, or a name for a new one. Shows a progress dialog if the
     * playlists take more than 300 ms to load.
     */
    // TODO: threading is messed up?
    fun addToQueue(env: AppActionEnv, items: List<MediaItem>, playNext: Boolean = false, bypassDialog: Boolean = false) {
        val songs = items.mapNotNull { Entry.ofMediaItem(it) }
        if (songs.isEmpty()) {
            Toast.makeText(
                env.context,
                env.getString(R.string.edit_playlist_failed, "song(s) is empty"),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        // On the screen's scope: the chooser goes to this activity's dialogs, so it is dropped
        // with the screen rather than shown on a dead one.
        env.scope.launch(Dispatchers.Main) {
            if (bypassDialog || !env.context.defaultPrefs.getBooleanStrict("mq_enable", false)) {
                if (playNext) {
                    val mediaController = env.player ?: return@launch
                    mediaController.addMediaItems(mediaController.currentMediaItemIndex + 1, items)
                } else {
                    env.player?.addMediaItems(items)
                }
                return@launch
            }
            val job = async(start = CoroutineStart.UNDISPATCHED) {
                (env.player!!.getInactiveQueues() + env.player!!.getQueueForUi()?.second)
                    .filterNotNull()
            }
            val maybeValue = withTimeoutOrNull(300.milliseconds) {
                job.await()
            }
            val queues = maybeValue ?: run {
                launch(Dispatchers.Main) {
                    withContext(NonCancellable) {
                        val progress = AppDialog.Progress(env.getString(R.string.loading_wait))
                        env.dialogs.show(progress)
                        job.invokeOnCompletion {
                            launch(Dispatchers.Main, start = CoroutineStart.ATOMIC) {
                                withContext(NonCancellable) {
                                    env.dialogs.dismissIf(progress)
                                }
                            }
                        }
                    }
                }
                job.await()
            }
            launch(Dispatchers.Main) {
                val names = queues.map { mq ->
                    if (queues.any { it.id != mq.id && it.title == mq.title }) {
                        "${mq.title} (${mq.id})"
                    } else {
                        mq.title
                    }
                } + env.getString(R.string.create_queue)

                env.dialogs.show(
                    AppDialog.Choice(
                        title = env.getString(if (playNext) R.string.play_next else R.string.add_to_queue),
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        items = if (playNext) names.dropLast(1) else names,
                    ) { chosen ->
                        if (queues.size == chosen) {
                            queueNameDialog(
                                env, R.string.create_queue, ""
                            ) { name ->
                                env.player!!.setMediaItemsSeamlessly(items, 0, name)
                            }
                            return@Choice
                        }
                        val mq = queues[chosen]
                        env.player!!.setMediaItemsSeamlessly(mq.queue + items, mq.startIndex, mq.title)
                    })
            }
        }
    }

    fun queueNameDialog(
        env: AppActionEnv,
        title: Int,
        initialValue: String,
        then: (String) -> Unit
    ) {
        env.dialogs.show(
            AppDialog.TextInput(
                title = env.getString(title),
                initial = initialValue,
                hint = env.getString(R.string.queue_name),
                validate = { name ->
                    val hasForbidden = name.any { it in "/\\:*?\"<>|" || it.code <= 0x1F || it.code == 0x7F }
                    when {
                        hasForbidden -> env.getString(R.string.forbidden_symbol_error)
                        name.isBlank() -> null

                        else -> null
                    }
                },
                onConfirm = { name -> then(name) },
            )
        )
    }
}

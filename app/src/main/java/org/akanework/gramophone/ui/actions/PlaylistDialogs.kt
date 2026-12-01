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

package org.akanework.gramophone.ui.actions

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.components.compose.AppDialog
import uk.akane.libphonograph.dynamicitem.Favorite
import uk.akane.libphonograph.items.Playlist
import uk.akane.libphonograph.manipulator.ItemManipulator
import uk.akane.libphonograph.manipulator.PlaylistSerializer.Entry
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/** The playlist create, rename and add-to-playlist dialogs. */
object PlaylistDialogs {
    fun create(env: AppActionEnv) {
        playlistNameDialog(env, R.string.create_playlist, "",
            { ItemManipulator.getDefaultPlaylistFile(it) }) { path ->
            env.writes.createPlaylist(path)
        }
    }

    fun rename(env: AppActionEnv, item: Playlist) {
        val id = item.id
        if (id == null) {
            Toast.makeText(
                env.context, env.getString(R.string.rename_failed_playlist, "$item"),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        playlistNameDialog(
            env,
            R.string.rename_playlist,
            item.title ?: "",
            { name ->
                item.path!!.resolveSibling(
                    if (item.path.extension != "") "$name.${item.path.extension}" else name
                )
            }
        ) { path ->
            env.writes.renamePlaylist(id, path)
        }
    }


    fun addToPlaylist(env: AppActionEnv, item: MediaItem) = addToPlaylist(env, listOf(item))

    /**
     * Asks which playlist [item] goes to, or a name for a new one. Shows a progress dialog if the
     * playlists take more than 300 ms to load.
     */
    fun addToPlaylist(env: AppActionEnv, items: List<MediaItem>) {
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
        env.scope.launch(Dispatchers.Default) {
            val job = async(start = CoroutineStart.UNDISPATCHED) {
                env.reader.playlistListFlow.first().filter { it.title != null }
            }
            val maybeValue = withTimeoutOrNull(300.milliseconds) {
                job.await()
            }
            val playlists = maybeValue ?: run {
                launch(Dispatchers.Main) {
                    withContext(NonCancellable) {
                        val progress = AppDialog.Progress(env.getString(R.string.loading_playlists))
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
                val names = playlists.map {
                    if (it is Favorite) env.getString(R.string.playlist_favourite) else
                        it.title ?: it.path?.absolutePath ?: it.id.toString()
                } + env.getString(R.string.create_playlist)
                env.dialogs.show(
                    AppDialog.Choice(
                        title = env.getString(R.string.add_to_playlist),
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        items = names,
                    ) { chosen ->
                        if (playlists.size == chosen) {
                            playlistNameDialog(
                                env, R.string.create_playlist, "",
                                { ItemManipulator.getDefaultPlaylistFile(it) }) { file ->
                                env.writes.addToNewPlaylist(file, songs)
                            }
                            return@Choice
                        }
                        env.writes.addToPlaylist(playlists[chosen].id!!, songs)
                    })
            }
        }
    }

    fun playlistNameDialog(
        env: AppActionEnv,
        title: Int,
        initialValue: String,
        nameToFile: (String) -> File,
        then: (File) -> Unit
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
                        withContext(Dispatchers.IO) { nameToFile(name).exists() } ->
                            env.getString(R.string.another_with_name)

                        else -> null
                    }
                },
                onConfirm = { name -> then(nameToFile(name)) },
            )
        )
    }
}

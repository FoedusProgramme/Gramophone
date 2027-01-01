/*
 *     Copyright (C) 2024 Akane Foundation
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

package org.akanework.gramophone.ui.fragments

import android.net.Uri
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.appbar.MaterialToolbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted.Companion.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.logic.utils.PlaylistPlayTracker
import org.akanework.gramophone.logic.utils.flows.PauseManagingSharedFlow.Companion.sharePauseableIn
import org.akanework.gramophone.logic.utils.flows.provideReplayCacheInvalidationManager
import org.akanework.gramophone.ui.adapters.SongAdapter
import org.akanework.gramophone.ui.adapters.Sorter
import uk.akane.libphonograph.dynamicitem.Favorite
import uk.akane.libphonograph.dynamicitem.RecentlyAdded
import uk.akane.libphonograph.items.Playlist

/**
 * GeneralSubFragment:
 *   Inherited from [BaseFragment]. Sub fragment of all
 * possible item types. TODO: Artist / AlbumArtist
 *
 * @see BaseFragment
 * @author AkaneTan, nift4
 */
class GeneralSubFragment : BaseFragment(true) {
    companion object {
        private const val TAG = "GeneralSubFragment"
    }

    private var playlistUriForStats: Flow<Uri?>? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {

        lateinit var itemList: Flow<List<MediaItem>?>
        var playlistUri: Flow<Uri?>? = null

        val rootView = inflater.inflate(R.layout.fragment_general_sub, container, false)
        val topAppBar = rootView.findViewById<MaterialToolbar>(R.id.topAppBar)
        val collapsingToolbarLayout =
            rootView.findViewById<CollapsingToolbarLayout>(R.id.collapsingtoolbar)
        val recyclerView = rootView.findViewById<MyRecyclerView>(R.id.recyclerview)
        val appBarLayout = rootView.findViewById<AppBarLayout>(R.id.appbarlayout)
        appBarLayout.enableEdgeToEdgePaddingListener()

        val bundle = requireArguments()
        val itemType = bundle.getInt("Item")
        val id = bundle.getString("Id")?.toLong()

        val title: Flow<String>
        var rawOrderExposed: Sorter.Type? = null

        when (itemType) {
            R.id.album -> {
                val item = mainActivity.reader.albumListFlow.map { it.find { it.id == id } }
                title = item.map { it?.title ?: requireContext().getString(R.string.unknown_album) }
                itemList = item.map { it?.songList }
                rawOrderExposed = Sorter.Type.ByAlbumTitleAscending
            }

            /*R.id.artist -> {
                val item = libraryViewModel.artistItemList.value!![position]
                title = item.title ?: requireContext().getString(R.string.unknown_artist)
                itemList = item.songList
            } TODO */

            R.id.genre -> {
                // Genres
                val item = mainActivity.reader.genreListFlow.map { it.find { it.id == id } }
                title = item.map { it?.title ?: requireContext().getString(R.string.unknown_genre) }
                itemList = item.map { it?.songList }
            }

            R.id.date -> {
                // Dates
                val item = mainActivity.reader.dateListFlow.map { it.find { it.id == id } }
                title = item.map { it?.title ?: requireContext().getString(R.string.unknown_year) }
                itemList = item.map { it?.songList }
            }

            /*R.id.album_artist -> {
                // Album artists
                val item = libraryViewModel.albumArtistItemList.value!![position]
                title = item.title ?: requireContext().getString(R.string.unknown_artist)
                itemList = item.songList
            } TODO */

            R.id.playlist -> {
                // Playlists
                val clazz = arguments?.getString("Class") ?: "null"
                val item = mainActivity.reader.playlistListFlow.map {
                    it.find { if (id != null) it.id == id else it.javaClass.name == clazz }
                }
                    .provideReplayCacheInvalidationManager()
                    .sharePauseableIn(
                        CoroutineScope(Dispatchers.Default),
                        WhileSubscribed(),
                        replay = 1
                    )
                title = item.map {
                    if (it is RecentlyAdded) {
                        requireContext().getString(R.string.recently_added)
                    } else if (it is Favorite) {
                        requireContext().getString(R.string.playlist_favourite)
                    } else {
                        it?.title ?: (requireContext().getString(R.string.unknown_playlist)
                                + if (it != null) " (${it.id} - ${it.path})" else "")
                    }
                }
                itemList = item.map { it?.songList }
                playlistUri = item.map { PlaylistPlayTracker.mediaStoreUri(it?.id) }
                rawOrderExposed = Sorter.Type.NaturalOrder
                if (clazz == Playlist::class.java.name) {
                    topAppBar.inflateMenu(R.menu.playlist_subfragment_menu)
                    topAppBar.setOnMenuItemClickListener {
                        when (it.itemId) {
                            R.id.edit -> {
                                mainActivity.startFragment(PlaylistEditFragment()) {
                                    putString("Id", id?.toString())
                                }
                                true
                            }

                            else -> false
                        }
                    }
                }
            }

            else -> throw IllegalArgumentException()
        }

        val sharedTitle = title.sharePauseableIn(lifecycleScope + Dispatchers.Default,
            WhileSubscribed(), replay = 1)
        lifecycleScope.launch(Dispatchers.Default) {
            sharedTitle.collect {
                withContext(Dispatchers.Main) {
                    // Show title text.
                    collapsingToolbarLayout.title = it
                }
            }
        }

        val songAdapter =
            SongAdapter(
                this,
                sharedTitle,
                itemList,
                rawOrderExposed = rawOrderExposed,
                isSubFragment = itemType,
                playlistUri = playlistUri
            )
        playlistUriForStats = playlistUri

        recyclerView.enableEdgeToEdgePaddingListener()
        recyclerView.setAppBar(appBarLayout)
        recyclerView.adapter = songAdapter.concatAdapter

        // Build FastScroller.
        recyclerView.fastScroll(songAdapter, songAdapter.itemHeightHelper)

        topAppBar.setNavigationOnClickListener {
            requireActivity().supportFragmentManager.popBackStack()
        }

        return rootView
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val playlistUris = playlistUriForStats ?: return
        val statsView = view.findViewById<TextView>(R.id.playlistPlayStats)
        val collapsingToolbarLayout =
            view.findViewById<CollapsingToolbarLayout>(R.id.collapsingtoolbar)
        val context = requireContext()
        val titleMarginBottom = resources.getDimensionPixelSize(
            R.dimen.playlist_stats_expanded_title_margin_bottom
        )

        viewLifecycleOwner.lifecycleScope.launch {
            playlistUris.collectLatest { playlistUri ->
                if (playlistUri == null) {
                    statsView.visibility = View.GONE
                    collapsingToolbarLayout.setExpandedTitleMarginBottom(0)
                } else {
                    statsView.visibility = View.VISIBLE
                    collapsingToolbarLayout.setExpandedTitleMarginBottom(titleMarginBottom)
                    PlaylistPlayTracker.observeStats(context, playlistUri).collectLatest { stats ->
                        val lastPlayed = if (stats.lastPlayedTimestamp == 0L) {
                            context.getString(R.string.playlist_never_played)
                        } else {
                            DateUtils.formatDateTime(
                                context,
                                stats.lastPlayedTimestamp,
                                DateUtils.FORMAT_SHOW_DATE or
                                    DateUtils.FORMAT_SHOW_TIME or
                                    DateUtils.FORMAT_SHOW_YEAR
                            )
                        }
                        val playCount = context.resources.getQuantityString(
                            R.plurals.playlist_play_count,
                            stats.totalPlays.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                            stats.totalPlays
                        )
                        statsView.text = context.getString(
                            R.string.playlist_play_stats,
                            lastPlayed,
                            playCount
                        )
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        playlistUriForStats = null
        super.onDestroyView()
    }
}

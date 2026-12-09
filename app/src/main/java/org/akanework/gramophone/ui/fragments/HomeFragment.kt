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

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.error
import coil3.request.placeholder
import com.google.android.material.card.MaterialCardView
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.BlurView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import uk.akane.libphonograph.dynamicitem.RecentlyAdded

/**
 * Nova Music home landing page.
 *
 * The home feed is populated from the existing local media library.
 */
class HomeFragment : BaseFragment(null) {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val root = inflater.inflate(R.layout.fragment_home, container, false)
        root.enableEdgeToEdgePaddingListener()
        val pager = requireParentFragment() as ViewPagerFragment

        root.findViewById<View>(R.id.home_open_songs).setOnClickListener {
            pager.openLibraryTab(R.id.songs)
        }
        root.findViewById<View>(R.id.home_songs).setOnClickListener {
            pager.openLibraryTab(R.id.songs)
        }
        root.findViewById<View>(R.id.home_albums).setOnClickListener {
            pager.openLibraryTab(R.id.albums)
        }
        root.findViewById<View>(R.id.home_artists).setOnClickListener {
            pager.openLibraryTab(R.id.artists)
        }
        root.findViewById<View>(R.id.home_playlists).setOnClickListener {
            pager.openLibraryTab(R.id.playlists)
        }
        root.findViewById<View>(R.id.home_recent_see_all).setOnClickListener {
            pager.openLibraryTab(R.id.playlists)
        }
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val recentContainer = view.findViewById<LinearLayout>(R.id.home_recent_list)
        val emptyState = view.findViewById<TextView>(R.id.home_recent_empty)

        viewLifecycleOwner.lifecycleScope.launch {
            mainActivity.reader.playlistListFlow.collectLatest { playlists ->
                val recentSongs = playlists
                    .firstOrNull { it is RecentlyAdded }
                    ?.songList
                    .orEmpty()
                    .take(10)

                recentContainer.removeAllViews()
                emptyState.visibility = if (recentSongs.isEmpty()) View.VISIBLE else View.GONE
                recentContainer.visibility = if (recentSongs.isEmpty()) View.GONE else View.VISIBLE

                recentSongs.forEach { song ->
                    val card = layoutInflater.inflate(
                        R.layout.item_home_recent_song,
                        recentContainer,
                        false
                    ) as MaterialCardView
                    val artwork = card.findViewById<ImageView>(R.id.home_recent_artwork)
                    val blurTarget = card.findViewById<BlurTarget>(R.id.home_recent_blur_target)
                    val glassSurface = card.findViewById<BlurView>(R.id.home_recent_glass)
                    val density = resources.displayMetrics.density
                    glassSurface.background = GradientDrawable().apply {
                        cornerRadius = 14f * density
                        setColor(Color.TRANSPARENT)
                        setStroke(
                            (density).toInt().coerceAtLeast(1),
                            Color.argb(90, 255, 245, 240)
                        )
                    }
                    glassSurface.outlineProvider = ViewOutlineProvider.BACKGROUND
                    glassSurface.clipToOutline = true
                    glassSurface.setupWith(blurTarget).setBlurRadius(18f)

                    val title = card.findViewById<TextView>(R.id.home_recent_title)
                    val artist = card.findViewById<TextView>(R.id.home_recent_artist)

                    title.text = song.mediaMetadata.title?.toString()
                        ?: getString(R.string.unknown_song)
                    artist.text = song.mediaMetadata.artist?.toString()
                        ?: getString(R.string.unknown_artist)

                    val imageRequest = ImageRequest.Builder(requireContext())
                        .data(song.mediaMetadata.artworkUri)
                        .placeholder(R.drawable.ic_default_cover)
                        .error(R.drawable.ic_default_cover)
                        .target(artwork)
                        .build()
                    SingletonImageLoader.get(requireContext()).enqueue(imageRequest)

                    card.setOnClickListener {
                        playRecentlyAdded(recentSongs, song)
                    }
                    recentContainer.addView(card)
                }
            }
        }
    }

    private fun playRecentlyAdded(songs: List<MediaItem>, selectedSong: MediaItem) {
        val player = mainActivity.getPlayer() ?: return
        val startIndex = songs.indexOf(selectedSong).coerceAtLeast(0)
        player.setMediaItems(songs, startIndex, 0L)
        player.prepare()
        player.play()
    }
}

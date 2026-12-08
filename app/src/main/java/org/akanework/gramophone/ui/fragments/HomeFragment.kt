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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener

/**
 * Nova Music home landing page.
 *
 * The existing local media library and playback pipeline remain unchanged.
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
        return root
    }
}

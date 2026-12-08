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

package org.akanework.gramophone.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.metadata.MetadataHealth
import org.akanework.gramophone.ui.adapters.MetadataHealthAdapter

/**
 * Lists the songs that were added to the library without any metadata.
 *
 * Every row opens the metadata editor of the song, so that the user can fill in the missing
 * information right away.
 */
class MetadataHealthFragment : BaseFragment(false) {

    private lateinit var adapter: MetadataHealthAdapter
    private lateinit var emptyView: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        val rootView = inflater.inflate(R.layout.fragment_metadata_health, container, false)
        val topAppBar = rootView.findViewById<MaterialToolbar>(R.id.topAppBar)
        val recyclerView = rootView.findViewById<RecyclerView>(R.id.recyclerview)
        emptyView = rootView.findViewById(R.id.empty_view)

        rootView.findViewById<AppBarLayout>(R.id.appbarlayout).enableEdgeToEdgePaddingListener()
        recyclerView.enableEdgeToEdgePaddingListener()

        adapter = MetadataHealthAdapter { song ->
            mainActivity.startFragment(EditMetadataFragment()) {
                putString("Id", song.mediaId)
            }
        }
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = adapter

        topAppBar.setNavigationOnClickListener {
            requireActivity().supportFragmentManager.popBackStack()
        }

        return rootView
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        // The metadata editor is shown by hiding this fragment, so onResume is not called
        // when coming back from it.
        if (!hidden) refresh()
    }

    /**
     * Checks the library again, so that songs that were filled in meanwhile are not listed
     * anymore.
     */
    private fun refresh() {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val songs = mainActivity.reader.songListFlow.first()
            val list = MetadataHealth.scan(context, songs)
            adapter.submitList(list)
            emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }
}

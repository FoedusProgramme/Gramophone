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

package org.akanework.gramophone.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.metadata.MetadataHealth

/**
 * Lists the songs that were added to the library without any metadata.
 */
class MetadataHealthAdapter(
    private val onItemClick: (MetadataHealth.IncompleteSong) -> Unit,
) : RecyclerView.Adapter<MetadataHealthAdapter.ViewHolder>() {

    private val items = mutableListOf<MetadataHealth.IncompleteSong>()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView = view.findViewById(R.id.subtitle)
        val edit: ImageButton = view.findViewById(R.id.edit)
    }

    fun submitList(newItems: List<MetadataHealth.IncompleteSong>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.adapter_metadata_health_item, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.subtitle.text = item.path.orEmpty()
        holder.subtitle.visibility =
            if (item.path.isNullOrEmpty()) View.GONE else View.VISIBLE
        holder.itemView.setOnClickListener { onItemClick(item) }
        holder.edit.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount() = items.size
}

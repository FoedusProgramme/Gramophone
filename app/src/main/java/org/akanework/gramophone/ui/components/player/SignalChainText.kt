/*
 *     Copyright (C) 2027 The Gramophone contributors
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

package org.akanework.gramophone.ui.components.player

internal data class SignalChainRow(val label: String, val value: String? = null)
internal data class SignalChainSection(val title: String, val rows: List<SignalChainRow>)

/** Groups the existing audio format report without changing its values. */
internal fun parseSignalChain(report: String?): List<SignalChainSection> {
    if (report.isNullOrBlank()) return emptyList()
    val sections = mutableListOf<SignalChainSection>()
    var title: String? = null
    val rows = mutableListOf<SignalChainRow>()
    fun finishSection() {
        val sectionTitle = title
        if (sectionTitle != null || rows.isNotEmpty()) {
            sections.add(SignalChainSection(sectionTitle.orEmpty(), rows.toList()))
        }
        rows.clear()
    }
    for (line in report.lineSequence()) {
        if (line.isBlank()) continue
        if (line.startsWith("== ") && line.endsWith(" ==")) {
            finishSection()
            title = line.removePrefix("== ").removeSuffix(" ==")
        } else {
            val separator = line.indexOf(": ")
            rows.add(if (separator < 0) SignalChainRow(line)
                else SignalChainRow(line.substring(0, separator), line.substring(separator + 2)))
        }
    }
    finishSection()
    return sections
}

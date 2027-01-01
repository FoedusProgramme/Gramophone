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

package org.akanework.gramophone

import org.akanework.gramophone.ui.components.player.parseSignalChain
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalChainTextTest {
    @Test
    fun keepsEveryStageAndValue() {
        val report = """
            == Downstream format [0] ==
            Sample rate: 44100 Hz
            Bitrate: ~320kbps
            ReplayGain track tags: gain=-6.5 dB; peak=0.93

            == Audio sink input format ==
            Sample rate: 48000 Hz

            == Audio track format ==
            Policy port/track ID: 17 (session: 204)

            == Audio HAL format ==
            (no data available)

            == Playback device ==
            Device name: Headphones: USB DAC (ID: 5)
            Device type: USB device
            Bluetooth codec: SBC
        """.trimIndent()
        val sections = parseSignalChain(report)
        assertEquals(listOf(
            "Downstream format [0]", "Audio sink input format", "Audio track format",
            "Audio HAL format", "Playback device"
        ), sections.map { it.title })
        assertEquals("gain=-6.5 dB; peak=0.93", sections[0].rows[2].value)
        assertEquals("17 (session: 204)", sections[2].rows[0].value)
        assertEquals("(no data available)", sections[3].rows[0].label)
        assertEquals(null, sections[3].rows[0].value)
        assertEquals("Headphones: USB DAC (ID: 5)", sections[4].rows[0].value)
        assertEquals("SBC", sections[4].rows.last().value)
        // No data is dropped, including fallback strings and colons in values.
        assertEquals(report.lines().filter { it.isNotBlank() },
            sections.flatMap { section ->
                listOf("== ${section.title} ==") +
                        section.rows.map { it.label + (it.value?.let { value -> ": $value" } ?: "") }
            })
    }

    @Test
    fun missingOrEmptyReportHasNoSections() {
        assertEquals(emptyList<Any>(), parseSignalChain(null))
        assertEquals(emptyList<Any>(), parseSignalChain(""))
    }

    @Test
    fun retainsMultipleDownstreamEntriesAndUnknownValues() {
        val sections = parseSignalChain(
            """
                == Downstream format [0] ==
                Bit depth: Not applicable to this format
                == Downstream format [1] ==
                Bitrate: Unknown
                == Playback device ==
                (some data is not available)
            """.trimIndent()
        )
        assertEquals(3, sections.size)
        assertEquals("Not applicable to this format", sections[0].rows.single().value)
        assertEquals("Unknown", sections[1].rows.single().value)
        assertEquals("(some data is not available)", sections[2].rows.single().label)
    }
    @Test
    fun keepsUnsectionedDataInsteadOfDroppingIt() {
        val section = parseSignalChain("Unexpected device report: still useful").single()
        assertEquals("", section.title)
        assertEquals("Unexpected device report", section.rows.single().label)
        assertEquals("still useful", section.rows.single().value)
    }
}

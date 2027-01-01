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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.utils.AudioFormatDetector
import org.akanework.gramophone.ui.components.settings.PreferenceGroup
import org.akanework.gramophone.ui.components.settings.PreferenceLabels
import org.akanework.gramophone.ui.components.settings.PreferenceRow
import org.akanework.gramophone.ui.components.settings.PreferenceSectionHeader

/** A details pane above the player, using the app's normal grouped information rows. */
@Composable
internal fun SignalChainPane(
    format: AudioFormatDetector.AudioFormats?,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.audio_signal_chain)
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // The report depends on the format snapshot, never the playback position.
    val sections = remember(format, context, configuration) {
        parseSignalChain(format?.prettyToString(context))
    }
    BackHandler(onBack = onDismiss)
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .semantics { paneTitle = title }
            // The pane occupies the screen, including space between its scrollable rows.
            // Make that space a pointer target so underlying controls cannot receive taps.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            },
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Box(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.dismiss))
                    }
                    Text(
                        title,
                        Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
                Column(Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    if (sections.isEmpty()) {
                        PreferenceGroup(listOf(stringResource(R.string.audio_not_initialized))) { text, shape ->
                            PreferenceRow(shape) { PreferenceLabels(text) }
                        }
                    } else {
                        sections.forEach { section ->
                            if (section.title.isNotEmpty()) {
                                Box(Modifier.semantics(mergeDescendants = true) { heading() }) {
                                    PreferenceSectionHeader(section.title)
                                }
                            }
                            PreferenceGroup(section.rows) { row, shape ->
                                PreferenceRow(shape) {
                                    PreferenceLabels(row.label, Modifier.weight(1f), row.value)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

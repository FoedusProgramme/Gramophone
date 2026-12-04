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

package org.akanework.gramophone.ui.player.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.CodecSpecificDataUtil
import androidx.media3.common.util.Util
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.allowDiskAccessInStrictMode
import org.akanework.gramophone.logic.hasOsClipboardDialog
import org.akanework.gramophone.logic.utils.AfFormatInfo
import org.akanework.gramophone.logic.utils.AudioFormatDetector
import org.akanework.gramophone.logic.utils.AudioFormatDetector.AudioFormats
import org.akanework.gramophone.logic.utils.AudioTrackInfo
import org.akanework.gramophone.logic.utils.BtCodecInfo
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

@Immutable
internal data class DetailRow(val label: String, val value: String)

@Immutable
internal data class SignalChainStage(
    val id: String,
    val title: String,
    val summaryLines: ImmutableList<String>,
    val spokenDescription: String,
    val details: ImmutableList<DetailRow>,
    val footerNote: String? = null,
)

private val CodecLabelRes = mapOf(
    MimeTypes.AUDIO_FLAC to R.string.spk_encoding_flac,
    MimeTypes.AUDIO_ALAC to R.string.spk_encoding_alac,
    MimeTypes.AUDIO_RAW to R.string.signal_chain_raw_pcm,
    MimeTypes.AUDIO_WAV to R.string.signal_chain_codec_wav,
    MimeTypes.AUDIO_MPEG to R.string.spk_encoding_mp3,
    MimeTypes.AUDIO_MPEG_L1 to R.string.spk_encoding_mp2,
    MimeTypes.AUDIO_MPEG_L2 to R.string.spk_encoding_mp2,
    MimeTypes.AUDIO_AAC to R.string.spk_encoding_aac,
    MimeTypes.AUDIO_OPUS to R.string.spk_encoding_opus,
    MimeTypes.AUDIO_VORBIS to R.string.spk_encoding_vorbis,
    MimeTypes.AUDIO_AC3 to R.string.spk_encoding_ac3,
    MimeTypes.AUDIO_E_AC3 to R.string.spk_encoding_e_ac3,
    MimeTypes.AUDIO_E_AC3_JOC to R.string.spk_encoding_e_ac3_joc,
    MimeTypes.AUDIO_AC4 to R.string.spk_encoding_ac4,
    MimeTypes.AUDIO_TRUEHD to R.string.spk_encoding_dolby_truehd,
    MimeTypes.AUDIO_DTS to R.string.spk_encoding_dts,
    MimeTypes.AUDIO_DTS_HD to R.string.spk_encoding_dts_hd,
    MimeTypes.AUDIO_DTS_UHD_P2 to R.string.spk_encoding_dts_uhd_p2,
    MimeTypes.AUDIO_DTS_HD_MA to R.string.spk_encoding_dts_hd_ma,
    MimeTypes.AUDIO_MEDIA3_DTS_HD_MA_CORELESS to R.string.spk_encoding_dts_hd_ma,
    MimeTypes.AUDIO_AMR_NB to R.string.spk_encoding_amr_nb,
    MimeTypes.AUDIO_AMR_WB to R.string.spk_encoding_amr_wb,
    MimeTypes.AUDIO_DSD to R.string.spk_encoding_dsd,
    MimeTypes.AUDIO_MIDI to R.string.signal_chain_codec_midi,
    MimeTypes.AUDIO_EXOPLAYER_MIDI to R.string.signal_chain_codec_midi,
    MimeTypes.AUDIO_MPEGH_MHA1 to R.string.spk_encoding_mpegh,
    MimeTypes.AUDIO_MPEGH_MHM1 to R.string.spk_encoding_mpegh,
    "audio/ape" to R.string.spk_encoding_ape,
    "audio/x-ape" to R.string.spk_encoding_ape,
)

private val StringSetSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() },
)

@Composable
internal fun AudioSignalChainDialog(
    formatsProvider: () -> AudioFormats?,
    scheme: ColorScheme,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val formats = formatsProvider()
    val stages = remember(formats, context, locale) {
        buildAudioChainStages(context, formats, locale)
    }
    val clipboardLabel = stringResource(R.string.audio_signal_chain)
    // Capture host insets before opening Dialog so the card does not jump on frame 2, and keep
    // the dialog window full-viewport so inline stage expand/collapse never triggers relayoutWindow.
    val hostSafeDrawing = WindowInsets.safeDrawing.asPaddingValues()

    MaterialTheme(
        colorScheme = scheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
                )
                Box(
                    Modifier
                        .padding(hostSafeDrawing)
                        .padding(24.dp),
                ) {
                    AudioSignalChainDialogContent(
                        stages = stages,
                        onCopyDetails = {
                            val text = formatSignalChainText(stages)
                            if (text.isNotEmpty()) copyToClipboard(context, clipboardLabel, text)
                        },
                        onDismiss = onDismiss,
                        modifier = Modifier
                            .widthIn(min = 280.dp, max = 560.dp)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioSignalChainDialogContent(
    stages: ImmutableList<SignalChainStage>,
    onCopyDetails: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expandedIds by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf(emptySet()) }
    val onToggle: (String) -> Unit = remember {
        { id -> expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id }
    }
    val scrollState = rememberScrollState()
    val dividerColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier,
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
            Text(
                text = stringResource(R.string.audio_signal_chain),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .drawWithContent {
                        drawContent()
                        val stroke = 1.dp.toPx()
                        if (scrollState.canScrollBackward) {
                            drawLine(dividerColor, Offset(0f, stroke / 2f), Offset(size.width, stroke / 2f), stroke)
                        }
                        if (scrollState.canScrollForward) {
                            val y = size.height - stroke / 2f
                            drawLine(dividerColor, Offset(0f, y), Offset(size.width, y), stroke)
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp),
                ) {
                    if (stages.isEmpty()) {
                        Text(
                            text = stringResource(R.string.audio_not_initialized),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        stages.forEachIndexed { index, stage ->
                            key(stage.id) {
                                StageRow(
                                    stage = stage,
                                    isFirst = index == 0,
                                    isLast = index == stages.lastIndex,
                                    expanded = stage.id in expandedIds,
                                    onToggle = onToggle,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = onCopyDetails,
                    enabled = stages.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.signal_chain_copy_details))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.signal_chain_done))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StageRow(
    stage: SignalChainStage,
    isFirst: Boolean,
    isLast: Boolean,
    expanded: Boolean,
    onToggle: (String) -> Unit,
) {
    val density = LocalDensity.current
    val titleLineHeightPx = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toPx() }
    val topPadPx = with(density) { 6.dp.toPx() }
    val minHeightPx = with(density) { 56.dp.toPx() }
    val dotCenterY = if (stage.summaryLines.isEmpty()) {
        maxOf(minHeightPx / 2f, topPadPx + titleLineHeightPx / 2f)
    } else {
        topPadPx + titleLineHeightPx / 2f
    }

    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val dotColor = MaterialTheme.colorScheme.primary
    val tabularBody = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val stateDesc = stringResource(if (expanded) R.string.signal_chain_expanded else R.string.signal_chain_collapsed)
    val clickLabel = stringResource(
        if (expanded) R.string.signal_chain_collapse_details else R.string.signal_chain_expand_details,
    )
    val chevronRotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "chevron",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railWidth = 20.dp.toPx()
                val cx = if (layoutDirection == LayoutDirection.Ltr) railWidth / 2f else size.width - railWidth / 2f
                val stroke = 2.dp.toPx()
                if (!isFirst) drawLine(lineColor, Offset(cx, 0f), Offset(cx, dotCenterY), stroke)
                if (!isLast) drawLine(lineColor, Offset(cx, dotCenterY), Offset(cx, size.height), stroke)
                drawCircle(dotColor, radius = 5.dp.toPx(), center = Offset(cx, dotCenterY))
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = clickLabel) { onToggle(stage.id) }
                    .semantics(mergeDescendants = true) {
                        stateDescription = stateDesc
                        contentDescription = stage.spokenDescription
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Child semantics cleared so TalkBack reads the merged expanded-unit description once.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clearAndSetSemantics {},
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stage.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    stage.summaryLines.forEach { line ->
                        Text(
                            text = line,
                            style = tabularBody,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = chevronRotation.value },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    stage.details.forEach { row ->
                        HorizontalDivider(thickness = 1.dp, color = lineColor)
                        DetailItemRow(row, valueStyle = tabularBody)
                    }
                    stage.footerNote?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                    }
                }
            }

            if (!isLast) Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DetailItemRow(row: DetailRow, valueStyle: TextStyle) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 32.dp)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 148.dp),
        )
        Text(
            text = row.value,
            style = valueStyle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun buildAudioChainStages(
    context: Context,
    formats: AudioFormats?,
    locale: Locale = Locale.getDefault(),
): ImmutableList<SignalChainStage> {
    if (formats == null) return persistentListOf()
    val formatter = StageFormatter(context, locale)
    return buildList {
        formats.downstreamFormat.orEmpty().forEachIndexed { index, (_, formatPair) ->
            add(formatter.downstreamStage(index, formatPair.first))
        }
        formats.audioSinkInputFormat?.let { add(formatter.sinkInputStage(it)) }
        formats.audioTrackInfo?.let { add(formatter.audioTrackStage(it, formats.halFormat)) }
        formats.halFormat?.let { hal ->
            formatter.audioHalStage(hal)?.let(::add)
            formatter.playbackDeviceStage(hal, formats.btCodecInfo)?.let(::add)
        }
    }.toImmutableList()
}

private class StageFormatter(
    private val context: Context,
    private val locale: Locale,
) {
    private val khzFmt = NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        minimumFractionDigits = 0
        maximumFractionDigits = 3
    }
    private val intFmt = NumberFormat.getIntegerInstance(locale)

    fun downstreamStage(index: Int, fmt: Format): SignalChainStage {
        val bitrate = fmt.bitrate.takeIf { it != Format.NO_VALUE && it > 0 }?.let { bps ->
            context.getString(R.string.signal_chain_kbps, intFmt.format((bps.toLong() + 500L) / 1000L))
        } ?: context.getString(R.string.signal_chain_not_reported)
        return buildStage(
            id = "downstream:$index",
            title = context.getString(R.string.signal_chain_stage_downstream_format, index),
            leading = (fmt.sampleMimeType ?: fmt.containerMimeType)?.let { codecLabel(context, it, locale) },
            sampleRateHz = fmt.sampleRate.takeIf { it != Format.NO_VALUE && it > 0 },
            bitDepth = extractBitDepth(fmt),
            channelCount = fmt.channelCount.takeIf { it != Format.NO_VALUE && it > 0 },
            details = buildList {
                fmt.containerMimeType?.let { add(row(R.string.signal_chain_label_container, it)) }
                fmt.sampleMimeType?.takeIf { it != fmt.containerMimeType }?.let { add(row(R.string.dialog_mime, it)) }
                add(row(R.string.dialog_bitrate, bitrate))
            },
        )
    }

    fun sinkInputStage(fmt: Format): SignalChainStage {
        val mime = fmt.sampleMimeType
        return buildStage(
            id = "sink",
            title = context.getString(R.string.signal_chain_stage_audio_sink_input_format),
            leading = if (mime == null || mime == MimeTypes.AUDIO_RAW) {
                context.getString(R.string.signal_chain_raw_pcm)
            } else {
                codecLabel(context, mime, locale)
            },
            sampleRateHz = fmt.sampleRate.takeIf { it != Format.NO_VALUE && it > 0 },
            bitDepth = extractBitDepth(fmt),
            channelCount = fmt.channelCount.takeIf { it != Format.NO_VALUE && it > 0 },
            details = listOfNotNull(mime?.let { row(R.string.dialog_mime, it) }),
        )
    }

    fun audioTrackStage(track: AudioTrackInfo, hal: AfFormatInfo?): SignalChainStage = buildStage(
        id = "track",
        title = context.getString(R.string.signal_chain_stage_audio_track_format),
        sampleRateHz = track.sampleRateHz.takeIf { it > 0 },
        formatName = AudioFormatDetector.Encoding.getString(context, track.encoding)
            ?: context.getString(R.string.spk_encoding_unknown_d, track.encoding),
        channelLayout = AudioFormatDetector.channelConfigToString(context, track.channelConfig)
            .ifBlank { context.getString(R.string.spk_channel_invalid) },
        details = buildList {
            add(row(R.string.signal_chain_label_offload, boolLabel(track.offload)))
            if (hal != null) {
                if (hal.grantedFlags == hal.afTrackFlags) {
                    add(row(R.string.signal_chain_label_flags, formatFlags(context, hal.grantedFlags)))
                } else {
                    add(row(R.string.signal_chain_label_granted_flags, formatFlags(context, hal.grantedFlags)))
                    add(row(R.string.signal_chain_label_server_flags, formatFlags(context, hal.afTrackFlags)))
                }
                if (hal.backend.isNotBlank()) add(row(R.string.signal_chain_label_backend, hal.backend))
                hal.policyPortId?.let { add(row(R.string.signal_chain_label_policy_port_id, it.toString())) }
                add(row(R.string.signal_chain_label_session, hal.audioSessionId.toString()))
            }
        },
    )

    fun audioHalStage(hal: AfFormatInfo): SignalChainStage? {
        val audioFmt = hal.audioFormat?.takeIf { it.isNotBlank() && it != "AUDIO_FORMAT_(null)" }
        val rate = hal.sampleRateHz?.takeIf { it > 0u }?.toInt()
        val channels = hal.channelCount?.takeIf { it > 0 }
        val details = buildList {
            formatMixPort(context, hal.mixPortName, hal.mixPortId)?.let { add(row(R.string.signal_chain_label_mix_port, it)) }
            hal.mixPortFlags?.let { add(row(R.string.signal_chain_label_port_flags, formatFlags(context, it))) }
            hal.mixPortHwModule?.let { add(row(R.string.signal_chain_label_hw_module_id, it.toString())) }
            hal.ioHandle?.let { add(row(R.string.signal_chain_label_io_handle, it.toString())) }
            hal.channelMask?.let { add(row(R.string.signal_chain_label_channel_mask, it.toString())) }
        }
        if (rate == null && audioFmt == null && channels == null && details.isEmpty()) return null
        return buildStage(
            id = "hal",
            title = context.getString(R.string.signal_chain_stage_audio_hal_format),
            sampleRateHz = rate,
            formatName = audioFmt?.let {
                AudioFormatDetector.Encoding.getStringFromString(context, it)
                    ?: context.getString(R.string.spk_encoding_unknown, it)
            },
            channelCount = channels,
            details = details,
        )
    }

    fun playbackDeviceStage(hal: AfFormatInfo, bt: BtCodecInfo?): SignalChainStage? {
        // AfFormatTracker calls toString() on a nullable productName, producing "null".
        val deviceName = hal.routedDeviceName?.takeIf { it.isNotBlank() && it != "null" }
        val deviceType = hal.routedDeviceType?.let { formatDeviceType(context, it) }
        if (deviceName == null && deviceType == null && hal.routedDeviceId == null) return null

        val title = context.getString(R.string.signal_chain_stage_playback_device)
        val isA2dp = hal.routedDeviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        val summaryLines = listOfNotNull(deviceName, deviceType)
        val details = buildList {
            hal.routedDeviceId?.let { add(row(R.string.signal_chain_label_device_id, it.toString())) }
            hal.isBluetoothOffload?.let { offload ->
                val labelRes = if (isA2dp) {
                    R.string.signal_chain_label_a2dp_offload
                } else {
                    R.string.signal_chain_label_le_audio_offload
                }
                add(row(labelRes, boolLabel(offload)))
            }
            if (isA2dp && bt != null) {
                bt.codec?.takeIf { it.isNotBlank() }?.let { add(row(R.string.signal_chain_label_bt_codec, it)) }
                bt.quality?.takeIf { it.isNotBlank() }?.let { add(row(R.string.signal_chain_label_bt_codec_quality, it)) }
                bt.sampleRateHz?.takeIf { it > 0 }?.let { add(row(R.string.signal_chain_label_bt_sample_rate, rateLabel(it))) }
                bt.bitsPerSample?.takeIf { it > 0 }?.let {
                    add(row(R.string.signal_chain_label_bt_bit_depth, context.getString(R.string.signal_chain_bit_depth, it)))
                }
                bt.channelConfig?.takeIf { it != AudioFormat.CHANNEL_INVALID }?.let {
                    val ch = AudioFormatDetector.channelConfigToString(context, it)
                        .ifBlank { context.getString(R.string.spk_channel_invalid) }
                    add(row(R.string.signal_chain_label_bt_channels, ch))
                }
            }
        }
        return SignalChainStage(
            id = "device",
            title = title,
            summaryLines = summaryLines.toImmutableList(),
            spokenDescription = (listOf(title) + summaryLines).joinToString(", "),
            details = details.toImmutableList(),
            footerNote = if (isA2dp && bt == null) {
                context.getString(R.string.signal_chain_bluetooth_data_unavailable)
            } else {
                null
            },
        )
    }

    private fun buildStage(
        id: String,
        title: String,
        leading: String? = null,
        sampleRateHz: Int? = null,
        bitDepth: Int? = null,
        formatName: String? = null,
        channelCount: Int? = null,
        channelLayout: String? = null,
        details: List<DetailRow>,
    ): SignalChainStage {
        val depthText = bitDepth?.let { context.getString(R.string.signal_chain_bit_depth, it) }
        val summary = listOfNotNull(
            leading,
            sampleRateHz?.let(::rateLabel),
            depthText,
            formatName,
            channelCount?.let { context.getString(R.string.signal_chain_channels_short, it) },
            channelLayout,
        )
        val spoken = listOfNotNull(
            title,
            leading,
            sampleRateHz?.let { context.getString(R.string.signal_chain_khz_spoken, khz(it)) },
            depthText,
            formatName,
            channelCount?.let { context.resources.getQuantityString(R.plurals.signal_chain_channels_spoken, it, it) },
            channelLayout,
        )
        return SignalChainStage(
            id = id,
            title = title,
            summaryLines = if (summary.isEmpty()) persistentListOf() else persistentListOf(summary.joinToString(" · ")),
            spokenDescription = spoken.joinToString(", "),
            details = details.toImmutableList(),
        )
    }

    private fun khz(hz: Int) = khzFmt.format(BigDecimal.valueOf(hz.toLong(), 3))
    private fun rateLabel(hz: Int) = context.getString(R.string.signal_chain_khz, khz(hz))
    private fun boolLabel(v: Boolean) = context.getString(if (v) R.string.signal_chain_true else R.string.signal_chain_false)
    private fun row(@StringRes labelRes: Int, value: String) = DetailRow(context.getString(labelRes), value)
}

internal fun formatSignalChainText(stages: List<SignalChainStage>): String =
    stages.joinToString("\n\n") { stage ->
        buildList {
            val summary = stage.summaryLines.joinToString(" · ")
            add(if (summary.isNotEmpty()) "${stage.title}: $summary" else stage.title)
            stage.details.forEach { add("  ${it.label}: ${it.value}") }
            stage.footerNote?.let { add("  $it") }
        }.joinToString("\n")
    }

private fun extractBitDepth(format: Format): Int? {
    // Media3's C.ENCODING_PCM_* cannot represent 20-bit ALAC, so read it from CSD.
    if (format.sampleMimeType == MimeTypes.AUDIO_ALAC && format.initializationData.isNotEmpty()) {
        val parsed = runCatching {
            CodecSpecificDataUtil.parseAlacAudioSpecificConfig(format.initializationData[0]).getOrNull(2)
        }.getOrNull()
        if (parsed != null && parsed > 0) return parsed
    }
    return runCatching { Util.getByteDepth(format.pcmEncoding) * 8 }.getOrNull()?.takeIf { it > 0 }
}

private fun codecLabel(context: Context, mimeType: String, locale: Locale): String =
    CodecLabelRes[mimeType]?.let(context::getString)
        ?: mimeType.substringAfter('/', mimeType).uppercase(locale)

private fun formatFlags(context: Context, flags: Int?): String =
    AudioFormatDetector.mixPortFlagsToString(context, flags).ifBlank {
        flags?.let { "0x${it.toUInt().toString(16)}" }
            ?: context.getString(R.string.mix_port_flag_unknown)
    }

private fun formatMixPort(context: Context, name: String?, id: Int?): String? = when {
    name != null && id != null -> context.getString(R.string.signal_chain_mix_port_with_id, name, id)
    name != null -> name
    id != null -> context.getString(R.string.signal_chain_mix_port_id_only, id)
    else -> null
}

private fun formatDeviceType(context: Context, type: Int): String =
    AudioFormatDetector.audioDeviceTypeToString(context, type).let { label ->
        if (label == context.getString(R.string.device_type_unknown)) {
            context.getString(R.string.signal_chain_device_type_unmapped, type)
        } else {
            label
        }
    }

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    // StrictMode flags clipboard binder disk access on debug builds.
    allowDiskAccessInStrictMode { clipboard.setPrimaryClip(ClipData.newPlainText(label, text)) }
    if (!hasOsClipboardDialog()) {
        Toast.makeText(context, R.string.signal_chain_copied, Toast.LENGTH_SHORT).show()
    }
}

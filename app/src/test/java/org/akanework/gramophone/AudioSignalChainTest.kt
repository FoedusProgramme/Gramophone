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

package org.akanework.gramophone

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.akanework.gramophone.logic.utils.AfFormatInfo
import org.akanework.gramophone.logic.utils.AudioFormatDetector.AudioFormats
import org.akanework.gramophone.logic.utils.AudioTrackInfo
import org.akanework.gramophone.logic.utils.BtCodecInfo
import org.akanework.gramophone.logic.utils.ReplayGainUtil
import org.akanework.gramophone.ui.player.components.DetailRow
import org.akanework.gramophone.ui.player.components.buildAudioChainStages
import org.akanework.gramophone.ui.player.components.formatSignalChainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.nift4.gramophone.hificore.NativeTrack
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class AudioSignalChainTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val emptyRg = ReplayGainUtil.ReplayGainInfo(null, null, null, null)

    @Test
    fun nullFormatsReturnsEmpty() {
        val stages = buildAudioChainStages(context, null, Locale.US)
        assertTrue(stages.isEmpty())
        assertEquals("", formatSignalChainText(stages))
    }

    @Test
    fun fullChainMapsTitlesDetailsSpokenDescriptionsAndPlainText() {
        val stages = buildAudioChainStages(context, sampleFormats(), Locale.US)

        assertEquals(
            listOf(
                "Downstream format [0]",
                "Audio sink input format",
                "Audio track format",
                "Audio HAL format",
                "Playback device",
            ),
            stages.map { it.title },
        )
        assertEquals(
            listOf(
                "Downstream format [0], FLAC, 96 kilohertz, 24-bit, 2 channels",
                "Audio sink input format, Raw PCM, 96 kilohertz, 24-bit, 2 channels",
                "Audio track format, 96 kilohertz, 24-bit PCM, Stereo",
                "Audio HAL format, 48 kilohertz, 24-bit PCM, 2 channels",
                "Playback device, REDMI Headphones Neo, Bluetooth A2DP",
            ),
            stages.map { it.spokenDescription },
        )

        val expectedText = """
            Downstream format [0]: FLAC · 96 kHz · 24-bit · 2 ch
              Container: audio/flac
              Bitrate: 2,890 kbps

            Audio sink input format: Raw PCM · 96 kHz · 24-bit · 2 ch
              MIME type: audio/raw

            Audio track format: 96 kHz · 24-bit PCM · Stereo
              Offload: false
              Flags: Deep buffer
              Backend: AudioTrack
              Policy port ID: 398
              Session: 2465

            Audio HAL format: 48 kHz · 24-bit PCM · 2 ch
              Mix port: deep_buffer (ID 5)
              Port flags: Deep buffer
              HW module ID: 10
              I/O handle: 21
              Channel mask: 6

            Playback device: REDMI Headphones Neo · Bluetooth A2DP
              Device ID: 12
              A2DP offload: false
              Some Bluetooth codec details are unavailable.
        """.trimIndent()
        assertEquals(expectedText, formatSignalChainText(stages))
    }

    @Test
    fun handlesOptionalStagesMultipleDownstreamAndLocaleFormatting() {
        val imageFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.IMAGE_JPEG)
            .setContainerMimeType(MimeTypes.AUDIO_MP4)
            .build()
        val formats = sampleFormats(downstreamRateHz = 44_100, bitrate = Format.NO_VALUE).let {
            it.copy(
                downstreamFormat = it.downstreamFormat.orEmpty() + (C.TRACK_TYPE_IMAGE to (imageFormat to emptyRg)),
                halFormat = null,
            )
        }
        val stages = buildAudioChainStages(context, formats, Locale.GERMANY)

        assertEquals(listOf("downstream:0", "downstream:1", "sink", "track"), stages.map { it.id })
        assertEquals(listOf("FLAC · 44,1 kHz · 24-bit · 2 ch"), stages[0].summaryLines)
        assertEquals(
            listOf(DetailRow("Container", MimeTypes.AUDIO_FLAC), DetailRow("Bitrate", "Not reported")),
            stages[0].details,
        )
        assertEquals("Downstream format [1]", stages[1].title)
        assertEquals(listOf("JPEG"), stages[1].summaryLines)
    }

    @Test
    fun flagsSplitWhenDifferentAndOffloadAndDeviceFallbackWork() {
        val splitFlags = buildAudioChainStages(
            context,
            sampleFormats(
                grantedFlags = NativeTrack.AUDIO_OUTPUT_FLAG_FAST,
                serverFlags = NativeTrack.AUDIO_OUTPUT_FLAG_DEEP_BUFFER,
            ),
            Locale.US,
        ).first { it.id == "track" }
        assertTrue(splitFlags.details.contains(DetailRow("Granted flags", "Fast")))
        assertTrue(splitFlags.details.contains(DetailRow("Server flags", "Deep buffer")))

        val leAudio = buildAudioChainStages(
            context,
            sampleFormats(
                deviceName = "Pixel Buds",
                deviceType = AudioDeviceInfo.TYPE_BLE_SPEAKER,
                isBluetoothOffload = true,
            ),
            Locale.US,
        ).first { it.id == "device" }
        assertTrue(leAudio.details.contains(DetailRow("LE Audio offload", "true")))
        assertNull(leAudio.footerNote)

        val unmapped = buildAudioChainStages(
            context,
            sampleFormats(
                deviceName = "DAC",
                deviceType = 999,
                isBluetoothOffload = null,
            ),
            Locale.US,
        ).first { it.id == "device" }
        assertEquals(listOf("DAC", "Unknown (type 999)"), unmapped.summaryLines)

        val a2dpCodec = buildAudioChainStages(
            context,
            sampleFormats(
                btCodecInfo = BtCodecInfo("LDAC", 96_000, AudioFormat.CHANNEL_OUT_STEREO, 24, "990 kbps"),
            ),
            Locale.US,
        ).first { it.id == "device" }
        assertNull(a2dpCodec.footerNote)
        assertTrue(a2dpCodec.details.contains(DetailRow("Bluetooth codec", "LDAC")))
    }

    private fun sampleFormats(
        downstreamRateHz: Int = 96_000,
        bitrate: Int = 2_890_000,
        grantedFlags: Int? = NativeTrack.AUDIO_OUTPUT_FLAG_DEEP_BUFFER,
        serverFlags: Int? = NativeTrack.AUDIO_OUTPUT_FLAG_DEEP_BUFFER,
        deviceName: String? = "REDMI Headphones Neo",
        deviceType: Int? = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        isBluetoothOffload: Boolean? = false,
        btCodecInfo: BtCodecInfo? = null,
    ) = AudioFormats(
        downstreamFormat = listOf(
            C.TRACK_TYPE_AUDIO to (
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_FLAC)
                    .setContainerMimeType(MimeTypes.AUDIO_FLAC)
                    .setSampleRate(downstreamRateHz)
                    .setPcmEncoding(C.ENCODING_PCM_24BIT)
                    .setChannelCount(2)
                    .setAverageBitrate(bitrate)
                    .build() to emptyRg
            ),
        ),
        audioSinkInputFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(downstreamRateHz)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .build(),
        audioTrackInfo = AudioTrackInfo(
            encoding = C.ENCODING_PCM_24BIT,
            sampleRateHz = downstreamRateHz,
            channelConfig = AudioFormat.CHANNEL_OUT_STEREO,
            offload = false,
        ),
        halFormat = AfFormatInfo(
            routedDeviceName = deviceName,
            routedDeviceId = 12,
            routedDeviceType = deviceType,
            audioSessionId = 2465,
            mixPortId = 5,
            mixPortName = "deep_buffer",
            mixPortFlags = NativeTrack.AUDIO_OUTPUT_FLAG_DEEP_BUFFER,
            mixPortHwModule = 10,
            mixPortFast = false,
            ioHandle = 21,
            sampleRateHz = 48_000u,
            audioFormat = "AUDIO_FORMAT_PCM_24_BIT_PACKED",
            channelCount = 2,
            channelMask = 6,
            grantedFlags = grantedFlags,
            policyPortId = 398,
            afTrackFlags = serverFlags,
            isBluetoothOffload = isBluetoothOffload,
            backend = "AudioTrack",
        ),
        btCodecInfo = btCodecInfo,
    )
}

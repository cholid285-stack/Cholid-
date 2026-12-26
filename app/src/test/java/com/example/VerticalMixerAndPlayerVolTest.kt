package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.audio.ChorusSettings
import com.example.audio.EqSettings
import com.example.audio.MidiSynthVoiceRenderer
import com.example.audio.MixerChannelState
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.audio.Sf2Parser
import com.example.audio.Sf2Preset
import com.example.audio.Sf2ResolvedZone
import com.example.ui.ResolvedPresetOption
import com.example.ui.screens.MixerScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VerticalMixerAndPlayerVolTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mixer_displaysChannelsVerticallyWithReadablePresetNames() {
        val channels = (0 until 16).map { ch ->
            MixerChannelState(
                channel = ch,
                program = ch,
                bank = if (ch == 9) 128 else 0,
                presetName = when (ch) {
                    0 -> "Concert Grand Piano"
                    1 -> "Warm Finger Bass"
                    9 -> "Studio Power Drums"
                    else -> "Preset ${ch + 1}"
                },
                presetSource = "#1 TestSF2",
                isDrum = ch == 9,
                noteCount = if (ch < 2) 10 else 0
            )
        }

        composeRule.setContent {
            MidiCraftTheme {
                MixerScreen(
                    channels = channels,
                    telemetry = PlaybackTelemetry(),
                    eqSettings = EqSettings(),
                    reverbSettings = ReverbSettings(),
                    chorusSettings = ChorusSettings(),
                    masterGain = 1f,
                    getPresetOptions = { listOf(ResolvedPresetOption(0, 0, "Concert Grand Piano", "#1 TestSF2", 1)) },
                    onSelectChannelPreset = { _, _, _ -> },
                    onResetChannelPreset = {},
                    onAuditionPresetNoteOn = { _, _, _, _ -> },
                    onAuditionPresetNoteOff = { _, _ -> },
                    onVolumeChange = { _, _ -> },
                    onPanChange = { _, _ -> },
                    onToggleMute = {},
                    onToggleSolo = {},
                    onResetMixer = {},
                    onMasterGainChange = {},
                    onToggleEq = {},
                    onSelectPreset = {},
                    onUpdateBand = { _, _ -> },
                    onUpdateReverb = {},
                    onUpdateChorus = {}
                )
            }
        }

        composeRule.onNodeWithTag("mixer_vertical_list").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_channel_row_0").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_channel_row_1").assertIsDisplayed()
        composeRule.onNodeWithText("Concert Grand Piano").assertIsDisplayed()
        composeRule.onNodeWithText("Warm Finger Bass").assertIsDisplayed()

        // Confirm vertical stacking: CH 2 row sits strictly below CH 1 row
        val ch1Bounds = composeRule.onNodeWithTag("mixer_channel_row_0").getUnclippedBoundsInRoot()
        val ch2Bounds = composeRule.onNodeWithTag("mixer_channel_row_1").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected CH 2 (${ch2Bounds.top}) to sit below CH 1 (${ch1Bounds.bottom})",
            ch2Bounds.top >= ch1Bounds.bottom
        )
    }

    @Test
    fun playerScreen_showsLeftCenterVolumeSliderAndMuteToggle() {
        var gain by mutableFloatStateOf(0.9f)

        composeRule.setContent {
            MidiCraftTheme {
                PlayerScreen(
                    song = null,
                    telemetry = PlaybackTelemetry(),
                    activeSf2 = null,
                    reffMarkerSec = 0.0,
                    tempoScale = 1.0,
                    transposeSemitones = 0,
                    eqEnabled = true,
                    isPianoRollVertical = false,
                    onTogglePianoRollOrientation = {},
                    onSeek = {},
                    onSetTempoScale = {},
                    onSetTranspose = {},
                    onOpenEqSheet = {},
                    onOpenExportSheet = {},
                    onOpenSf2Tab = {},
                    onAuditionNoteOn = { _, _ -> },
                    onAuditionNoteOff = { _, _ -> },
                    masterGain = gain,
                    onMasterGainChange = { gain = it }
                )
            }
        }

        composeRule.onNodeWithTag("player_volume_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("player_volume_slider").assertIsDisplayed()
        composeRule.onNodeWithText("90%").assertIsDisplayed()

        // Confirm rail sits on the left side of the piano roll canvas
        val railBounds = composeRule.onNodeWithTag("player_volume_rail").getUnclippedBoundsInRoot()
        val rollBounds = composeRule.onNodeWithTag("piano_roll_canvas").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected volume rail (${railBounds.right}) to sit left of piano roll (${rollBounds.left})",
            railBounds.right <= rollBounds.left
        )

        // Mute and unmute restore previous volume
        composeRule.onNodeWithTag("player_volume_mute_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0f, gain, 0.001f)
        composeRule.onNodeWithText("0%").assertIsDisplayed()

        composeRule.onNodeWithTag("player_volume_mute_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0.9f, gain, 0.01f)
        composeRule.onNodeWithText("90%").assertIsDisplayed()
    }

    @Test
    fun mappedSf2BlockRenderer_rendersSmoothAudioAndKeyBucketsWork() {
        val sampleCount = 4096
        val samples = ShortArray(sampleCount) { i ->
            (sin(2.0 * PI * 440.0 * i / 44100.0) * 18000.0).toInt().toShort()
        }
        val sf2Bytes = buildMinimalSf2("FastBank", "FastPiano", samples)
        val tmp = File.createTempFile("fast_sf2_", ".sf2")
        try {
            tmp.writeBytes(sf2Bytes)
            val sf2 = Sf2Parser.parseFromFile(tmp)
            assertTrue(sf2.isMemoryMapped)

            val renderer = MidiSynthVoiceRenderer(44100)
            renderer.soundFonts = listOf(sf2)
            renderer.noteOn(channel = 0, pitch = 60, velocity = 110)

            val outL = FloatArray(512)
            val outR = FloatArray(512)
            renderer.renderBlock(outL, outR, 512)

            val peak = maxOf(outL.maxOf { abs(it) }, outR.maxOf { abs(it) })
            assertTrue("Expected audible mapped SF2 output, got peak=$peak", peak > 0.02f)

            // Verify O(1) key buckets match exact key range
            val zones = listOf(
                Sf2ResolvedZone(
                    sampleIndex = 0, keyLow = 48, keyHigh = 64, velLow = 0, velHigh = 127,
                    startOffset = 0, endOffset = 0, loopStartOffset = 0, loopEndOffset = 0,
                    rootKeyOverride = 60, coarseTune = 0, fineTune = 0, pan = 0f,
                    attenuationDb = 0f, sampleMode = 1, attackSec = 0.01f, decaySec = 0.1f,
                    sustainLevel = 0.8f, releaseSec = 0.2f, reverbSend = 0f, chorusSend = 0f
                )
            )
            val preset = Sf2Preset("BucketTest", 0, 0, zones)
            assertEquals(1, preset.zonesForKey(60).size)
            assertEquals(0, preset.zonesForKey(90).size)
        } finally {
            tmp.delete()
        }
    }

    private fun buildMinimalSf2(bankName: String, presetName: String, samples: ShortArray): ByteArray {
        fun chunk(id: String, body: ByteArray): ByteArray {
            val pad = if ((body.size and 1) == 1) 1 else 0
            val bb = ByteBuffer.allocate(8 + body.size + pad).order(ByteOrder.LITTLE_ENDIAN)
            bb.put(id.toByteArray(Charsets.US_ASCII))
            bb.putInt(body.size)
            bb.put(body)
            return bb.array()
        }
        fun listChunk(type: String, vararg children: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(type.toByteArray(Charsets.US_ASCII))
            children.forEach { out.write(it) }
            return chunk("LIST", out.toByteArray())
        }
        fun fixedStr(s: String, len: Int): ByteArray {
            val out = ByteArray(len)
            val b = s.toByteArray(Charsets.ISO_8859_1)
            System.arraycopy(b, 0, out, 0, minOf(b.size, len - 1))
            return out
        }

        val info = listChunk("INFO", chunk("INAM", (bankName + "\u0000").toByteArray(Charsets.ISO_8859_1)))
        val smplBytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            samples.forEach { putShort(it) }
        }.array()
        val sdta = listChunk("sdta", chunk("smpl", smplBytes))

        val phdr = ByteBuffer.allocate(38 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr(presetName, 20)); putShort(0); putShort(0); putShort(0); putInt(0); putInt(0); putInt(0)
            put(fixedStr("EOP", 20)); putShort(0); putShort(0); putShort(1); putInt(0); putInt(0); putInt(0)
        }.array()
        val pbag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0); putShort(1); putShort(0)
        }.array()
        val pgen = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(41); putShort(0) // instrument = 0
        }.array()
        val inst = ByteBuffer.allocate(22 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr("Inst0", 20)); putShort(0)
            put(fixedStr("EOI", 20)); putShort(1)
        }.array()
        val ibag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0); putShort(2); putShort(0)
        }.array()
        val igen = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(54); putShort(1) // continuous loop
            putShort(53); putShort(0) // sampleID = 0
        }.array()
        val shdr = ByteBuffer.allocate(46 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr("Samp0", 20))
            putInt(0); putInt(samples.size); putInt(100); putInt(samples.size - 100)
            putInt(44100); put(60.toByte()); put(0.toByte()); putShort(0); putShort(1)
            put(fixedStr("EOS", 20))
            putInt(0); putInt(0); putInt(0); putInt(0)
            putInt(0); put(0.toByte()); put(0.toByte()); putShort(0); putShort(0)
        }.array()

        val pdta = listChunk(
            "pdta",
            chunk("phdr", phdr),
            chunk("pbag", pbag),
            chunk("pmod", ByteArray(10)),
            chunk("pgen", pgen),
            chunk("inst", inst),
            chunk("ibag", ibag),
            chunk("imod", ByteArray(10)),
            chunk("igen", igen),
            chunk("shdr", shdr)
        )

        val body = ByteArrayOutputStream().apply {
            write("sfbk".toByteArray(Charsets.US_ASCII))
            write(info); write(sdta); write(pdta)
        }.toByteArray()
        return chunk("RIFF", body)
    }
}

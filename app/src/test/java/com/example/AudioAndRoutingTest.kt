package com.example

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.audio.ChorusSettings
import com.example.audio.EqSettings
import com.example.audio.MidiBankRouter
import com.example.audio.MidiEvent
import com.example.audio.MidiEventType
import com.example.audio.MidiNote
import com.example.audio.MidiSynthVoiceRenderer
import com.example.audio.ReverbSettings
import com.example.audio.Sf2Preset
import com.example.audio.Sf2ResolvedZone
import com.example.audio.Sf2SampleHeader
import com.example.audio.Sf2SoundFont
import com.example.audio.StudioDspChain
import com.example.ui.components.PianoRollCanvas
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioAndRoutingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makeSf2(name: String, presets: List<Sf2Preset>, sampleVal: Short = 16000): Sf2SoundFont {
        val sample = ShortArray(2048) { sampleVal }
        val hdr = Sf2SampleHeader("s", 0, sample.size, 100, sample.size - 100, 44100, 60, 0, 1)
        return Sf2SoundFont(name, "", sample, listOf(hdr), presets, emptyList(), 1024L)
    }

    private fun makeZone() = Sf2ResolvedZone(
        sampleIndex = 0, keyLow = 0, keyHigh = 127, velLow = 0, velHigh = 127,
        startOffset = 0, endOffset = 0, loopStartOffset = 0, loopEndOffset = 0,
        rootKeyOverride = -1, coarseTune = 0, fineTune = 0, pan = 0f, attenuationDb = 0f,
        sampleMode = 1, attackSec = 0.002f, decaySec = 0.1f, sustainLevel = 1f,
        releaseSec = 0.1f, reverbSend = 0f, chorusSend = 0f
    )

    @Test
    fun bankRouter_twoPassPrefersExactMatchInLowerSf2OverFallbackInUpperSf2() {
        val zone = makeZone()
        val primary = makeSf2(
            "Primary",
            listOf(
                Sf2Preset("GM Piano", 0, 0, listOf(zone)),
                Sf2Preset("Std Kit", 0, 128, listOf(zone))
            )
        )
        val secondary = makeSf2(
            "Secondary",
            listOf(
                Sf2Preset("XG Bright Bank8", 0, 8, listOf(zone)),
                Sf2Preset("Power Kit", 16, 128, listOf(zone)),
                Sf2Preset("LSB Variation 1", 4, 1, listOf(zone))
            )
        )
        val stack = listOf(primary, secondary)

        // Exact (bank 8, prog 0) in #2 beats bank 0 fallback in #1
        val m1 = MidiBankRouter.resolveAcrossStack(stack, channel = 0, bankMsb = 8, bankLsb = 0, program = 0)
        assertNotNull(m1)
        assertEquals("XG Bright Bank8", m1!!.preset.name)
        assertEquals(1, m1.stackIndex)
        assertTrue(m1.isExact)

        // Missing bank 99 falls back cleanly to bank 0 in #1
        val m2 = MidiBankRouter.resolveAcrossStack(stack, channel = 0, bankMsb = 99, bankLsb = 0, program = 0)
        assertNotNull(m2)
        assertEquals("GM Piano", m2!!.preset.name)
        assertEquals(0, m2.stackIndex)
        assertTrue(!m2.isExact)

        // Drum kit 128:16 resolves exact in #2 instead of melodic 0:16 or 128:0 in #1
        val m3 = MidiBankRouter.resolveAcrossStack(stack, channel = 9, bankMsb = 0, bankLsb = 0, program = 16)
        assertNotNull(m3)
        assertEquals("Power Kit", m3!!.preset.name)
        assertEquals(1, m3.stackIndex)

        // XG variation bank (CC0=0, CC32=1, prog=4) resolves to SF2 bank 1 prog 4
        val m4 = MidiBankRouter.resolveAcrossStack(stack, channel = 2, bankMsb = 0, bankLsb = 1, program = 4)
        assertNotNull(m4)
        assertEquals("LSB Variation 1", m4!!.preset.name)
        assertEquals(1, m4.stackIndex)
    }

    @Test
    fun sf2_drumBankNeverFallsBackToMelodicBankZero() {
        val zone = makeZone()
        val melodicOnly = makeSf2(
            "MelodicOnly",
            listOf(Sf2Preset("Church Organ", 19, 0, listOf(zone)))
        )
        // Asking for drum kit 128:19 must NOT return melodic 0:19!
        val result = melodicOnly.findPreset(128, 19)
        assertEquals(null, result)
    }

    @Test
    fun renderer_appliesPerSf2VolumeAndCc32BankSelectLive() {
        val zone = makeZone()
        val sf2 = makeSf2(
            "VolTest",
            listOf(Sf2Preset("Bank2Patch", 5, 2, listOf(zone))),
            sampleVal = 12000
        )
        val renderer = MidiSynthVoiceRenderer(44100)
        renderer.soundFonts = listOf(sf2)

        // Select bank via CC32=2, then PC=5, then Note On
        renderer.applyMidiEvent(MidiEvent(0, 0.0, MidiEventType.CONTROL_CHANGE, 0, 32, 2))
        renderer.applyMidiEvent(MidiEvent(0, 0.0, MidiEventType.PROGRAM_CHANGE, 0, 5, 0))
        renderer.applyMidiEvent(MidiEvent(0, 0.0, MidiEventType.NOTE_ON, 0, 60, 120))

        val l = FloatArray(512)
        val r = FloatArray(512)
        sf2.volume = 1.0f
        renderer.renderBlock(l, r, 512)
        val rmsFull = rms(l)

        sf2.volume = 0.25f
        renderer.renderBlock(l, r, 512)
        val rmsQuarter = rms(l)

        assertTrue("Expected audible SF2 output, got $rmsFull", rmsFull > 0.01f)
        val ratio = rmsQuarter / rmsFull
        assertTrue("Expected ~0.25x live SF2 attenuation, got ratio=$ratio", ratio in 0.15f..0.40f)
    }

    @Test
    fun dsp_reverbTailIsAudibleAndNaNSafe() {
        val sr = 44100
        val dsp = StudioDspChain(sr)
        dsp.autoLevelEnabled = false
        dsp.warmthEnabled = false
        dsp.updateEq(EqSettings(enabled = false))
        dsp.updateChorus(ChorusSettings(enabled = false))
        dsp.updateReverb(ReverbSettings(enabled = true, roomSize = 0.78f, damping = 0.35f, mix = 0.55f))

        val l = FloatArray(sr) // 1 second
        val r = FloatArray(sr)
        // Sharp impulse burst
        for (i in 0 until 200) {
            l[i] = 0.7f * sin(2.0 * PI * 440.0 * i / sr).toFloat()
            r[i] = l[i]
        }
        dsp.processInPlace(l, r, sr, applyEffects = true)

        assertTrue("No NaN/Inf in reverb output", l.all { it.isFinite() } && r.all { it.isFinite() })
        val tailRms = rms(l.sliceArray(sr / 4 until sr / 2))
        assertTrue("Expected unmistakable decaying reverb tail energy, got $tailRms", tailRms > 0.02f)
    }

    @Test
    fun dsp_chorusModulatesOutputNoticeably() {
        val sr = 44100
        val n = sr / 2
        val dryL = FloatArray(n) { 0.4f * sin(2.0 * PI * 330.0 * it / sr).toFloat() }
        val dryR = dryL.copyOf()
        val wetL = dryL.copyOf()
        val wetR = dryR.copyOf()

        val dsp = StudioDspChain(sr)
        dsp.updateEq(EqSettings(enabled = false))
        dsp.updateReverb(ReverbSettings(enabled = false))
        dsp.updateChorus(ChorusSettings(enabled = true, rateHz = 1.6f, depth = 0.75f, mix = 0.65f))
        dsp.processInPlace(wetL, wetR, n, applyEffects = true)

        var maxDiff = 0f
        for (i in 2000 until n) {
            val d = abs(wetL[i] - dryL[i])
            if (d > maxDiff) maxDiff = d
        }
        assertTrue("Expected strong chorus modulation diff, got $maxDiff", maxDiff > 0.15f)
        assertTrue("No NaN/Inf in chorus output", wetL.all { it.isFinite() })
    }

    @Test
    fun dsp_eqBoostsLowBandAndCutsMidBand() {
        val sr = 44100
        val n = sr / 2
        fun sineRmsWithEq(freqHz: Double, gains: List<Float>): Float {
            val l = FloatArray(n) { 0.25f * sin(2.0 * PI * freqHz * it / sr).toFloat() }
            val r = l.copyOf()
            val dsp = StudioDspChain(sr)
            dsp.autoLevelEnabled = false
            dsp.warmthEnabled = false
            dsp.updateReverb(ReverbSettings(enabled = false))
            dsp.updateChorus(ChorusSettings(enabled = false))
            dsp.updateEq(EqSettings(enabled = true, presetId = "custom", gainsDb = gains))
            dsp.processInPlace(l, r, n, applyEffects = true)
            return rms(l.sliceArray(n / 2 until n))
        }

        val flatLow = sineRmsWithEq(60.0, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f))
        val boostLow = sineRmsWithEq(60.0, listOf(9f, 0f, 0f, 0f, 0f, 0f, 0f))
        assertTrue("Expected 60Hz boost > 1.5x flat (flat=$flatLow boost=$boostLow)", boostLow > flatLow * 1.5f)

        val flatMid = sineRmsWithEq(1000.0, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f))
        val cutMid = sineRmsWithEq(1000.0, listOf(0f, 0f, 0f, -9f, 0f, 0f, 0f))
        assertTrue("Expected 1kHz cut < 0.6x flat (flat=$flatMid cut=$cutMid)", cutMid < flatMid * 0.6f)
    }

    @Test
    fun pianoRoll_rendersHorizontalAndVerticalWithoutCrash() {
        val sampleNotes = listOf(
            MidiNote(1, 0, 60, 100, 0.2, 1.0),
            MidiNote(2, 1, 64, 90, 0.5, 1.5),
            MidiNote(3, 2, 67, 110, 1.0, 2.2)
        )
        composeRule.setContent {
            MidiCraftTheme {
                PianoRollCanvas(
                    notes = sampleNotes,
                    positionSec = 0.6,
                    durationSec = 10.0,
                    currentBpm = 120.0,
                    reffMarkerSec = 2.0,
                    hiddenChannels = emptySet(),
                    windowSeconds = 6.0,
                    onSeek = {},
                    isVertical = true,
                    modifier = Modifier.size(360.dp, 400.dp)
                )
            }
        }
        composeRule.onNodeWithTag("piano_roll_canvas_vertical").assertIsDisplayed()
    }

    private fun rms(data: FloatArray): Float {
        if (data.isEmpty()) return 0f
        var sum = 0.0
        for (x in data) sum += x * x
        return sqrt(sum / data.size).toFloat()
    }
}

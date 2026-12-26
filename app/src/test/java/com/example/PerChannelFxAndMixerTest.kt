package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.audio.ChannelFxSettings
import com.example.audio.ChorusSettings
import com.example.audio.EqSettings
import com.example.audio.MidiSynthVoiceRenderer
import com.example.audio.MixerChannelState
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.ui.ResolvedPresetOption
import com.example.ui.screens.MixerScreen
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerChannelFxAndMixerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun perChannelEqAndReverb_affectOnlyTargetChannel() {
        val sampleRate = 44100
        val frames = 1024

        // Reference dry render on CH 0 & CH 1
        val dry = MidiSynthVoiceRenderer(sampleRate)
        dry.noteOn(channel = 0, pitch = 60, velocity = 110)
        val dryL = FloatArray(frames)
        val dryR = FloatArray(frames)
        dry.renderBlock(dryL, dryR, frames)

        // Render with strong EQ boost (+12 dB) + Reverb enabled ONLY on CH 0
        val fxOnCh0 = MidiSynthVoiceRenderer(sampleRate)
        fxOnCh0.setChannelFx(
            channel = 0,
            settings = ChannelFxSettings(
                eq = EqSettings(enabled = true, presetId = "custom", gainsDb = listOf(12f, 12f, 6f, 0f, 0f, 6f, 12f)),
                reverb = ReverbSettings(enabled = true, roomSize = 0.8f, damping = 0.3f, mix = 0.6f),
                chorus = ChorusSettings(enabled = false)
            )
        )
        fxOnCh0.noteOn(channel = 0, pitch = 60, velocity = 110)
        val wetL = FloatArray(frames)
        val wetR = FloatArray(frames)
        fxOnCh0.renderBlock(wetL, wetR, frames)

        val dryEnergy = dryL.sumOf { (it * it).toDouble() }
        val wetEnergy = wetL.sumOf { (it * it).toDouble() }
        assertTrue("Expected boosted channel 0 energy ($wetEnergy) > dry ($dryEnergy)", wetEnergy > dryEnergy * 1.4)

        // Now verify CH 1 stays completely unaffected when only CH 0 has FX
        val ch1Dry = MidiSynthVoiceRenderer(sampleRate)
        ch1Dry.noteOn(channel = 1, pitch = 60, velocity = 110)
        val c1DryL = FloatArray(frames)
        val c1DryR = FloatArray(frames)
        ch1Dry.renderBlock(c1DryL, c1DryR, frames)

        val ch1WithCh0Fx = MidiSynthVoiceRenderer(sampleRate)
        ch1WithCh0Fx.setChannelFx(
            channel = 0,
            settings = ChannelFxSettings(
                eq = EqSettings(enabled = true, presetId = "custom", gainsDb = listOf(12f, 12f, 12f, 12f, 12f, 12f, 12f))
            )
        )
        ch1WithCh0Fx.noteOn(channel = 1, pitch = 60, velocity = 110)
        val c1WetL = FloatArray(frames)
        val c1WetR = FloatArray(frames)
        ch1WithCh0Fx.renderBlock(c1WetL, c1WetR, frames)

        var maxDiff = 0f
        for (i in 0 until frames) {
            val d = abs(c1DryL[i] - c1WetL[i])
            if (d > maxDiff) maxDiff = d
        }
        assertTrue("CH 1 should be untouched by CH 0 EQ (maxDiff=$maxDiff)", maxDiff < 1e-5f)
    }

    @Test
    fun slimMixerStrip_showsAbbreviatedButtonsAndOpensChannelEqTarget() {
        var lastTarget = -1
        composeRule.setContent {
            MidiCraftTheme {
                MixerScreen(
                    channels = (0 until 4).map { MixerChannelState(channel = it, noteCount = 5) },
                    telemetry = PlaybackTelemetry(),
                    eqSettings = EqSettings(),
                    reverbSettings = ReverbSettings(),
                    chorusSettings = ChorusSettings(),
                    masterGain = 1f,
                    getPresetOptions = { listOf(ResolvedPresetOption(0, 0, "Grand Piano", "#1 SF2", 1, false)) },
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
                    onUpdateChorus = {},
                    selectedEqTarget = lastTarget,
                    onSelectEqTarget = { lastTarget = it }
                )
            }
        }

        // Verify abbreviated buttons P, EQ, M, S exist on strip 0
        composeRule.onNodeWithTag("mixer_preset_0").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_eq_0").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_mute_0").assertIsDisplayed()
        composeRule.onNodeWithTag("mixer_solo_0").assertIsDisplayed()

        // Tapping channel EQ button switches to EQ & FX targeting CH 0
        composeRule.onNodeWithTag("mixer_eq_0").performClick()
        composeRule.waitForIdle()
        assertEquals(0, lastTarget)

        // Both OUT (Master Output) and C1 chips are available inside EQ & FX
        composeRule.onNodeWithTag("eq_target_out").assertIsDisplayed()
        composeRule.onNodeWithTag("eq_target_ch_0").assertIsDisplayed()
        composeRule.onNodeWithText("OUT").assertIsDisplayed()

        // Clicking OUT switches back to Master Output (-1)
        composeRule.onNodeWithTag("eq_target_out").performClick()
        assertEquals(-1, lastTarget)
    }
}

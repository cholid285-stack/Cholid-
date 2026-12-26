package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.audio.ChorusSettings
import com.example.audio.EqSettings
import com.example.audio.MixerChannelState
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.audio.Sf2Preset
import com.example.audio.Sf2PresetInfo
import com.example.audio.Sf2ResolvedZone
import com.example.audio.Sf2SampleHeader
import com.example.audio.Sf2SoundFont
import com.example.data.SoundFontEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.ResolvedPresetOption
import com.example.ui.components.EqFxBottomSheet
import com.example.ui.screens.MixerScreen
import com.example.ui.screens.SoundFontScreen
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EqCrashReproTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renderEqTabInMixer_noCrash() {
        composeRule.setContent {
            MidiCraftTheme {
                MixerScreen(
                    channels = (0 until 16).map { MixerChannelState(channel = it, noteCount = if (it < 4) 10 else 0) },
                    telemetry = PlaybackTelemetry(),
                    eqSettings = EqSettings(),
                    reverbSettings = ReverbSettings(),
                    chorusSettings = ChorusSettings(),
                    masterGain = 1.0f,
                    getPresetOptions = {
                        listOf(
                            ResolvedPresetOption(0, 0, "Acoustic Grand", "#1 Primary", 1, false),
                            ResolvedPresetOption(0, 1, "Bright Piano", "#2 Fallback", 2, false)
                        )
                    },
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
        composeRule.onNodeWithTag("mixer_mode_eq").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun renderEqBottomSheet_noCrash() {
        composeRule.setContent {
            MidiCraftTheme {
                EqFxBottomSheet(
                    eqSettings = EqSettings(),
                    reverbSettings = ReverbSettings(),
                    chorusSettings = ChorusSettings(),
                    onToggleEq = {},
                    onSelectPreset = {},
                    onUpdateBand = { _, _ -> },
                    onUpdateReverb = {},
                    onUpdateChorus = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun openChannelPresetPickerAndSelect() {
        var picked: Triple<Int, Int, Int>? = null
        composeRule.setContent {
            MidiCraftTheme {
                MixerScreen(
                    channels = (0 until 4).map { MixerChannelState(channel = it, noteCount = 5) },
                    telemetry = PlaybackTelemetry(),
                    eqSettings = EqSettings(),
                    reverbSettings = ReverbSettings(),
                    chorusSettings = ChorusSettings(),
                    masterGain = 1.0f,
                    getPresetOptions = {
                        listOf(ResolvedPresetOption(0, 4, "Electric Piano 1", "#1 StudioSF2", 1, false))
                    },
                    onSelectChannelPreset = { ch, b, p -> picked = Triple(ch, b, p) },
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
        composeRule.onNodeWithTag("mixer_preset_0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preset_option_row").performClick()
        assertEquals(Triple(0, 0, 4), picked)
    }

    @Test
    fun soundFontScreen_reorderActiveStackButtons() {
        var movedUp: String? = null
        var movedDown: String? = null
        val sf1 = SoundFontEntity("content://sf1", "one.sf2", bankName = "PrimaryBank", isActive = true, priorityOrder = 0, presetCount = 10)
        val sf2 = SoundFontEntity("content://sf2", "two.sf2", bankName = "FallbackBank", isActive = true, priorityOrder = 1, presetCount = 20)
        composeRule.setContent {
            MidiCraftTheme {
                SoundFontScreen(
                    soundFonts = listOf(sf1, sf2),
                    activeStack = listOf(
                        ActiveSf2UiInfo("content://sf1", "one.sf2", "PrimaryBank", "", 10, 100, 1024L, listOf(Sf2PresetInfo(0, 0, "Grand", 1)), 0),
                        ActiveSf2UiInfo("content://sf2", "two.sf2", "FallbackBank", "", 20, 200, 2048L, listOf(Sf2PresetInfo(0, 1, "Bright", 1)), 1)
                    ),
                    loadingSf2Uri = null,
                    onImportFiles = {},
                    onAddFolder = {},
                    onToggleSf2Active = {},
                    onMoveSf2Up = { movedUp = it },
                    onMoveSf2Down = { movedDown = it },
                    onUpdateSf2Volume = { _, _ -> },
                    onDeactivateAll = {},
                    onRemoveSf2 = {},
                    onAuditionPresetNoteOn = { _, _, _, _ -> },
                    onAuditionPresetNoteOff = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithTag("sf2_move_down_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("sf2_move_up_1").performScrollTo().performClick()
        assertEquals("content://sf1", movedDown)
        assertEquals("content://sf2", movedUp)
    }

    @Test
    fun multiSf2PriorityFallbackResolution() {
        val sample = ShortArray(100)
        val hdr = Sf2SampleHeader("s", 0, 100, 10, 90, 44100, 60, 0, 1)
        val zone = Sf2ResolvedZone(0, 0, 127, 0, 127, 0, 0, 0, 0, -1, 0, 0, 0f, 0f, 0, 0.01f, 0.1f, 1f, 0.1f, 0f, 0f)
        val primary = Sf2SoundFont("Primary", "", sample, listOf(hdr), listOf(Sf2Preset("PrimaryPiano", 0, 0, listOf(zone))), emptyList(), 100L)
        val fallback = Sf2SoundFont("Fallback", "", sample, listOf(hdr), listOf(Sf2Preset("FallbackPiano", 0, 0, listOf(zone)), Sf2Preset("FallbackStrings", 48, 0, listOf(zone))), emptyList(), 100L)
        val stack = listOf(primary, fallback)

        fun resolveName(bank: Int, prog: Int): String? {
            for (sf2 in stack) {
                sf2.findPreset(bank, prog)?.let { return it.name }
            }
            return null
        }

        assertEquals("PrimaryPiano", resolveName(0, 0))
        assertEquals("FallbackStrings", resolveName(0, 48))
    }
}

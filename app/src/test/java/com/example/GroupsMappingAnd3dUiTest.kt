package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.audio.MidiSong
import com.example.audio.PlaybackTelemetry
import com.example.audio.Sf2Preset
import com.example.audio.Sf2PresetInfo
import com.example.audio.Sf2ResolvedZone
import com.example.audio.Sf2SoundFont
import com.example.data.Sf2GroupEntity
import com.example.data.Sf2GroupMemberEntity
import com.example.data.Sf2PresetMappingEntity
import com.example.data.SoundFontEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SoundFontScreen
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GroupsMappingAnd3dUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun dummyZone(): Sf2ResolvedZone = Sf2ResolvedZone(
        sampleIndex = 0,
        keyLow = 0,
        keyHigh = 127,
        velLow = 0,
        velHigh = 127,
        startOffset = 0,
        endOffset = 0,
        loopStartOffset = 0,
        loopEndOffset = 0,
        rootKeyOverride = -1,
        coarseTune = 0,
        fineTune = 0,
        pan = 0f,
        attenuationDb = 0f,
        sampleMode = 0,
        attackSec = 0.005f,
        decaySec = 0.2f,
        sustainLevel = 0.8f,
        releaseSec = 0.2f,
        reverbSend = 0f,
        chorusSend = 0f
    )

    @Test
    fun sf2PresetMapping_remapsExactAndFallback_whileKeepingDrumsIsolated() {
        val pianoPreset = Sf2Preset(name = "Studio Piano", program = 0, bank = 0, zones = listOf(dummyZone()))
        val stringsPreset = Sf2Preset(name = "Warm Strings", program = 48, bank = 0, zones = listOf(dummyZone()))
        val drumKitPreset = Sf2Preset(name = "Power Drums", program = 16, bank = 128, zones = listOf(dummyZone()))
        val infos = listOf(
            Sf2PresetInfo(bank = 0, program = 0, name = "Studio Piano", zoneCount = 1),
            Sf2PresetInfo(bank = 0, program = 48, name = "Warm Strings", zoneCount = 1),
            Sf2PresetInfo(bank = 128, program = 16, name = "Power Drums", zoneCount = 1)
        )

        val sf2 = Sf2SoundFont(
            name = "TestBank",
            author = "UnitTest",
            samplePool = ShortArray(16),
            sampleHeaders = emptyList(),
            presets = listOf(pianoPreset, stringsPreset, drumKitPreset),
            presetInfos = infos,
            totalSizeBytes = 1024L
        )

        // Before mapping: (0,0) -> Studio Piano, (0,24) -> null exact
        assertEquals("Studio Piano", sf2.findExactPreset(0, 0)?.name)
        assertNull(sf2.findExactPreset(0, 24))

        // Map MIDI Guitar (0,24) -> Warm Strings (0,48), and Drum Std (128,0) -> Power Drums (128,16)
        sf2.applyPresetMappings(
            mapOf(
                (0 to 24) to (0 to 48),
                (128 to 0) to (128 to 16)
            )
        )

        assertEquals(0 to 48, sf2.mappedTargetFor(0, 24))
        assertEquals("Warm Strings", sf2.findExactPreset(0, 24)?.name)
        assertEquals("Power Drums", sf2.findExactPreset(128, 0)?.name)

        // Unmapped drum bank should NOT fall back to melodic bank 0
        val unmappedDrum = sf2.findFallbackPreset(128, 99)
        assertNotNull(unmappedDrum)
        assertEquals(128, unmappedDrum?.bank)
        assertEquals("Power Drums", unmappedDrum?.name)
    }

    @Test
    fun playerScreen_togglesSlimVolumeSliderVisibility() {
        var toggleCount = 0
        composeRule.setContent {
            MidiCraftTheme {
                PlayerScreen(
                    song = MidiSong(
                        uri = "test://midi",
                        title = "Test Song",
                        format = 1,
                        ticksPerQuarter = 480,
                        durationSec = 30.0,
                        baseBpm = 120.0,
                        timeSignatureNum = 4,
                        timeSignatureDen = 4,
                        trackCount = 1,
                        events = emptyList(),
                        notes = emptyList(),
                        markers = emptyList(),
                        channels = emptyList(),
                        suggestedReffSec = 0.0
                    ),
                    telemetry = PlaybackTelemetry(),
                    activeSf2 = null,
                    reffMarkerSec = 0.0,
                    tempoScale = 1.0,
                    transposeSemitones = 0,
                    eqEnabled = false,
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
                    showVolumeSlider = true,
                    onToggleVolumeSlider = { toggleCount++ }
                )
            }
        }

        composeRule.onNodeWithTag("player_volume_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("player_volume_toggle_button").performClick()
        assertEquals(1, toggleCount)
    }

    @Test
    fun playerScreen_hidesVolumeSliderWhenDisabled() {
        composeRule.setContent {
            MidiCraftTheme {
                PlayerScreen(
                    song = null,
                    telemetry = PlaybackTelemetry(),
                    activeSf2 = null,
                    reffMarkerSec = 0.0,
                    tempoScale = 1.0,
                    transposeSemitones = 0,
                    eqEnabled = false,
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
                    showVolumeSlider = false,
                    onToggleVolumeSlider = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_volume_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("player_volume_toggle_button").assertIsDisplayed()
    }

    @Test
    fun soundFontScreen_showsGroups_selectsGroup_andOpensMappingSheetWithBankProgram() {
        var selectedGroup = -1L
        val groups = listOf(
            Sf2GroupEntity(id = 1L, name = "Dangdut Live", isActive = true),
            Sf2GroupEntity(id = 2L, name = "Orchestra", isActive = false)
        )
        val sf2 = SoundFontEntity(
            uri = "content://sf2/live",
            displayName = "live.sf2",
            bankName = "Live Bank",
            presetCount = 2,
            sampleCount = 4,
            isActive = true,
            priorityOrder = 0,
            volume = 1.0f
        )
        val activeInfo = ActiveSf2UiInfo(
            uri = sf2.uri,
            displayName = sf2.displayName,
            bankName = sf2.bankName,
            author = "Studio",
            presetCount = 2,
            sampleCount = 4,
            totalSizeBytes = 2048L,
            presets = listOf(
                Sf2PresetInfo(bank = 0, program = 0, name = "Grand Piano", zoneCount = 4),
                Sf2PresetInfo(bank = 0, program = 48, name = "Warm Strings", zoneCount = 3)
            ),
            priorityOrder = 0,
            volume = 1.0f
        )
        val members = listOf(
            Sf2GroupMemberEntity(groupId = 1L, sf2Uri = sf2.uri, priorityOrder = 0, volume = 1.0f),
            Sf2GroupMemberEntity(groupId = 2L, sf2Uri = sf2.uri, priorityOrder = 0, volume = 0.8f)
        )
        val mappings = listOf(
            Sf2PresetMappingEntity(sf2.uri, 0, 0, 0, 48)
        )

        composeRule.setContent {
            MidiCraftTheme {
                SoundFontScreen(
                    soundFonts = listOf(sf2),
                    activeStack = listOf(activeInfo),
                    loadingSf2Uri = null,
                    onImportFiles = {},
                    onAddFolder = {},
                    onToggleSf2Active = {},
                    onMoveSf2Up = {},
                    onMoveSf2Down = {},
                    onUpdateSf2Volume = { _, _ -> },
                    onDeactivateAll = {},
                    onRemoveSf2 = {},
                    onAuditionPresetNoteOn = { _, _, _, _ -> },
                    onAuditionPresetNoteOff = { _, _ -> },
                    groups = groups,
                    groupMembers = members,
                    activeGroupId = 1L,
                    presetMappings = mappings,
                    onSelectGroup = { selectedGroup = it }
                )
            }
        }

        // Verify groups bar & switch callback
        composeRule.onNodeWithTag("sf2_groups_section").assertIsDisplayed()
        composeRule.onNodeWithTag("sf2_group_chip_2").performClick()
        assertEquals(2L, selectedGroup)

        // Verify Map button displays rule count and opens mapping sheet showing B000:P000 -> B000:P048
        composeRule.onNodeWithTag("sf2_map_presets_0").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("sf2_mapping_sheet").assertIsDisplayed()
        composeRule.onAllNodesWithText("B000:P000", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("B000:P048", substring = true).onFirst().assertIsDisplayed()
    }
}

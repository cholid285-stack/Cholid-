package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.audio.Sf2Preset
import com.example.audio.Sf2PresetInfo
import com.example.audio.Sf2SoundFont
import com.example.audio.StudioDspChain
import com.example.data.IndexedFolderEntity
import com.example.data.MidiFileEntity
import com.example.data.Sf2DisabledPresetEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SoundFontScreen
import com.example.ui.theme.MidiCraftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h915dp-xxhdpi")
class VolumeFolderBankAndDspTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun makeSf2(): Sf2SoundFont {
        val presets = listOf(
            Sf2Preset(name = "Grand Piano", bank = 0, program = 0, zones = emptyList()),
            Sf2Preset(name = "Bright Piano", bank = 0, program = 1, zones = emptyList()),
            Sf2Preset(name = "Strings", bank = 1, program = 48, zones = emptyList()),
            Sf2Preset(name = "Standard Kit", bank = 128, program = 0, zones = emptyList()),
            Sf2Preset(name = "Room Kit", bank = 128, program = 8, zones = emptyList())
        )
        return Sf2SoundFont(
            name = "TestBank",
            author = "Unit",
            samplePool = ShortArray(1024),
            sampleHeaders = emptyList(),
            presets = presets,
            presetInfos = presets.map { Sf2PresetInfo(bank = it.bank, program = it.program, name = it.name, zoneCount = 0) },
            totalSizeBytes = 2048L
        )
    }

    @Test
    fun sf2DisabledBanksAndPresets_skipRoutingCleanly() {
        val sf2 = makeSf2()
        assertNotNull(sf2.findExactPreset(0, 0))
        assertNotNull(sf2.findExactPreset(1, 48))
        assertNotNull(sf2.findExactPreset(128, 0))

        // Disable single preset B000:P000
        sf2.applyDisabledState(banks = emptySet(), presets = setOf(0 to 0))
        assertNull(sf2.findExactPreset(0, 0))
        assertNotNull(sf2.findExactPreset(0, 1))
        assertTrue(sf2.isPresetDisabled(0, 0))
        assertFalse(sf2.isPresetDisabled(0, 1))

        // Disable entire bank 128 (drums)
        sf2.applyDisabledState(banks = setOf(128), presets = emptySet())
        assertNull(sf2.findExactPreset(128, 0))
        assertNull(sf2.findFallbackPreset(128, 8))
        assertNotNull(sf2.findExactPreset(0, 0))

        // Re-enable all restores presets
        sf2.applyDisabledState(emptySet(), emptySet())
        assertNotNull(sf2.findExactPreset(0, 0))
        assertNotNull(sf2.findExactPreset(128, 0))
    }

    @Test
    fun dspAutoLeveler_boostsWeakSignalAndTamesLoudSignal() {
        val sr = 44_100
        val frames = 16_384 // ~370ms enough for smooth AGC envelope to settle

        fun runSine(amp: Float, autoLevel: Boolean): Pair<Float, Float> {
            val dsp = StudioDspChain(sr).apply {
                eqEnabled = false
                chorusEnabled = false
                reverbEnabled = false
                warmthEnabled = false
                autoLevelEnabled = autoLevel
                weakBoostDb = 9.0f
                limiterEnabled = true
                masterGain = 1.0f
            }
            val l = FloatArray(frames) { (sin(2.0 * Math.PI * 440.0 * it / sr) * amp).toFloat() }
            val r = l.copyOf()
            dsp.processInPlace(l, r, frames)
            // Measure RMS & peak over the final quarter after settling
            var sumSq = 0.0
            var peak = 0f
            val start = frames * 3 / 4
            for (i in start until frames) {
                val v = l[i]
                assertTrue("Output sample must be finite", v.isFinite())
                sumSq += v * v
                if (abs(v) > peak) peak = abs(v)
            }
            val rms = sqrt(sumSq / (frames - start)).toFloat()
            return rms to peak
        }

        val (quietOffRms, _) = runSine(0.05f, autoLevel = false)
        val (quietOnRms, _) = runSine(0.05f, autoLevel = true)
        assertTrue(
            "Weak SF2 signal should be boosted when Auto-Level is ON (off=$quietOffRms, on=$quietOnRms)",
            quietOnRms > quietOffRms * 1.6f
        )

        val (loudOffRms, _) = runSine(0.92f, autoLevel = false)
        val (loudOnRms, loudOnPeak) = runSine(0.92f, autoLevel = true)
        assertTrue(
            "Overly loud SF2 signal should be tamed automatically (off=$loudOffRms, on=$loudOnRms)",
            loudOnRms < loudOffRms * 0.90f
        )
        assertTrue("Loud peak must remain bounded without clipping (peak=$loudOnPeak)", loudOnPeak <= 1.01f)
    }

    @Test
    fun tightDefaultReverb_decaysCleanlyWithoutExcessiveBounce() {
        val sr = 44_100
        val defaultRev = ReverbSettings()
        assertTrue("Default reverb mix should be subtle (<=0.12)", defaultRev.mix <= 0.12f)
        assertTrue("Default reverb damping should be high (>=0.65)", defaultRev.damping >= 0.65f)

        val dsp = StudioDspChain(sr).apply {
            eqEnabled = false
            chorusEnabled = false
            warmthEnabled = false
            autoLevelEnabled = false
            updateReverb(defaultRev)
        }
        val impulseL = FloatArray(512).apply { this[0] = 1.0f }
        val impulseR = impulseL.copyOf()
        dsp.processInPlace(impulseL, impulseR, impulseL.size)

        // Advance ~0.6s of silence and verify tail has decayed cleanly
        val silenceL = FloatArray(26_000)
        val silenceR = FloatArray(26_000)
        dsp.processInPlace(silenceL, silenceR, silenceL.size)
        val endTailPeak = silenceL.takeLast(1024).maxOf { abs(it) }
        assertTrue("Reverb tail should decay cleanly (endTailPeak=$endTailPeak)", endTailPeak < 0.02f)
    }

    @Test
    fun playerScreen_togglesBetweenPianoRollAndFolderPlaylist() {
        val folders = listOf(
            IndexedFolderEntity("tree://dangdut", "Dangdut", midiCount = 1, sf2Count = 0),
            IndexedFolderEntity("tree://pop", "Pop", midiCount = 1, sf2Count = 0)
        )
        val files = listOf(
            MidiFileEntity("uri://1", "Lagu_Dangdut.mid", "Dangdut", "tree://dangdut"),
            MidiFileEntity("uri://2", "Lagu_Pop.mid", "Pop", "tree://pop")
        )
        var playedUri: String? = null
        var deviceVol = 0.6f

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
                    deviceVolumeFrac = deviceVol,
                    onDeviceVolumeChange = { deviceVol = it },
                    onToggleDeviceMute = { deviceVol = if (deviceVol > 0f) 0f else 0.6f },
                    midiFiles = files,
                    folders = folders,
                    onPlaySong = { playedUri = it.uri }
                )
            }
        }

        // Initially shows Piano Roll and Phone Volume HP indicator
        composeRule.onNodeWithTag("piano_roll_canvas").assertIsDisplayed()
        composeRule.onNodeWithText("HP").assertIsDisplayed()

        // Toggle into Playlist view
        composeRule.onNodeWithTag("player_playlist_toggle_button").performClick()
        composeRule.onNodeWithTag("player_playlist_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_playlist_folder_Dangdut").assertIsDisplayed()
        composeRule.onNodeWithText("Lagu Dangdut").performClick()
        assertEquals("uri://1", playedUri)

        // Toggle back to Piano Roll
        composeRule.onNodeWithTag("player_playlist_toggle_button").performClick()
        composeRule.onNodeWithTag("piano_roll_canvas").assertIsDisplayed()
    }

    @Test
    fun filesScreen_separatesMidiFilesByFolderAndFilters() {
        val folders = listOf(
            IndexedFolderEntity("tree://rock", "Rock", midiCount = 1, sf2Count = 0),
            IndexedFolderEntity("tree://jazz", "Jazz", midiCount = 1, sf2Count = 0)
        )
        val files = listOf(
            MidiFileEntity("uri://r1", "Rock_Anthem.mid", "Rock", "tree://rock"),
            MidiFileEntity("uri://j1", "Smooth_Jazz.mid", "Jazz", "tree://jazz")
        )
        var selectedFolder: String? = null

        composeRule.setContent {
            MidiCraftTheme {
                FilesScreen(
                    folders = folders,
                    midiFiles = files,
                    currentSongUri = null,
                    isPlaying = false,
                    isScanning = false,
                    onAddFolder = {},
                    onImportFiles = {},
                    onPlaySong = {},
                    onToggleFavorite = {},
                    onRemoveMidi = {},
                    onRescanFolder = {},
                    onRemoveFolder = {},
                    selectedFolderUri = selectedFolder,
                    onSelectFolder = { selectedFolder = it }
                )
            }
        }

        // Both folder section headers appear when viewing All Folders
        composeRule.onNodeWithTag("files_folder_header_Rock").assertIsDisplayed()
        composeRule.onNodeWithTag("files_folder_header_Jazz").assertIsDisplayed()

        // Clicking folder switcher chip calls onSelectFolder
        composeRule.onNodeWithTag("files_folder_chip_Jazz").performClick()
        assertEquals("tree://jazz", selectedFolder)
    }

    @Test
    fun soundFontScreen_opensBankEnableSheetAndShowsDynamicsCard() {
        val active = listOf(
            ActiveSf2UiInfo(
                uri = "uri://sf2",
                displayName = "Studio.sf2",
                bankName = "Studio",
                author = "Unit",
                presetCount = 2,
                sampleCount = 4,
                totalSizeBytes = 1024L,
                presets = listOf(
                    Sf2PresetInfo(bank = 0, program = 0, name = "Grand Piano", zoneCount = 2),
                    Sf2PresetInfo(bank = 128, program = 0, name = "Drum Kit", zoneCount = 4)
                )
            )
        )
        val toggledBanks = mutableListOf<Pair<Int, Boolean>>()

        composeRule.setContent {
            MidiCraftTheme {
                SoundFontScreen(
                    soundFonts = emptyList(),
                    activeStack = active,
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
                    disabledPresets = listOf(Sf2DisabledPresetEntity("uri://sf2", 128, -1)),
                    onSetBankEnabled = { _, bank, enabled -> toggledBanks.add(bank to enabled) }
                )
            }
        }

        composeRule.onNodeWithTag("sf2_dynamics_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sf2_banks_toggle_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("sf2_bank_enable_sheet").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("sf2_bank_toggle_0").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("sf2_bank_toggle_0").performClick()
        assertEquals(listOf(0 to false), toggledBanks)
    }
}

package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.audio.MidiChannelInfo
import com.example.audio.MidiLyricLine
import com.example.audio.MidiLyricToken
import com.example.audio.MidiNote
import com.example.audio.MidiParser
import com.example.audio.MidiSong
import com.example.audio.PlaybackTelemetry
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MidiLyricsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun parseStandardLyricMetaEvents_buildsLinesAndTimestamps() {
        val track = ByteArrayOutputStream().apply {
            // Tempo = 500,000 us/quarter => 120 BPM (480 ticks = 0.5 s)
            writeMeta(0, 0x51, byteArrayOf(0x07, 0xA1.toByte(), 0x20))
            // Note on C4 at tick 0, note off at tick 1920 (2.0 s)
            writeBytes(0, 0x90, 60, 100)
            // Lyric syllables across two lines
            writeMeta(0, 0x05, "Se".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x05, "la".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x05, "mat ".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x05, "\nPagi ".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x05, "dunia".toByteArray(Charsets.UTF_8))
            writeBytes(0, 0x80, 60, 0)
            // End of track
            writeMeta(0, 0x2F, ByteArray(0))
        }.toByteArray()

        val song = MidiParser.parse(buildMidiBytes(track, tpq = 480), "uri://lyric", "Test Lyric")

        assertEquals(2, song.lyrics.size)
        assertEquals("Selamat", song.lyrics[0].fullText)
        assertEquals("Pagi dunia", song.lyrics[1].fullText)
        assertEquals(0.0, song.lyrics[0].tokens[0].timeSec, 0.01)
        assertEquals(0.5, song.lyrics[0].tokens[1].timeSec, 0.01)
        assertEquals(1.0, song.lyrics[0].tokens[2].timeSec, 0.01)
        assertEquals(1.5, song.lyrics[1].tokens[0].timeSec, 0.01)
        assertEquals(2.0, song.lyrics[1].tokens[1].timeSec, 0.01)
    }

    @Test
    fun parseKarTextEvents_filtersHeadersAndSplitsOnSlashAndBackslash() {
        val track = ByteArrayOutputStream().apply {
            writeMeta(0, 0x51, byteArrayOf(0x07, 0xA1.toByte(), 0x20))
            // KAR metadata headers (must be ignored)
            writeMeta(0, 0x01, "@KMIDI KARAOKE FILE".toByteArray(Charsets.UTF_8))
            writeMeta(0, 0x01, "@TMy Song Title".toByteArray(Charsets.UTF_8))
            // Actual KAR lyrics using / and \ line markers
            writeBytes(0, 0x90, 64, 96)
            writeMeta(0, 0x01, "\\Ku ".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x01, "nyanyi ".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x01, "/Ber".toByteArray(Charsets.UTF_8))
            writeMeta(480, 0x01, "sama".toByteArray(Charsets.UTF_8))
            writeBytes(480, 0x80, 64, 0)
            writeMeta(0, 0x2F, ByteArray(0))
        }.toByteArray()

        val song = MidiParser.parse(buildMidiBytes(track, tpq = 480), "uri://kar", "Test KAR")

        assertEquals(2, song.lyrics.size)
        assertEquals("Ku nyanyi", song.lyrics[0].fullText)
        assertEquals("Bersama", song.lyrics[1].fullText)
    }

    @Test
    fun parseMidiWithoutLyrics_returnsEmptyList() {
        val track = ByteArrayOutputStream().apply {
            writeBytes(0, 0x90, 60, 100)
            writeBytes(480, 0x80, 60, 0)
            writeMeta(0, 0x2F, ByteArray(0))
        }.toByteArray()

        val song = MidiParser.parse(buildMidiBytes(track, tpq = 480), "uri://nolyric", "Instrumental")
        assertTrue(song.lyrics.isEmpty())
    }

    @Test
    fun playerScreen_showsLyricsOverlayWhenEnabledAndTogglesOff() {
        val lyricSong = sampleSongWithLyrics(
            lyrics = listOf(
                MidiLyricLine(
                    startSec = 1.0,
                    endSec = 4.0,
                    tokens = listOf(
                        MidiLyricToken("Halo ", 1.0),
                        MidiLyricToken("semua", 2.0)
                    )
                ),
                MidiLyricLine(
                    startSec = 4.5,
                    endSec = 8.0,
                    tokens = listOf(
                        MidiLyricToken("Mari bernyanyi", 4.5)
                    )
                )
            )
        )

        var showLyrics by mutableStateOf(true)
        var toggleCalls = 0

        composeRule.setContent {
            MidiCraftTheme {
                PlayerScreen(
                    song = lyricSong,
                    telemetry = PlaybackTelemetry(positionSec = 2.2, durationSec = 12.0, currentBpm = 120.0),
                    activeSf2 = null,
                    reffMarkerSec = 8.0,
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
                    showLyrics = showLyrics,
                    onToggleLyrics = {
                        toggleCalls++
                        showLyrics = !showLyrics
                    }
                )
            }
        }

        // Visible when showLyrics = true
        composeRule.onNodeWithTag("lyrics_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Halo semua").assertIsDisplayed()
        composeRule.onNodeWithText("Mari bernyanyi").assertIsDisplayed()

        // Toggle off hides overlay
        composeRule.onNodeWithTag("lyrics_toggle_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, toggleCalls)
        composeRule.onNodeWithTag("lyrics_overlay").assertDoesNotExist()
    }

    @Test
    fun playerScreen_hidesLyricsOverlayWhenSongHasNoLyrics() {
        val instrumentalSong = sampleSongWithLyrics(lyrics = emptyList())

        composeRule.setContent {
            MidiCraftTheme {
                PlayerScreen(
                    song = instrumentalSong,
                    telemetry = PlaybackTelemetry(positionSec = 2.0, durationSec = 12.0, currentBpm = 120.0),
                    activeSf2 = null,
                    reffMarkerSec = 8.0,
                    tempoScale = 1.0,
                    transposeSemitones = 0,
                    eqEnabled = true,
                    isPianoRollVertical = true,
                    onTogglePianoRollOrientation = {},
                    onSeek = {},
                    onSetTempoScale = {},
                    onSetTranspose = {},
                    onOpenEqSheet = {},
                    onOpenExportSheet = {},
                    onOpenSf2Tab = {},
                    onAuditionNoteOn = { _, _ -> },
                    onAuditionNoteOff = { _, _ -> },
                    showLyrics = true,
                    onToggleLyrics = {}
                )
            }
        }

        composeRule.onNodeWithTag("lyrics_overlay").assertDoesNotExist()
        composeRule.onNodeWithTag("lyrics_toggle_button").assertIsDisplayed()
    }

    private fun sampleSongWithLyrics(lyrics: List<MidiLyricLine>): MidiSong = MidiSong(
        uri = "uri://test",
        title = "Demo Song",
        format = 1,
        ticksPerQuarter = 480,
        durationSec = 12.0,
        baseBpm = 120.0,
        timeSignatureNum = 4,
        timeSignatureDen = 4,
        trackCount = 1,
        events = emptyList(),
        notes = listOf(MidiNote(id = 1, channel = 0, pitch = 60, velocity = 100, startSec = 1.0, endSec = 2.5)),
        markers = emptyList(),
        channels = listOf(MidiChannelInfo(0, 0, 1, false, "Piano")),
        suggestedReffSec = 8.0,
        lyrics = lyrics
    )

    private fun buildMidiBytes(trackData: ByteArray, tpq: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // MThd header
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.writeInt32(6)
        out.writeUInt16(0) // format 0
        out.writeUInt16(1) // 1 track
        out.writeUInt16(tpq)
        // MTrk chunk
        out.write("MTrk".toByteArray(Charsets.US_ASCII))
        out.writeInt32(trackData.size)
        out.write(trackData)
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeInt32(v: Int) {
        write((v ushr 24) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 8) and 0xFF)
        write(v and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt16(v: Int) {
        write((v ushr 8) and 0xFF)
        write(v and 0xFF)
    }

    private fun ByteArrayOutputStream.writeVarLen(value: Int) {
        var buffer = value and 0x7F
        var v = value ushr 7
        while (v > 0) {
            buffer = (buffer shl 8) or ((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        while (true) {
            write(buffer and 0xFF)
            if ((buffer and 0x80) != 0) buffer = buffer ushr 8 else break
        }
    }

    private fun ByteArrayOutputStream.writeMeta(delta: Int, type: Int, data: ByteArray) {
        writeVarLen(delta)
        write(0xFF)
        write(type)
        writeVarLen(data.size)
        write(data)
    }

    private fun ByteArrayOutputStream.writeBytes(delta: Int, status: Int, d1: Int, d2: Int) {
        writeVarLen(delta)
        write(status)
        write(d1)
        write(d2)
    }
}

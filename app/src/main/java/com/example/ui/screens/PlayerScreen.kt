package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.outlined.SubtitlesOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.audio.GeneralMidiNames
import com.example.audio.MidiLyricLine
import com.example.audio.MidiSong
import com.example.audio.PlaybackTelemetry
import com.example.data.IndexedFolderEntity
import com.example.data.MidiFileEntity
import com.example.ui.ActiveSf2UiInfo
import com.example.ui.components.MasterVuMeterBar
import com.example.ui.components.PianoRollCanvas
import com.example.ui.components.Studio3dButton
import com.example.ui.components.Studio3dVerticalFader
import com.example.ui.components.StudioOledDisplay
import com.example.ui.components.formatTimeSec
import com.example.ui.components.studio3dPanel
import com.example.ui.components.studioRackChassis
import com.example.ui.theme.MidiChannelColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioViolet
import com.example.ui.theme.StudioVioletDim
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(
    song: MidiSong?,
    telemetry: PlaybackTelemetry,
    activeSf2: ActiveSf2UiInfo?,
    reffMarkerSec: Double,
    tempoScale: Double,
    transposeSemitones: Int,
    eqEnabled: Boolean,
    isPianoRollVertical: Boolean,
    onTogglePianoRollOrientation: () -> Unit,
    onSeek: (Double) -> Unit,
    onSetTempoScale: (Double) -> Unit,
    onSetTranspose: (Int) -> Unit,
    onOpenEqSheet: () -> Unit,
    onOpenExportSheet: () -> Unit,
    onOpenSf2Tab: () -> Unit,
    onAuditionNoteOn: (Int, Int) -> Unit,
    onAuditionNoteOff: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    showLyrics: Boolean = true,
    onToggleLyrics: () -> Unit = {},
    masterGain: Float = 1.0f,
    onMasterGainChange: (Float) -> Unit = {},
    showVolumeSlider: Boolean = true,
    onToggleVolumeSlider: () -> Unit = {},
    deviceVolumeFrac: Float? = null,
    onDeviceVolumeChange: ((Float) -> Unit)? = null,
    onToggleDeviceMute: (() -> Unit)? = null,
    midiFiles: List<MidiFileEntity> = emptyList(),
    folders: List<IndexedFolderEntity> = emptyList(),
    currentSongUri: String? = null,
    selectedFolderUri: String? = null,
    onSelectFolder: (String?) -> Unit = {},
    onPlaySong: (MidiFileEntity) -> Unit = {}
) {
    var hiddenChannels by remember(song?.uri) { mutableStateOf(emptySet<Int>()) }
    var windowSeconds by remember { mutableDoubleStateOf(8.0) }
    var showKeyboard by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }

    val activeChannels = remember(song) {
        song?.channels?.filter { it.noteCount > 0 } ?: emptyList()
    }
    val useDeviceVolume = onDeviceVolumeChange != null && deviceVolumeFrac != null
    val effectiveVol = if (useDeviceVolume) deviceVolumeFrac else masterGain
    val effectiveRange = if (useDeviceVolume) 0f..1f else 0f..1.5f

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Physical Rack Chassis Header Strip + Recessed OLED Readout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .studioRackChassis(
                    cornerRadius = 14.dp,
                    borderAccent = Color(0xFF425270),
                    elevation = 8.dp,
                    showScrews = true
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioOledDisplay(
                modifier = Modifier.weight(1f),
                cornerRadius = 9.dp,
                accentGlow = StudioAmber
            ) {
                Column {
                    Text(
                        text = song?.title ?: "READY TO PLAY",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = StudioAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 1.dp)
                    ) {
                        Text(
                            text = "%.0f BPM".format(telemetry.currentBpm),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StudioCyan
                        )
                        Text(
                            text = "${song?.timeSignatureNum ?: 4}/${song?.timeSignatureDen ?: 4}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextSecondary
                        )
                        Text(
                            text = if (transposeSemitones == 0) "KEY 0" else "KEY %+d".format(transposeSemitones),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (transposeSemitones != 0) StudioCyan else StudioTextMuted
                        )
                        Text(
                            text = "${activeChannels.size} CH",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTextMuted
                        )
                    }
                }
            }

            // Active SF2 Pill shortcut
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (activeSf2 != null) StudioCyanDim else StudioStrip)
                    .border(
                        1.dp,
                        if (activeSf2 != null) StudioCyan.copy(alpha = 0.6f) else StudioBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onOpenSf2Tab() }
                    .padding(horizontal = 10.dp)
                    .testTag("player_sf2_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.LibraryMusic,
                    contentDescription = "Active SoundFont",
                    tint = if (activeSf2 != null) StudioCyan else StudioTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = activeSf2?.bankName?.take(16) ?: "Built-in Synth",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeSf2 != null) StudioCyan else StudioTextSecondary,
                    maxLines = 1
                )
            }
        }

        // 2. Real-time Master VU + Hardware Action Strip (Playlist/Piano Roll, EQ/FX, Export, Keys)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MasterVuMeterBar(
                peakL = telemetry.masterPeakL,
                peakR = telemetry.masterPeakR,
                modifier = Modifier.weight(1f)
            )

            // Toggle between Falling Notes Piano Roll and Folder Playlist
            CompactToolChip(
                label = if (showPlaylist) "NOTES" else "LIST",
                icon = if (showPlaylist) Icons.Filled.Piano else Icons.AutoMirrored.Filled.QueueMusic,
                active = showPlaylist,
                accent = StudioAmber,
                tag = "player_playlist_toggle_button",
                onClick = { showPlaylist = !showPlaylist }
            )

            // EQ/FX button
            CompactToolChip(
                label = "EQ",
                icon = Icons.Filled.GraphicEq,
                active = eqEnabled,
                accent = StudioCyan,
                tag = "player_eq_button",
                onClick = onOpenEqSheet
            )

            // Export Audio (MP3/WAV) button
            CompactToolChip(
                label = "MP3",
                icon = Icons.Filled.FileDownload,
                active = song != null,
                accent = StudioAmber,
                tag = "player_export_button",
                onClick = onOpenExportSheet
            )

            // Audition Keyboard toggle
            IconButton(
                onClick = { showKeyboard = !showKeyboard },
                modifier = Modifier.testTag("player_keyboard_toggle")
            ) {
                Icon(
                    imageVector = Icons.Filled.Piano,
                    contentDescription = "Toggle preview keyboard",
                    tint = if (showKeyboard) StudioAmber else StudioTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // 3. Slim Left-Center Phone Media Volume Slider + Hero Piano Roll OR Folder Playlist
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showVolumeSlider) {
                PlayerVerticalVolumeRail(
                    gain = effectiveVol,
                    valueRange = effectiveRange,
                    isPhoneVolume = useDeviceVolume,
                    onGainChange = { v ->
                        if (useDeviceVolume) onDeviceVolumeChange.invoke(v)
                        else onMasterGainChange(v)
                    },
                    onToggleMute = onToggleDeviceMute,
                    modifier = Modifier
                        .fillMaxHeight(0.76f)
                        .heightIn(min = 160.dp, max = 280.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .studioRackChassis(
                        cornerRadius = 14.dp,
                        topColor = Color(0xFF141822),
                        midColor = Color(0xFF0B0E15),
                        bottomColor = Color(0xFF06080D),
                        borderAccent = if (showPlaylist) StudioAmber.copy(alpha = 0.55f) else StudioBorder,
                        elevation = 8.dp,
                        showScrews = true
                    )
            ) {
                if (showPlaylist) {
                    PlayerFolderPlaylistPanel(
                        midiFiles = midiFiles,
                        folders = folders,
                        currentSongUri = currentSongUri ?: song?.uri,
                        isPlaying = telemetry.isPlaying,
                        selectedFolderUri = selectedFolderUri,
                        onSelectFolder = onSelectFolder,
                        onPlaySong = onPlaySong,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PianoRollCanvas(
                        notes = song?.notes ?: emptyList(),
                        positionSec = telemetry.positionSec,
                        durationSec = telemetry.durationSec,
                        currentBpm = telemetry.currentBpm,
                        reffMarkerSec = reffMarkerSec,
                        hiddenChannels = hiddenChannels,
                        windowSeconds = windowSeconds,
                        onSeek = onSeek,
                        isVertical = isPianoRollVertical,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Synchronized karaoke lyrics overlay directly on the notation
                    val songLyrics = song?.lyrics.orEmpty()
                    if (showLyrics && songLyrics.isNotEmpty()) {
                        LyricsOverlayBar(
                            lyrics = songLyrics,
                            positionSec = telemetry.positionSec,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(
                                    start = if (isPianoRollVertical) 12.dp else 50.dp,
                                    end = 12.dp,
                                    top = if (isPianoRollVertical) 58.dp else 8.dp
                                )
                                .testTag("lyrics_overlay")
                        )
                    }

                    // Floating volume toggle, lyrics toggle, orientation (H/V) & zoom controls on piano roll
                    Row(
                        modifier = Modifier
                            .align(if (isPianoRollVertical) Alignment.TopEnd else Alignment.BottomEnd)
                            .padding(6.dp)
                            .studio3dPanel(
                                cornerRadius = 11.dp,
                                topColor = Color(0xE8202736),
                                bottomColor = Color(0xE810141E),
                                borderAccent = Color(0xFF3A4A68),
                                elevation = 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onToggleVolumeSlider,
                            modifier = Modifier.testTag("player_volume_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showVolumeSlider) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = if (showVolumeSlider) "Sembunyikan slider volume" else "Tampilkan slider volume",
                                tint = if (showVolumeSlider) StudioAmber else StudioTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onToggleLyrics,
                            modifier = Modifier.testTag("lyrics_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (showLyrics) Icons.Filled.Subtitles else Icons.Outlined.SubtitlesOff,
                                contentDescription = if (showLyrics) "Sembunyikan lirik" else "Tampilkan lirik",
                                tint = when {
                                    !showLyrics -> StudioTextMuted
                                    songLyrics.isNotEmpty() -> StudioAmber
                                    else -> StudioCyan.copy(alpha = 0.7f)
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onTogglePianoRollOrientation,
                            modifier = Modifier.testTag("piano_roll_orientation_toggle")
                        ) {
                            Icon(
                                imageVector = if (isPianoRollVertical) Icons.Filled.SwapVert else Icons.Filled.SwapHoriz,
                                contentDescription = if (isPianoRollVertical) "Switch to horizontal piano roll" else "Switch to vertical piano roll",
                                tint = if (isPianoRollVertical) StudioCyan else StudioAmber,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { windowSeconds = (windowSeconds - 2.0).coerceAtLeast(3.0) },
                            modifier = Modifier.testTag("piano_roll_zoom_in")
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { windowSeconds = (windowSeconds + 2.0).coerceAtMost(18.0) },
                            modifier = Modifier.testTag("piano_roll_zoom_out")
                        ) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // 4. Channel visibility pills (tap to isolate/hide on piano roll)
        if (activeChannels.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                activeChannels.forEach { info ->
                    val hidden = info.channel in hiddenChannels
                    val color = MidiChannelColors[info.channel % MidiChannelColors.size]
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (hidden) StudioObsidian else color.copy(alpha = 0.16f))
                            .border(
                                1.dp,
                                if (hidden) StudioBorder else color.copy(alpha = 0.7f),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                hiddenChannels = if (hidden) hiddenChannels - info.channel else hiddenChannels + info.channel
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (hidden) StudioTextMuted else color)
                        )
                        Text(
                            text = "CH${info.channel + 1} ${info.name.take(10)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hidden) StudioTextMuted else StudioTextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 5. Section Markers & Quick Tempo/Transpose Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Markers (Intro, Verse, Reff...)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val markers = song?.markers?.takeIf { it.isNotEmpty() }
                markers?.forEach { mk ->
                    val near = kotlin.math.abs(telemetry.positionSec - mk.timeSec) < 4.0
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    mk.isReff -> StudioVioletDim
                                    near -> StudioAmberDim
                                    else -> StudioStrip
                                }
                            )
                            .border(
                                1.dp,
                                if (mk.isReff) StudioViolet.copy(alpha = 0.7f) else StudioBorder,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onSeek(mk.timeSec) }
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (mk.isReff) {
                            Icon(Icons.Filled.Bookmark, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            text = "${mk.label} ${formatTimeSec(mk.timeSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (mk.isReff) StudioViolet else StudioTextSecondary
                        )
                    }
                }
            }
        }

        // Tempo & Transpose compact tactile steppers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StepperControl(
                label = "TEMPO",
                valueText = "${(tempoScale * 100).roundToInt()}%",
                onMinus = { onSetTempoScale((tempoScale - 0.05).coerceAtLeast(0.5)) },
                onPlus = { onSetTempoScale((tempoScale + 0.05).coerceAtMost(2.0)) },
                onReset = { onSetTempoScale(1.0) },
                accent = StudioAmber,
                tagPrefix = "tempo",
                modifier = Modifier.weight(1f)
            )
            StepperControl(
                label = "TRANSPOSE",
                valueText = if (transposeSemitones == 0) "0 st" else "%+d st".format(transposeSemitones),
                onMinus = { onSetTranspose((transposeSemitones - 1).coerceAtLeast(-12)) },
                onPlus = { onSetTranspose((transposeSemitones + 1).coerceAtMost(12)) },
                onReset = { onSetTranspose(0) },
                accent = StudioCyan,
                tagPrefix = "transpose",
                modifier = Modifier.weight(1f)
            )
        }

        // 6. Optional Live Audition Mini Keyboard
        AnimatedVisibility(visible = showKeyboard) {
            MiniAuditionKeyboard(
                activeNotes = telemetry.activeNotes,
                onNoteOn = { pitch -> onAuditionNoteOn(0, pitch) },
                onNoteOff = { pitch -> onAuditionNoteOff(0, pitch) }
            )
        }
    }
}

@Composable
private fun PlayerFolderPlaylistPanel(
    midiFiles: List<MidiFileEntity>,
    folders: List<IndexedFolderEntity>,
    currentSongUri: String?,
    isPlaying: Boolean,
    selectedFolderUri: String?,
    onSelectFolder: (String?) -> Unit,
    onPlaySong: (MidiFileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val folderNameMap = remember(folders) { folders.associate { it.treeUri to it.displayName } }
    val hasImported = remember(midiFiles) { midiFiles.any { !it.isBundledDemo && it.folderUri == null } }
    val hasDemos = remember(midiFiles) { midiFiles.any { it.isBundledDemo } }

    val filtered = remember(midiFiles, selectedFolderUri) {
        midiFiles.filter { item ->
            when (selectedFolderUri) {
                null -> true
                "__DEMO__" -> item.isBundledDemo
                "__IMPORTED__" -> !item.isBundledDemo && item.folderUri == null
                else -> item.folderUri == selectedFolderUri
            }
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("player_playlist_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Folder switcher chips inside Player playlist
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Studio3dButton(
                label = "All (${midiFiles.size})",
                active = selectedFolderUri == null,
                accent = StudioAmber,
                showLed = true,
                height = 36.dp,
                cornerRadius = 8.dp,
                tag = "player_playlist_folder_all",
                onClick = { onSelectFolder(null) }
            )
            folders.forEach { folder ->
                Studio3dButton(
                    label = folder.displayName,
                    active = selectedFolderUri == folder.treeUri,
                    accent = StudioAmber,
                    icon = Icons.Filled.Folder,
                    showLed = false,
                    height = 36.dp,
                    cornerRadius = 8.dp,
                    tag = "player_playlist_folder_${folder.displayName}",
                    onClick = { onSelectFolder(folder.treeUri) }
                )
            }
            if (hasImported) {
                Studio3dButton(
                    label = "Imported",
                    active = selectedFolderUri == "__IMPORTED__",
                    accent = StudioCyan,
                    showLed = true,
                    height = 36.dp,
                    cornerRadius = 8.dp,
                    onClick = { onSelectFolder("__IMPORTED__") }
                )
            }
            if (hasDemos) {
                Studio3dButton(
                    label = "Demos",
                    active = selectedFolderUri == "__DEMO__",
                    accent = StudioCyan,
                    showLed = true,
                    height = 36.dp,
                    cornerRadius = 8.dp,
                    onClick = { onSelectFolder("__DEMO__") }
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No MIDI tracks in this folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.uri }) { entity ->
                    val isCurrent = entity.uri == currentSongUri
                    val folderTag = when {
                        entity.isBundledDemo -> "Demos"
                        entity.folderUri != null -> folderNameMap[entity.folderUri] ?: entity.relativePath
                        else -> "Imported"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studio3dPanel(
                                cornerRadius = 10.dp,
                                topColor = if (isCurrent) Color(0xFF2B2415) else Color(0xFF1A202D),
                                bottomColor = Color(0xFF0E121A),
                                borderAccent = if (isCurrent) StudioAmber else StudioBorder,
                                elevation = 3.dp
                            )
                            .clickable { onPlaySong(entity) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("player_playlist_item"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isCurrent && isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = if (isCurrent) StudioAmber else StudioCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entity.displayName.substringBeforeLast('.').replace('_', ' '),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isCurrent) StudioAmber else StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildList {
                                    if (entity.durationSec > 0) add(formatTimeSec(entity.durationSec))
                                    if (entity.bpm > 0) add("${entity.bpm.toInt()} BPM")
                                    if (folderTag.isNotBlank()) add(folderTag)
                                }.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerVerticalVolumeRail(
    gain: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1.5f,
    isPhoneVolume: Boolean = false,
    onGainChange: (Float) -> Unit,
    onToggleMute: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var lastNonZeroGain by remember { mutableStateOf(gain.takeIf { it > 0.05f } ?: valueRange.endInclusive.coerceAtMost(1.0f)) }
    val isMuted = gain <= 0.01f

    Column(
        modifier = modifier
            .width(42.dp)
            .studioRackChassis(
                cornerRadius = 12.dp,
                topColor = Color(0xFF1F2635),
                midColor = Color(0xFF151B26),
                bottomColor = Color(0xFF0C1018),
                borderAccent = if (isMuted) StudioBorder else StudioAmber.copy(alpha = 0.6f),
                elevation = 6.dp,
                showScrews = false
            )
            .padding(vertical = 4.dp)
            .testTag("player_volume_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = {
                if (onToggleMute != null) {
                    onToggleMute()
                } else if (isMuted) {
                    onGainChange(lastNonZeroGain)
                } else {
                    lastNonZeroGain = gain.coerceIn(0.2f, valueRange.endInclusive)
                    onGainChange(0f)
                }
            },
            modifier = Modifier.testTag("player_volume_mute_button")
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (isMuted) "Unmute volume" else "Mute volume",
                tint = if (isMuted) StudioTextMuted else StudioAmber,
                modifier = Modifier.size(16.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Studio3dVerticalFader(
                value = gain.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { next ->
                    if (next > 0.05f) lastNonZeroGain = next
                    onGainChange(next)
                },
                valueRange = valueRange,
                accent = if (isMuted) StudioTextMuted else StudioAmber,
                trackWidth = 4.dp,
                capWidth = 22.dp,
                capHeight = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_volume_slider")
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 4.dp)
        ) {
            if (isPhoneVolume) {
                Text(
                    text = "HP",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isMuted) StudioTextMuted else StudioCyan,
                    maxLines = 1
                )
            }
            Text(
                text = "${(gain * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isMuted) StudioTextMuted else StudioAmber,
                maxLines = 1,
                modifier = Modifier.testTag("player_volume_label")
            )
        }
    }
}

@Composable
private fun LyricsOverlayBar(
    lyrics: List<MidiLyricLine>,
    positionSec: Double,
    modifier: Modifier = Modifier
) {
    val activeIdx = remember(lyrics, positionSec) {
        var found = -1
        for (i in lyrics.indices) {
            if (positionSec >= lyrics[i].startSec) {
                found = i
            } else {
                break
            }
        }
        found
    }

    val (currentLine, nextLine, highlightActive) = remember(lyrics, activeIdx, positionSec) {
        when {
            activeIdx < 0 -> Triple(lyrics.firstOrNull(), lyrics.getOrNull(1), false)
            positionSec > lyrics[activeIdx].endSec + 2.0 && activeIdx + 1 < lyrics.size ->
                Triple(lyrics[activeIdx + 1], lyrics.getOrNull(activeIdx + 2), false)
            else -> Triple(lyrics[activeIdx], lyrics.getOrNull(activeIdx + 1), true)
        }
    }

    if (currentLine == null) return

    val annotatedLine = remember(currentLine, positionSec, highlightActive) {
        buildAnnotatedString {
            currentLine.tokens.forEach { token ->
                val sung = highlightActive && positionSec >= token.timeSec
                withStyle(
                    SpanStyle(
                        color = if (sung) StudioAmber else StudioTextPrimary,
                        fontWeight = if (sung) FontWeight.Bold else FontWeight.SemiBold
                    )
                ) {
                    append(token.text)
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioObsidian.copy(alpha = 0.78f))
            .border(0.75.dp, StudioBorder.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = annotatedLine,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("lyrics_current_line")
        )
        if (nextLine != null && nextLine.fullText.isNotBlank()) {
            Text(
                text = nextLine.fullText,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("lyrics_next_line")
            )
        }
    }
}

@Composable
private fun CompactToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Studio3dButton(
        label = label,
        active = active,
        accent = accent,
        icon = icon,
        showLed = false,
        height = 40.dp,
        cornerRadius = 10.dp,
        tag = tag,
        onClick = onClick
    )
}

@Composable
private fun StepperControl(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onReset: () -> Unit,
    accent: Color,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .studio3dPanel(cornerRadius = 12.dp, borderAccent = accent.copy(alpha = 0.45f), elevation = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onMinus, modifier = Modifier.testTag("${tagPrefix}_minus")) {
            Icon(Icons.Filled.Remove, contentDescription = "Decrease $label", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clickable(onClick = onReset)
                .padding(horizontal = 2.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
            Text(valueText, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = accent)
        }
        IconButton(onClick = onPlus, modifier = Modifier.testTag("${tagPrefix}_plus")) {
            Icon(Icons.Filled.Add, contentDescription = "Increase $label", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun MiniAuditionKeyboard(
    activeNotes: Set<Int>,
    onNoteOn: (Int) -> Unit,
    onNoteOff: (Int) -> Unit
) {
    val startPitch = 60 // C4
    val whitePitches = remember {
        (startPitch..(startPitch + 24)).filter { !GeneralMidiNames.isBlackKey(it) }
    }
    Surface(
        color = StudioDeck,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
            .padding(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            whitePitches.forEach { pitch ->
                val isLit = pitch in activeNotes
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp, topStart = 2.dp, topEnd = 2.dp))
                        .background(if (isLit) StudioAmber else Color(0xFFE2E8F0))
                        .pointerInput(pitch) {
                            detectTapGestures(
                                onPress = {
                                    onNoteOn(pitch)
                                    tryAwaitRelease()
                                    onNoteOff(pitch)
                                }
                            )
                        },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (pitch % 12 == 0) {
                        Text(
                            text = "C${(pitch / 12) - 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioObsidian,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

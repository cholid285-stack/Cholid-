package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.rememberPhoneVolumeState
import com.example.ui.MidiStudioViewModel
import com.example.ui.StudioTab
import com.example.ui.components.BottomStudioDock
import com.example.ui.components.EqFxBottomSheet
import com.example.ui.components.ExportAudioSheet
import com.example.ui.components.StudioNavigationRail
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.MixerScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SoundFontScreen
import com.example.ui.theme.MidiCraftTheme
import com.example.ui.theme.StudioObsidian

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(StudioObsidian.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(StudioObsidian.toArgb())
        )
        setContent {
            MidiCraftTheme {
                MidiCraftApp(activity = this)
            }
        }
    }
}

@Composable
private fun MidiCraftApp(
    activity: ComponentActivity,
    vm: MidiStudioViewModel = viewModel()
) {
    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val currentSongEntity by vm.currentSongEntity.collectAsStateWithLifecycle()
    val currentSong by vm.currentSong.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val reffMarkerSec by vm.activeReffSec.collectAsStateWithLifecycle()
    val mixerChannels by vm.mixerChannels.collectAsStateWithLifecycle()
    val channelFxList by vm.channelFx.collectAsStateWithLifecycle()
    val selectedEqTarget by vm.selectedEqTarget.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val midiFiles by vm.midiFiles.collectAsStateWithLifecycle()
    val soundFonts by vm.soundFonts.collectAsStateWithLifecycle()
    val sf2Groups by vm.sf2Groups.collectAsStateWithLifecycle()
    val sf2GroupMembers by vm.sf2GroupMembers.collectAsStateWithLifecycle()
    val sf2PresetMappings by vm.sf2PresetMappings.collectAsStateWithLifecycle()
    val sf2DisabledPresets by vm.sf2DisabledPresets.collectAsStateWithLifecycle()
    val activeSf2GroupId by vm.activeSf2GroupId.collectAsStateWithLifecycle()
    val selectedFolderUri by vm.selectedFolderUri.collectAsStateWithLifecycle()
    val activeSf2Stack by vm.activeSf2Stack.collectAsStateWithLifecycle()
    val phoneVolume = rememberPhoneVolumeState()
    val isScanning by vm.isScanning.collectAsStateWithLifecycle()
    val loadingSf2Uri by vm.loadingSf2Uri.collectAsStateWithLifecycle()
    val loadingSf2Status by vm.loadingSf2Status.collectAsStateWithLifecycle()
    val activeSf2 = activeSf2Stack.firstOrNull()
    val activeSf2BadgeLabel = when {
        activeSf2Stack.isEmpty() -> "Built-in Synth"
        activeSf2Stack.size == 1 -> activeSf2Stack.first().bankName
        else -> "${activeSf2Stack.first().bankName.take(10)} +${activeSf2Stack.size - 1}"
    }
    val showEqSheet by vm.showEqSheet.collectAsStateWithLifecycle()
    val showExportSheet by vm.showExportSheet.collectAsStateWithLifecycle()
    val exportState by vm.exportState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Keep screen on during live playback if enabled in studio settings
    DisposableEffect(settings.keepScreenOn, telemetry.isPlaying) {
        if (settings.keepScreenOn && telemetry.isPlaying) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Return to Player tab on system back when on a secondary tab
    BackHandler(enabled = activeTab != StudioTab.PLAYER) {
        vm.selectTab(StudioTab.PLAYER)
    }

    // Storage Access Framework Launchers (zero broad storage permissions!)
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.importFolder(uri)
    }

    val multiFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(uris)
    }

    val openAnyFiles: () -> Unit = {
        multiFilePickerLauncher.launch(
            arrayOf(
                "audio/midi",
                "audio/x-midi",
                "application/x-midi",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    Scaffold(
        containerColor = StudioObsidian,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioObsidian)
        ) {
            val isWideScreen = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                // Responsive NavigationRail on tablets / landscape / foldables
                if (isWideScreen) {
                    StudioNavigationRail(
                        activeTab = activeTab,
                        onSelectTab = vm::selectTab,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.statusBars)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (activeTab) {
                            StudioTab.PLAYER -> PlayerScreen(
                                song = currentSong,
                                telemetry = telemetry,
                                activeSf2 = activeSf2?.copy(
                                    bankName = activeSf2BadgeLabel
                                ),
                                reffMarkerSec = reffMarkerSec,
                                tempoScale = settings.tempoScale,
                                transposeSemitones = settings.transposeSemitones,
                                eqEnabled = settings.eqSettings.enabled,
                                isPianoRollVertical = settings.pianoRollVertical,
                                onTogglePianoRollOrientation = { vm.setPianoRollVertical(!settings.pianoRollVertical) },
                                onSeek = vm::seekTo,
                                onSetTempoScale = vm::setTempoScale,
                                onSetTranspose = vm::setTranspose,
                                onOpenEqSheet = { vm.setShowEqSheet(true) },
                                onOpenExportSheet = {
                                    vm.resetExportState()
                                    vm.setShowExportSheet(true)
                                },
                                onOpenSf2Tab = { vm.selectTab(StudioTab.SF2) },
                                onAuditionNoteOn = { ch, p -> vm.auditionNoteOn(ch, p) },
                                onAuditionNoteOff = { ch, p -> vm.auditionNoteOff(ch, p) },
                                showLyrics = settings.showLyrics,
                                onToggleLyrics = { vm.setShowLyrics(!settings.showLyrics) },
                                masterGain = settings.masterGain,
                                onMasterGainChange = vm::setMasterGain,
                                showVolumeSlider = settings.showPlayerVolumeSlider,
                                onToggleVolumeSlider = { vm.setShowPlayerVolumeSlider(!settings.showPlayerVolumeSlider) },
                                deviceVolumeFrac = phoneVolume.volumeFrac,
                                onDeviceVolumeChange = phoneVolume::updateVolumeFrac,
                                onToggleDeviceMute = phoneVolume::toggleMute,
                                midiFiles = midiFiles,
                                folders = folders,
                                currentSongUri = currentSongEntity?.uri,
                                selectedFolderUri = selectedFolderUri,
                                onSelectFolder = vm::setSelectedFolderUri,
                                onPlaySong = vm::playSong
                            )

                            StudioTab.MIXER -> MixerScreen(
                                channels = mixerChannels,
                                telemetry = telemetry,
                                eqSettings = settings.eqSettings,
                                reverbSettings = settings.reverbSettings,
                                chorusSettings = settings.chorusSettings,
                                masterGain = settings.masterGain,
                                getPresetOptions = vm::getPresetOptionsForChannel,
                                onSelectChannelPreset = vm::setChannelPreset,
                                onResetChannelPreset = vm::resetChannelPreset,
                                onAuditionPresetNoteOn = { ch, p, prog, bank -> vm.auditionNoteOn(ch, p, prog, bank) },
                                onAuditionPresetNoteOff = { ch, p -> vm.auditionNoteOff(ch, p) },
                                onVolumeChange = vm::updateChannelVolume,
                                onPanChange = vm::updateChannelPan,
                                onToggleMute = vm::toggleChannelMute,
                                onToggleSolo = vm::toggleChannelSolo,
                                onResetMixer = vm::resetMixer,
                                onMasterGainChange = vm::setMasterGain,
                                onToggleEq = vm::updateEqEnabled,
                                onSelectPreset = vm::selectEqPreset,
                                onUpdateBand = vm::updateEqBand,
                                onUpdateReverb = vm::updateReverb,
                                onUpdateChorus = vm::updateChorus,
                                channelFxList = channelFxList,
                                selectedEqTarget = selectedEqTarget,
                                onSelectEqTarget = vm::selectEqTarget,
                                onToggleTargetEq = vm::updateTargetEqEnabled,
                                onSelectTargetPreset = vm::selectTargetEqPreset,
                                onUpdateTargetBand = vm::updateTargetEqBand,
                                onUpdateTargetReverb = vm::updateTargetReverb,
                                onUpdateTargetChorus = vm::updateTargetChorus,
                                onResetTargetFx = vm::resetTargetFx
                            )

                            StudioTab.FILES -> FilesScreen(
                                folders = folders,
                                midiFiles = midiFiles,
                                currentSongUri = currentSongEntity?.uri,
                                isPlaying = telemetry.isPlaying,
                                isScanning = isScanning,
                                onAddFolder = { folderPickerLauncher.launch(null) },
                                onImportFiles = openAnyFiles,
                                onPlaySong = vm::playSong,
                                onToggleFavorite = vm::toggleFavorite,
                                onRemoveMidi = vm::removeMidiFile,
                                onRescanFolder = vm::rescanFolder,
                                onRemoveFolder = vm::removeFolder,
                                selectedFolderUri = selectedFolderUri,
                                onSelectFolder = vm::setSelectedFolderUri
                            )

                            StudioTab.SF2 -> SoundFontScreen(
                                soundFonts = soundFonts,
                                activeStack = activeSf2Stack,
                                loadingSf2Uri = loadingSf2Uri,
                                onImportFiles = openAnyFiles,
                                onAddFolder = { folderPickerLauncher.launch(null) },
                                onToggleSf2Active = vm::toggleSoundFontActive,
                                onMoveSf2Up = vm::moveSoundFontUp,
                                onMoveSf2Down = vm::moveSoundFontDown,
                                onUpdateSf2Volume = vm::updateSoundFontVolume,
                                onDeactivateAll = vm::deactivateAllSoundFonts,
                                onRemoveSf2 = vm::removeSoundFont,
                                onAuditionPresetNoteOn = { ch, p, prog, bank -> vm.auditionNoteOn(ch, p, prog, bank) },
                                onAuditionPresetNoteOff = { ch, p -> vm.auditionNoteOff(ch, p) },
                                loadingSf2Status = loadingSf2Status,
                                groups = sf2Groups,
                                groupMembers = sf2GroupMembers,
                                activeGroupId = activeSf2GroupId,
                                presetMappings = sf2PresetMappings,
                                onSelectGroup = vm::selectSf2Group,
                                onCreateGroup = vm::createSf2Group,
                                onRenameGroup = vm::renameSf2Group,
                                onDeleteGroup = vm::deleteSf2Group,
                                onSetGroupMembers = vm::setGroupMembersAndActivate,
                                onSavePresetMapping = vm::saveSf2PresetMapping,
                                onDeletePresetMapping = vm::deleteSf2PresetMapping,
                                onClearAllMappings = vm::clearAllMappingsForSf2,
                                disabledPresets = sf2DisabledPresets,
                                onSetBankEnabled = vm::setSf2BankEnabled,
                                onSetPresetEnabled = vm::setSf2PresetEnabled,
                                onEnableAllForSf2 = vm::enableAllForSf2,
                                autoLevelEnabled = settings.sf2AutoLevelEnabled,
                                weakBoostDb = settings.sf2WeakBoostDb,
                                warmthEnabled = settings.sf2WarmthEnabled,
                                onUpdateSf2Dynamics = vm::updateSf2Dynamics
                            )

                            StudioTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                folderCount = folders.size,
                                midiCount = midiFiles.size,
                                sf2Count = soundFonts.size,
                                activeSf2Label = activeSf2BadgeLabel,
                                hasActiveSong = currentSong != null,
                                onUpdateSampleRate = { vm.updateAudioEnginePrefs(sampleRateHz = it) },
                                onUpdateBufferFrames = { vm.updateAudioEnginePrefs(bufferFrames = it) },
                                onUpdatePolyphony = { vm.updateAudioEnginePrefs(maxPolyphony = it) },
                                onUpdateMasterGain = { vm.updateAudioEnginePrefs(masterGain = it) },
                                onToggleLimiter = { vm.updateAudioEnginePrefs(limiterEnabled = it) },
                                onToggleKeepScreenOn = { vm.updatePlaybackToggles(keepScreenOn = it) },
                                onToggleAutoLoop = { vm.updatePlaybackToggles(autoLoopSong = it) },
                                onToggleAutoPlayNext = { vm.updatePlaybackToggles(autoPlayNext = it) },
                                onRescanAll = vm::rescanAllFolders,
                                onOpenExportSheet = {
                                    vm.resetExportState()
                                    vm.setShowExportSheet(true)
                                },
                                onToggleShowPlayerVolume = vm::setShowPlayerVolumeSlider,
                                onUpdateSf2Dynamics = vm::updateSf2Dynamics
                            )
                        }
                    }

                    BottomStudioDock(
                        isPlaying = telemetry.isPlaying,
                        positionSec = telemetry.positionSec,
                        durationSec = telemetry.durationSec,
                        reffMarkerSec = reffMarkerSec,
                        reffLoopEnabled = telemetry.reffLoopEnabled,
                        activeTab = activeTab,
                        showTabs = !isWideScreen,
                        onSeek = vm::seekTo,
                        onPlayPause = vm::togglePlayPause,
                        onPrev = vm::playPrevious,
                        onNext = { vm.playNext(autoStart = true) },
                        onJumpReff = vm::jumpToReff,
                        onSaveReff = vm::setReffMarkerAtCurrent,
                        onToggleReffLoop = vm::toggleReffLoop,
                        onSelectTab = vm::selectTab
                    )
                }
            }
        }
    }

    if (showEqSheet) {
        EqFxBottomSheet(
            eqSettings = settings.eqSettings,
            reverbSettings = settings.reverbSettings,
            chorusSettings = settings.chorusSettings,
            onToggleEq = { vm.updateTargetEqEnabled(selectedEqTarget, it) },
            onSelectPreset = { vm.selectTargetEqPreset(selectedEqTarget, it) },
            onUpdateBand = { idx, db -> vm.updateTargetEqBand(selectedEqTarget, idx, db) },
            onUpdateReverb = { vm.updateTargetReverb(selectedEqTarget, it) },
            onUpdateChorus = { vm.updateTargetChorus(selectedEqTarget, it) },
            onDismiss = { vm.setShowEqSheet(false) },
            channels = mixerChannels,
            channelFxList = channelFxList,
            selectedEqTarget = selectedEqTarget,
            onSelectEqTarget = vm::selectEqTarget,
            onResetTargetFx = { vm.resetTargetFx(selectedEqTarget) }
        )
    }

    if (showExportSheet) {
        ExportAudioSheet(
            song = currentSong,
            activeSf2Name = activeSf2BadgeLabel,
            exportState = exportState,
            onStartExport = vm::startExport,
            onCancelExport = vm::cancelExport,
            onShare = vm::shareExportedFile,
            onDismiss = { vm.setShowExportSheet(false) }
        )
    }
}

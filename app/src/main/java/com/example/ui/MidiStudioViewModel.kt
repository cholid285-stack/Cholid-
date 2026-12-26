package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioExportOptions
import com.example.audio.ChannelFxSettings
import com.example.audio.ChorusSettings
import com.example.audio.EqBands
import com.example.audio.EqSettings
import com.example.audio.ExportUiState
import com.example.audio.GeneralMidiNames
import com.example.audio.MidiOfflineExporter
import com.example.audio.MidiSong
import com.example.audio.MidiSynthEngine
import com.example.audio.MixerChannelState
import com.example.audio.PlaybackTelemetry
import com.example.audio.ReverbSettings
import com.example.audio.MidiBankRouter
import com.example.audio.Sf2PresetInfo
import com.example.audio.Sf2SoundFont
import com.example.data.IndexedFolderEntity
import com.example.data.MidiFileEntity
import com.example.data.MidiLibraryRepository
import com.example.data.MidiStudioDatabase
import com.example.data.PersistedStudioSettings
import com.example.data.Sf2DisabledPresetEntity
import com.example.data.Sf2GroupEntity
import com.example.data.Sf2GroupMemberEntity
import com.example.data.Sf2PresetMappingEntity
import com.example.data.SoundFontEntity
import com.example.data.StudioPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class StudioTab {
    PLAYER, MIXER, FILES, SF2, SETTINGS
}

data class ActiveSf2UiInfo(
    val uri: String,
    val displayName: String,
    val bankName: String,
    val author: String,
    val presetCount: Int,
    val sampleCount: Int,
    val totalSizeBytes: Long,
    val presets: List<Sf2PresetInfo>,
    val priorityOrder: Int = 0,
    val volume: Float = 1.0f,
    val isMemoryMapped: Boolean = false
)

data class ResolvedPresetOption(
    val bank: Int,
    val program: Int,
    val name: String,
    val sourceLabel: String,
    val sourceRank: Int,       // 1 = primary SF2, 2 = fallback SF2, 0 = GM built-in
    val isShadowed: Boolean = false
)

class MidiStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MidiStudioDatabase.getInstance(application)
    private val preferences = StudioPreferences(application)
    private val repository = MidiLibraryRepository(application, database.studioDao(), preferences)
    private val engine = MidiSynthEngine()

    val folders: StateFlow<List<IndexedFolderEntity>> = repository.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val midiFiles: StateFlow<List<MidiFileEntity>> = repository.midiFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val soundFonts: StateFlow<List<SoundFontEntity>> = repository.soundFonts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sf2Groups: StateFlow<List<Sf2GroupEntity>> = repository.sf2Groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sf2GroupMembers: StateFlow<List<Sf2GroupMemberEntity>> = repository.sf2GroupMembers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sf2PresetMappings: StateFlow<List<Sf2PresetMappingEntity>> = repository.sf2PresetMappings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sf2DisabledPresets: StateFlow<List<Sf2DisabledPresetEntity>> = repository.sf2DisabledPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeSf2GroupId = MutableStateFlow(0L)
    val activeSf2GroupId: StateFlow<Long> = _activeSf2GroupId.asStateFlow()

    // Shared folder filter between Files tab and Player playlist view (null = All, "__DEMO__", "__IMPORTED__", or treeUri)
    private val _selectedFolderUri = MutableStateFlow<String?>(null)
    val selectedFolderUri: StateFlow<String?> = _selectedFolderUri.asStateFlow()

    val telemetry: StateFlow<PlaybackTelemetry> = engine.telemetry

    private val _activeTab = MutableStateFlow(StudioTab.PLAYER)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    private val _currentSongEntity = MutableStateFlow<MidiFileEntity?>(null)
    val currentSongEntity: StateFlow<MidiFileEntity?> = _currentSongEntity.asStateFlow()

    private val _currentSong = MutableStateFlow<MidiSong?>(null)
    val currentSong: StateFlow<MidiSong?> = _currentSong.asStateFlow()

    private val _activeReffSec = MutableStateFlow(0.0)
    val activeReffSec: StateFlow<Double> = _activeReffSec.asStateFlow()

    private val _mixerChannels = MutableStateFlow(
        (0 until 16).map { ch -> MixerChannelState(channel = ch, isDrum = ch == 9) }
    )
    val mixerChannels: StateFlow<List<MixerChannelState>> = _mixerChannels.asStateFlow()

    // Per-channel independent EQ + Reverb + Chorus (CH 1..16)
    private val _channelFx = MutableStateFlow(List(16) { ChannelFxSettings() })
    val channelFx: StateFlow<List<ChannelFxSettings>> = _channelFx.asStateFlow()

    // EQ & FX editor target: -1 = Master Output ("Output Akhir"), 0..15 = MIDI channel
    private val _selectedEqTarget = MutableStateFlow(-1)
    val selectedEqTarget: StateFlow<Int> = _selectedEqTarget.asStateFlow()

    private val _settings = MutableStateFlow(PersistedStudioSettings())
    val settings: StateFlow<PersistedStudioSettings> = _settings.asStateFlow()

    // Multi-SF2 priority stack (index 0 = highest priority / primary)
    private val _activeSf2Stack = MutableStateFlow<List<ActiveSf2UiInfo>>(emptyList())
    val activeSf2Stack: StateFlow<List<ActiveSf2UiInfo>> = _activeSf2Stack.asStateFlow()

    private val parsedSf2Cache = LinkedHashMap<String, Sf2SoundFont>()
    private var loadedSf2Stack: List<Sf2SoundFont> = emptyList()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _loadingSf2Uri = MutableStateFlow<String?>(null)
    val loadingSf2Uri: StateFlow<String?> = _loadingSf2Uri.asStateFlow()

    private val _loadingSf2Status = MutableStateFlow<String?>(null)
    val loadingSf2Status: StateFlow<String?> = _loadingSf2Status.asStateFlow()

    private val _isLoadingSong = MutableStateFlow(false)
    val isLoadingSong: StateFlow<Boolean> = _isLoadingSong.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()
    private var exportJob: Job? = null
    private var masterGainPersistJob: Job? = null

    private val _showEqSheet = MutableStateFlow(false)
    val showEqSheet: StateFlow<Boolean> = _showEqSheet.asStateFlow()

    private val _showExportSheet = MutableStateFlow(false)
    val showExportSheet: StateFlow<Boolean> = _showExportSheet.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    init {
        engine.onSongEnded = {
            if (_settings.value.autoPlayNext && !_settings.value.autoLoopSong) {
                viewModelScope.launch { playNext(autoStart = true) }
            }
        }
        bootstrapSession()
    }

    private fun bootstrapSession() {
        viewModelScope.launch {
            repository.ensureSeedDemos()
            val saved = preferences.settingsFlow.first()
            _settings.value = saved

            engine.reconfigureAudio(saved.sampleRateHz, saved.bufferFrames)
            engine.setMaxPolyphony(saved.maxPolyphony)
            engine.setMasterGain(saved.masterGain)
            engine.setLimiterEnabled(saved.limiterEnabled)
            engine.setAutoLoopSong(saved.autoLoopSong)
            engine.setTempoScale(saved.tempoScale)
            engine.setTranspose(saved.transposeSemitones)
            engine.updateEq(saved.eqSettings)
            engine.updateReverb(saved.reverbSettings)
            engine.updateChorus(saved.chorusSettings)
            engine.updateSf2Dynamics(saved.sf2AutoLevelEnabled, saved.sf2WeakBoostDb, saved.sf2WarmthEnabled)

            // Restore persistent SF2 groups & active multi-SF2 priority stack
            val sf2List = repository.getAllSoundFontsSnapshot()
            val seedActive = sf2List
                .filter { it.isActive }
                .sortedWith(compareBy<SoundFontEntity> { it.priorityOrder }.thenBy { it.displayName.lowercase() })
                .ifEmpty {
                    saved.lastSf2Uri?.let { uri -> listOfNotNull(sf2List.find { it.uri == uri }) } ?: emptyList()
                }
            val activeGroup = repository.ensureDefaultSf2Group(seedActive)
            _activeSf2GroupId.value = activeGroup.id
            val groupMembers = repository.getGroupMembersSnapshot(activeGroup.id)
            val sf2ByUri = sf2List.associateBy { it.uri }
            val orderedToLoad: List<Pair<SoundFontEntity, Float>> = if (groupMembers.isNotEmpty()) {
                groupMembers.sortedBy { it.priorityOrder }.mapNotNull { m ->
                    sf2ByUri[m.sf2Uri]?.let { it to m.volume }
                }
            } else {
                seedActive.map { it to it.volume }
            }
            if (orderedToLoad.isNotEmpty()) {
                loadAndActivateStack(orderedToLoad)
            }

            // Restore last MIDI file (or first bundled demo)
            val allMidis = repository.getAllMidiSnapshot()
            val songTarget = saved.lastSongUri?.let { uri -> allMidis.find { it.uri == uri } }
                ?: allMidis.firstOrNull()
            if (songTarget != null) {
                loadSongInternal(songTarget, autoPlay = false, silentOnError = true)
            }
        }
    }

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun setSelectedFolderUri(uri: String?) {
        _selectedFolderUri.value = uri
    }

    fun setShowEqSheet(show: Boolean) {
        _showEqSheet.value = show
    }

    fun setShowExportSheet(show: Boolean) {
        _showExportSheet.value = show
    }

    fun togglePlayPause() {
        if (_currentSong.value == null) {
            val first = midiFiles.value.firstOrNull()
            if (first != null) {
                viewModelScope.launch { loadSongInternal(first, autoPlay = true) }
            } else {
                _snackbar.tryEmit("Add a MIDI file or folder first")
            }
            return
        }
        engine.togglePlayPause()
    }

    fun seekTo(sec: Double) {
        engine.seekTo(sec)
    }

    fun jumpToReff() {
        val song = _currentSong.value ?: return
        val target = _activeReffSec.value.coerceIn(0.0, (song.durationSec - 0.5).coerceAtLeast(0.0))
        engine.jumpToReff(target)
        _snackbar.tryEmit("Jumped to Reff (${formatSec(target)})")
    }

    fun setReffMarkerAtCurrent() {
        val entity = _currentSongEntity.value ?: return
        val pos = telemetry.value.positionSec
        _activeReffSec.value = pos
        engine.setReffMarkers(pos)
        viewModelScope.launch {
            repository.saveReffMarker(entity.uri, pos)
        }
        _snackbar.tryEmit("Reff marker saved at ${formatSec(pos)}")
    }

    fun toggleReffLoop() {
        val next = !telemetry.value.reffLoopEnabled
        engine.setReffMarkers(_activeReffSec.value)
        engine.setReffLoopEnabled(next)
        _snackbar.tryEmit(if (next) "Reff loop ON" else "Reff loop OFF")
    }

    fun playSong(entity: MidiFileEntity) {
        viewModelScope.launch {
            loadSongInternal(entity, autoPlay = true)
            _activeTab.value = StudioTab.PLAYER
        }
    }

    fun playPrevious() {
        val list = midiFiles.value
        if (list.isEmpty()) return
        if (telemetry.value.positionSec > 4.0) {
            engine.seekTo(0.0)
            return
        }
        val curIdx = list.indexOfFirst { it.uri == _currentSongEntity.value?.uri }
        val prevIdx = if (curIdx <= 0) list.lastIndex else curIdx - 1
        viewModelScope.launch { loadSongInternal(list[prevIdx], autoPlay = true) }
    }

    fun playNext(autoStart: Boolean = true) {
        val list = midiFiles.value
        if (list.isEmpty()) return
        val curIdx = list.indexOfFirst { it.uri == _currentSongEntity.value?.uri }
        val nextIdx = if (curIdx < 0 || curIdx >= list.lastIndex) 0 else curIdx + 1
        viewModelScope.launch { loadSongInternal(list[nextIdx], autoPlay = autoStart) }
    }

    private suspend fun loadSongInternal(
        entity: MidiFileEntity,
        autoPlay: Boolean,
        silentOnError: Boolean = false
    ) {
        _isLoadingSong.value = true
        try {
            val song = repository.loadMidiSong(entity)
            _currentSongEntity.value = entity
            _currentSong.value = song
            val reff = entity.reffMarkerSec ?: song.suggestedReffSec
            _activeReffSec.value = reff.coerceIn(0.0, (song.durationSec - 0.5).coerceAtLeast(0.0))

            val newChannels = (0 until 16).map { ch ->
                val info = song.channels.getOrNull(ch)
                val isDrum = info?.isDrum ?: (ch == 9)
                val bankMsb = info?.initialBankMsb ?: 0
                val bankLsb = info?.initialBankLsb ?: 0
                val bank = info?.initialBank ?: if (isDrum) 128 else 0
                val prog = info?.initialProgram ?: 0
                val resolved = resolvePresetLabel(
                    channel = ch,
                    bank = bank,
                    program = prog,
                    isDrum = isDrum,
                    bankMsb = bankMsb,
                    bankLsb = bankLsb
                )
                MixerChannelState(
                    channel = ch,
                    volume = 0.85f,
                    pan = 0f,
                    muted = false,
                    solo = false,
                    bank = bank,
                    program = prog,
                    presetName = resolved.first,
                    presetSource = resolved.second,
                    programLocked = false,
                    isDrum = isDrum,
                    noteCount = info?.noteCount ?: 0
                )
            }
            _mixerChannels.value = newChannels
            engine.loadSong(song, preserveMixer = false)
            newChannels.forEach { engine.updateMixerChannel(it) }
            engine.setReffMarkers(_activeReffSec.value)
            if (autoPlay) engine.play()
        } catch (t: Throwable) {
            if (!silentOnError) {
                _snackbar.tryEmit("Failed to load MIDI: ${t.message ?: "unreadable file"}")
            }
        } finally {
            _isLoadingSong.value = false
        }
    }

    /**
     * Resolves which SF2 in the priority stack provides (bank, program) using the exact same
     * two-pass GM/GS/XG router as the real-time audio engine.
     */
    private fun resolvePresetLabel(
        channel: Int,
        bank: Int,
        program: Int,
        isDrum: Boolean,
        bankMsb: Int? = null,
        bankLsb: Int? = null,
        explicitBankOverride: Int? = null
    ): Pair<String, String> {
        val stack = loadedSf2Stack
        val uiStack = _activeSf2Stack.value
        val msb = bankMsb ?: if (bank == 128) 127 else bank.coerceIn(0, 127)
        val lsb = bankLsb ?: 0
        val match = MidiBankRouter.resolveAcrossStack(
            soundFonts = stack,
            channel = channel,
            bankMsb = msb,
            bankLsb = lsb,
            program = program,
            explicitBankOverride = explicitBankOverride
        )
        if (match != null) {
            val srcName = uiStack.getOrNull(match.stackIndex)?.bankName?.take(10) ?: "SF2"
            val pName = match.preset.name.ifBlank { GeneralMidiNames.programName(program, isDrum) }
            val tag = if (match.isExact) "#${match.stackIndex + 1} $srcName" else "#${match.stackIndex + 1} $srcName*"
            return pName to tag
        }
        return GeneralMidiNames.programName(program, isDrum) to "GM Synth"
    }

    private fun refreshAllChannelPresetLabels() {
        val song = _currentSong.value
        val updated = _mixerChannels.value.map { ch ->
            val info = song?.channels?.getOrNull(ch.channel)
            val (name, src) = if (ch.programLocked) {
                resolvePresetLabel(
                    channel = ch.channel,
                    bank = ch.bank,
                    program = ch.program,
                    isDrum = ch.isDrum,
                    explicitBankOverride = ch.bank
                )
            } else {
                resolvePresetLabel(
                    channel = ch.channel,
                    bank = info?.initialBank ?: ch.bank,
                    program = ch.program,
                    isDrum = ch.isDrum,
                    bankMsb = info?.initialBankMsb,
                    bankLsb = info?.initialBankLsb
                )
            }
            ch.copy(presetName = name, presetSource = src)
        }
        _mixerChannels.value = updated
    }

    fun getPresetOptionsForChannel(channel: Int): List<ResolvedPresetOption> {
        val isDrum = channel == 9
        val results = mutableListOf<ResolvedPresetOption>()
        val seenKeys = HashSet<Int>()

        // 1. All presets from active SF2 stack in strict priority order
        val uiStack = _activeSf2Stack.value
        val disabledList = sf2DisabledPresets.value
        uiStack.forEachIndexed { idx, sf2Info ->
            val rank = idx + 1
            val disabledBanks = disabledList.filter { it.sf2Uri == sf2Info.uri && it.program == -1 }.map { it.bank }.toSet()
            val disabledPairs = disabledList.filter { it.sf2Uri == sf2Info.uri && it.program >= 0 }.map { it.bank to it.program }.toSet()
            val sortedPresets = sf2Info.presets
                .filter { p -> p.bank !in disabledBanks && (p.bank to p.program) !in disabledPairs }
                .sortedWith(compareBy<Sf2PresetInfo> { if (isDrum) (if (it.bank == 128) 0 else 1) else (if (it.bank == 128) 1 else 0) }
                    .thenBy { it.bank }
                    .thenBy { it.program })
            for (p in sortedPresets) {
                val key = (p.bank shl 8) or p.program
                val isShadowed = !seenKeys.add(key)
                results.add(
                    ResolvedPresetOption(
                        bank = p.bank,
                        program = p.program,
                        name = p.name.ifBlank { GeneralMidiNames.programName(p.program, p.bank == 128) },
                        sourceLabel = "#$rank ${sf2Info.bankName.take(14)}",
                        sourceRank = rank,
                        isShadowed = isShadowed
                    )
                )
            }
        }

        // 2. General MIDI fallback list (0..127)
        if (isDrum) {
            val key = (128 shl 8)
            results.add(
                ResolvedPresetOption(
                    bank = 128,
                    program = 0,
                    name = "Standard Drum Kit",
                    sourceLabel = "GM Built-in",
                    sourceRank = 0,
                    isShadowed = key in seenKeys
                )
            )
        } else {
            for (prog in 0..127) {
                val key = prog // bank 0
                results.add(
                    ResolvedPresetOption(
                        bank = 0,
                        program = prog,
                        name = GeneralMidiNames.programName(prog, false),
                        sourceLabel = "GM Built-in",
                        sourceRank = 0,
                        isShadowed = key in seenKeys
                    )
                )
            }
        }
        return results
    }

    // --- Mixer controls ---
    fun updateChannelVolume(channel: Int, volume: Float) {
        updateChannel(channel) { it.copy(volume = volume.coerceIn(0f, 1.25f)) }
    }

    fun updateChannelPan(channel: Int, pan: Float) {
        updateChannel(channel) { it.copy(pan = pan.coerceIn(-1f, 1f)) }
    }

    fun toggleChannelMute(channel: Int) {
        updateChannel(channel) { it.copy(muted = !it.muted) }
    }

    fun toggleChannelSolo(channel: Int) {
        updateChannel(channel) { it.copy(solo = !it.solo) }
    }

    fun setChannelPreset(channel: Int, bank: Int, program: Int) {
        val isDrum = bank == 128 || channel == 9
        val (name, src) = resolvePresetLabel(
            channel = channel,
            bank = bank,
            program = program,
            isDrum = isDrum,
            explicitBankOverride = bank
        )
        updateChannel(channel) {
            it.copy(
                bank = bank,
                program = program,
                presetName = name,
                presetSource = src,
                programLocked = true,
                isDrum = isDrum
            )
        }
        engine.setChannelPresetOverride(channel, bank, program, locked = true)
        _snackbar.tryEmit("CH ${channel + 1} → $name ($src)")
    }

    fun resetChannelPreset(channel: Int) {
        val songInfo = _currentSong.value?.channels?.getOrNull(channel)
        val isDrum = songInfo?.isDrum ?: (channel == 9)
        val bank = songInfo?.initialBank ?: if (isDrum) 128 else 0
        val prog = songInfo?.initialProgram ?: 0
        val (name, src) = resolvePresetLabel(
            channel = channel,
            bank = bank,
            program = prog,
            isDrum = isDrum,
            bankMsb = songInfo?.initialBankMsb,
            bankLsb = songInfo?.initialBankLsb
        )
        updateChannel(channel) {
            it.copy(
                bank = bank,
                program = prog,
                presetName = name,
                presetSource = src,
                programLocked = false,
                isDrum = isDrum
            )
        }
        engine.setChannelPresetOverride(channel, bank, prog, locked = false)
        _snackbar.tryEmit("CH ${channel + 1} reset to track default")
    }

    fun resetMixer() {
        val song = _currentSong.value
        val reset = _mixerChannels.value.map { ch ->
            val info = song?.channels?.getOrNull(ch.channel)
            val isDrum = info?.isDrum ?: (ch.channel == 9)
            val bank = info?.initialBank ?: if (isDrum) 128 else 0
            val prog = info?.initialProgram ?: ch.program
            val (name, src) = resolvePresetLabel(
                channel = ch.channel,
                bank = bank,
                program = prog,
                isDrum = isDrum,
                bankMsb = info?.initialBankMsb,
                bankLsb = info?.initialBankLsb
            )
            ch.copy(
                volume = 0.85f,
                pan = 0f,
                muted = false,
                solo = false,
                bank = bank,
                program = prog,
                presetName = name,
                presetSource = src,
                programLocked = false,
                isDrum = isDrum
            )
        }
        _mixerChannels.value = reset
        reset.forEach { engine.updateMixerChannel(it) }
        val clearedFx = List(16) { ChannelFxSettings() }
        _channelFx.value = clearedFx
        clearedFx.forEachIndexed { ch, fx -> engine.updateChannelFx(ch, fx) }
        _snackbar.tryEmit("Mixer reset to defaults")
    }

    private fun updateChannel(channel: Int, transform: (MixerChannelState) -> MixerChannelState) {
        val updated = _mixerChannels.value.map { st ->
            if (st.channel == channel) {
                val next = transform(st)
                engine.updateMixerChannel(next)
                next
            } else st
        }
        _mixerChannels.value = updated
    }

    // --- Tempo / Transpose ---
    fun setTempoScale(scale: Double) {
        val clamped = scale.coerceIn(0.5, 2.0)
        engine.setTempoScale(clamped)
        _settings.value = _settings.value.copy(tempoScale = clamped)
        viewModelScope.launch {
            val s = _settings.value
            preferences.savePlaybackPrefs(s.keepScreenOn, s.autoLoopSong, s.autoPlayNext, s.tempoScale, s.transposeSemitones)
        }
    }

    fun setTranspose(semitones: Int) {
        val clamped = semitones.coerceIn(-12, 12)
        engine.setTranspose(clamped)
        _settings.value = _settings.value.copy(transposeSemitones = clamped)
        viewModelScope.launch {
            val s = _settings.value
            preferences.savePlaybackPrefs(s.keepScreenOn, s.autoLoopSong, s.autoPlayNext, s.tempoScale, s.transposeSemitones)
        }
    }

    // --- EQ & FX ---
    fun updateEqEnabled(enabled: Boolean) {
        applyEq(_settings.value.eqSettings.copy(enabled = enabled))
    }

    fun selectEqPreset(presetId: String) {
        val preset = EqBands.PRESETS.find { it.id == presetId } ?: return
        applyEq(EqSettings(enabled = true, presetId = preset.id, gainsDb = preset.gainsDb))
    }

    fun updateEqBand(index: Int, db: Float) {
        val gains = _settings.value.eqSettings.gainsDb.toMutableList()
        if (index !in gains.indices) return
        gains[index] = db.coerceIn(-12f, 12f)
        applyEq(EqSettings(enabled = true, presetId = "custom", gainsDb = gains))
    }

    private fun applyEq(eq: EqSettings) {
        engine.updateEq(eq)
        _settings.value = _settings.value.copy(eqSettings = eq)
        viewModelScope.launch { preferences.saveEq(eq) }
    }

    fun updateReverb(rev: ReverbSettings) {
        engine.updateReverb(rev)
        _settings.value = _settings.value.copy(reverbSettings = rev)
        viewModelScope.launch { preferences.saveReverb(rev) }
    }

    fun updateChorus(ch: ChorusSettings) {
        engine.updateChorus(ch)
        _settings.value = _settings.value.copy(chorusSettings = ch)
        viewModelScope.launch { preferences.saveChorus(ch) }
    }

    // --- Per-channel & Master Output EQ/FX routing (-1 = Output Akhir, 0..15 = CH 1..16) ---
    fun selectEqTarget(target: Int) {
        _selectedEqTarget.value = target.coerceIn(-1, 15)
    }

    fun updateTargetEqEnabled(target: Int, enabled: Boolean) {
        if (target < 0) {
            updateEqEnabled(enabled)
        } else {
            mutateChannelFx(target) { it.copy(eq = it.eq.copy(enabled = enabled)) }
        }
    }

    fun selectTargetEqPreset(target: Int, presetId: String) {
        if (target < 0) {
            selectEqPreset(presetId)
        } else {
            val preset = EqBands.PRESETS.find { it.id == presetId } ?: return
            mutateChannelFx(target) {
                it.copy(eq = EqSettings(enabled = true, presetId = preset.id, gainsDb = preset.gainsDb))
            }
        }
    }

    fun updateTargetEqBand(target: Int, index: Int, db: Float) {
        if (target < 0) {
            updateEqBand(index, db)
        } else {
            mutateChannelFx(target) { fx ->
                val gains = fx.eq.gainsDb.toMutableList()
                if (index in gains.indices) {
                    gains[index] = db.coerceIn(-12f, 12f)
                }
                fx.copy(eq = EqSettings(enabled = true, presetId = "custom", gainsDb = gains))
            }
        }
    }

    fun updateTargetReverb(target: Int, rev: ReverbSettings) {
        if (target < 0) {
            updateReverb(rev)
        } else {
            mutateChannelFx(target) { it.copy(reverb = rev) }
        }
    }

    fun updateTargetChorus(target: Int, chorus: ChorusSettings) {
        if (target < 0) {
            updateChorus(chorus)
        } else {
            mutateChannelFx(target) { it.copy(chorus = chorus) }
        }
    }

    fun resetTargetFx(target: Int) {
        if (target < 0) {
            val flat = EqSettings(enabled = false, presetId = "flat", gainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f))
            val rev = ReverbSettings(enabled = false)
            val cho = ChorusSettings(enabled = false)
            applyEq(flat)
            updateReverb(rev)
            updateChorus(cho)
            _snackbar.tryEmit("Master Output EQ & FX reset")
        } else {
            mutateChannelFx(target) { ChannelFxSettings() }
            _snackbar.tryEmit("CH ${target + 1} EQ & FX reset")
        }
    }

    private fun mutateChannelFx(channel: Int, transform: (ChannelFxSettings) -> ChannelFxSettings) {
        val ch = channel.coerceIn(0, 15)
        val current = _channelFx.value.toMutableList()
        val next = transform(current[ch])
        current[ch] = next
        _channelFx.value = current
        engine.updateChannelFx(ch, next)
    }

    // --- Audio Engine Settings ---
    fun updateAudioEnginePrefs(
        sampleRateHz: Int = _settings.value.sampleRateHz,
        bufferFrames: Int = _settings.value.bufferFrames,
        maxPolyphony: Int = _settings.value.maxPolyphony,
        masterGain: Float = _settings.value.masterGain,
        limiterEnabled: Boolean = _settings.value.limiterEnabled
    ) {
        val cur = _settings.value
        val needsReconfig = sampleRateHz != cur.sampleRateHz || bufferFrames != cur.bufferFrames
        _settings.value = cur.copy(
            sampleRateHz = sampleRateHz,
            bufferFrames = bufferFrames,
            maxPolyphony = maxPolyphony,
            masterGain = masterGain,
            limiterEnabled = limiterEnabled
        )
        if (needsReconfig) {
            val wasPlaying = telemetry.value.isPlaying
            val pos = telemetry.value.positionSec
            engine.reconfigureAudio(sampleRateHz, bufferFrames)
            _currentSong.value?.let {
                engine.loadSong(it, preserveMixer = true)
                _mixerChannels.value.forEach { st -> engine.updateMixerChannel(st) }
                engine.seekTo(pos)
                if (wasPlaying) engine.play()
            }
        }
        engine.setMaxPolyphony(maxPolyphony)
        engine.setMasterGain(masterGain)
        engine.setLimiterEnabled(limiterEnabled)
        viewModelScope.launch {
            preferences.saveAudioEnginePrefs(sampleRateHz, bufferFrames, maxPolyphony, masterGain, limiterEnabled)
        }
    }

    /**
     * Zero-jank live master volume setter used by the Player left-center slider and Mixer master slider.
     * Applies immediately to the audio engine and debounces DataStore disk writes.
     */
    fun setMasterGain(gain: Float) {
        val clamped = gain.coerceIn(0f, 1.5f)
        val cur = _settings.value
        _settings.value = cur.copy(masterGain = clamped)
        engine.setMasterGain(clamped)
        masterGainPersistJob?.cancel()
        masterGainPersistJob = viewModelScope.launch {
            kotlinx.coroutines.delay(180)
            val s = _settings.value
            preferences.saveAudioEnginePrefs(
                s.sampleRateHz,
                s.bufferFrames,
                s.maxPolyphony,
                s.masterGain,
                s.limiterEnabled
            )
        }
    }

    fun setPianoRollVertical(vertical: Boolean) {
        _settings.value = _settings.value.copy(pianoRollVertical = vertical)
        viewModelScope.launch {
            preferences.savePianoRollVertical(vertical)
        }
    }

    fun setShowLyrics(show: Boolean) {
        _settings.value = _settings.value.copy(showLyrics = show)
        viewModelScope.launch {
            preferences.saveShowLyrics(show)
        }
    }

    fun setShowPlayerVolumeSlider(show: Boolean) {
        _settings.value = _settings.value.copy(showPlayerVolumeSlider = show)
        viewModelScope.launch {
            preferences.saveShowPlayerVolumeSlider(show)
        }
    }

    fun updateSf2Dynamics(
        autoLevelEnabled: Boolean = _settings.value.sf2AutoLevelEnabled,
        weakBoostDb: Float = _settings.value.sf2WeakBoostDb,
        warmthEnabled: Boolean = _settings.value.sf2WarmthEnabled
    ) {
        val clampedBoost = weakBoostDb.coerceIn(0f, 12f)
        _settings.value = _settings.value.copy(
            sf2AutoLevelEnabled = autoLevelEnabled,
            sf2WeakBoostDb = clampedBoost,
            sf2WarmthEnabled = warmthEnabled
        )
        engine.updateSf2Dynamics(autoLevelEnabled, clampedBoost, warmthEnabled)
        viewModelScope.launch {
            preferences.saveSf2Dynamics(autoLevelEnabled, clampedBoost, warmthEnabled)
        }
    }

    fun updatePlaybackToggles(
        keepScreenOn: Boolean = _settings.value.keepScreenOn,
        autoLoopSong: Boolean = _settings.value.autoLoopSong,
        autoPlayNext: Boolean = _settings.value.autoPlayNext
    ) {
        val cur = _settings.value
        _settings.value = cur.copy(
            keepScreenOn = keepScreenOn,
            autoLoopSong = autoLoopSong,
            autoPlayNext = autoPlayNext
        )
        engine.setAutoLoopSong(autoLoopSong)
        viewModelScope.launch {
            preferences.savePlaybackPrefs(keepScreenOn, autoLoopSong, autoPlayNext, cur.tempoScale, cur.transposeSemitones)
        }
    }

    // --- Multi-SF2 Stack, Groups & Per-SF2 Preset Mapping ---
    private suspend fun applyMappingsToSf2(uri: String, sf2: Sf2SoundFont) {
        val rules = repository.getMappingsForSf2(uri)
        sf2.applyPresetMappings(rules.associate { (it.sourceBank to it.sourceProgram) to (it.targetBank to it.targetProgram) })
        applyDisabledToSf2(uri, sf2)
    }

    private suspend fun applyDisabledToSf2(uri: String, sf2: Sf2SoundFont) {
        val disabled = repository.getDisabledForSf2(uri)
        val banks = disabled.filter { it.program == -1 }.map { it.bank }.toSet()
        val presets = disabled.filter { it.program >= 0 }.map { it.bank to it.program }.toSet()
        sf2.applyDisabledState(banks, presets)
    }

    private suspend fun loadAndActivateStack(orderedEntities: List<Pair<SoundFontEntity, Float>>) {
        val neededUris = orderedEntities.map { it.first.uri }.toSet()
        // Evict unused SF2s to release mmap handles cleanly
        parsedSf2Cache.keys.filter { it !in neededUris }.forEach { parsedSf2Cache.remove(it) }

        val restoredUi = mutableListOf<ActiveSf2UiInfo>()
        val restoredEngine = mutableListOf<Sf2SoundFont>()
        orderedEntities.forEachIndexed { idx, (entity, vol) ->
            _loadingSf2Uri.value = entity.uri
            _loadingSf2Status.value = "Loading #${idx + 1}: ${entity.bankName.ifBlank { entity.displayName }}…"
            val parsed = parsedSf2Cache[entity.uri] ?: runCatching {
                repository.parseSoundFontFromEntity(entity) { status ->
                    _loadingSf2Status.value = status
                }
            }.getOrNull()
            if (parsed != null) {
                parsed.volume = vol.coerceIn(0f, 2f)
                applyMappingsToSf2(entity.uri, parsed)
                parsedSf2Cache[entity.uri] = parsed
                restoredEngine.add(parsed)
                restoredUi.add(entity.copy(volume = parsed.volume).toActiveUiInfo(parsed, idx))
            }
        }
        _loadingSf2Uri.value = null
        _loadingSf2Status.value = null
        loadedSf2Stack = restoredEngine
        _activeSf2Stack.value = restoredUi
        engine.setSoundFonts(restoredEngine)

        repository.clearAllActiveSoundFonts()
        restoredUi.forEachIndexed { idx, info ->
            repository.setSoundFontActive(info.uri, active = true, priorityOrder = idx)
            repository.saveSoundFontVolume(info.uri, info.volume)
        }
        repository.saveSoundFontPriorityOrder(restoredUi.map { it.uri })
        refreshAllChannelPresetLabels()
    }

    private suspend fun persistStackToActiveGroup(stack: List<ActiveSf2UiInfo>) {
        val gId = _activeSf2GroupId.value
        if (gId > 0L) {
            repository.syncGroupMembers(gId, stack.map { it.uri to it.volume })
        }
    }

    fun selectSf2Group(groupId: Long) {
        viewModelScope.launch {
            _activeSf2GroupId.value = groupId
            repository.setActiveSf2Group(groupId)
            val members = repository.getGroupMembersSnapshot(groupId)
            val allByUri = repository.getAllSoundFontsSnapshot().associateBy { it.uri }
            val ordered = members.sortedBy { it.priorityOrder }.mapNotNull { m ->
                allByUri[m.sf2Uri]?.let { it to m.volume }
            }
            loadAndActivateStack(ordered)
            val gName = repository.getAllSf2GroupsSnapshot().firstOrNull { it.id == groupId }?.name ?: "Group"
            _snackbar.tryEmit("Group '$gName' active (${ordered.size} SF2)")
        }
    }

    fun createSf2Group(name: String, copyCurrentStack: Boolean) {
        viewModelScope.launch {
            val seed = if (copyCurrentStack) {
                _activeSf2Stack.value.mapIndexed { idx, info ->
                    Sf2GroupMemberEntity(0L, info.uri, idx, info.volume)
                }
            } else emptyList()
            val newId = repository.createSf2Group(name, seed, activate = true)
            _activeSf2GroupId.value = newId
            if (!copyCurrentStack) {
                loadAndActivateStack(emptyList())
            }
            _snackbar.tryEmit("Created group '${name.trim()}'")
        }
    }

    fun renameSf2Group(groupId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameSf2Group(groupId, newName)
            _snackbar.tryEmit("Renamed group to '${newName.trim()}'")
        }
    }

    fun deleteSf2Group(groupId: Long) {
        viewModelScope.launch {
            val all = repository.getAllSf2GroupsSnapshot()
            if (all.size <= 1) {
                _snackbar.tryEmit("Keep at least one SF2 group")
                return@launch
            }
            repository.deleteSf2Group(groupId)
            if (_activeSf2GroupId.value == groupId) {
                val next = all.first { it.id != groupId }
                selectSf2Group(next.id)
            } else {
                _snackbar.tryEmit("Group deleted")
            }
        }
    }

    fun setGroupMembersAndActivate(groupId: Long, selectedUris: List<String>) {
        viewModelScope.launch {
            val existingVols = repository.getGroupMembersSnapshot(groupId).associate { it.sf2Uri to it.volume }
            val pairs = selectedUris.map { uri -> uri to (existingVols[uri] ?: 1.0f) }
            repository.syncGroupMembers(groupId, pairs)
            if (_activeSf2GroupId.value == groupId) {
                val byUri = repository.getAllSoundFontsSnapshot().associateBy { it.uri }
                loadAndActivateStack(pairs.mapNotNull { (u, v) -> byUri[u]?.let { it to v } })
            }
        }
    }

    fun saveSf2PresetMapping(sf2Uri: String, sourceBank: Int, sourceProgram: Int, targetBank: Int, targetProgram: Int) {
        viewModelScope.launch {
            val entity = Sf2PresetMappingEntity(sf2Uri, sourceBank, sourceProgram, targetBank, targetProgram)
            repository.savePresetMapping(entity)
            parsedSf2Cache[sf2Uri]?.let { applyMappingsToSf2(sf2Uri, it) }
            refreshAllChannelPresetLabels()
            _snackbar.tryEmit("Mapped B$sourceBank:P$sourceProgram → B$targetBank:P$targetProgram")
        }
    }

    fun deleteSf2PresetMapping(sf2Uri: String, sourceBank: Int, sourceProgram: Int) {
        viewModelScope.launch {
            repository.deletePresetMapping(sf2Uri, sourceBank, sourceProgram)
            parsedSf2Cache[sf2Uri]?.let { applyMappingsToSf2(sf2Uri, it) }
            refreshAllChannelPresetLabels()
        }
    }

    fun clearAllMappingsForSf2(sf2Uri: String) {
        viewModelScope.launch {
            repository.clearAllMappingsForSf2(sf2Uri)
            parsedSf2Cache[sf2Uri]?.applyPresetMappings(emptyMap())
            refreshAllChannelPresetLabels()
            _snackbar.tryEmit("Cleared preset mappings")
        }
    }

    fun setSf2BankEnabled(sf2Uri: String, bank: Int, enabled: Boolean) {
        viewModelScope.launch {
            repository.setBankEnabled(sf2Uri, bank, enabled)
            parsedSf2Cache[sf2Uri]?.let { applyDisabledToSf2(sf2Uri, it) }
            refreshAllChannelPresetLabels()
            _snackbar.tryEmit("Bank %03d ${if (enabled) "enabled" else "disabled"}".format(bank))
        }
    }

    fun setSf2PresetEnabled(sf2Uri: String, bank: Int, program: Int, enabled: Boolean) {
        viewModelScope.launch {
            repository.setPresetEnabled(sf2Uri, bank, program, enabled)
            parsedSf2Cache[sf2Uri]?.let { applyDisabledToSf2(sf2Uri, it) }
            refreshAllChannelPresetLabels()
        }
    }

    fun enableAllForSf2(sf2Uri: String) {
        viewModelScope.launch {
            repository.enableAllPresetsForSf2(sf2Uri)
            parsedSf2Cache[sf2Uri]?.applyDisabledState(emptySet(), emptySet())
            refreshAllChannelPresetLabels()
            _snackbar.tryEmit("All banks & presets enabled")
        }
    }

    fun toggleSoundFontActive(entity: SoundFontEntity) {
        val currentStack = _activeSf2Stack.value
        val existingIdx = currentStack.indexOfFirst { it.uri == entity.uri }
        if (existingIdx >= 0) {
            val newUiStack = currentStack.filterNot { it.uri == entity.uri }
                .mapIndexed { idx, info -> info.copy(priorityOrder = idx) }
            val newEngineStack = newUiStack.mapNotNull { parsedSf2Cache[it.uri] }
            loadedSf2Stack = newEngineStack
            _activeSf2Stack.value = newUiStack
            engine.setSoundFonts(newEngineStack)
            parsedSf2Cache.remove(entity.uri)
            refreshAllChannelPresetLabels()
            viewModelScope.launch {
                repository.setSoundFontActive(entity.uri, active = false, priorityOrder = 0)
                repository.saveSoundFontPriorityOrder(newUiStack.map { it.uri })
                persistStackToActiveGroup(newUiStack)
            }
            _snackbar.tryEmit("Disabled ${entity.bankName.ifBlank { entity.displayName }}")
        } else {
            viewModelScope.launch {
                _loadingSf2Uri.value = entity.uri
                _loadingSf2Status.value = "Preparing ${entity.bankName.ifBlank { entity.displayName }}…"
                try {
                    val sf2 = parsedSf2Cache[entity.uri] ?: repository.parseSoundFontFromEntity(entity) { status ->
                        _loadingSf2Status.value = status
                    }.also {
                        parsedSf2Cache[entity.uri] = it
                    }
                    sf2.volume = entity.volume.coerceIn(0f, 2f)
                    applyMappingsToSf2(entity.uri, sf2)
                    val updatedStack = _activeSf2Stack.value + entity.toActiveUiInfo(sf2, _activeSf2Stack.value.size)
                    val normalizedUi = updatedStack.mapIndexed { idx, info -> info.copy(priorityOrder = idx) }
                    val newEngineStack = normalizedUi.mapNotNull { parsedSf2Cache[it.uri] }
                    loadedSf2Stack = newEngineStack
                    _activeSf2Stack.value = normalizedUi
                    engine.setSoundFonts(newEngineStack)
                    refreshAllChannelPresetLabels()
                    repository.setSoundFontActive(entity.uri, active = true, priorityOrder = normalizedUi.lastIndex)
                    repository.saveSoundFontPriorityOrder(normalizedUi.map { it.uri })
                    persistStackToActiveGroup(normalizedUi)
                    val modeTag = if (sf2.isMemoryMapped) " • streamed" else ""
                    _snackbar.tryEmit("Added #${normalizedUi.size}: ${sf2.name} (${sf2.presets.size} presets$modeTag)")
                } catch (t: Throwable) {
                    _snackbar.tryEmit("Failed to load SF2: ${t.message ?: "invalid file"}")
                } finally {
                    _loadingSf2Uri.value = null
                    _loadingSf2Status.value = null
                }
            }
        }
    }

    fun moveSoundFontUp(uri: String) {
        reorderStack(uri, delta = -1)
    }

    fun moveSoundFontDown(uri: String) {
        reorderStack(uri, delta = 1)
    }

    private fun reorderStack(uri: String, delta: Int) {
        val current = _activeSf2Stack.value.toMutableList()
        val idx = current.indexOfFirst { it.uri == uri }
        val target = idx + delta
        if (idx < 0 || target !in current.indices) return
        val item = current.removeAt(idx)
        current.add(target, item)
        val normalized = current.mapIndexed { i, info -> info.copy(priorityOrder = i) }
        val newEngineStack = normalized.mapNotNull { parsedSf2Cache[it.uri] }
        loadedSf2Stack = newEngineStack
        _activeSf2Stack.value = normalized
        engine.setSoundFonts(newEngineStack)
        refreshAllChannelPresetLabels()
        viewModelScope.launch {
            repository.saveSoundFontPriorityOrder(normalized.map { it.uri })
            persistStackToActiveGroup(normalized)
        }
        _snackbar.tryEmit("Priority #${target + 1}: ${item.bankName}")
    }

    fun updateSoundFontVolume(uri: String, volume: Float) {
        val clamped = volume.coerceIn(0f, 2f)
        parsedSf2Cache[uri]?.volume = clamped
        val updated = _activeSf2Stack.value.map { info ->
            if (info.uri == uri) info.copy(volume = clamped) else info
        }
        _activeSf2Stack.value = updated
        viewModelScope.launch {
            repository.saveSoundFontVolume(uri, clamped)
            persistStackToActiveGroup(updated)
        }
    }

    fun deactivateAllSoundFonts() {
        loadedSf2Stack = emptyList()
        _activeSf2Stack.value = emptyList()
        engine.setSoundFonts(emptyList())
        parsedSf2Cache.clear()
        refreshAllChannelPresetLabels()
        viewModelScope.launch {
            repository.clearAllActiveSoundFonts()
            persistStackToActiveGroup(emptyList())
            _snackbar.tryEmit("All SF2 disabled — using built-in synth")
        }
    }

    fun removeSoundFont(entity: SoundFontEntity) {
        viewModelScope.launch {
            if (_activeSf2Stack.value.any { it.uri == entity.uri }) {
                val newUi = _activeSf2Stack.value.filterNot { it.uri == entity.uri }
                    .mapIndexed { i, info -> info.copy(priorityOrder = i) }
                val newEngine = newUi.mapNotNull { parsedSf2Cache[it.uri] }
                loadedSf2Stack = newEngine
                _activeSf2Stack.value = newUi
                engine.setSoundFonts(newEngine)
                repository.saveSoundFontPriorityOrder(newUi.map { it.uri })
                persistStackToActiveGroup(newUi)
                refreshAllChannelPresetLabels()
            }
            parsedSf2Cache.remove(entity.uri)
            repository.removeSoundFont(entity.uri)
            _snackbar.tryEmit("Removed ${entity.displayName}")
        }
    }

    // --- Audition keys / SF2 preset preview ---
    fun auditionNoteOn(channel: Int, pitch: Int, programOverride: Int? = null, bankOverride: Int? = null) {
        engine.auditionNoteOn(channel, pitch, 102, programOverride, bankOverride)
    }

    fun auditionNoteOff(channel: Int, pitch: Int) {
        engine.auditionNoteOff(channel, pitch)
    }

    // --- SAF Folder & File Manager ---
    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val res = repository.importFolder(treeUri)
                _snackbar.tryEmit("Loaded ${res.folder.displayName}: ${res.midiFiles.size} MIDI, ${res.soundFonts.size} SF2")
            } catch (t: Throwable) {
                _snackbar.tryEmit("Folder scan error: ${t.message ?: "permission denied"}")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun rescanFolder(folder: IndexedFolderEntity) {
        importFolder(Uri.parse(folder.treeUri))
    }

    fun rescanAllFolders() {
        viewModelScope.launch {
            val all = repository.getAllFoldersSnapshot()
            if (all.isEmpty()) {
                _snackbar.tryEmit("No saved folders to rescan")
                return@launch
            }
            _isScanning.value = true
            var midiTotal = 0
            var sf2Total = 0
            try {
                for (f in all) {
                    val res = runCatching { repository.importFolder(Uri.parse(f.treeUri)) }.getOrNull()
                    if (res != null) {
                        midiTotal += res.midiFiles.size
                        sf2Total += res.soundFonts.size
                    }
                }
                _snackbar.tryEmit("Rescanned ${all.size} folders: $midiTotal MIDI, $sf2Total SF2")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val (mCount, sCount) = repository.importSingleFiles(uris)
                when {
                    mCount == 0 && sCount == 0 -> _snackbar.tryEmit("Select .mid, .midi, .kar, or .sf2 files")
                    else -> _snackbar.tryEmit("Imported $mCount MIDI, $sCount SF2")
                }
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun toggleFavorite(entity: MidiFileEntity) {
        viewModelScope.launch { repository.toggleFavorite(entity.uri, !entity.isFavorite) }
    }

    fun removeFolder(folder: IndexedFolderEntity) {
        viewModelScope.launch {
            repository.removeFolder(folder.treeUri)
            _snackbar.tryEmit("Removed folder ${folder.displayName}")
        }
    }

    fun removeMidiFile(entity: MidiFileEntity) {
        viewModelScope.launch {
            repository.removeMidiFile(entity.uri)
            if (_currentSongEntity.value?.uri == entity.uri) {
                engine.stop()
                _currentSongEntity.value = null
                _currentSong.value = null
            }
            _snackbar.tryEmit("Removed ${entity.displayName}")
        }
    }

    // --- Offline Audio Export (MP3/M4A & WAV) ---
    fun startExport(options: AudioExportOptions) {
        val song = _currentSong.value ?: run {
            _snackbar.tryEmit("Load a MIDI track first")
            return
        }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _exportState.value = ExportUiState.Exporting(song.title, 0f, "Preparing audio render…")
            try {
                val cur = _settings.value
                val res = MidiOfflineExporter.exportSong(
                    context = getApplication(),
                    song = song,
                    soundFonts = loadedSf2Stack,
                    mixerStates = _mixerChannels.value,
                    eqSettings = cur.eqSettings,
                    reverbSettings = cur.reverbSettings,
                    chorusSettings = cur.chorusSettings,
                    tempoScale = cur.tempoScale,
                    transposeSemitones = cur.transposeSemitones,
                    masterGain = cur.masterGain,
                    limiterEnabled = cur.limiterEnabled,
                    options = options,
                    channelFxList = _channelFx.value,
                    sf2AutoLevelEnabled = cur.sf2AutoLevelEnabled,
                    sf2WeakBoostDb = cur.sf2WeakBoostDb,
                    sf2WarmthEnabled = cur.sf2WarmthEnabled
                ) { progress, phase ->
                    _exportState.value = ExportUiState.Exporting(song.title, progress, phase)
                }
                _exportState.value = ExportUiState.Success(
                    fileName = res.fileName,
                    outputUri = res.uri,
                    sizeBytes = res.sizeBytes,
                    formatLabel = res.formatLabel,
                    qualityLabel = res.qualityLabel,
                    note = res.note
                )
            } catch (_: CancellationException) {
                _exportState.value = ExportUiState.Idle
                _snackbar.tryEmit("Export canceled")
            } catch (t: Throwable) {
                _exportState.value = ExportUiState.Error(t.message ?: "Audio export failed")
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _exportState.value = ExportUiState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun shareExportedFile(uriStr: String, mimeType: String) {
        val app = getApplication<Application>()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        app.startActivity(Intent.createChooser(intent, "Share exported audio").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    override fun onCleared() {
        super.onCleared()
        exportJob?.cancel()
        engine.release()
    }

    private fun SoundFontEntity.toActiveUiInfo(sf2: Sf2SoundFont, order: Int) = ActiveSf2UiInfo(
        uri = uri,
        displayName = displayName,
        bankName = sf2.name,
        author = sf2.author,
        presetCount = sf2.presets.size,
        sampleCount = sf2.sampleHeaders.size,
        totalSizeBytes = sf2.totalSizeBytes,
        presets = sf2.presetInfos,
        priorityOrder = order,
        volume = sf2.volume,
        isMemoryMapped = sf2.isMemoryMapped
    )

    private fun formatSec(sec: Double): String {
        val total = sec.toInt().coerceAtLeast(0)
        return "%d:%02d".format(total / 60, total % 60)
    }
}

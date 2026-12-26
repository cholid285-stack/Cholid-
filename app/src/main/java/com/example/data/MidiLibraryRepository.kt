package com.example.data

import android.content.Context
import android.net.Uri
import com.example.audio.DemoMidiGenerator
import com.example.audio.MidiParser
import com.example.audio.MidiSong
import com.example.audio.Sf2Parser
import com.example.audio.Sf2SoundFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class MidiLibraryRepository(
    private val context: Context,
    private val dao: MidiStudioDao,
    val preferences: StudioPreferences
) {
    val folders: Flow<List<IndexedFolderEntity>> = dao.observeFolders()
    val midiFiles: Flow<List<MidiFileEntity>> = dao.observeMidiFiles()
    val soundFonts: Flow<List<SoundFontEntity>> = dao.observeSoundFonts()
    val sf2Groups: Flow<List<Sf2GroupEntity>> = dao.observeSf2Groups()
    val sf2GroupMembers: Flow<List<Sf2GroupMemberEntity>> = dao.observeAllGroupMembers()
    val sf2PresetMappings: Flow<List<Sf2PresetMappingEntity>> = dao.observeAllPresetMappings()
    val sf2DisabledPresets: Flow<List<Sf2DisabledPresetEntity>> = dao.observeAllDisabledPresets()

    suspend fun ensureSeedDemos() = withContext(Dispatchers.IO) {
        val existing = dao.getAllMidiFiles()
        if (existing.isEmpty()) {
            val demos = DemoMidiGenerator.ensureDemoFiles(context.filesDir)
            val entities = demos.map { (title, file) ->
                val parsed = runCatching {
                    MidiParser.parse(file.readBytes(), Uri.fromFile(file).toString(), title)
                }.getOrNull()
                MidiFileEntity(
                    uri = Uri.fromFile(file).toString(),
                    displayName = "$title.mid",
                    relativePath = "Built-in Studio Demos",
                    sizeBytes = file.length(),
                    durationSec = parsed?.durationSec ?: 0.0,
                    bpm = parsed?.baseBpm ?: 120.0,
                    trackCount = parsed?.trackCount ?: 0,
                    reffMarkerSec = parsed?.suggestedReffSec,
                    isBundledDemo = true
                )
            }
            dao.upsertMidiFiles(entities)
        }
    }

    suspend fun importFolder(treeUri: Uri): FolderScanResult = withContext(Dispatchers.IO) {
        val result = SafLibraryScanner.scanFolderTree(context, treeUri)
        dao.upsertFolder(result.folder)
        if (result.midiFiles.isNotEmpty()) {
            // Preserve favorite & custom Reff markers if already indexed
            val existingMap = dao.getAllMidiFiles().associateBy { it.uri }
            val merged = result.midiFiles.map { fresh ->
                val old = existingMap[fresh.uri]
                if (old != null) {
                    fresh.copy(
                        isFavorite = old.isFavorite,
                        reffMarkerSec = old.reffMarkerSec,
                        lastPlayedAt = old.lastPlayedAt,
                        durationSec = old.durationSec,
                        bpm = old.bpm,
                        trackCount = old.trackCount
                    )
                } else fresh
            }
            dao.upsertMidiFiles(merged)
        }
        if (result.soundFonts.isNotEmpty()) {
            val existingSf2 = dao.getAllSoundFonts().associateBy { it.uri }
            val merged = result.soundFonts.map { fresh ->
                val old = existingSf2[fresh.uri]
                if (old != null) fresh.copy(
                    isActive = old.isActive,
                    priorityOrder = old.priorityOrder,
                    volume = old.volume
                ) else fresh
            }
            dao.upsertSoundFonts(merged)
        }
        result
    }

    suspend fun importSingleFiles(uris: List<Uri>): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var midiCount = 0
        var sf2Count = 0
        for (uri in uris) {
            val (midi, sf2) = SafLibraryScanner.inspectSingleFile(context, uri)
            if (midi != null) {
                dao.upsertMidiFile(midi)
                midiCount++
            }
            if (sf2 != null) {
                dao.upsertSoundFont(sf2)
                sf2Count++
            }
        }
        midiCount to sf2Count
    }

    suspend fun loadMidiSong(entity: MidiFileEntity): MidiSong = withContext(Dispatchers.IO) {
        val bytes = SafLibraryScanner.readBytesFromAnyUri(context, entity.uri)
        val cleanTitle = entity.displayName
            .substringBeforeLast('.')
            .replace("_", " ")
            .ifBlank { entity.displayName }
        val song = MidiParser.parse(bytes, entity.uri, cleanTitle)
        dao.updateMidiMeta(entity.uri, song.durationSec, song.baseBpm, song.trackCount)
        dao.touchMidiLastPlayed(entity.uri, System.currentTimeMillis())
        preferences.saveLastSongUri(entity.uri)
        song
    }

    suspend fun parseSoundFontFromEntity(
        entity: SoundFontEntity,
        onProgress: ((String) -> Unit)? = null
    ): Sf2SoundFont = withContext(Dispatchers.IO) {
        val uri = Uri.parse(entity.uri)
        val sf2 = Sf2Parser.parseFromUri(
            context = context,
            uri = uri,
            knownSizeBytes = entity.sizeBytes,
            onProgress = onProgress
        )
        sf2.volume = entity.volume.coerceIn(0f, 2f)
        dao.updateSoundFontMeta(entity.uri, sf2.name, sf2.presets.size, sf2.sampleHeaders.size)
        sf2
    }

    suspend fun setSoundFontActive(uri: String, active: Boolean, priorityOrder: Int) {
        dao.setSoundFontActiveState(uri, active, priorityOrder)
    }

    suspend fun saveSoundFontPriorityOrder(orderedActiveUris: List<String>) {
        orderedActiveUris.forEachIndexed { index, uri ->
            dao.updateSoundFontPriority(uri, index)
        }
        preferences.saveLastSf2Uri(orderedActiveUris.firstOrNull())
    }

    suspend fun saveSoundFontVolume(uri: String, volume: Float) {
        dao.updateSoundFontVolume(uri, volume.coerceIn(0f, 2f))
    }

    suspend fun clearAllActiveSoundFonts() {
        dao.deactivateAllSoundFonts()
        preferences.saveLastSf2Uri(null)
    }

    suspend fun toggleFavorite(uri: String, newFav: Boolean) {
        dao.setMidiFavorite(uri, newFav)
    }

    suspend fun saveReffMarker(uri: String, sec: Double?) {
        dao.setMidiReffMarker(uri, sec)
    }

    suspend fun removeFolder(treeUri: String) {
        dao.deleteMidiByFolder(treeUri)
        dao.deleteSoundFontsByFolder(treeUri)
        dao.deleteFolder(treeUri)
    }

    suspend fun removeMidiFile(uri: String) {
        dao.deleteMidiByUri(uri)
    }

    suspend fun removeSoundFont(uri: String) {
        runCatching {
            val cache = Sf2Parser.cacheFileForUri(context.cacheDir, uri)
            if (cache.exists()) cache.delete()
        }
        dao.deleteMembersForSf2(uri)
        dao.deleteAllMappingsForSf2(uri)
        dao.deleteAllDisabledForSf2(uri)
        dao.deleteSoundFontByUri(uri)
    }

    // --- SF2 Group Management ---
    suspend fun ensureDefaultSf2Group(seedActiveFonts: List<SoundFontEntity>): Sf2GroupEntity {
        val existing = dao.getAllSf2Groups()
        if (existing.isNotEmpty()) {
            return existing.firstOrNull { it.isActive } ?: existing.first().also {
                dao.setActiveSf2Group(it.id)
                preferences.saveActiveSf2GroupId(it.id)
            }
        }
        val id = dao.insertSf2Group(Sf2GroupEntity(name = "Default Group", isActive = true))
        if (seedActiveFonts.isNotEmpty()) {
            val members = seedActiveFonts.mapIndexed { idx, sf2 ->
                Sf2GroupMemberEntity(
                    groupId = id,
                    sf2Uri = sf2.uri,
                    priorityOrder = idx,
                    volume = sf2.volume.coerceIn(0f, 2f)
                )
            }
            dao.upsertGroupMembers(members)
        }
        preferences.saveActiveSf2GroupId(id)
        return Sf2GroupEntity(id = id, name = "Default Group", isActive = true)
    }

    suspend fun createSf2Group(name: String, initialMembers: List<Sf2GroupMemberEntity>, activate: Boolean = true): Long {
        val clean = name.trim().ifBlank { "SF2 Group" }
        val id = dao.insertSf2Group(Sf2GroupEntity(name = clean, isActive = activate))
        if (initialMembers.isNotEmpty()) {
            dao.upsertGroupMembers(initialMembers.map { it.copy(groupId = id) })
        }
        if (activate) {
            dao.setActiveSf2Group(id)
            preferences.saveActiveSf2GroupId(id)
        }
        return id
    }

    suspend fun renameSf2Group(groupId: Long, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.renameSf2Group(groupId, clean)
    }

    suspend fun deleteSf2Group(groupId: Long) {
        dao.clearGroupMembers(groupId)
        dao.deleteSf2Group(groupId)
    }

    suspend fun setActiveSf2Group(groupId: Long) {
        dao.setActiveSf2Group(groupId)
        preferences.saveActiveSf2GroupId(groupId)
    }

    suspend fun syncGroupMembers(groupId: Long, orderedMembers: List<Pair<String, Float>>) {
        if (groupId <= 0L) return
        dao.clearGroupMembers(groupId)
        if (orderedMembers.isNotEmpty()) {
            dao.upsertGroupMembers(
                orderedMembers.mapIndexed { idx, (uri, vol) ->
                    Sf2GroupMemberEntity(
                        groupId = groupId,
                        sf2Uri = uri,
                        priorityOrder = idx,
                        volume = vol.coerceIn(0f, 2f)
                    )
                }
            )
        }
    }

    suspend fun getGroupMembersSnapshot(groupId: Long): List<Sf2GroupMemberEntity> =
        dao.getGroupMembers(groupId)

    suspend fun getAllSf2GroupsSnapshot(): List<Sf2GroupEntity> = dao.getAllSf2Groups()

    // --- Per-SF2 Preset Mapping ---
    suspend fun getMappingsForSf2(sf2Uri: String): List<Sf2PresetMappingEntity> =
        dao.getPresetMappingsForSf2(sf2Uri)

    suspend fun savePresetMapping(mapping: Sf2PresetMappingEntity) {
        dao.upsertPresetMapping(mapping)
    }

    suspend fun deletePresetMapping(sf2Uri: String, sourceBank: Int, sourceProgram: Int) {
        dao.deletePresetMapping(sf2Uri, sourceBank, sourceProgram)
    }

    suspend fun clearAllMappingsForSf2(sf2Uri: String) {
        dao.deleteAllMappingsForSf2(sf2Uri)
    }

    // --- Per-SF2 Bank & Preset Enable/Disable (program == -1 disables whole bank) ---
    suspend fun getDisabledForSf2(sf2Uri: String): List<Sf2DisabledPresetEntity> =
        dao.getDisabledPresetsForSf2(sf2Uri)

    suspend fun setBankEnabled(sf2Uri: String, bank: Int, enabled: Boolean) {
        if (enabled) {
            dao.deleteDisabledPreset(sf2Uri, bank, -1)
        } else {
            dao.upsertDisabledPreset(Sf2DisabledPresetEntity(sf2Uri, bank, -1))
        }
    }

    suspend fun setPresetEnabled(sf2Uri: String, bank: Int, program: Int, enabled: Boolean) {
        if (enabled) {
            dao.deleteDisabledPreset(sf2Uri, bank, program)
        } else {
            dao.upsertDisabledPreset(Sf2DisabledPresetEntity(sf2Uri, bank, program))
        }
    }

    suspend fun enableAllPresetsForSf2(sf2Uri: String) {
        dao.deleteAllDisabledForSf2(sf2Uri)
    }

    suspend fun getAllMidiSnapshot(): List<MidiFileEntity> = dao.getAllMidiFiles()
    suspend fun getAllSoundFontsSnapshot(): List<SoundFontEntity> = dao.getAllSoundFonts()
    suspend fun getAllFoldersSnapshot(): List<IndexedFolderEntity> = dao.getAllFolders()
}

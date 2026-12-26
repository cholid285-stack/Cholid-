package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MidiStudioDao {

    @Query("SELECT * FROM indexed_folders ORDER BY lastScannedAt DESC")
    fun observeFolders(): Flow<List<IndexedFolderEntity>>

    @Query("SELECT * FROM indexed_folders")
    suspend fun getAllFolders(): List<IndexedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: IndexedFolderEntity)

    @Query("DELETE FROM indexed_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)

    @Query("SELECT * FROM midi_files ORDER BY isFavorite DESC, isBundledDemo ASC, displayName COLLATE NOCASE ASC")
    fun observeMidiFiles(): Flow<List<MidiFileEntity>>

    @Query("SELECT * FROM midi_files")
    suspend fun getAllMidiFiles(): List<MidiFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMidiFiles(files: List<MidiFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMidiFile(file: MidiFileEntity)

    @Query("UPDATE midi_files SET isFavorite = :fav WHERE uri = :uri")
    suspend fun setMidiFavorite(uri: String, fav: Boolean)

    @Query("UPDATE midi_files SET reffMarkerSec = :sec WHERE uri = :uri")
    suspend fun setMidiReffMarker(uri: String, sec: Double?)

    @Query("UPDATE midi_files SET lastPlayedAt = :ts WHERE uri = :uri")
    suspend fun touchMidiLastPlayed(uri: String, ts: Long)

    @Query("UPDATE midi_files SET durationSec = :dur, bpm = :bpm, trackCount = :tracks WHERE uri = :uri")
    suspend fun updateMidiMeta(uri: String, dur: Double, bpm: Double, tracks: Int)

    @Query("DELETE FROM midi_files WHERE uri = :uri")
    suspend fun deleteMidiByUri(uri: String)

    @Query("DELETE FROM midi_files WHERE folderUri = :folderUri")
    suspend fun deleteMidiByFolder(folderUri: String)

    @Query("SELECT * FROM soundfonts ORDER BY isActive DESC, priorityOrder ASC, displayName COLLATE NOCASE ASC")
    fun observeSoundFonts(): Flow<List<SoundFontEntity>>

    @Query("SELECT * FROM soundfonts ORDER BY isActive DESC, priorityOrder ASC, displayName COLLATE NOCASE ASC")
    suspend fun getAllSoundFonts(): List<SoundFontEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSoundFonts(fonts: List<SoundFontEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSoundFont(font: SoundFontEntity)

    @Query("UPDATE soundfonts SET isActive = :active, priorityOrder = :priorityOrder WHERE uri = :uri")
    suspend fun setSoundFontActiveState(uri: String, active: Boolean, priorityOrder: Int)

    @Query("UPDATE soundfonts SET priorityOrder = :priorityOrder WHERE uri = :uri")
    suspend fun updateSoundFontPriority(uri: String, priorityOrder: Int)

    @Query("UPDATE soundfonts SET volume = :volume WHERE uri = :uri")
    suspend fun updateSoundFontVolume(uri: String, volume: Float)

    @Query("UPDATE soundfonts SET isActive = 0, priorityOrder = 0")
    suspend fun deactivateAllSoundFonts()

    @Query("UPDATE soundfonts SET bankName = :bankName, presetCount = :presets, sampleCount = :samples WHERE uri = :uri")
    suspend fun updateSoundFontMeta(uri: String, bankName: String, presets: Int, samples: Int)

    @Query("DELETE FROM soundfonts WHERE uri = :uri")
    suspend fun deleteSoundFontByUri(uri: String)

    @Query("DELETE FROM soundfonts WHERE folderUri = :folderUri")
    suspend fun deleteSoundFontsByFolder(folderUri: String)

    // --- SF2 Groups ---
    @Query("SELECT * FROM sf2_groups ORDER BY id ASC")
    fun observeSf2Groups(): Flow<List<Sf2GroupEntity>>

    @Query("SELECT * FROM sf2_groups ORDER BY id ASC")
    suspend fun getAllSf2Groups(): List<Sf2GroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSf2Group(group: Sf2GroupEntity): Long

    @Query("UPDATE sf2_groups SET name = :name WHERE id = :groupId")
    suspend fun renameSf2Group(groupId: Long, name: String)

    @Query("UPDATE sf2_groups SET isActive = CASE WHEN id = :groupId THEN 1 ELSE 0 END")
    suspend fun setActiveSf2Group(groupId: Long)

    @Query("DELETE FROM sf2_groups WHERE id = :groupId")
    suspend fun deleteSf2Group(groupId: Long)

    // --- SF2 Group Members ---
    @Query("SELECT * FROM sf2_group_members ORDER BY groupId ASC, priorityOrder ASC")
    fun observeAllGroupMembers(): Flow<List<Sf2GroupMemberEntity>>

    @Query("SELECT * FROM sf2_group_members WHERE groupId = :groupId ORDER BY priorityOrder ASC")
    suspend fun getGroupMembers(groupId: Long): List<Sf2GroupMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroupMembers(members: List<Sf2GroupMemberEntity>)

    @Query("DELETE FROM sf2_group_members WHERE groupId = :groupId")
    suspend fun clearGroupMembers(groupId: Long)

    @Query("DELETE FROM sf2_group_members WHERE sf2Uri = :sf2Uri")
    suspend fun deleteMembersForSf2(sf2Uri: String)

    // --- Per-SF2 Preset Mappings ---
    @Query("SELECT * FROM sf2_preset_mappings ORDER BY sf2Uri ASC, sourceBank ASC, sourceProgram ASC")
    fun observeAllPresetMappings(): Flow<List<Sf2PresetMappingEntity>>

    @Query("SELECT * FROM sf2_preset_mappings WHERE sf2Uri = :sf2Uri ORDER BY sourceBank ASC, sourceProgram ASC")
    suspend fun getPresetMappingsForSf2(sf2Uri: String): List<Sf2PresetMappingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPresetMapping(mapping: Sf2PresetMappingEntity)

    @Query("DELETE FROM sf2_preset_mappings WHERE sf2Uri = :sf2Uri AND sourceBank = :sourceBank AND sourceProgram = :sourceProgram")
    suspend fun deletePresetMapping(sf2Uri: String, sourceBank: Int, sourceProgram: Int)

    @Query("DELETE FROM sf2_preset_mappings WHERE sf2Uri = :sf2Uri")
    suspend fun deleteAllMappingsForSf2(sf2Uri: String)

    // --- Per-SF2 Disabled Banks / Presets (program == -1 disables whole bank) ---
    @Query("SELECT * FROM sf2_disabled_presets ORDER BY sf2Uri ASC, bank ASC, program ASC")
    fun observeAllDisabledPresets(): Flow<List<Sf2DisabledPresetEntity>>

    @Query("SELECT * FROM sf2_disabled_presets WHERE sf2Uri = :sf2Uri ORDER BY bank ASC, program ASC")
    suspend fun getDisabledPresetsForSf2(sf2Uri: String): List<Sf2DisabledPresetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDisabledPreset(entry: Sf2DisabledPresetEntity)

    @Query("DELETE FROM sf2_disabled_presets WHERE sf2Uri = :sf2Uri AND bank = :bank AND program = :program")
    suspend fun deleteDisabledPreset(sf2Uri: String, bank: Int, program: Int)

    @Query("DELETE FROM sf2_disabled_presets WHERE sf2Uri = :sf2Uri")
    suspend fun deleteAllDisabledForSf2(sf2Uri: String)
}

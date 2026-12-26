package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "indexed_folders")
data class IndexedFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val midiCount: Int = 0,
    val sf2Count: Int = 0,
    val lastScannedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "midi_files")
data class MidiFileEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val relativePath: String = "",
    val folderUri: String? = null,
    val sizeBytes: Long = 0L,
    val durationSec: Double = 0.0,
    val bpm: Double = 120.0,
    val trackCount: Int = 0,
    val isFavorite: Boolean = false,
    val reffMarkerSec: Double? = null,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val isBundledDemo: Boolean = false
)

@Entity(tableName = "soundfonts")
data class SoundFontEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val folderUri: String? = null,
    val sizeBytes: Long = 0L,
    val bankName: String = "",
    val presetCount: Int = 0,
    val sampleCount: Int = 0,
    val isActive: Boolean = false,
    val priorityOrder: Int = 0,
    val volume: Float = 1.0f,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sf2_groups")
data class Sf2GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sf2_group_members",
    primaryKeys = ["groupId", "sf2Uri"]
)
data class Sf2GroupMemberEntity(
    val groupId: Long,
    val sf2Uri: String,
    val priorityOrder: Int = 0,
    val volume: Float = 1.0f
)

@Entity(
    tableName = "sf2_preset_mappings",
    primaryKeys = ["sf2Uri", "sourceBank", "sourceProgram"]
)
data class Sf2PresetMappingEntity(
    val sf2Uri: String,
    val sourceBank: Int,
    val sourceProgram: Int,
    val targetBank: Int,
    val targetProgram: Int
)

/**
 * Disabled bank/preset entries for a specific SF2.
 * Convention: program == -1 disables the entire bank; program in 0..127 disables that single preset.
 */
@Entity(
    tableName = "sf2_disabled_presets",
    primaryKeys = ["sf2Uri", "bank", "program"]
)
data class Sf2DisabledPresetEntity(
    val sf2Uri: String,
    val bank: Int,
    val program: Int
)

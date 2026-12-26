package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        IndexedFolderEntity::class,
        MidiFileEntity::class,
        SoundFontEntity::class,
        Sf2GroupEntity::class,
        Sf2GroupMemberEntity::class,
        Sf2PresetMappingEntity::class,
        Sf2DisabledPresetEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class MidiStudioDatabase : RoomDatabase() {
    abstract fun studioDao(): MidiStudioDao

    companion object {
        @Volatile private var INSTANCE: MidiStudioDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE soundfonts ADD COLUMN priorityOrder INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE soundfonts ADD COLUMN volume REAL NOT NULL DEFAULT 1.0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sf2_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `isActive` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sf2_group_members` (`groupId` INTEGER NOT NULL, `sf2Uri` TEXT NOT NULL, `priorityOrder` INTEGER NOT NULL, `volume` REAL NOT NULL, PRIMARY KEY(`groupId`, `sf2Uri`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sf2_preset_mappings` (`sf2Uri` TEXT NOT NULL, `sourceBank` INTEGER NOT NULL, `sourceProgram` INTEGER NOT NULL, `targetBank` INTEGER NOT NULL, `targetProgram` INTEGER NOT NULL, PRIMARY KEY(`sf2Uri`, `sourceBank`, `sourceProgram`))"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sf2_disabled_presets` (`sf2Uri` TEXT NOT NULL, `bank` INTEGER NOT NULL, `program` INTEGER NOT NULL, PRIMARY KEY(`sf2Uri`, `bank`, `program`))"
                )
            }
        }

        fun getInstance(context: Context): MidiStudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MidiStudioDatabase::class.java,
                    "midicraft_studio.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

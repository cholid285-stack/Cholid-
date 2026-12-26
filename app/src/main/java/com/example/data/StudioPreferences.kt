package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.ChorusSettings
import com.example.audio.EqBands
import com.example.audio.EqSettings
import com.example.audio.ReverbSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "midicraft_prefs")

data class PersistedStudioSettings(
    val lastSongUri: String? = null,
    val lastSf2Uri: String? = null,
    val eqSettings: EqSettings = EqSettings(),
    val reverbSettings: ReverbSettings = ReverbSettings(),
    val chorusSettings: ChorusSettings = ChorusSettings(),
    val masterGain: Float = 1.0f,
    val limiterEnabled: Boolean = true,
    val sampleRateHz: Int = 44_100,
    val bufferFrames: Int = 512,
    val maxPolyphony: Int = 64,
    val keepScreenOn: Boolean = true,
    val autoLoopSong: Boolean = false,
    val autoPlayNext: Boolean = true,
    val tempoScale: Double = 1.0,
    val transposeSemitones: Int = 0,
    val pianoRollVertical: Boolean = false,
    val showLyrics: Boolean = true,
    val showPlayerVolumeSlider: Boolean = true,
    val activeSf2GroupId: Long = 0L,
    val sf2AutoLevelEnabled: Boolean = true,
    val sf2WeakBoostDb: Float = 6.0f,
    val sf2WarmthEnabled: Boolean = true
)

class StudioPreferences(private val context: Context) {

    private object Keys {
        val LAST_SONG_URI = stringPreferencesKey("last_song_uri")
        val LAST_SF2_URI = stringPreferencesKey("last_sf2_uri")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_GAINS = stringPreferencesKey("eq_gains_csv")
        val REV_ENABLED = booleanPreferencesKey("rev_enabled")
        val REV_ROOM = floatPreferencesKey("rev_room")
        val REV_DAMP = floatPreferencesKey("rev_damp")
        val REV_MIX = floatPreferencesKey("rev_mix")
        val CH_ENABLED = booleanPreferencesKey("ch_enabled")
        val CH_RATE = floatPreferencesKey("ch_rate")
        val CH_DEPTH = floatPreferencesKey("ch_depth")
        val CH_MIX = floatPreferencesKey("ch_mix")
        val MASTER_GAIN = floatPreferencesKey("master_gain")
        val LIMITER_ENABLED = booleanPreferencesKey("limiter_enabled")
        val SAMPLE_RATE = intPreferencesKey("sample_rate")
        val BUFFER_FRAMES = intPreferencesKey("buffer_frames")
        val MAX_POLYPHONY = intPreferencesKey("max_polyphony")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AUTO_LOOP = booleanPreferencesKey("auto_loop")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val TEMPO_SCALE = doublePreferencesKey("tempo_scale")
        val TRANSPOSE = intPreferencesKey("transpose")
        val PIANO_ROLL_VERTICAL = booleanPreferencesKey("piano_roll_vertical")
        val SHOW_LYRICS = booleanPreferencesKey("show_lyrics")
        val SHOW_PLAYER_VOLUME_SLIDER = booleanPreferencesKey("show_player_volume_slider")
        val ACTIVE_SF2_GROUP_ID = androidx.datastore.preferences.core.longPreferencesKey("active_sf2_group_id")
        val SF2_AUTO_LEVEL = booleanPreferencesKey("sf2_auto_level_enabled")
        val SF2_WEAK_BOOST_DB = floatPreferencesKey("sf2_weak_boost_db")
        val SF2_WARMTH = booleanPreferencesKey("sf2_warmth_enabled")
        val REV_TUNING_V2 = booleanPreferencesKey("rev_tuning_v2")
    }

    val settingsFlow: Flow<PersistedStudioSettings> = context.studioDataStore.data.map { p ->
        val defaultEq = EqSettings()
        val gains = p[Keys.EQ_GAINS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == EqBands.FREQUENCIES_HZ.size }
            ?: defaultEq.gainsDb

        val tunedV2 = p[Keys.REV_TUNING_V2] ?: false
        val defaultRev = ReverbSettings()
        val defaultCh = ChorusSettings()
        val revMixRaw = p[Keys.REV_MIX] ?: defaultRev.mix
        val revRoomRaw = p[Keys.REV_ROOM] ?: defaultRev.roomSize
        val revDampRaw = p[Keys.REV_DAMP] ?: defaultRev.damping

        PersistedStudioSettings(
            lastSongUri = p[Keys.LAST_SONG_URI],
            lastSf2Uri = p[Keys.LAST_SF2_URI],
            eqSettings = EqSettings(
                enabled = p[Keys.EQ_ENABLED] ?: defaultEq.enabled,
                presetId = p[Keys.EQ_PRESET] ?: defaultEq.presetId,
                gainsDb = gains
            ),
            reverbSettings = ReverbSettings(
                enabled = p[Keys.REV_ENABLED] ?: defaultRev.enabled,
                roomSize = if (tunedV2) revRoomRaw else defaultRev.roomSize,
                damping = if (tunedV2) revDampRaw else defaultRev.damping,
                mix = if (tunedV2) revMixRaw else defaultRev.mix
            ),
            chorusSettings = ChorusSettings(
                enabled = if (tunedV2) (p[Keys.CH_ENABLED] ?: defaultCh.enabled) else defaultCh.enabled,
                rateHz = p[Keys.CH_RATE] ?: defaultCh.rateHz,
                depth = p[Keys.CH_DEPTH] ?: defaultCh.depth,
                mix = if (tunedV2) (p[Keys.CH_MIX] ?: defaultCh.mix) else defaultCh.mix
            ),
            masterGain = p[Keys.MASTER_GAIN] ?: 1.0f,
            limiterEnabled = p[Keys.LIMITER_ENABLED] ?: true,
            sampleRateHz = p[Keys.SAMPLE_RATE] ?: 44_100,
            bufferFrames = p[Keys.BUFFER_FRAMES] ?: 512,
            maxPolyphony = p[Keys.MAX_POLYPHONY] ?: 64,
            keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: true,
            autoLoopSong = p[Keys.AUTO_LOOP] ?: false,
            autoPlayNext = p[Keys.AUTO_PLAY_NEXT] ?: true,
            tempoScale = p[Keys.TEMPO_SCALE] ?: 1.0,
            transposeSemitones = p[Keys.TRANSPOSE] ?: 0,
            pianoRollVertical = p[Keys.PIANO_ROLL_VERTICAL] ?: false,
            showLyrics = p[Keys.SHOW_LYRICS] ?: true,
            showPlayerVolumeSlider = p[Keys.SHOW_PLAYER_VOLUME_SLIDER] ?: true,
            activeSf2GroupId = p[Keys.ACTIVE_SF2_GROUP_ID] ?: 0L,
            sf2AutoLevelEnabled = p[Keys.SF2_AUTO_LEVEL] ?: true,
            sf2WeakBoostDb = p[Keys.SF2_WEAK_BOOST_DB] ?: 6.0f,
            sf2WarmthEnabled = p[Keys.SF2_WARMTH] ?: true
        )
    }

    suspend fun saveLastSongUri(uri: String) {
        context.studioDataStore.edit { it[Keys.LAST_SONG_URI] = uri }
    }

    suspend fun saveLastSf2Uri(uri: String?) {
        context.studioDataStore.edit {
            if (uri == null) it.remove(Keys.LAST_SF2_URI) else it[Keys.LAST_SF2_URI] = uri
        }
    }

    suspend fun saveEq(eq: EqSettings) {
        context.studioDataStore.edit {
            it[Keys.EQ_ENABLED] = eq.enabled
            it[Keys.EQ_PRESET] = eq.presetId
            it[Keys.EQ_GAINS] = eq.gainsDb.joinToString(",")
        }
    }

    suspend fun saveReverb(rev: ReverbSettings) {
        context.studioDataStore.edit {
            it[Keys.REV_ENABLED] = rev.enabled
            it[Keys.REV_ROOM] = rev.roomSize
            it[Keys.REV_DAMP] = rev.damping
            it[Keys.REV_MIX] = rev.mix
            it[Keys.REV_TUNING_V2] = true
        }
    }

    suspend fun saveChorus(ch: ChorusSettings) {
        context.studioDataStore.edit {
            it[Keys.CH_ENABLED] = ch.enabled
            it[Keys.CH_RATE] = ch.rateHz
            it[Keys.CH_DEPTH] = ch.depth
            it[Keys.CH_MIX] = ch.mix
            it[Keys.REV_TUNING_V2] = true
        }
    }

    suspend fun saveAudioEnginePrefs(
        sampleRateHz: Int,
        bufferFrames: Int,
        maxPolyphony: Int,
        masterGain: Float,
        limiterEnabled: Boolean
    ) {
        context.studioDataStore.edit {
            it[Keys.SAMPLE_RATE] = sampleRateHz
            it[Keys.BUFFER_FRAMES] = bufferFrames
            it[Keys.MAX_POLYPHONY] = maxPolyphony
            it[Keys.MASTER_GAIN] = masterGain
            it[Keys.LIMITER_ENABLED] = limiterEnabled
        }
    }

    suspend fun savePlaybackPrefs(
        keepScreenOn: Boolean,
        autoLoopSong: Boolean,
        autoPlayNext: Boolean,
        tempoScale: Double,
        transpose: Int
    ) {
        context.studioDataStore.edit {
            it[Keys.KEEP_SCREEN_ON] = keepScreenOn
            it[Keys.AUTO_LOOP] = autoLoopSong
            it[Keys.AUTO_PLAY_NEXT] = autoPlayNext
            it[Keys.TEMPO_SCALE] = tempoScale
            it[Keys.TRANSPOSE] = transpose
        }
    }

    suspend fun savePianoRollVertical(vertical: Boolean) {
        context.studioDataStore.edit {
            it[Keys.PIANO_ROLL_VERTICAL] = vertical
        }
    }

    suspend fun saveShowLyrics(show: Boolean) {
        context.studioDataStore.edit {
            it[Keys.SHOW_LYRICS] = show
        }
    }

    suspend fun saveShowPlayerVolumeSlider(show: Boolean) {
        context.studioDataStore.edit {
            it[Keys.SHOW_PLAYER_VOLUME_SLIDER] = show
        }
    }

    suspend fun saveActiveSf2GroupId(groupId: Long) {
        context.studioDataStore.edit {
            it[Keys.ACTIVE_SF2_GROUP_ID] = groupId
        }
    }

    suspend fun saveSf2Dynamics(autoLevel: Boolean, weakBoostDb: Float, warmth: Boolean) {
        context.studioDataStore.edit {
            it[Keys.SF2_AUTO_LEVEL] = autoLevel
            it[Keys.SF2_WEAK_BOOST_DB] = weakBoostDb.coerceIn(0f, 12f)
            it[Keys.SF2_WARMTH] = warmth
        }
    }
}

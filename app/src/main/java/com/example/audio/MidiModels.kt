package com.example.audio

enum class MidiEventType {
    NOTE_ON,
    NOTE_OFF,
    CONTROL_CHANGE,
    PROGRAM_CHANGE,
    PITCH_BEND,
    TEMPO
}

data class MidiEvent(
    val tick: Long,
    val timeSec: Double,
    val type: MidiEventType,
    val channel: Int,
    val data1: Int,
    val data2: Int,
    val tempoBpm: Double = 120.0
)

data class MidiNote(
    val id: Int,
    val channel: Int,
    val pitch: Int,
    val velocity: Int,
    val startSec: Double,
    val endSec: Double
)

data class MidiMarker(
    val label: String,
    val timeSec: Double,
    val isReff: Boolean = false
)

data class MidiLyricToken(
    val text: String,
    val timeSec: Double,
    val startsNewLine: Boolean = false
)

data class MidiLyricLine(
    val startSec: Double,
    val endSec: Double,
    val tokens: List<MidiLyricToken>
) {
    val fullText: String
        get() = tokens.joinToString(separator = "") { it.text }.trim()
}

data class MidiChannelInfo(
    val channel: Int,
    val initialProgram: Int,
    val noteCount: Int,
    val isDrum: Boolean,
    val name: String,
    val initialBank: Int = if (isDrum) 128 else 0,
    val initialBankMsb: Int = 0,
    val initialBankLsb: Int = 0
)

data class MidiSong(
    val uri: String,
    val title: String,
    val format: Int,
    val ticksPerQuarter: Int,
    val durationSec: Double,
    val baseBpm: Double,
    val timeSignatureNum: Int,
    val timeSignatureDen: Int,
    val trackCount: Int,
    val events: List<MidiEvent>,
    val notes: List<MidiNote>,
    val markers: List<MidiMarker>,
    val channels: List<MidiChannelInfo>,
    val suggestedReffSec: Double,
    val lyrics: List<MidiLyricLine> = emptyList()
)

data class MixerChannelState(
    val channel: Int,
    val volume: Float = 0.85f, // 0..1.25f
    val pan: Float = 0.0f,     // -1.0f (L) .. +1.0f (R)
    val muted: Boolean = false,
    val solo: Boolean = false,
    val bank: Int = if (channel == 9) 128 else 0,
    val program: Int = 0,
    val presetName: String = "",
    val presetSource: String = "",
    val programLocked: Boolean = false,
    val isDrum: Boolean = channel == 9,
    val peakLevel: Float = 0f,
    val noteCount: Int = 0
)

data class EqPreset(
    val id: String,
    val label: String,
    val gainsDb: List<Float>
)

object EqBands {
    val FREQUENCIES_HZ = floatArrayOf(60f, 170f, 350f, 1000f, 3000f, 6000f, 12000f)
    val LABELS = listOf("60", "170", "350", "1K", "3K", "6K", "12K")

    val PRESETS = listOf(
        EqPreset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("studio", "Studio", listOf(1.5f, 1.0f, -0.5f, 0.5f, 1.5f, 2.0f, 1.5f)),
        EqPreset("bass", "Bass+", listOf(5.5f, 4.0f, 1.5f, 0f, 0f, 0.5f, 1.0f)),
        EqPreset("warm", "Warm", listOf(2.5f, 2.0f, 1.5f, 0.5f, -1.0f, -2.0f, -2.5f)),
        EqPreset("vocal", "Lead", listOf(-1.5f, -0.5f, 1.0f, 3.0f, 3.5f, 1.5f, 0.5f)),
        EqPreset("bright", "Bright", listOf(-1.0f, -0.5f, 0f, 1.0f, 2.5f, 4.0f, 5.0f)),
        EqPreset("stage", "Live", listOf(3.5f, 2.0f, -1.5f, 0.5f, 2.5f, 3.0f, 2.5f))
    )
}

data class EqSettings(
    val enabled: Boolean = true,
    val presetId: String = "studio",
    val gainsDb: List<Float> = listOf(1.5f, 1.0f, -0.5f, 0.5f, 1.5f, 2.0f, 1.5f)
)

data class ReverbSettings(
    val enabled: Boolean = true,
    val roomSize: Float = 0.30f,
    val damping: Float = 0.72f,
    val mix: Float = 0.09f
)

data class ChorusSettings(
    val enabled: Boolean = false,
    val rateHz: Float = 0.65f,
    val depth: Float = 0.30f,
    val mix: Float = 0.10f
)

/**
 * Independent EQ + Reverb + Chorus state for a single MIDI channel (CH 1..16).
 * Disabled by default so unused channels consume zero DSP CPU.
 */
data class ChannelFxSettings(
    val eq: EqSettings = EqSettings(enabled = false, presetId = "flat", gainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    val reverb: ReverbSettings = ReverbSettings(enabled = false, roomSize = 0.50f, damping = 0.45f, mix = 0.25f),
    val chorus: ChorusSettings = ChorusSettings(enabled = false, rateHz = 0.8f, depth = 0.42f, mix = 0.20f)
) {
    val hasActiveProcessing: Boolean
        get() = eq.enabled ||
            (reverb.enabled && reverb.mix > 0.005f) ||
            (chorus.enabled && chorus.mix > 0.005f)
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    MP3("MP3", "mp3", "audio/mpeg"),
    WAV_LOSSLESS("WAV Lossless", "wav", "audio/wav")
}

enum class ExportQuality(
    val id: String,
    val label: String,
    val subtitle: String,
    val bitrateBps: Int,
    val sampleRateHz: Int,
    val isLossless: Boolean = false
) {
    COMPACT_128("128k", "128 kbps", "Compact • Share", 128_000, 44_100),
    STANDARD_192("192k", "192 kbps", "Balanced • CD", 192_000, 44_100),
    HIGH_256("256k", "256 kbps", "High • Studio", 256_000, 48_000),
    ULTRA_320("320k", "320 kbps", "Ultra • Master", 320_000, 48_000),
    LOSSLESS_44("wav44", "16-bit 44.1 kHz", "Uncompressed CD", 1_411_200, 44_100, true),
    LOSSLESS_48("wav48", "16-bit 48 kHz", "Uncompressed Studio", 1_536_000, 48_000, true)
}

data class AudioExportOptions(
    val format: ExportFormat = ExportFormat.MP3,
    val quality: ExportQuality = ExportQuality.HIGH_256,
    val includeMixer: Boolean = true,
    val includeEqAndFx: Boolean = true,
    val includeTransposeAndTempo: Boolean = true,
    val normalizePeak: Boolean = true
)

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(
        val fileName: String,
        val progress: Float,
        val phase: String
    ) : ExportUiState
    data class Success(
        val fileName: String,
        val outputUri: String,
        val sizeBytes: Long,
        val formatLabel: String,
        val qualityLabel: String,
        val note: String? = null
    ) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

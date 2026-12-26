package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max

data class ExportResult(
    val fileName: String,
    val uri: String,
    val sizeBytes: Long,
    val formatLabel: String,
    val qualityLabel: String,
    val note: String? = null
)

object MidiOfflineExporter {

    suspend fun exportSong(
        context: Context,
        song: MidiSong,
        soundFonts: List<Sf2SoundFont>,
        mixerStates: List<MixerChannelState>,
        eqSettings: EqSettings,
        reverbSettings: ReverbSettings,
        chorusSettings: ChorusSettings,
        tempoScale: Double,
        transposeSemitones: Int,
        masterGain: Float,
        limiterEnabled: Boolean,
        options: AudioExportOptions,
        channelFxList: List<ChannelFxSettings> = emptyList(),
        sf2AutoLevelEnabled: Boolean = true,
        sf2WeakBoostDb: Float = 6.0f,
        sf2WarmthEnabled: Boolean = true,
        onProgress: (Float, String) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        val sampleRate = options.quality.sampleRateHz
        val isWav = options.format == ExportFormat.WAV_LOSSLESS || options.quality.isLossless
        val safeTitle = song.title
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .ifBlank { "midicraft_export" }
            .take(40)

        val ext = if (isWav) "wav" else "mp3"
        val mime = if (isWav) "audio/wav" else "audio/mpeg"
        val fileName = "${safeTitle}_${options.quality.id}_${System.currentTimeMillis() % 10000}.$ext"

        val tempPcm = File.createTempFile("midicraft_pcm_", ".raw", context.cacheDir)
        val tempOut = File.createTempFile("midicraft_enc_", ".$ext", context.cacheDir)

        try {
            val renderer = MidiSynthVoiceRenderer(sampleRate, maxPolyphony = 96)
            renderer.soundFonts = soundFonts
            renderer.transposeSemitones = if (options.includeTransposeAndTempo) transposeSemitones else 0
            for (info in song.channels) {
                renderer.applyInitialChannelInfo(info)
            }
            if (options.includeMixer) {
                for (st in mixerStates) {
                    val ch = st.channel.coerceIn(0, 15)
                    renderer.channelVolume[ch] = st.volume
                    renderer.channelPan[ch] = st.pan
                    renderer.channelMuted[ch] = st.muted
                    renderer.channelSolo[ch] = st.solo
                    if (st.programLocked) {
                        renderer.setChannelPresetOverride(ch, st.bank, st.program, true)
                    }
                }
            }
            if (options.includeEqAndFx && channelFxList.isNotEmpty()) {
                for (ch in 0 until minOf(16, channelFxList.size)) {
                    renderer.setChannelFx(ch, channelFxList[ch])
                }
            }

            val dsp = StudioDspChain(sampleRate)
            dsp.updateEq(eqSettings)
            dsp.updateReverb(reverbSettings)
            dsp.updateChorus(chorusSettings)
            dsp.updateDynamics(sf2AutoLevelEnabled, sf2WeakBoostDb, sf2WarmthEnabled)
            dsp.masterGain = masterGain
            dsp.limiterEnabled = limiterEnabled

            val effectiveTempo = if (options.includeTransposeAndTempo) tempoScale.coerceIn(0.5, 2.0) else 1.0
            val tailSec = if (options.includeEqAndFx && reverbSettings.enabled) 2.2 else 1.0
            val totalRenderSec = (song.durationSec / effectiveTempo) + tailSec
            val blockFrames = 1024
            val totalFrames = (totalRenderSec * sampleRate).toLong().coerceAtLeast(blockFrames.toLong())

            val left = FloatArray(blockFrames)
            val right = FloatArray(blockFrames)
            val pcmByteBuf = ByteArray(blockFrames * 4)
            val bb = ByteBuffer.wrap(pcmByteBuf).order(ByteOrder.LITTLE_ENDIAN)

            var evIdx = 0
            val evs = song.events
            var songSec = 0.0
            val blockSongSec = (blockFrames.toDouble() / sampleRate.toDouble()) * effectiveTempo
            var renderedFrames = 0L
            var peakSample = 0.001f

            onProgress(0.02f, "Rendering MIDI + SoundFont…")

            FileOutputStream(tempPcm).use { fos ->
                while (renderedFrames < totalFrames) {
                    coroutineContext.ensureActive()
                    val frames = max(1, minOf(blockFrames.toLong(), totalFrames - renderedFrames).toInt())
                    val nextSongSec = songSec + blockSongSec

                    while (evIdx < evs.size && evs[evIdx].timeSec <= nextSongSec) {
                        renderer.applyMidiEvent(evs[evIdx++])
                    }
                    songSec = nextSongSec

                    renderer.renderBlock(left, right, frames, applyMixerMuteSoloPanVol = options.includeMixer)
                    dsp.processInPlace(left, right, frames, applyEffects = options.includeEqAndFx)

                    bb.clear()
                    for (i in 0 until frames) {
                        val l = left[i].coerceIn(-1f, 1f)
                        val r = right[i].coerceIn(-1f, 1f)
                        if (abs(l) > peakSample) peakSample = abs(l)
                        if (abs(r) > peakSample) peakSample = abs(r)
                        bb.putShort((l * 32767f).toInt().toShort())
                        bb.putShort((r * 32767f).toInt().toShort())
                    }
                    fos.write(pcmByteBuf, 0, frames * 4)

                    renderedFrames += frames
                    val frac = (renderedFrames.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
                    if ((renderedFrames / blockFrames) % 16L == 0L) {
                        onProgress(0.02f + frac * 0.65f, "Rendering audio… ${(frac * 100).toInt()}%")
                    }
                }
            }

            val normGain = if (options.normalizePeak && peakSample > 0.05f) {
                (0.89f / peakSample).coerceIn(0.5f, 3.0f)
            } else {
                1.0f
            }

            if (isWav) {
                onProgress(0.72f, "Writing WAV lossless file…")
                writeWavFromPcm(tempPcm, tempOut, sampleRate, normGain)
                onProgress(0.95f, "Saving to Music/MidiCraft…")
            } else {
                val kbps = options.quality.bitrateBps / 1000
                onProgress(0.70f, "Encoding MP3 (${options.quality.label})…")
                Mp3LameEncoder.encodePcm16FileToMp3(
                    pcmFile = tempPcm,
                    mp3File = tempOut,
                    sampleRate = sampleRate,
                    bitrateKbps = kbps,
                    gain = normGain,
                    title = song.title
                ) { encFrac ->
                    onProgress(0.70f + encFrac * 0.26f, "Encoding MP3 (${options.quality.label})… ${(encFrac * 100).toInt()}%")
                }
                onProgress(0.97f, "Saving to Music/MidiCraft…")
            }

            val savedUri = saveToMediaStore(context, tempOut, fileName, mime)

            onProgress(1f, "Export complete")
            ExportResult(
                fileName = fileName,
                uri = savedUri.toString(),
                sizeBytes = tempOut.length(),
                formatLabel = if (isWav) "WAV" else "MP3",
                qualityLabel = options.quality.label,
                note = null
            )
        } finally {
            tempPcm.delete()
            tempOut.delete()
        }
    }

    private fun writeWavFromPcm(pcmFile: File, wavFile: File, sampleRate: Int, gain: Float) {
        val dataSize = pcmFile.length()
        val byteRate = sampleRate * 2 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataSize).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(2) // Stereo
            putInt(sampleRate)
            putInt(byteRate)
            putShort(4) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize.toInt())
        }.array()

        FileOutputStream(wavFile).use { fos ->
            fos.write(header)
            pcmFile.inputStream().use { fis ->
                val buf = ByteArray(65536)
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    if (abs(gain - 1f) > 0.02f) {
                        applyGainToPcm16(buf, read, gain)
                    }
                    fos.write(buf, 0, read)
                }
            }
        }
    }

    private fun applyGainToPcm16(bytes: ByteArray, length: Int, gain: Float) {
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort()
            val scaled = (sample * gain).toInt().coerceIn(-32768, 32767)
            bytes[i] = (scaled and 0xFF).toByte()
            bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
            i += 2
        }
    }

    private fun saveToMediaStore(context: Context, source: File, fileName: String, mimeType: String): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/MidiCraft")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return fallbackAppMusicSave(context, source, fileName)
            resolver.openOutputStream(uri)?.use { out: OutputStream ->
                source.inputStream().use { inp -> inp.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            return fallbackAppMusicSave(context, source, fileName)
        }
    }

    private fun fallbackAppMusicSave(context: Context, source: File, fileName: String): Uri {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "MidiCraft").apply { mkdirs() }
        val dst = File(dir, fileName)
        source.copyTo(dst, overwrite = true)
        return Uri.fromFile(dst)
    }
}

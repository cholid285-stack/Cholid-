package com.example.audio

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.PsyModel
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * Pure-Java/Kotlin MP3 encoder backed by `de.sciss.jump3r.mp3.*` (LAME port).
 * Uses zero desktop `javax.sound.sampled` APIs and zero native `.so` binaries,
 * making it 100% compatible with Android API 24+ and 16 KB page-size requirements.
 */
object Mp3LameEncoder {

    private const val CHUNK_FRAMES = 4096

    suspend fun encodePcm16FileToMp3(
        pcmFile: File,
        mp3File: File,
        sampleRate: Int,
        bitrateKbps: Int,
        gain: Float = 1.0f,
        title: String? = null,
        artist: String = "MidiCraft",
        onProgress: (Float) -> Unit = {}
    ) {
        val lame = Lame()
        val ga = GainAnalysis()
        val bs = BitStream()
        val presets = Presets()
        val qupvt = QuantizePVT()
        val qu = Quantize()
        val vbr = VBRTag()
        val ver = Version()
        val id3 = ID3Tag()
        val rv = Reservoir()
        val tak = Takehiro()
        val mpg = MPGLib()
        val mpgIf = Interface()
        val mpgCommon = Common()
        val psy = PsyModel()

        // Wire pure-Java LAME modules identically to jump3r's internal setup
        lame.setModules(ga, bs, presets, qupvt, qu, vbr, ver, id3, mpg)
        bs.setModules(ga, mpg, ver, vbr)
        id3.setModules(bs, ver)
        presets.setModules(lame)
        qu.setModules(bs, rv, qupvt, tak)
        qupvt.setModules(tak, rv, psy)
        rv.setModules(bs)
        tak.setModules(qupvt)
        vbr.setModules(lame, bs, ver)
        mpg.setModules(mpgIf, mpgCommon)
        mpgIf.setModules(vbr, mpgCommon)

        val gfp = lame.lame_init() ?: throw IllegalStateException("Failed to initialize MP3 encoder")
        try {
            val safeBitrate = when {
                bitrateKbps >= 288 -> 320
                bitrateKbps >= 224 -> 256
                bitrateKbps >= 160 -> 192
                else -> 128
            }
            val safeRate = if (sampleRate >= 46000) 48000 else 44100

            gfp.num_channels = 2
            gfp.in_samplerate = safeRate
            gfp.out_samplerate = safeRate
            gfp.brate = safeBitrate
            gfp.VBR = VbrMode.vbr_off
            gfp.mode = if (safeBitrate >= 256) MPEGMode.STEREO else MPEGMode.JOINT_STEREO
            // Quality 2 = high quality, 5 = faster balanced quality for smaller bitrates
            gfp.quality = if (safeBitrate >= 192) 2 else 5
            gfp.bWriteVbrTag = false
            gfp.write_id3tag_automatic = false
            gfp.copyright = 0
            gfp.original = 1

            val rc = lame.lame_init_params(gfp)
            if (rc < 0) {
                throw IllegalStateException("MP3 encoder rejected parameters (code $rc)")
            }

            val totalBytes = pcmFile.length().coerceAtLeast(1L)
            val totalSamplesEstimate = totalBytes / 4L
            var bytesRead = 0L

            val readBuf = ByteArray(CHUNK_FRAMES * 4)
            val leftInt = IntArray(CHUNK_FRAMES)
            val rightInt = IntArray(CHUNK_FRAMES)
            // LAME safe upper bound: 1.25 * num_samples + 7200
            val mp3Buf = ByteArray((CHUNK_FRAMES * 1.25).toInt() + 8192)
            val applyGain = abs(gain - 1.0f) > 0.01f

            pcmFile.inputStream().use { fis ->
                FileOutputStream(mp3File).use { fos ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val nBytes = fis.read(readBuf)
                        if (nBytes <= 0) break

                        val frames = nBytes / 4
                        if (frames > 0) {
                            var bi = 0
                            for (i in 0 until frames) {
                                val lLo = readBuf[bi++].toInt() and 0xFF
                                val lHi = readBuf[bi++].toInt()
                                val rLo = readBuf[bi++].toInt() and 0xFF
                                val rHi = readBuf[bi++].toInt()
                                var l = ((lHi shl 8) or lLo).toShort().toInt()
                                var r = ((rHi shl 8) or rLo).toShort().toInt()
                                if (applyGain) {
                                    l = (l * gain).toInt().coerceIn(-32768, 32767)
                                    r = (r * gain).toInt().coerceIn(-32768, 32767)
                                }
                                // jump3r's lame_encode_buffer_int multiplies input by 1/65536
                                leftInt[i] = l shl 16
                                rightInt[i] = r shl 16
                            }

                            val encoded = lame.lame_encode_buffer_int(
                                gfp,
                                leftInt,
                                rightInt,
                                frames,
                                mp3Buf,
                                0,
                                mp3Buf.size
                            )
                            if (encoded < 0) {
                                throw IllegalStateException("MP3 encode error (code $encoded)")
                            }
                            if (encoded > 0) {
                                fos.write(mp3Buf, 0, encoded)
                            }
                        }

                        bytesRead += nBytes
                        if (totalSamplesEstimate > 0L) {
                            onProgress((bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f))
                        }
                    }

                    val flushed = lame.lame_encode_flush(gfp, mp3Buf, 0, mp3Buf.size)
                    if (flushed > 0) {
                        fos.write(mp3Buf, 0, flushed)
                    }

                    if (!title.isNullOrBlank()) {
                        fos.write(buildId3v1Tag(title = title, artist = artist))
                    }
                    fos.flush()
                }
            }
            onProgress(1f)
        } finally {
            lame.lame_close(gfp)
        }
    }

    /** Standard 128-byte ID3v1 tag footer (universally read by Android/desktop MP3 players). */
    private fun buildId3v1Tag(title: String, artist: String): ByteArray {
        val tag = ByteArray(128)
        tag[0] = 'T'.code.toByte()
        tag[1] = 'A'.code.toByte()
        tag[2] = 'G'.code.toByte()
        writeAsciiPadded(tag, offset = 3, length = 30, value = title)
        writeAsciiPadded(tag, offset = 33, length = 30, value = artist)
        writeAsciiPadded(tag, offset = 63, length = 30, value = "MidiCraft Export")
        writeAsciiPadded(tag, offset = 93, length = 4, value = "2025")
        writeAsciiPadded(tag, offset = 97, length = 30, value = "Rendered from MIDI + SF2")
        tag[127] = 12 // Other
        return tag
    }

    private fun writeAsciiPadded(dst: ByteArray, offset: Int, length: Int, value: String) {
        val bytes = value.trim().toByteArray(Charsets.ISO_8859_1)
        val count = minOf(bytes.size, length)
        System.arraycopy(bytes, 0, dst, offset, count)
    }
}

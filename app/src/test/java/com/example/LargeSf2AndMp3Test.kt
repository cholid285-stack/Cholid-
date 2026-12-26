package com.example

import com.example.audio.Mp3LameEncoder
import com.example.audio.Sf2Parser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class LargeSf2AndMp3Test {

    @Test
    fun sf2ParseFromFile_isMemoryMappedAndReadsExactSamples() {
        val sampleCount = 2048
        val samples = ShortArray(sampleCount) { i ->
            ((i * 13 - 10000) and 0x7FFF).toShort()
        }
        val sf2Bytes = buildMinimalSf2(bankName = "BigMappedBank", presetName = "TestPiano", samples = samples)
        val tmpFile = File.createTempFile("test_mmap_", ".sf2")
        try {
            tmpFile.writeBytes(sf2Bytes)

            // Verify fast metadata parser matches full parser
            val meta = tmpFile.inputStream().use { Sf2Parser.parseMetadataOnly(it, tmpFile.length()) }
            assertEquals("BigMappedBank", meta.first)
            assertEquals(1, meta.second)
            assertEquals(1, meta.third)

            // Verify zero-heap memory-mapped load
            val sf2 = Sf2Parser.parseFromFile(tmpFile)
            assertTrue("Expected MappedSampleStore for parseFromFile", sf2.isMemoryMapped)
            assertTrue(sf2.hasSamples)
            assertEquals("BigMappedBank", sf2.name)
            assertEquals(1, sf2.presets.size)
            assertEquals("TestPiano", sf2.presets.first().name)
            assertEquals(sampleCount, sf2.sampleStore.size)

            // Verify sample values match bit-for-bit across start, middle, and end
            for (idx in listOf(0, 1, 17, 511, 1024, 2046, 2047)) {
                assertEquals("Mismatch at sample $idx", samples[idx], sf2.sampleStore.getSample(idx))
            }
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun mp3Encoder_44100_192kbps_writesValidMpegLayer3FramesAndId3v1() = runTest {
        val pcmFile = File.createTempFile("test_pcm_44_", ".raw")
        val mp3File = File.createTempFile("test_out_44_", ".mp3")
        try {
            writeStereoSinePcm16(pcmFile, sampleRate = 44100, durationSec = 0.6, freqHz = 440.0)

            var lastProgress = 0f
            Mp3LameEncoder.encodePcm16FileToMp3(
                pcmFile = pcmFile,
                mp3File = mp3File,
                sampleRate = 44100,
                bitrateKbps = 192,
                gain = 1.0f,
                title = "Studio Test Track",
                onProgress = { lastProgress = it }
            )

            val bytes = mp3File.readBytes()
            assertTrue("Expected non-empty MP3 output, got ${bytes.size}", bytes.size > 4000)
            assertEquals(1f, lastProgress, 0.001f)

            // Verify valid MPEG-1 Layer III frame sync header at start
            assertMpegLayer3SyncFrame(bytes)

            // Verify 128-byte ID3v1 TAG footer
            assertTrue(bytes.size >= 128)
            val tagOffset = bytes.size - 128
            assertEquals("TAG", String(bytes, tagOffset, 3, Charsets.US_ASCII))
            val tagTitle = String(bytes, tagOffset + 3, 30, Charsets.ISO_8859_1).trimEnd('\u0000', ' ')
            assertEquals("Studio Test Track", tagTitle)
        } finally {
            pcmFile.delete()
            mp3File.delete()
        }
    }

    @Test
    fun mp3Encoder_48000_320kbps_writesHigherBitrateOutput() = runTest {
        val pcmFile = File.createTempFile("test_pcm_48_", ".raw")
        val mp3Low = File.createTempFile("test_out_128_", ".mp3")
        val mp3High = File.createTempFile("test_out_320_", ".mp3")
        try {
            writeStereoSinePcm16(pcmFile, sampleRate = 48000, durationSec = 0.6, freqHz = 523.25)

            Mp3LameEncoder.encodePcm16FileToMp3(pcmFile, mp3Low, sampleRate = 48000, bitrateKbps = 128)
            Mp3LameEncoder.encodePcm16FileToMp3(pcmFile, mp3High, sampleRate = 48000, bitrateKbps = 320)

            val lowBytes = mp3Low.readBytes()
            val highBytes = mp3High.readBytes()
            assertMpegLayer3SyncFrame(lowBytes)
            assertMpegLayer3SyncFrame(highBytes)
            assertTrue(
                "Expected 320 kbps (${highBytes.size} B) > 128 kbps (${lowBytes.size} B)",
                highBytes.size > lowBytes.size * 2
            )
        } finally {
            pcmFile.delete()
            mp3Low.delete()
            mp3High.delete()
        }
    }

    private fun assertMpegLayer3SyncFrame(bytes: ByteArray) {
        assertTrue("MP3 too short", bytes.size >= 4)
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        assertEquals("Missing MP3 sync byte 0xFF", 0xFF, b0)
        assertEquals("Missing MP3 frame sync bits", 0xE0, b1 and 0xE0)
        // Layer bits (b1 >> 1) & 0x03 == 0x01 for Layer III
        assertEquals("Expected MPEG Layer III frame", 0x01, (b1 shr 1) and 0x03)
    }

    private fun writeStereoSinePcm16(file: File, sampleRate: Int, durationSec: Double, freqHz: Double) {
        val frames = (sampleRate * durationSec).toInt()
        val buf = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * 18000.0).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        file.writeBytes(buf.array())
    }

    private fun buildMinimalSf2(bankName: String, presetName: String, samples: ShortArray): ByteArray {
        fun chunk(id: String, payload: ByteArray): ByteArray {
            val pad = payload.size and 1
            val bb = ByteBuffer.allocate(8 + payload.size + pad).order(ByteOrder.LITTLE_ENDIAN)
            bb.put(id.toByteArray(Charsets.US_ASCII))
            bb.putInt(payload.size)
            bb.put(payload)
            if (pad == 1) bb.put(0)
            return bb.array()
        }

        fun list(type: String, vararg children: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(type.toByteArray(Charsets.US_ASCII))
            children.forEach { out.write(it) }
            return chunk("LIST", out.toByteArray())
        }

        fun fixedStr(s: String, len: Int): ByteArray {
            val out = ByteArray(len)
            val src = s.toByteArray(Charsets.ISO_8859_1)
            System.arraycopy(src, 0, out, 0, minOf(src.size, len - 1))
            return out
        }

        // INFO
        val ifil = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(2).putShort(1).array()
        val inam = (bankName + "\u0000").toByteArray(Charsets.ISO_8859_1)
        val infoList = list("INFO", chunk("ifil", ifil), chunk("INAM", inam))

        // sdta
        val smplBytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            samples.forEach { putShort(it) }
        }.array()
        val sdtaList = list("sdta", chunk("smpl", smplBytes))

        // pdta: 1 preset -> 1 instrument -> 1 sample + EOS records
        val phdr = ByteBuffer.allocate(38 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr(presetName, 20)); putShort(0); putShort(0); putShort(0); putInt(0); putInt(0); putInt(0)
            put(fixedStr("EOP", 20)); putShort(0); putShort(0); putShort(1); putInt(0); putInt(0); putInt(0)
        }.array()
        val pbag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0)
            putShort(1); putShort(0)
        }.array()
        val pgen = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(41); putShort(0) // instrument = 0
            putShort(0); putShort(0)
        }.array()
        val pmod = ByteArray(10)
        val inst = ByteBuffer.allocate(22 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr("Inst0", 20)); putShort(0)
            put(fixedStr("EOI", 20)); putShort(1)
        }.array()
        val ibag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0)
            putShort(1); putShort(0)
        }.array()
        val igen = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(53); putShort(0) // sampleID = 0
            putShort(0); putShort(0)
        }.array()
        val imod = ByteArray(10)
        val shdr = ByteBuffer.allocate(46 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(fixedStr("Smp0", 20))
            putInt(0); putInt(samples.size); putInt(0); putInt(samples.size - 1)
            putInt(44100); put(60); put(0); putShort(0); putShort(1)
            put(fixedStr("EOS", 20))
            putInt(0); putInt(0); putInt(0); putInt(0)
            putInt(0); put(0); put(0); putShort(0); putShort(0)
        }.array()
        val pdtaList = list(
            "pdta",
            chunk("phdr", phdr),
            chunk("pbag", pbag),
            chunk("pmod", pmod),
            chunk("pgen", pgen),
            chunk("inst", inst),
            chunk("ibag", ibag),
            chunk("imod", imod),
            chunk("igen", igen),
            chunk("shdr", shdr)
        )

        val body = ByteArrayOutputStream().apply {
            write("sfbk".toByteArray(Charsets.US_ASCII))
            write(infoList)
            write(sdtaList)
            write(pdtaList)
        }.toByteArray()

        return ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(body.size)
            put(body)
        }.array()
    }
}

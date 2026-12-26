package com.example.audio

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Abstraction over 16-bit mono SF2 PCM sample data.
 * Allows tiny SF2s/unit tests to stay in RAM while 500MB–2GB+ SoundFonts stream directly
 * from OS memory-mapped file slices (near-zero Java heap usage, zero OOM crashes).
 */
sealed class Sf2SampleStore {
    abstract val size: Int
    abstract val isMemoryMapped: Boolean
    abstract fun getSample(index: Int): Short
    open fun rawArray(): ShortArray? = null
    open fun mappedChunkFor(sampleIndex: Int): ShortBuffer? = null
    open fun chunkStartSample(sampleIndex: Int): Int = 0
    open fun chunkEndSample(sampleIndex: Int): Int = size
}

class InMemorySampleStore(val data: ShortArray) : Sf2SampleStore() {
    override val size: Int get() = data.size
    override val isMemoryMapped: Boolean get() = false
    override fun getSample(index: Int): Short = data[index]
    override fun rawArray(): ShortArray = data
}

class MappedSampleStore private constructor(
    private val chunks: Array<ShortBuffer>,
    override val size: Int
) : Sf2SampleStore() {
    override val isMemoryMapped: Boolean get() = true

    override fun getSample(index: Int): Short {
        return if (chunks.size == 1) {
            chunks[0].get(index)
        } else {
            chunks[index ushr CHUNK_SHIFT].get(index and CHUNK_MASK)
        }
    }

    override fun mappedChunkFor(sampleIndex: Int): ShortBuffer? {
        if (chunks.isEmpty() || sampleIndex < 0) return null
        val ci = if (chunks.size == 1) 0 else (sampleIndex ushr CHUNK_SHIFT)
        return if (ci in chunks.indices) chunks[ci] else null
    }

    override fun chunkStartSample(sampleIndex: Int): Int {
        if (chunks.size <= 1) return 0
        return (sampleIndex ushr CHUNK_SHIFT) shl CHUNK_SHIFT
    }

    override fun chunkEndSample(sampleIndex: Int): Int {
        if (chunks.size <= 1) return size
        val start = (sampleIndex ushr CHUNK_SHIFT) shl CHUNK_SHIFT
        return min(size, start + CHUNK_SAMPLES)
    }

    companion object {
        // 64M shorts = 128 MB per mapped slice (handles 500 MB, 1 GB, 2 GB+ files smoothly)
        private const val CHUNK_SHIFT = 26
        private const val CHUNK_SAMPLES = 1 shl CHUNK_SHIFT // 67,108,864 samples = 128 MB
        private const val CHUNK_MASK = CHUNK_SAMPLES - 1

        fun fromFileChannel(
            channel: FileChannel,
            smplOffsetBytes: Long,
            smplSizeBytes: Long
        ): MappedSampleStore {
            val maxReadable = (channel.size() - smplOffsetBytes).coerceAtLeast(0L)
            val usableBytes = min(smplSizeBytes, maxReadable) and -2L // even bytes only (16-bit PCM)
            val totalSamplesLong = (usableBytes / 2L).coerceAtMost(Int.MAX_VALUE.toLong())
            val totalSamples = totalSamplesLong.toInt()
            if (totalSamples <= 0) {
                return MappedSampleStore(emptyArray(), 0)
            }

            val chunkCount = ((totalSamplesLong + CHUNK_SAMPLES - 1L) / CHUNK_SAMPLES).toInt()
            val slices = Array(chunkCount) { i ->
                val startSample = i.toLong() * CHUNK_SAMPLES
                val countSamples = min(CHUNK_SAMPLES.toLong(), totalSamplesLong - startSample)
                val mapOffset = smplOffsetBytes + startSample * 2L
                val mapBytes = countSamples * 2L
                val mapped = channel.map(FileChannel.MapMode.READ_ONLY, mapOffset, mapBytes)
                mapped.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            }
            return MappedSampleStore(slices, totalSamples)
        }
    }
}

data class Sf2PresetInfo(
    val bank: Int,
    val program: Int,
    val name: String,
    val zoneCount: Int
)

data class ResolvedSf2Match(
    val stackIndex: Int,
    val soundFont: Sf2SoundFont,
    val preset: Sf2Preset,
    val isExact: Boolean
)

/**
 * Shared GM / GS / XG bank & preset router used identically by playback, offline export,
 * and Mixer preset labels so displayed presets always match the audio actually played.
 */
object MidiBankRouter {
    fun isDrumBank(channel: Int, bankMsb: Int): Boolean {
        return channel == 9 || bankMsb == 120 || bankMsb == 126 || bankMsb == 127
    }

    fun displayBank(channel: Int, bankMsb: Int, bankLsb: Int): Int {
        if (isDrumBank(channel, bankMsb)) return 128
        if (bankMsb == 0 && bankLsb > 0) return bankLsb
        return bankMsb
    }

    fun candidateBanks(
        channel: Int,
        bankMsb: Int,
        bankLsb: Int,
        explicitBankOverride: Int? = null
    ): List<Int> {
        if (explicitBankOverride != null) {
            return listOf(explicitBankOverride.coerceIn(0, 16383))
        }
        if (isDrumBank(channel, bankMsb)) {
            return listOf(128)
        }
        val list = ArrayList<Int>(4)
        if (bankMsb == 0 && bankLsb == 0) {
            list.add(0)
        } else if (bankLsb == 0) {
            list.add(bankMsb)
        } else if (bankMsb == 0) {
            // XG variation bank convention stored under SF2 bank = LSB
            list.add(bankLsb)
        } else {
            val combined = (bankMsb shl 7) or bankLsb
            list.add(combined)
            if (bankMsb !in list) list.add(bankMsb)
            if (bankLsb !in list) list.add(bankLsb)
        }
        return list
    }

    /**
     * Two-pass priority lookup across the active SF2 stack:
     * Pass 1: exact (candidateBank, program) across #1 -> #2 -> ...
     * Pass 2: fallback (128:0 or any drum kit for drums; 0:program for melodic) across #1 -> #2 -> ...
     * Drums NEVER fall back to melodic bank 0.
     */
    fun resolveAcrossStack(
        soundFonts: List<Sf2SoundFont>,
        channel: Int,
        bankMsb: Int,
        bankLsb: Int,
        program: Int,
        explicitBankOverride: Int? = null
    ): ResolvedSf2Match? {
        if (soundFonts.isEmpty()) return null
        val prog = program.coerceIn(0, 127)
        val candidates = candidateBanks(channel, bankMsb, bankLsb, explicitBankOverride)
        val isDrum = explicitBankOverride == 128 || (explicitBankOverride == null && isDrumBank(channel, bankMsb))

        // Pass 1: exact bank+program match in priority order
        for (bank in candidates) {
            for (i in soundFonts.indices) {
                val sf2 = soundFonts[i]
                if (sf2.presets.isEmpty()) continue
                val exact = sf2.findExactPreset(bank, prog)
                if (exact != null) {
                    return ResolvedSf2Match(i, sf2, exact, isExact = true)
                }
            }
        }

        // Pass 2: bank fallback in priority order (drum -> 128:0/any 128; melodic -> 0:prog)
        val fallbackBank = if (isDrum) 128 else (candidates.firstOrNull() ?: 0)
        for (i in soundFonts.indices) {
            val sf2 = soundFonts[i]
            if (sf2.presets.isEmpty()) continue
            val fb = sf2.findFallbackPreset(fallbackBank, prog)
            if (fb != null) {
                return ResolvedSf2Match(i, sf2, fb, isExact = false)
            }
        }

        return null
    }
}

class Sf2SoundFont(
    val name: String,
    val author: String,
    val sampleStore: Sf2SampleStore,
    val sampleHeaders: List<Sf2SampleHeader>,
    val presets: List<Sf2Preset>,
    val presetInfos: List<Sf2PresetInfo>,
    val totalSizeBytes: Long
) {
    /** Convenience constructor for small in-memory SoundFonts / unit tests. */
    constructor(
        name: String,
        author: String,
        samplePool: ShortArray,
        sampleHeaders: List<Sf2SampleHeader>,
        presets: List<Sf2Preset>,
        presetInfos: List<Sf2PresetInfo>,
        totalSizeBytes: Long
    ) : this(
        name = name,
        author = author,
        sampleStore = InMemorySampleStore(samplePool),
        sampleHeaders = sampleHeaders,
        presets = presets,
        presetInfos = presetInfos,
        totalSizeBytes = totalSizeBytes
    )

    val hasSamples: Boolean get() = sampleStore.size > 0
    val isMemoryMapped: Boolean get() = sampleStore.isMemoryMapped

    /** Live per-SF2 output volume multiplier (0f..2f, default 1f). */
    @Volatile var volume: Float = 1.0f

    /** Live per-SF2 preset remapping rules: sourceKey(bank,prog) -> (targetBank, targetProgram). */
    @Volatile private var presetMappings: Map<Long, Pair<Int, Int>> = emptyMap()

    /** Live disabled banks and individual (bank, program) presets for this SF2. */
    @Volatile private var disabledBanks: Set<Int> = emptySet()
    @Volatile private var disabledPresets: Set<Long> = emptySet()

    private fun presetKey(bank: Int, program: Int): Long {
        return ((bank.toLong() and 0xFFFFL) shl 16) or (program.toLong() and 0xFFFFL)
    }

    fun applyPresetMappings(rules: Map<Pair<Int, Int>, Pair<Int, Int>>) {
        presetMappings = if (rules.isEmpty()) {
            emptyMap()
        } else {
            rules.entries.associate { (src, dst) ->
                presetKey(src.first, src.second) to (dst.first to dst.second)
            }
        }
    }

    fun applyDisabledState(banks: Set<Int>, presets: Set<Pair<Int, Int>>) {
        disabledBanks = banks.toSet()
        disabledPresets = if (presets.isEmpty()) {
            emptySet()
        } else {
            presets.map { (b, p) -> presetKey(b, p) }.toSet()
        }
    }

    fun isBankDisabled(bank: Int): Boolean = bank in disabledBanks

    fun isPresetDisabled(bank: Int, program: Int): Boolean {
        return (bank in disabledBanks) || (presetKey(bank, program) in disabledPresets)
    }

    fun mappedTargetFor(bank: Int, program: Int): Pair<Int, Int>? {
        return presetMappings[presetKey(bank, program)]
    }

    private val presetMap: Map<Long, Sf2Preset> = buildMap {
        for (preset in presets) {
            val key = presetKey(preset.bank, preset.program)
            val existing = this[key]
            if (existing == null || preset.zones.size > existing.zones.size) {
                this[key] = preset
            }
        }
    }

    private val drumPresets: List<Sf2Preset> = presets
        .filter { it.bank == 128 && it.zones.isNotEmpty() }
        .sortedBy { it.program }

    fun findExactPreset(bank: Int, program: Int): Sf2Preset? {
        val key = presetKey(bank, program)
        val mapped = presetMappings[key]
        if (mapped != null && !isPresetDisabled(mapped.first, mapped.second)) {
            val remappedPreset = presetMap[presetKey(mapped.first, mapped.second)]
            if (remappedPreset != null) return remappedPreset
        }
        if (isPresetDisabled(bank, program)) return null
        return presetMap[key]
    }

    fun findFallbackPreset(bank: Int, program: Int): Sf2Preset? {
        return if (bank == 128) {
            // Check explicit mapping on 128:program first, then drum bank 128 fallback only!
            val mapped = presetMappings[presetKey(128, program)] ?: presetMappings[presetKey(128, 0)]
            if (mapped != null && !isPresetDisabled(mapped.first, mapped.second)) {
                val remapped = presetMap[presetKey(mapped.first, mapped.second)]
                if (remapped != null) return remapped
            }
            if (!isPresetDisabled(128, 0)) {
                presetMap[presetKey(128, 0)]?.let { return it }
            }
            if (isBankDisabled(128)) return null
            drumPresets.firstOrNull { !isPresetDisabled(it.bank, it.program) }
        } else {
            if (bank != 0) {
                val mappedZero = presetMappings[presetKey(0, program)]
                if (mappedZero != null && !isPresetDisabled(mappedZero.first, mappedZero.second)) {
                    val remapped = presetMap[presetKey(mappedZero.first, mappedZero.second)]
                    if (remapped != null) return remapped
                }
                if (isPresetDisabled(0, program)) return null
                presetMap[presetKey(0, program)]
            } else null
        }
    }

    fun findPreset(bank: Int, program: Int): Sf2Preset? {
        return findExactPreset(bank, program) ?: findFallbackPreset(bank, program)
    }

    fun resolveZonesForPreset(preset: Sf2Preset, key: Int, velocity: Int): List<Sf2ResolvedZone> {
        val candidates = preset.zonesForKey(key)
        if (candidates.isEmpty()) return emptyList()
        val matched = ArrayList<Sf2ResolvedZone>(min(candidates.size, 8))
        for (zone in candidates) {
            if (velocity in zone.velLow..zone.velHigh && zone.sampleIndex in sampleHeaders.indices) {
                matched.add(zone)
            }
        }
        if (matched.isNotEmpty()) return matched

        // Velocity gap fallback: match key range ignoring velocity so notes aren't silently dropped
        for (zone in candidates) {
            if (zone.sampleIndex in sampleHeaders.indices) {
                matched.add(zone)
            }
        }
        return matched
    }

    fun resolveZones(bank: Int, program: Int, key: Int, velocity: Int): List<Sf2ResolvedZone> {
        val preset = findPreset(bank, program) ?: return emptyList()
        return resolveZonesForPreset(preset, key, velocity)
    }

    /**
     * Touches the opening OS pages (attack transients) of samples referenced by a preset
     * so large memory-mapped 500MB–2GB+ SF2 files play immediately without flash I/O stutters.
     */
    fun prewarmPresetSamples(preset: Sf2Preset, maxSamplesToTouchPerZone: Int = 4096, budgetBytes: Int = 24 * 1024 * 1024): Int {
        if (!isMemoryMapped || !hasSamples) return 0
        val storeSize = sampleStore.size
        val seen = HashSet<Int>()
        var bytesTouched = 0
        var sink = 0
        val stride = 2048 // 1 sample per 4 KB OS page

        for (zone in preset.zones) {
            if (bytesTouched >= budgetBytes) break
            val idx = zone.sampleIndex
            if (idx !in sampleHeaders.indices || !seen.add(idx)) continue
            val hdr = sampleHeaders[idx]
            val start = (hdr.start + zone.startOffset).coerceIn(0, storeSize - 1)
            val end = min((hdr.end + zone.endOffset).coerceIn(start + 1, storeSize), start + maxSamplesToTouchPerZone)
            val buf = sampleStore.mappedChunkFor(start) ?: continue
            val base = sampleStore.chunkStartSample(start)
            val chunkEnd = sampleStore.chunkEndSample(start)
            val localEnd = min(end, chunkEnd) - base
            var pos = start - base
            while (pos < localEnd && bytesTouched < budgetBytes) {
                sink = sink xor buf.get(pos).toInt()
                pos += stride
                bytesTouched += 4096
            }
        }
        if (sink == Int.MIN_VALUE) prewarmSink = sink
        return bytesTouched
    }

    companion object {
        @Volatile private var prewarmSink = 0
    }
}

data class Sf2SampleHeader(
    val name: String,
    val start: Int,
    val end: Int,
    val loopStart: Int,
    val loopEnd: Int,
    val sampleRate: Int,
    val originalPitch: Int,
    val pitchCorrection: Int,
    val sampleType: Int
)

data class Sf2ResolvedZone(
    val sampleIndex: Int,
    val keyLow: Int,
    val keyHigh: Int,
    val velLow: Int,
    val velHigh: Int,
    val startOffset: Int,
    val endOffset: Int,
    val loopStartOffset: Int,
    val loopEndOffset: Int,
    val rootKeyOverride: Int,
    val coarseTune: Int,
    val fineTune: Int,
    val pan: Float,              // -1..+1
    val attenuationDb: Float,    // dB >= 0
    val sampleMode: Int,         // 0=none, 1=continuous loop, 3=sustain loop
    val attackSec: Float,
    val decaySec: Float,
    val sustainLevel: Float,     // 0..1
    val releaseSec: Float,
    val reverbSend: Float,       // 0..1
    val chorusSend: Float        // 0..1
)

data class Sf2Preset(
    val name: String,
    val program: Int,
    val bank: Int,
    val zones: List<Sf2ResolvedZone>
) {
    // O(1) pitch lookup buckets so 1,000+ zone concert piano SF2 presets never bottleneck noteOn
    private val zonesByKey: Array<Array<Sf2ResolvedZone>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val buckets = Array(128) { ArrayList<Sf2ResolvedZone>() }
        for (z in zones) {
            val lo = z.keyLow.coerceIn(0, 127)
            val hi = z.keyHigh.coerceIn(lo, 127)
            for (k in lo..hi) {
                buckets[k].add(z)
            }
        }
        Array(128) { k -> buckets[k].toTypedArray() }
    }

    fun zonesForKey(key: Int): Array<Sf2ResolvedZone> {
        val k = key.coerceIn(0, 127)
        return zonesByKey[k]
    }
}

object Sf2Parser {
    // Only very small SF2s (< 24 MB PCM) are copied into RAM when reading from InputStream.
    // Anything larger streams directly via OS memory-mapped file slices (handles 500MB–2GB+!).
    private const val SMALL_RAM_LIMIT_BYTES = 24L * 1024L * 1024L
    private const val MAX_PDTA_BYTES = 64_000_000
    private const val MAX_INFO_BYTES = 2_000_000

    fun cacheFileForUri(cacheDir: File, uriString: String): File {
        val dir = File(cacheDir, "sf2_mmap_cache").apply { mkdirs() }
        val key = uriString.hashCode().toUInt().toString(16) + "_" + uriString.length
        return File(dir, "sf2_$key.smpl")
    }

    /**
     * Zero-copy loader for any Android File or SAF content:// URI.
     * Supports 500MB, 1GB, 2GB+ SoundFonts using OS memory-mapped FileChannel slices
     * so Java heap stays tiny and playback never OOMs.
     */
    fun parseFromUri(
        context: Context,
        uri: Uri,
        knownSizeBytes: Long = 0L,
        onProgress: ((String) -> Unit)? = null
    ): Sf2SoundFont {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: throw IllegalArgumentException("Invalid file URI"))
            return parseFromFile(file, onProgress)
        }

        // Fast path: direct seekable ParcelFileDescriptor -> zero disk copy, instant mmap!
        val fdAttempt = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val chSize = runCatching { channel.size() }.getOrDefault(0L)
                    if (chSize >= 12L) {
                        onProgress?.invoke("Mapping SoundFont…")
                        parseFromChannel(channel, max(chSize, knownSizeBytes))
                    } else null
                }
            }
        }.getOrNull()

        if (fdAttempt != null && fdAttempt.hasSamples) {
            return fdAttempt
        }

        // Fallback path for non-seekable virtual/cloud SAF providers:
        // Stream smpl chunk directly to an app-private cache file on disk, then mmap it!
        val cacheFile = cacheFileForUri(context.cacheDir, uri.toString())
        return context.contentResolver.openInputStream(uri)?.use { input ->
            parseFromStreamWithDiskCache(
                input = input,
                totalSizeBytes = knownSizeBytes,
                smplCacheFile = cacheFile,
                onProgress = onProgress
            )
        } ?: throw IllegalStateException("Cannot open SoundFont stream")
    }

    fun parseFromFile(
        file: File,
        onProgress: ((String) -> Unit)? = null
    ): Sf2SoundFont {
        onProgress?.invoke("Mapping ${file.name}…")
        return RandomAccessFile(file, "r").use { raf ->
            parseFromChannel(raf.channel, file.length())
        }
    }

    private fun parseFromChannel(
        channel: FileChannel,
        totalSizeBytes: Long
    ): Sf2SoundFont {
        val fileLen = channel.size()
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        readChannelFully(channel, 0L, header)
        header.flip()
        val riff = ByteArray(4).also { header.get(it) }
        require(String(riff, Charsets.US_ASCII) == "RIFF") { "Not a valid SF2 RIFF file" }
        val riffSize = header.int.toLong() and 0xFFFFFFFFL
        val sfbk = ByteArray(4).also { header.get(it) }
        require(String(sfbk, Charsets.US_ASCII) == "sfbk") { "Not a valid SoundFont 2 (sfbk)" }

        val endOfRiff = min(fileLen, max(12L, riffSize + 8L))
        var pos = 12L
        var bankName = "Custom SoundFont"
        var author = ""
        var smplOffset = -1L
        var smplSize = 0L
        var pdtaBytes = ByteArray(0)
        val chunkHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)

        while (pos + 8L <= endOfRiff) {
            chunkHdr.clear()
            if (!tryReadChannelFully(channel, pos, chunkHdr)) break
            chunkHdr.flip()
            val idBytes = ByteArray(4).also { chunkHdr.get(it) }
            val chunkId = String(idBytes, Charsets.US_ASCII)
            val chunkSize = chunkHdr.int.toLong() and 0xFFFFFFFFL
            val paddedSize = chunkSize + (chunkSize and 1L)
            val dataStart = pos + 8L

            if (chunkId == "LIST" && chunkSize >= 4L && dataStart + 4L <= fileLen) {
                val listTypeBuf = ByteBuffer.allocate(4)
                if (!tryReadChannelFully(channel, dataStart, listTypeBuf)) break
                val listType = String(listTypeBuf.array(), Charsets.US_ASCII)
                val innerStart = dataStart + 4L
                val innerEnd = min(fileLen, dataStart + chunkSize)

                when (listType) {
                    "INFO" -> {
                        val readLen = (innerEnd - innerStart).coerceIn(0L, MAX_INFO_BYTES.toLong()).toInt()
                        val infoData = readChannelBytes(channel, innerStart, readLen)
                        val info = parseInfo(infoData)
                        if (info.first.isNotBlank()) bankName = info.first
                        author = info.second
                    }
                    "sdta" -> {
                        var subPos = innerStart
                        while (subPos + 8L <= innerEnd) {
                            chunkHdr.clear()
                            if (!tryReadChannelFully(channel, subPos, chunkHdr)) break
                            chunkHdr.flip()
                            val subIdBytes = ByteArray(4).also { chunkHdr.get(it) }
                            val subId = String(subIdBytes, Charsets.US_ASCII)
                            val subSize = chunkHdr.int.toLong() and 0xFFFFFFFFL
                            val subPad = subSize + (subSize and 1L)
                            val subDataStart = subPos + 8L
                            if (subId == "smpl") {
                                smplOffset = subDataStart
                                smplSize = min(subSize, (fileLen - subDataStart).coerceAtLeast(0L))
                            }
                            if (subPad <= 0L) break
                            subPos += 8L + subPad
                        }
                    }
                    "pdta" -> {
                        val readLen = (innerEnd - innerStart).coerceIn(0L, MAX_PDTA_BYTES.toLong()).toInt()
                        pdtaBytes = readChannelBytes(channel, innerStart, readLen)
                    }
                }
            }
            if (paddedSize <= 0L) break
            pos = dataStart + paddedSize
        }

        val sampleStore = if (smplOffset >= 0L && smplSize >= 2L) {
            MappedSampleStore.fromFileChannel(channel, smplOffset, smplSize)
        } else {
            InMemorySampleStore(ShortArray(0))
        }

        val (sampleHeaders, presets) = parsePdta(pdtaBytes)
        val infos = presets
            .sortedWith(compareBy<Sf2Preset> { it.bank }.thenBy { it.program })
            .map { Sf2PresetInfo(it.bank, it.program, it.name, it.zones.size) }

        return Sf2SoundFont(
            name = bankName,
            author = author,
            sampleStore = sampleStore,
            sampleHeaders = sampleHeaders,
            presets = presets,
            presetInfos = infos,
            totalSizeBytes = max(totalSizeBytes, fileLen)
        )
    }

    private fun parseFromStreamWithDiskCache(
        input: InputStream,
        totalSizeBytes: Long,
        smplCacheFile: File,
        onProgress: ((String) -> Unit)?
    ): Sf2SoundFont {
        val header = ByteArray(12)
        readFully(input, header)
        require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF") { "Not a valid SF2 RIFF file" }
        require(String(header, 8, 4, Charsets.US_ASCII) == "sfbk") { "Not a valid SoundFont 2 (sfbk)" }
        val riffSize = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        var bytesRemaining = (riffSize - 4L).coerceAtLeast(0L)

        var bankName = "Custom SoundFont"
        var author = ""
        var pdtaBytes = ByteArray(0)
        var smplBytesExpected = 0L
        var sampleStore: Sf2SampleStore = InMemorySampleStore(ShortArray(0))

        val chunkHdr = ByteArray(8)
        while (bytesRemaining >= 8L) {
            if (!tryReadFully(input, chunkHdr)) break
            bytesRemaining -= 8L
            val chunkId = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            val paddedSize = chunkSize + (chunkSize and 1L)

            if (chunkId == "LIST" && chunkSize >= 4L) {
                val listTypeBytes = ByteArray(4)
                if (!tryReadFully(input, listTypeBytes)) break
                val listType = String(listTypeBytes, 0, 4, Charsets.US_ASCII)
                val innerSize = chunkSize - 4L
                when (listType) {
                    "INFO" -> {
                        val infoData = readBytesBounded(input, innerSize.coerceAtMost(MAX_INFO_BYTES.toLong()).toInt())
                        if (innerSize > infoData.size) skipFully(input, innerSize - infoData.size)
                        val info = parseInfo(infoData)
                        if (info.first.isNotBlank()) bankName = info.first
                        author = info.second
                    }
                    "sdta" -> {
                        var sdtaRem = innerSize
                        while (sdtaRem >= 8L) {
                            val subHdr = ByteArray(8)
                            if (!tryReadFully(input, subHdr)) break
                            sdtaRem -= 8L
                            val subId = String(subHdr, 0, 4, Charsets.US_ASCII)
                            val subSize = ByteBuffer.wrap(subHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                            val subPad = subSize + (subSize and 1L)
                            if (subId == "smpl") {
                                smplBytesExpected = subSize
                                if (subSize <= SMALL_RAM_LIMIT_BYTES) {
                                    val numSamples = (subSize / 2L).toInt()
                                    sampleStore = InMemorySampleStore(readShortsLE(input, numSamples))
                                    val consumed = numSamples.toLong() * 2L
                                    if (subPad > consumed) skipFully(input, subPad - consumed)
                                } else {
                                    val reusable = smplCacheFile.exists() && smplCacheFile.length() == subSize
                                    if (reusable) {
                                        onProgress?.invoke("Opening cached SoundFont…")
                                        skipFully(input, subPad)
                                    } else {
                                        onProgress?.invoke("Caching ${subSize / (1024L * 1024L)} MB SoundFont…")
                                        streamToFile(input, subSize, smplCacheFile, onProgress)
                                        if (subPad > subSize) skipFully(input, subPad - subSize)
                                    }
                                    sampleStore = RandomAccessFile(smplCacheFile, "r").use { raf ->
                                        MappedSampleStore.fromFileChannel(raf.channel, 0L, smplCacheFile.length())
                                    }
                                }
                            } else {
                                skipFully(input, subPad)
                            }
                            sdtaRem -= subPad
                        }
                    }
                    "pdta" -> {
                        pdtaBytes = readBytesBounded(input, innerSize.coerceAtMost(MAX_PDTA_BYTES.toLong()).toInt())
                        if (innerSize > pdtaBytes.size) skipFully(input, innerSize - pdtaBytes.size)
                    }
                    else -> skipFully(input, innerSize)
                }
                if (paddedSize > chunkSize) skipFully(input, paddedSize - chunkSize)
            } else {
                skipFully(input, paddedSize)
            }
            bytesRemaining -= paddedSize
        }

        val (sampleHeaders, presets) = parsePdta(pdtaBytes)
        val infos = presets
            .sortedWith(compareBy<Sf2Preset> { it.bank }.thenBy { it.program })
            .map { Sf2PresetInfo(it.bank, it.program, it.name, it.zones.size) }

        return Sf2SoundFont(
            name = bankName,
            author = author,
            sampleStore = sampleStore,
            sampleHeaders = sampleHeaders,
            presets = presets,
            presetInfos = infos,
            totalSizeBytes = max(totalSizeBytes, max(riffSize + 8L, smplBytesExpected))
        )
    }

    /** Convenience RAM parser for small SF2 streams / unit tests. */
    fun parse(input: InputStream, totalSizeBytes: Long = 0L): Sf2SoundFont {
        val tempDir = File(System.getProperty("java.io.tmpdir") ?: ".").apply { mkdirs() }
        val tmpCache = File(tempDir, "midicraft_sf2_${System.nanoTime()}.smpl")
        return try {
            parseFromStreamWithDiskCache(input, totalSizeBytes, tmpCache, null)
        } finally {
            // Mapped buffer keeps POSIX inode alive until GC even if file is unlinked
            if (tmpCache.exists()) tmpCache.delete()
        }
    }

    /**
     * Fast metadata scan for SAF URIs and local files.
     * Uses seekable FileChannel to jump directly over 500MB–2GB+ `smpl` chunks in <1 ms.
     */
    fun parseMetadataFromUri(
        context: Context,
        uri: Uri,
        knownSizeBytes: Long = 0L
    ): Triple<String, Int, Int> {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return Triple("", 0, 0))
            return RandomAccessFile(file, "r").use { raf ->
                parseMetadataFromChannel(raf.channel)
            }
        }
        val fdMeta = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    if (channel.size() >= 12L) parseMetadataFromChannel(channel) else null
                }
            }
        }.getOrNull()
        if (fdMeta != null) return fdMeta

        return context.contentResolver.openInputStream(uri)?.use { inp ->
            parseMetadataOnly(inp, knownSizeBytes)
        } ?: Triple("", 0, 0)
    }

    /** Stream-based fallback metadata parser returning (bankName, presetCount, sampleCount). */
    fun parseMetadataOnly(
        input: InputStream,
        @Suppress("UNUSED_PARAMETER") totalSizeBytes: Long = 0L
    ): Triple<String, Int, Int> {
        val header = ByteArray(12)
        readFully(input, header)
        require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF") { "Not a valid SF2 RIFF file" }
        require(String(header, 8, 4, Charsets.US_ASCII) == "sfbk") { "Not a valid SoundFont 2 (sfbk)" }
        val riffSize = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        var bytesRemaining = (riffSize - 4L).coerceAtLeast(0L)

        var bankName = ""
        var presetCount = 0
        var sampleCount = 0
        val chunkHdr = ByteArray(8)

        while (bytesRemaining >= 8L) {
            if (!tryReadFully(input, chunkHdr)) break
            bytesRemaining -= 8L
            val chunkId = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(chunkHdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            val paddedSize = chunkSize + (chunkSize and 1L)

            if (chunkId == "LIST" && chunkSize >= 4L) {
                val listTypeBytes = ByteArray(4)
                if (!tryReadFully(input, listTypeBytes)) break
                val listType = String(listTypeBytes, 0, 4, Charsets.US_ASCII)
                val innerSize = chunkSize - 4L
                when (listType) {
                    "INFO" -> {
                        val infoData = readBytesBounded(input, innerSize.coerceAtMost(MAX_INFO_BYTES.toLong()).toInt())
                        if (innerSize > infoData.size) skipFully(input, innerSize - infoData.size)
                        val info = parseInfo(infoData)
                        if (info.first.isNotBlank()) bankName = info.first
                    }
                    "pdta" -> {
                        val counts = parsePdtaCounts(
                            readBytesBounded(input, innerSize.coerceAtMost(MAX_PDTA_BYTES.toLong()).toInt())
                        )
                        presetCount = counts.first
                        sampleCount = counts.second
                        if (innerSize > MAX_PDTA_BYTES.toLong()) {
                            skipFully(input, innerSize - MAX_PDTA_BYTES.toLong())
                        }
                    }
                    else -> skipFully(input, innerSize)
                }
                if (paddedSize > chunkSize) skipFully(input, paddedSize - chunkSize)
            } else {
                skipFully(input, paddedSize)
            }
            bytesRemaining -= paddedSize
        }
        return Triple(bankName, presetCount, sampleCount)
    }

    private fun parseMetadataFromChannel(channel: FileChannel): Triple<String, Int, Int> {
        val fileLen = channel.size()
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        readChannelFully(channel, 0L, header)
        header.flip()
        val riff = ByteArray(4).also { header.get(it) }
        require(String(riff, Charsets.US_ASCII) == "RIFF") { "Not a valid SF2 RIFF file" }
        val riffSize = header.int.toLong() and 0xFFFFFFFFL
        val sfbk = ByteArray(4).also { header.get(it) }
        require(String(sfbk, Charsets.US_ASCII) == "sfbk") { "Not a valid SoundFont 2 (sfbk)" }

        val endOfRiff = min(fileLen, max(12L, riffSize + 8L))
        var pos = 12L
        var bankName = ""
        var presetCount = 0
        var sampleCount = 0
        val chunkHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)

        while (pos + 8L <= endOfRiff) {
            chunkHdr.clear()
            if (!tryReadChannelFully(channel, pos, chunkHdr)) break
            chunkHdr.flip()
            val idBytes = ByteArray(4).also { chunkHdr.get(it) }
            val chunkId = String(idBytes, Charsets.US_ASCII)
            val chunkSize = chunkHdr.int.toLong() and 0xFFFFFFFFL
            val paddedSize = chunkSize + (chunkSize and 1L)
            val dataStart = pos + 8L

            if (chunkId == "LIST" && chunkSize >= 4L && dataStart + 4L <= fileLen) {
                val listTypeBuf = ByteBuffer.allocate(4)
                if (!tryReadChannelFully(channel, dataStart, listTypeBuf)) break
                val listType = String(listTypeBuf.array(), Charsets.US_ASCII)
                val innerStart = dataStart + 4L
                val innerEnd = min(fileLen, dataStart + chunkSize)

                when (listType) {
                    "INFO" -> {
                        val readLen = (innerEnd - innerStart).coerceIn(0L, MAX_INFO_BYTES.toLong()).toInt()
                        val infoData = readChannelBytes(channel, innerStart, readLen)
                        val info = parseInfo(infoData)
                        if (info.first.isNotBlank()) bankName = info.first
                    }
                    "pdta" -> {
                        val readLen = (innerEnd - innerStart).coerceIn(0L, MAX_PDTA_BYTES.toLong()).toInt()
                        val pdtaData = readChannelBytes(channel, innerStart, readLen)
                        val counts = parsePdtaCounts(pdtaData)
                        presetCount = counts.first
                        sampleCount = counts.second
                    }
                }
            }
            if (paddedSize <= 0L) break
            pos = dataStart + paddedSize
        }
        return Triple(bankName, presetCount, sampleCount)
    }

    private fun parsePdtaCounts(data: ByteArray): Pair<Int, Int> {
        var presetCount = 0
        var sampleCount = 0
        var pos = 0
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        while (pos + 8 <= data.size) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val len = bb.getInt(pos + 4).coerceAtLeast(0)
            pos += 8
            val end = (pos + len).coerceAtMost(data.size)
            val actualLen = end - pos
            when (id) {
                "phdr" -> presetCount = ((actualLen / 38) - 1).coerceAtLeast(0)
                "shdr" -> sampleCount = ((actualLen / 46) - 1).coerceAtLeast(0)
            }
            pos = end + (len and 1)
        }
        return presetCount to sampleCount
    }

    private fun streamToFile(
        input: InputStream,
        bytesToCopy: Long,
        outFile: File,
        onProgress: ((String) -> Unit)?
    ) {
        val buf = ByteArray(1024 * 1024) // 1 MB buffer for fast sequential caching
        var rem = bytesToCopy
        var written = 0L
        var lastPct = -1
        val tmp = File(outFile.parentFile, "${outFile.name}.part")
        FileOutputStream(tmp).use { fos ->
            while (rem > 0L) {
                val want = min(buf.size.toLong(), rem).toInt()
                val read = input.read(buf, 0, want)
                if (read <= 0) break
                fos.write(buf, 0, read)
                rem -= read
                written += read
                if (onProgress != null && bytesToCopy > 0L) {
                    val pct = ((written * 100L) / bytesToCopy).toInt()
                    if (pct >= lastPct + 10) {
                        lastPct = pct
                        onProgress("Caching SoundFont… $pct%")
                    }
                }
            }
        }
        if (outFile.exists()) outFile.delete()
        tmp.renameTo(outFile)
    }

    private fun readChannelFully(channel: FileChannel, offset: Long, buf: ByteBuffer) {
        var pos = offset
        while (buf.hasRemaining()) {
            val n = channel.read(buf, pos)
            if (n <= 0) throw IllegalArgumentException("Unexpected end of SF2 file")
            pos += n
        }
    }

    private fun tryReadChannelFully(channel: FileChannel, offset: Long, buf: ByteBuffer): Boolean {
        var pos = offset
        while (buf.hasRemaining()) {
            val n = channel.read(buf, pos)
            if (n <= 0) return false
            pos += n
        }
        return true
    }

    private fun readChannelBytes(channel: FileChannel, offset: Long, len: Int): ByteArray {
        val out = ByteArray(len.coerceAtLeast(0))
        val bb = ByteBuffer.wrap(out)
        var pos = offset
        while (bb.hasRemaining()) {
            val n = channel.read(bb, pos)
            if (n <= 0) break
            pos += n
        }
        return if (!bb.hasRemaining()) out else out.copyOf(bb.position())
    }

    private fun parseInfo(data: ByteArray): Pair<String, String> {
        var name = ""
        var author = ""
        var pos = 0
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        while (pos + 8 <= data.size) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val len = bb.getInt(pos + 4)
            pos += 8
            val end = (pos + len).coerceAtMost(data.size)
            val text = readNullTerminated(data, pos, end - pos)
            when (id) {
                "INAM" -> name = text
                "IENG" -> author = text
            }
            pos = end + (len and 1)
        }
        return name to author
    }

    private fun parsePdta(data: ByteArray): Pair<List<Sf2SampleHeader>, List<Sf2Preset>> {
        if (data.isEmpty()) return emptyList<Sf2SampleHeader>() to emptyList()
        val chunks = HashMap<String, ByteArray>()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 8 <= data.size) {
            val id = String(data, pos, 4, Charsets.US_ASCII)
            val len = bb.getInt(pos + 4)
            pos += 8
            val end = (pos + len).coerceAtMost(data.size)
            chunks[id] = data.copyOfRange(pos, end)
            pos = end + (len and 1)
        }

        val shdr = parseShdr(chunks["shdr"] ?: ByteArray(0))
        val igen = parseGenerators(chunks["igen"] ?: ByteArray(0))
        val ibag = parseBags(chunks["ibag"] ?: ByteArray(0))
        val inst = parseInst(chunks["inst"] ?: ByteArray(0))
        val pgen = parseGenerators(chunks["pgen"] ?: ByteArray(0))
        val pbag = parseBags(chunks["pbag"] ?: ByteArray(0))
        val phdr = parsePhdr(chunks["phdr"] ?: ByteArray(0))

        // Build Instrument zones
        val instZones = Array(inst.size) { mutableListOf<RawZone>() }
        for (i in 0 until (inst.size - 1)) {
            val bagStart = inst[i].bagNdx
            val bagEnd = inst[i + 1].bagNdx.coerceAtMost(ibag.size)
            var globalGen = GenAccumulator()
            for (b in bagStart until bagEnd) {
                val gStart = ibag[b]
                val gEnd = if (b + 1 < ibag.size) ibag[b + 1] else igen.size
                val acc = if (b == bagStart) GenAccumulator() else globalGen.copy()
                var hasSampleId = false
                for (g in gStart until gEnd.coerceAtMost(igen.size)) {
                    val gen = igen[g]
                    acc.apply(gen.op, gen.amount)
                    if (gen.op == GEN_SAMPLE_ID) {
                        hasSampleId = true
                        break // SF2 spec: sampleID terminates the instrument zone
                    }
                }
                if (b == bagStart && !hasSampleId) {
                    globalGen = acc
                } else if (hasSampleId) {
                    instZones[i].add(RawZone(acc))
                }
            }
        }

        // Build Presets resolving instrument zones
        val presets = mutableListOf<Sf2Preset>()
        for (p in 0 until (phdr.size - 1)) {
            val hdr = phdr[p]
            val bagStart = hdr.bagNdx
            val bagEnd = phdr[p + 1].bagNdx.coerceAtMost(pbag.size)
            var globalPGen = GenAccumulator()
            val resolved = mutableListOf<Sf2ResolvedZone>()

            for (b in bagStart until bagEnd) {
                val gStart = pbag[b]
                val gEnd = if (b + 1 < pbag.size) pbag[b + 1] else pgen.size
                val pAcc = if (b == bagStart) GenAccumulator() else globalPGen.copy()
                var hasInstId = false
                var instIndex = -1
                for (g in gStart until gEnd.coerceAtMost(pgen.size)) {
                    val gen = pgen[g]
                    if (gen.op == GEN_INSTRUMENT) {
                        hasInstId = true
                        instIndex = gen.amount and 0xFFFF
                        break // SF2 spec: instrument terminates the preset zone
                    } else {
                        pAcc.applyPresetOffset(gen.op, gen.amount)
                    }
                }
                if (b == bagStart && !hasInstId) {
                    globalPGen = pAcc
                } else if (hasInstId && instIndex in 0 until (inst.size - 1)) {
                    for (iz in instZones[instIndex]) {
                        val merged = iz.acc.combineWithPreset(pAcc)
                        val kLow = max(merged.keyLow, pAcc.keyLow)
                        val kHigh = min(merged.keyHigh, pAcc.keyHigh)
                        val vLow = max(merged.velLow, pAcc.velLow)
                        val vHigh = min(merged.velHigh, pAcc.velHigh)
                        if (kLow <= kHigh && vLow <= vHigh && merged.sampleId in shdr.indices) {
                            resolved.add(
                                Sf2ResolvedZone(
                                    sampleIndex = merged.sampleId,
                                    keyLow = kLow,
                                    keyHigh = kHigh,
                                    velLow = vLow,
                                    velHigh = vHigh,
                                    startOffset = merged.startOffset,
                                    endOffset = merged.endOffset,
                                    loopStartOffset = merged.loopStartOffset,
                                    loopEndOffset = merged.loopEndOffset,
                                    rootKeyOverride = merged.overridingRootKey,
                                    coarseTune = merged.coarseTune,
                                    fineTune = merged.fineTune,
                                    pan = (merged.pan / 500f).coerceIn(-1f, 1f),
                                    attenuationDb = (merged.initialAttenuation / 10f).coerceIn(0f, 100f),
                                    sampleMode = merged.sampleModes,
                                    attackSec = timecentsToSec(merged.attackVolEnv).coerceIn(0.002f, 8f),
                                    decaySec = timecentsToSec(merged.decayVolEnv).coerceIn(0.005f, 10f),
                                    sustainLevel = (10f.pow(-(merged.sustainVolEnv / 200f))).coerceIn(0f, 1f),
                                    releaseSec = timecentsToSec(merged.releaseVolEnv).coerceIn(0.01f, 10f),
                                    reverbSend = (merged.reverbSend / 1000f).coerceIn(0f, 1f),
                                    chorusSend = (merged.chorusSend / 1000f).coerceIn(0f, 1f)
                                )
                            )
                        }
                    }
                }
            }
            if (resolved.isNotEmpty()) {
                presets.add(Sf2Preset(hdr.name, hdr.program, hdr.bank, resolved))
            }
        }
        return shdr to presets
    }

    private fun timecentsToSec(tc: Int): Float {
        if (tc <= -12000) return 0.001f
        return 2.0.pow(tc / 1200.0).toFloat()
    }

    private fun parsePhdr(data: ByteArray): List<RawPhdr> {
        val list = mutableListOf<RawPhdr>()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 38 <= data.size) {
            val name = readNullTerminated(data, pos, 20)
            val preset = bb.getShort(pos + 20).toInt() and 0xFFFF
            val bank = bb.getShort(pos + 22).toInt() and 0xFFFF
            val bagNdx = bb.getShort(pos + 24).toInt() and 0xFFFF
            list.add(RawPhdr(name, preset, bank, bagNdx))
            pos += 38
        }
        return list
    }

    private fun parseInst(data: ByteArray): List<RawInst> {
        val list = mutableListOf<RawInst>()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 22 <= data.size) {
            val name = readNullTerminated(data, pos, 20)
            val bagNdx = bb.getShort(pos + 20).toInt() and 0xFFFF
            list.add(RawInst(name, bagNdx))
            pos += 22
        }
        return list
    }

    private fun parseBags(data: ByteArray): IntArray {
        val count = data.size / 4
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return IntArray(count) { i -> bb.getShort(i * 4).toInt() and 0xFFFF }
    }

    private fun parseGenerators(data: ByteArray): List<RawGen> {
        val count = data.size / 4
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return List(count) { i ->
            val op = bb.getShort(i * 4).toInt() and 0xFFFF
            val amount = bb.getShort(i * 4 + 2).toInt()
            RawGen(op, amount)
        }
    }

    private fun parseShdr(data: ByteArray): List<Sf2SampleHeader> {
        val list = mutableListOf<Sf2SampleHeader>()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 46 <= data.size) {
            val name = readNullTerminated(data, pos, 20)
            val start = (bb.getInt(pos + 20).toLong() and 0xFFFFFFFFL).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val end = (bb.getInt(pos + 24).toLong() and 0xFFFFFFFFL).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val loopStart = (bb.getInt(pos + 28).toLong() and 0xFFFFFFFFL).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val loopEnd = (bb.getInt(pos + 32).toLong() and 0xFFFFFFFFL).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val rate = bb.getInt(pos + 36).coerceIn(4000, 192000)
            val rawPitch = data[pos + 40].toInt() and 0xFF
            val pitch = if (rawPitch in 0..127) rawPitch else 60
            val corr = data[pos + 41].toInt() // signed cents
            val type = bb.getShort(pos + 44).toInt() and 0xFFFF
            if (name != "EOS") {
                list.add(Sf2SampleHeader(name, start, end, loopStart, loopEnd, rate, pitch, corr, type))
            }
            pos += 46
        }
        return list
    }

    private fun readNullTerminated(bytes: ByteArray, offset: Int, maxLen: Int): String {
        var end = offset
        val limit = (offset + maxLen).coerceAtMost(bytes.size)
        while (end < limit && bytes[end].toInt() != 0) end++
        return String(bytes, offset, end - offset, Charsets.ISO_8859_1).trim()
    }

    private fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n <= 0) throw IllegalArgumentException("Unexpected end of SF2 stream")
            off += n
        }
    }

    private fun tryReadFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    private fun readBytesBounded(input: InputStream, len: Int): ByteArray {
        val out = ByteArray(len.coerceAtLeast(0))
        var off = 0
        while (off < out.size) {
            val n = input.read(out, off, out.size - off)
            if (n <= 0) break
            off += n
        }
        return if (off == out.size) out else out.copyOf(off)
    }

    private fun readShortsLE(input: InputStream, count: Int): ShortArray {
        val out = ShortArray(count)
        val byteChunk = ByteArray(65536)
        var outIdx = 0
        while (outIdx < count) {
            val wantBytes = min(byteChunk.size, (count - outIdx) * 2)
            val read = input.read(byteChunk, 0, wantBytes)
            if (read <= 0) break
            val fullSamples = read / 2
            var bi = 0
            for (i in 0 until fullSamples) {
                val lo = byteChunk[bi++].toInt() and 0xFF
                val hi = byteChunk[bi++].toInt()
                out[outIdx++] = ((hi shl 8) or lo).toShort()
            }
            if ((read and 1) == 1) {
                val next = input.read()
                if (next >= 0 && outIdx < count) {
                    val lo = byteChunk[read - 1].toInt() and 0xFF
                    out[outIdx++] = ((next shl 8) or lo).toShort()
                }
            }
        }
        return out
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var rem = bytes
        val dump = ByteArray(65536)
        while (rem > 0L) {
            val skipped = input.skip(rem)
            if (skipped > 0L) {
                rem -= skipped
            } else {
                val n = input.read(dump, 0, min(dump.size.toLong(), rem).toInt())
                if (n <= 0) break
                rem -= n
            }
        }
    }

    private data class RawPhdr(val name: String, val program: Int, val bank: Int, val bagNdx: Int)
    private data class RawInst(val name: String, val bagNdx: Int)
    private data class RawGen(val op: Int, val amount: Int)
    private data class RawZone(val acc: GenAccumulator)

    private data class GenAccumulator(
        var startOffset: Int = 0,
        var endOffset: Int = 0,
        var loopStartOffset: Int = 0,
        var loopEndOffset: Int = 0,
        var startAddrsCoarse: Int = 0,
        var endAddrsCoarse: Int = 0,
        var loopStartCoarse: Int = 0,
        var loopEndCoarse: Int = 0,
        var keyLow: Int = 0,
        var keyHigh: Int = 127,
        var velLow: Int = 0,
        var velHigh: Int = 127,
        var overridingRootKey: Int = -1,
        var coarseTune: Int = 0,
        var fineTune: Int = 0,
        var pan: Int = 0,
        var initialAttenuation: Int = 0,
        var sampleModes: Int = 0,
        var sampleId: Int = -1,
        var attackVolEnv: Int = -12000,
        var decayVolEnv: Int = -12000,
        var sustainVolEnv: Int = 0,
        var releaseVolEnv: Int = -7000,
        var reverbSend: Int = 0,
        var chorusSend: Int = 0
    ) {
        fun apply(op: Int, rawAmount: Int) {
            val uAmount = rawAmount and 0xFFFF
            when (op) {
                0 -> startOffset += rawAmount
                1 -> endOffset += rawAmount
                2 -> loopStartOffset += rawAmount
                3 -> loopEndOffset += rawAmount
                4 -> startAddrsCoarse += rawAmount * 32768
                12 -> endAddrsCoarse += rawAmount * 32768
                15 -> chorusSend = rawAmount
                16 -> reverbSend = rawAmount
                17 -> pan = rawAmount
                34 -> attackVolEnv = rawAmount
                36 -> decayVolEnv = rawAmount
                37 -> sustainVolEnv = rawAmount
                38 -> releaseVolEnv = rawAmount
                43 -> {
                    keyLow = uAmount and 0xFF
                    keyHigh = (uAmount ushr 8) and 0xFF
                }
                44 -> {
                    velLow = uAmount and 0xFF
                    velHigh = (uAmount ushr 8) and 0xFF
                }
                45 -> loopStartCoarse += rawAmount * 32768
                48 -> initialAttenuation = rawAmount
                50 -> loopEndCoarse += rawAmount * 32768
                51 -> coarseTune = rawAmount
                52 -> fineTune = rawAmount
                53 -> sampleId = uAmount
                54 -> sampleModes = uAmount and 0x03
                58 -> overridingRootKey = if (rawAmount in 0..127) rawAmount else -1
            }
        }

        fun applyPresetOffset(op: Int, rawAmount: Int) {
            val uAmount = rawAmount and 0xFFFF
            when (op) {
                15 -> chorusSend += rawAmount
                16 -> reverbSend += rawAmount
                17 -> pan += rawAmount
                34 -> attackVolEnv += rawAmount
                36 -> decayVolEnv += rawAmount
                37 -> sustainVolEnv += rawAmount
                38 -> releaseVolEnv += rawAmount
                43 -> {
                    keyLow = uAmount and 0xFF
                    keyHigh = (uAmount ushr 8) and 0xFF
                }
                44 -> {
                    velLow = uAmount and 0xFF
                    velHigh = (uAmount ushr 8) and 0xFF
                }
                48 -> initialAttenuation += rawAmount
                51 -> coarseTune += rawAmount
                52 -> fineTune += rawAmount
            }
        }

        fun combineWithPreset(p: GenAccumulator): GenAccumulator {
            return copy(
                startOffset = startOffset + startAddrsCoarse,
                endOffset = endOffset + endAddrsCoarse,
                loopStartOffset = loopStartOffset + loopStartCoarse,
                loopEndOffset = loopEndOffset + loopEndCoarse,
                coarseTune = coarseTune + p.coarseTune,
                fineTune = fineTune + p.fineTune,
                pan = pan + p.pan,
                initialAttenuation = initialAttenuation + p.initialAttenuation,
                attackVolEnv = attackVolEnv + if (p.attackVolEnv != -12000) p.attackVolEnv else 0,
                decayVolEnv = decayVolEnv + if (p.decayVolEnv != -12000) p.decayVolEnv else 0,
                sustainVolEnv = sustainVolEnv + p.sustainVolEnv,
                releaseVolEnv = releaseVolEnv + if (p.releaseVolEnv != -7000) p.releaseVolEnv else 0,
                reverbSend = reverbSend + p.reverbSend,
                chorusSend = chorusSend + p.chorusSend
            )
        }
    }

    private const val GEN_INSTRUMENT = 41
    private const val GEN_SAMPLE_ID = 53
}

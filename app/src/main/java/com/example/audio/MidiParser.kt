package com.example.audio

import kotlin.math.max
import kotlin.math.min

object MidiParser {

    fun parse(bytes: ByteArray, uri: String, title: String): MidiSong {
        require(bytes.size >= 14) { "Invalid MIDI file: too small" }
        val headerTag = readAscii(bytes, 0, 4)
        require(headerTag == "MThd") { "Invalid MIDI header: expected MThd" }

        val headerLen = readInt32BE(bytes, 4)
        val format = readUInt16BE(bytes, 8)
        val trackCount = readUInt16BE(bytes, 10)
        val division = readUInt16BE(bytes, 12)
        val ticksPerQuarter = if ((division and 0x8000) == 0 && division > 0) division else 480

        var pos = 8 + headerLen
        val rawEvents = mutableListOf<RawEvent>()
        val rawMarkers = mutableListOf<RawMarker>()
        val rawLyrics = mutableListOf<RawLyric>()
        val rawKarTexts = mutableListOf<RawLyric>()
        val channelPrograms = IntArray(16) { 0 }
        val channelProgramSeen = BooleanArray(16) { false }
        val channelNames = arrayOfNulls<String>(16)
        val channelNoteCounts = IntArray(16)
        var timeSigNum = 4
        var timeSigDen = 4
        var maxTick = 0L

        var parsedTracks = 0
        while (parsedTracks < trackCount && pos + 8 <= bytes.size) {
            val tag = readAscii(bytes, pos, 4)
            val chunkLen = readInt32BE(bytes, pos + 4)
            val chunkStart = pos + 8
            val chunkEnd = (chunkStart + chunkLen).coerceAtMost(bytes.size)
            pos = chunkEnd
            if (tag != "MTrk") continue
            parsedTracks++

            var cursor = chunkStart
            var tick = 0L
            var runningStatus = 0
            var currentTrackName: String? = null
            var lastChannelInTrack = -1

            while (cursor < chunkEnd) {
                val (delta, nextCursor) = readVlq(bytes, cursor, chunkEnd)
                cursor = nextCursor
                tick += delta
                if (tick > maxTick) maxTick = tick
                if (cursor >= chunkEnd) break

                val peek = bytes[cursor].toInt() and 0xFF
                val status: Int
                if (peek >= 0x80) {
                    status = peek
                    cursor++
                    if (status < 0xF0) {
                        runningStatus = status
                    }
                } else {
                    if (runningStatus == 0) break
                    status = runningStatus
                }

                when {
                    status == 0xFF -> {
                        if (cursor >= chunkEnd) break
                        val metaType = bytes[cursor++].toInt() and 0xFF
                        val (rawLen, afterLen) = readVlq(bytes, cursor, chunkEnd)
                        val len = rawLen.toInt().coerceIn(0, chunkEnd - afterLen)
                        cursor = afterLen
                        val metaEnd = (cursor + len).coerceAtMost(chunkEnd)
                        when (metaType) {
                            0x51 -> { // Tempo
                                if (metaEnd - cursor >= 3) {
                                    val usPerQuarter = ((bytes[cursor].toInt() and 0xFF) shl 16) or
                                        ((bytes[cursor + 1].toInt() and 0xFF) shl 8) or
                                        (bytes[cursor + 2].toInt() and 0xFF)
                                    if (usPerQuarter > 0) {
                                        val bpm = 60_000_000.0 / usPerQuarter.toDouble()
                                        rawEvents.add(
                                            RawEvent(tick, 0, MidiEventType.TEMPO, 0, 0, 0, bpm.coerceIn(20.0, 320.0))
                                        )
                                    }
                                }
                            }
                            0x58 -> { // Time signature
                                if (metaEnd - cursor >= 2) {
                                    timeSigNum = (bytes[cursor].toInt() and 0xFF).coerceIn(1, 16)
                                    val denomPow = bytes[cursor + 1].toInt() and 0xFF
                                    timeSigDen = (1 shl denomPow.coerceIn(0, 5))
                                }
                            }
                            0x03 -> { // Track Name
                                val text = String(bytes, cursor, metaEnd - cursor, Charsets.UTF_8).trim()
                                if (text.isNotEmpty()) {
                                    currentTrackName = text
                                    if (lastChannelInTrack in 0..15 && channelNames[lastChannelInTrack] == null) {
                                        channelNames[lastChannelInTrack] = text
                                    }
                                }
                            }
                            0x05 -> { // Standard MIDI Lyric event
                                val text = decodeMidiText(bytes, cursor, metaEnd - cursor)
                                if (text.isNotEmpty()) {
                                    rawLyrics.add(RawLyric(tick, text))
                                }
                            }
                            0x01, 0x06, 0x07 -> { // Text, Marker, Cue Point
                                val rawText = decodeMidiText(bytes, cursor, metaEnd - cursor)
                                val trimmed = rawText.trim()
                                if (trimmed.isNotEmpty()) {
                                    val isReff = isReffLabel(trimmed)
                                    val isSec = isSectionLabel(trimmed)
                                    if (trimmed.length <= 48 && (metaType != 0x01 || isReff || isSec)) {
                                        rawMarkers.add(RawMarker(tick, trimmed, isReff))
                                    }
                                    // Soft Karaoke (.kar) fallback stores lyrics in 0x01 text events
                                    if (metaType == 0x01 && !trimmed.startsWith("@") && !isReff && !isSec) {
                                        rawKarTexts.add(RawLyric(tick, rawText))
                                    }
                                }
                            }
                            0x2F -> { // End of Track
                                cursor = metaEnd
                                break
                            }
                        }
                        cursor = metaEnd
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        val (rawLen, afterLen) = readVlq(bytes, cursor, chunkEnd)
                        val len = rawLen.toInt().coerceIn(0, chunkEnd - afterLen)
                        cursor = (afterLen + len).coerceAtMost(chunkEnd)
                    }
                    status >= 0xF0 -> {
                        // System common/realtime - skip safely
                        val skip = when (status) {
                            0xF1, 0xF3 -> 1
                            0xF2 -> 2
                            else -> 0
                        }
                        cursor = (cursor + skip).coerceAtMost(chunkEnd)
                    }
                    else -> {
                        val msgType = status and 0xF0
                        val channel = status and 0x0F
                        lastChannelInTrack = channel
                        if (currentTrackName != null && channelNames[channel] == null) {
                            channelNames[channel] = currentTrackName
                        }
                        when (msgType) {
                            0x80 -> { // Note Off
                                if (cursor + 2 > chunkEnd) break
                                val note = bytes[cursor++].toInt() and 0x7F
                                val vel = bytes[cursor++].toInt() and 0x7F
                                rawEvents.add(RawEvent(tick, 3, MidiEventType.NOTE_OFF, channel, note, vel))
                            }
                            0x90 -> { // Note On
                                if (cursor + 2 > chunkEnd) break
                                val note = bytes[cursor++].toInt() and 0x7F
                                val vel = bytes[cursor++].toInt() and 0x7F
                                if (vel == 0) {
                                    rawEvents.add(RawEvent(tick, 3, MidiEventType.NOTE_OFF, channel, note, 0))
                                } else {
                                    channelNoteCounts[channel]++
                                    rawEvents.add(RawEvent(tick, 4, MidiEventType.NOTE_ON, channel, note, vel))
                                }
                            }
                            0xA0 -> { // Poly Aftertouch
                                cursor = (cursor + 2).coerceAtMost(chunkEnd)
                            }
                            0xB0 -> { // Control Change (priority 1 so CC0/CC32 run BEFORE Program Change)
                                if (cursor + 2 > chunkEnd) break
                                val cc = bytes[cursor++].toInt() and 0x7F
                                val value = bytes[cursor++].toInt() and 0x7F
                                rawEvents.add(RawEvent(tick, 1, MidiEventType.CONTROL_CHANGE, channel, cc, value))
                            }
                            0xC0 -> { // Program Change
                                if (cursor + 1 > chunkEnd) break
                                val program = bytes[cursor++].toInt() and 0x7F
                                if (!channelProgramSeen[channel]) {
                                    channelPrograms[channel] = program
                                    channelProgramSeen[channel] = true
                                }
                                rawEvents.add(RawEvent(tick, 2, MidiEventType.PROGRAM_CHANGE, channel, program, 0))
                            }
                            0xD0 -> { // Channel Aftertouch
                                cursor = (cursor + 1).coerceAtMost(chunkEnd)
                            }
                            0xE0 -> { // Pitch Bend
                                if (cursor + 2 > chunkEnd) break
                                val lsb = bytes[cursor++].toInt() and 0x7F
                                val msb = bytes[cursor++].toInt() and 0x7F
                                rawEvents.add(RawEvent(tick, 2, MidiEventType.PITCH_BEND, channel, lsb, msb))
                            }
                        }
                    }
                }
            }
        }

        // Stable sort by tick then priority (tempo -> cc/program -> note_off -> note_on)
        rawEvents.sortWith(compareBy<RawEvent> { it.tick }.thenBy { it.priority })

        // Build tempo map & convert ticks -> seconds
        var currentBpm = 120.0
        var lastTick = 0L
        var currentSec = 0.0
        var firstBpmSet = false
        var baseBpm = 120.0
        val events = ArrayList<MidiEvent>(rawEvents.size)

        val tempoPoints = mutableListOf(TempoPoint(0L, 0.0, 120.0))

        for (raw in rawEvents) {
            val deltaTicks = raw.tick - lastTick
            if (deltaTicks > 0) {
                currentSec += (deltaTicks.toDouble() / ticksPerQuarter.toDouble()) * (60.0 / currentBpm)
                lastTick = raw.tick
            }
            if (raw.type == MidiEventType.TEMPO) {
                currentBpm = raw.tempoBpm
                if (!firstBpmSet) {
                    baseBpm = currentBpm
                    firstBpmSet = true
                }
                tempoPoints.add(TempoPoint(raw.tick, currentSec, currentBpm))
            }
            events.add(
                MidiEvent(
                    tick = raw.tick,
                    timeSec = currentSec,
                    type = raw.type,
                    channel = raw.channel,
                    data1 = raw.data1,
                    data2 = raw.data2,
                    tempoBpm = currentBpm
                )
            )
        }

        val totalSec = if (maxTick > lastTick) {
            currentSec + ((maxTick - lastTick).toDouble() / ticksPerQuarter.toDouble()) * (60.0 / currentBpm)
        } else {
            currentSec
        }

        // Match Note On/Off pairs for piano roll
        val activeMap = Array(16) { Array(128) { ArrayDeque<Pair<Double, Int>>() } }
        val notes = ArrayList<MidiNote>()
        var nextNoteId = 1
        for (ev in events) {
            when (ev.type) {
                MidiEventType.NOTE_ON -> {
                    activeMap[ev.channel][ev.data1].addLast(ev.timeSec to ev.data2)
                }
                MidiEventType.NOTE_OFF -> {
                    val queue = activeMap[ev.channel][ev.data1]
                    if (queue.isNotEmpty()) {
                        val (startSec, vel) = queue.removeFirst()
                        val endSec = max(startSec + 0.04, ev.timeSec)
                        notes.add(MidiNote(nextNoteId++, ev.channel, ev.data1, vel, startSec, endSec))
                    }
                }
                else -> {}
            }
        }
        // Close any dangling notes
        for (ch in 0 until 16) {
            for (p in 0 until 128) {
                val queue = activeMap[ch][p]
                while (queue.isNotEmpty()) {
                    val (startSec, vel) = queue.removeFirst()
                    notes.add(MidiNote(nextNoteId++, ch, p, vel, startSec, max(startSec + 0.25, totalSec)))
                }
            }
        }
        notes.sortBy { it.startSec }

        // Convert markers using tempo map
        val markers = rawMarkers
            .sortedBy { it.tick }
            .map { rm ->
                val sec = tickToSec(rm.tick, ticksPerQuarter, tempoPoints)
                MidiMarker(rm.label, sec, rm.isReff)
            }
            .distinctBy { "${it.label}:${(it.timeSec * 10).toInt()}" }

        val suggestedReff = markers.firstOrNull { it.isReff }?.timeSec
            ?: estimateChorusStart(notes, totalSec)

        // Build synchronized karaoke lyric lines (prefer 0x05 Lyric events; fall back to .kar 0x01 text)
        val chosenRawLyrics = when {
            rawLyrics.isNotEmpty() -> rawLyrics
            rawKarTexts.size >= 2 -> rawKarTexts
            else -> emptyList()
        }
        val lyricLines = buildLyricLines(chosenRawLyrics, ticksPerQuarter, tempoPoints, totalSec)

        // Extract accurate initial Bank Select MSB/LSB + Program at first PC or Note On per channel
        val curBankMsb = IntArray(16)
        val curBankLsb = IntArray(16)
        val initBankMsb = IntArray(16)
        val initBankLsb = IntArray(16)
        val initProg = IntArray(16) { channelPrograms[it] }
        val initLocked = BooleanArray(16)
        for (ev in events) {
            val ch = ev.channel
            if (ch !in 0..15 || initLocked[ch]) continue
            when (ev.type) {
                MidiEventType.CONTROL_CHANGE -> {
                    when (ev.data1) {
                        0 -> curBankMsb[ch] = ev.data2.coerceIn(0, 127)
                        32 -> curBankLsb[ch] = ev.data2.coerceIn(0, 127)
                    }
                }
                MidiEventType.PROGRAM_CHANGE -> {
                    initBankMsb[ch] = curBankMsb[ch]
                    initBankLsb[ch] = curBankLsb[ch]
                    initProg[ch] = ev.data1.coerceIn(0, 127)
                    initLocked[ch] = true
                }
                MidiEventType.NOTE_ON -> {
                    initBankMsb[ch] = curBankMsb[ch]
                    initBankLsb[ch] = curBankLsb[ch]
                    initLocked[ch] = true
                }
                else -> {}
            }
        }

        val channels = (0 until 16).map { ch ->
            val msb = initBankMsb[ch]
            val lsb = initBankLsb[ch]
            val isDrum = MidiBankRouter.isDrumBank(ch, msb)
            val resolvedBank = MidiBankRouter.displayBank(ch, msb, lsb)
            val prog = initProg[ch]
            val name = channelNames[ch]?.takeIf { it.isNotBlank() }
                ?: GeneralMidiNames.programName(prog, isDrum)
            MidiChannelInfo(
                channel = ch,
                initialProgram = prog,
                noteCount = channelNoteCounts[ch],
                isDrum = isDrum,
                name = name,
                initialBank = resolvedBank,
                initialBankMsb = msb,
                initialBankLsb = lsb
            )
        }

        val durationFinal = max(totalSec, notes.maxOfOrNull { it.endSec } ?: 0.0)

        return MidiSong(
            uri = uri,
            title = title,
            format = format,
            ticksPerQuarter = ticksPerQuarter,
            durationSec = max(durationFinal, 0.5),
            baseBpm = baseBpm,
            timeSignatureNum = timeSigNum,
            timeSignatureDen = timeSigDen,
            trackCount = parsedTracks,
            events = events,
            notes = notes,
            markers = markers,
            channels = channels,
            suggestedReffSec = suggestedReff.coerceIn(0.0, max(durationFinal - 1.0, 0.0)),
            lyrics = lyricLines
        )
    }

    private fun buildLyricLines(
        rawList: List<RawLyric>,
        tpq: Int,
        tempoPoints: List<TempoPoint>,
        totalSec: Double
    ): List<MidiLyricLine> {
        if (rawList.isEmpty()) return emptyList()
        val sorted = rawList.sortedBy { it.tick }
        val lines = mutableListOf<MidiLyricLine>()
        var currentTokens = mutableListOf<MidiLyricToken>()
        var currentCharLen = 0
        var lastTokenSec = -1.0

        fun flushLine(nextStartSec: Double?) {
            if (currentTokens.isEmpty()) return
            val firstSec = currentTokens.first().timeSec
            val lastSec = currentTokens.last().timeSec
            val endSec = nextStartSec?.coerceAtLeast(lastSec + 0.15)
                ?: max(lastSec + 3.0, totalSec)
            // Trim trailing spaces on last token for clean centering
            val cleaned = currentTokens.toMutableList()
            val lastIdx = cleaned.lastIndex
            cleaned[lastIdx] = cleaned[lastIdx].copy(text = cleaned[lastIdx].text.trimEnd())
            if (cleaned.any { it.text.isNotBlank() }) {
                lines.add(MidiLyricLine(startSec = firstSec, endSec = endSec, tokens = cleaned))
            }
            currentTokens = mutableListOf()
            currentCharLen = 0
        }

        for (rl in sorted) {
            val sec = tickToSec(rl.tick, tpq, tempoPoints)
            var raw = rl.text
            // Strip control bytes except CR/LF
            raw = raw.replace("\r\n", "\n").replace("\r", "\n")

            val segments = raw.split('\n')
            for ((segIdx, segRaw) in segments.withIndex()) {
                var text = segRaw
                var forceNewLine = segIdx > 0

                // KAR convention: '/' = new line, '\' = new paragraph/line
                while (text.startsWith("/") || text.startsWith("\\")) {
                    forceNewLine = true
                    text = text.substring(1)
                }
                if (text.endsWith("/") || text.endsWith("\\")) {
                    text = text.trimEnd('/', '\\')
                }

                val longPause = lastTokenSec >= 0.0 && (sec - lastTokenSec) > 3.5
                val tooLong = currentCharLen > 42 && (text.startsWith(" ") || currentTokens.lastOrNull()?.text?.endsWith(" ") == true)
                if ((forceNewLine || longPause || tooLong) && currentTokens.isNotEmpty()) {
                    flushLine(sec)
                }

                val cleanedText = text.replace('\t', ' ')
                if (cleanedText.isNotEmpty()) {
                    val tokenText = if (currentTokens.isEmpty()) cleanedText.trimStart() else cleanedText
                    if (tokenText.isNotEmpty()) {
                        currentTokens.add(
                            MidiLyricToken(
                                text = tokenText,
                                timeSec = sec,
                                startsNewLine = currentTokens.isEmpty()
                            )
                        )
                        currentCharLen += tokenText.length
                        lastTokenSec = sec
                    }
                }
            }
        }
        flushLine(null)
        return lines
    }

    private fun decodeMidiText(bytes: ByteArray, offset: Int, len: Int): String {
        if (len <= 0) return ""
        val utf8 = String(bytes, offset, len, Charsets.UTF_8)
        // If UTF-8 produced replacement chars (common in older Latin-1/Windows-1252 .kar files), fall back to ISO-8859-1
        return if ('\uFFFD' in utf8) {
            String(bytes, offset, len, Charsets.ISO_8859_1)
        } else {
            utf8
        }
    }

    private fun estimateChorusStart(notes: List<MidiNote>, durationSec: Double): Double {
        if (notes.isEmpty() || durationSec < 12.0) return durationSec * 0.30
        val startSearch = durationSec * 0.22
        val endSearch = durationSec * 0.65
        val window = 4.0
        var bestSec = durationSec * 0.33
        var bestScore = -1
        var t = startSearch
        while (t < endSearch) {
            val count = notes.count { it.startSec >= t && it.startSec < t + window }
            if (count > bestScore) {
                bestScore = count
                bestSec = t
            }
            t += 2.0
        }
        return bestSec
    }

    private fun isReffLabel(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("reff") || lower.contains("chorus") || lower.contains("refrain") || lower.contains("drop")
    }

    private fun isSectionLabel(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("intro") || lower.contains("verse") || lower.contains("bridge") ||
            lower.contains("outro") || lower.contains("solo") || lower.contains("interlude")
    }

    private fun tickToSec(tick: Long, tpq: Int, points: List<TempoPoint>): Double {
        var chosen = points.first()
        for (pt in points) {
            if (pt.tick <= tick) chosen = pt else break
        }
        return chosen.sec + ((tick - chosen.tick).toDouble() / tpq.toDouble()) * (60.0 / chosen.bpm)
    }

    private fun readVlq(bytes: ByteArray, start: Int, limit: Int): Pair<Long, Int> {
        var value = 0L
        var i = start
        var count = 0
        while (i < limit && count < 4) {
            val b = bytes[i++].toInt() and 0xFF
            value = (value shl 7) or (b and 0x7F).toLong()
            count++
            if ((b and 0x80) == 0) break
        }
        return value to i
    }

    private fun readAscii(bytes: ByteArray, offset: Int, len: Int): String {
        val safeLen = min(len, bytes.size - offset).coerceAtLeast(0)
        return String(bytes, offset, safeLen, Charsets.US_ASCII)
    }

    private fun readUInt16BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun readInt32BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private data class RawEvent(
        val tick: Long,
        val priority: Int,
        val type: MidiEventType,
        val channel: Int,
        val data1: Int,
        val data2: Int,
        val tempoBpm: Double = 120.0
    )

    private data class RawMarker(
        val tick: Long,
        val label: String,
        val isReff: Boolean
    )

    private data class RawLyric(
        val tick: Long,
        val text: String
    )

    private data class TempoPoint(
        val tick: Long,
        val sec: Double,
        val bpm: Double
    )
}

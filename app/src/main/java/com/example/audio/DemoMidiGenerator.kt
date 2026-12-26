package com.example.audio

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Generates authentic multi-track Standard MIDI Files (.mid) on first launch
 * so MidiCraft immediately plays rich grooves with piano roll, mixer stems, and Reff markers.
 */
object DemoMidiGenerator {
    private const val TPQ = 480

    fun ensureDemoFiles(filesDir: File): List<Pair<String, File>> {
        val demoDir = File(filesDir, "demos").apply { mkdirs() }
        val specs = listOf(
            "Midnight_Studio_Groove.mid" to buildMidnightGroove(),
            "Velvet_Jazz_Lounge.mid" to buildVelvetJazz(),
            "Nusantara_Pop_Anthem.mid" to buildNusantaraPop()
        )
        return specs.map { (name, bytes) ->
            val file = File(demoDir, name)
            if (!file.exists() || file.length() == 0L) {
                file.writeBytes(bytes)
            }
            name.removeSuffix(".mid").replace("_", " ") to file
        }
    }

    private fun buildMidnightGroove(): ByteArray {
        val bpm = 114
        val meta = TrackBuilder("Tempo & Markers")
            .tempo(0, bpm)
            .timeSig(0, 4, 4)
            .marker(0, "Intro")
            .marker(TPQ * 16L, "Verse")
            .marker(TPQ * 32L, "Reff")
            .marker(TPQ * 64L, "Outro")

        val piano = TrackBuilder("Rhodes Chords").program(0, 0, 4) // Electric Piano 1
        val bass = TrackBuilder("Finger Bass").program(0, 1, 33)  // Electric Bass Finger
        val lead = TrackBuilder("Cyan Synth Lead").program(0, 2, 81) // Saw Lead
        val pad = TrackBuilder("Warm Studio Pad").program(0, 3, 89)  // Warm Pad
        val drums = TrackBuilder("Studio Kit")

        // Progression: Am7 - Fmaj7 - Cmaj7 - G6 (4 bars per cycle, 20 bars total)
        val chords = listOf(
            intArrayOf(57, 60, 64, 67), // Am7
            intArrayOf(53, 57, 60, 64), // Fmaj7
            intArrayOf(48, 52, 55, 59), // Cmaj7
            intArrayOf(55, 59, 62, 64)  // G6
        )
        val bassRoots = intArrayOf(33, 41, 36, 43)

        val reffMelody = listOf(
            76, 76, 79, 81, 79, 76, 72, 74,
            76, 76, 79, 84, 81, 79, 76, 74
        )

        for (bar in 0 until 20) {
            val chord = chords[bar % 4]
            val root = bassRoots[bar % 4]
            val barTick = bar * 4L * TPQ
            val isReff = bar in 8..15
            val isVerse = bar in 4..7

            // Pad sustains every bar
            for (n in chord) {
                pad.note(barTick, 3, n, if (isReff) 64 else 48, TPQ * 4L - 40)
            }

            // Rhodes rhythmic comping
            for (n in chord) {
                piano.note(barTick, 0, n, if (isReff) 86 else 72, (TPQ * 1.2).toLong())
                piano.note(barTick + (TPQ * 1.5).toLong(), 0, n, 66, (TPQ * 0.9).toLong())
                piano.note(barTick + TPQ * 3L, 0, n, 76, (TPQ * 0.85).toLong())
            }

            // Bass groove
            if (bar >= 2) {
                bass.note(barTick, 1, root, 102, (TPQ * 1.25).toLong())
                bass.note(barTick + (TPQ * 1.5).toLong(), 1, root + 7, 86, (TPQ * 0.45).toLong())
                bass.note(barTick + TPQ * 2L, 1, root, 96, (TPQ * 0.8).toLong())
                bass.note(barTick + TPQ * 3L, 1, root + 12, 82, (TPQ * 0.45).toLong())
                bass.note(barTick + (TPQ * 3.5).toLong(), 1, root + 7, 80, (TPQ * 0.45).toLong())
            }

            // Melody during Verse & Reff
            if (isVerse) {
                val base = if (bar % 2 == 0) 72 else 74
                lead.note(barTick, 2, base, 84, TPQ.toLong() - 30)
                lead.note(barTick + TPQ, 2, base + 4, 90, TPQ.toLong() - 30)
                lead.note(barTick + TPQ * 2L, 2, base + 7, 94, (TPQ * 1.5).toLong())
            } else if (isReff) {
                val idxBase = (bar % 4) * 4
                for (beat in 0 until 4) {
                    val pitch = reffMelody[(idxBase + beat) % reffMelody.size]
                    lead.note(barTick + beat * TPQ, 2, pitch, 108, (TPQ * 0.75).toLong())
                    if (beat == 1 || beat == 3) {
                        lead.note(barTick + beat * TPQ + TPQ / 2, 2, pitch - 2, 92, (TPQ * 0.42).toLong())
                    }
                }
            }

            // Studio Drum Kit (Ch 9)
            for (step in 0 until 8) {
                val t = barTick + step * (TPQ / 2L)
                // Hi-hat
                drums.note(t, 9, if (step == 6 && isReff) 46 else 42, if (step % 2 == 0) 80 else 58, 120)
                // Kick
                if (step == 0 || step == 3 || (isReff && step == 4) || (isReff && step == 6)) {
                    drums.note(t, 9, 36, if (step == 0) 116 else 98, 180)
                }
                // Snare
                if (step == 2 || step == 6) {
                    drums.note(t, 9, 38, if (isReff) 110 else 94, 180)
                }
            }
            if (bar == 8 || bar == 12 || bar == 16) {
                drums.note(barTick, 9, 49, 110, 400) // Crash on Reff hit
            }
        }

        return encodeSmf(listOf(meta, piano, bass, lead, pad, drums))
    }

    private fun buildVelvetJazz(): ByteArray {
        val bpm = 92
        val meta = TrackBuilder("Tempo & Markers")
            .tempo(0, bpm)
            .timeSig(0, 4, 4)
            .marker(0, "Intro")
            .marker(TPQ * 16L, "Reff")
            .marker(TPQ * 48L, "Outro")

        val keys = TrackBuilder("Grand Piano").program(0, 0, 0)
        val bass = TrackBuilder("Upright Bass").program(0, 1, 32)
        val sax = TrackBuilder("Alto Sax").program(0, 2, 65)
        val vib = TrackBuilder("Vibraphone").program(0, 3, 11)
        val drums = TrackBuilder("Brush Kit")

        // ii-V-I-VI in C major: Dm9 - G13 - Cmaj9 - A7alt
        val chords = listOf(
            intArrayOf(62, 65, 69, 72, 76),
            intArrayOf(55, 59, 65, 69, 74),
            intArrayOf(60, 64, 67, 71, 74),
            intArrayOf(57, 61, 64, 67, 72)
        )
        val walking = listOf(
            intArrayOf(38, 41, 43, 45),
            intArrayOf(43, 45, 47, 48),
            intArrayOf(36, 40, 43, 45),
            intArrayOf(45, 44, 43, 41)
        )

        for (bar in 0 until 16) {
            val chord = chords[bar % 4]
            val walk = walking[bar % 4]
            val barTick = bar * 4L * TPQ
            val isReff = bar in 4..11

            // Lush piano voicing
            for (n in chord) {
                keys.note(barTick, 0, n, 70, (TPQ * 2.2).toLong())
                keys.note(barTick + (TPQ * 2.66).toLong(), 0, n, 60, (TPQ * 1.1).toLong())
            }
            // Vibraphone shimmer
            vib.note(barTick + TPQ, 3, chord.last(), 64, TPQ * 2L)
            vib.note(barTick + TPQ * 3L, 3, chord[2], 58, TPQ.toLong())

            // Walking bass
            for (b in 0 until 4) {
                bass.note(barTick + b * TPQ, 1, walk[b], 92, (TPQ * 0.85).toLong())
            }

            // Alto sax solo melody in Reff
            if (isReff) {
                val melody = listOf(76, 74, 72, 69, 71, 74, 79, 76)
                val p1 = melody[(bar * 2) % melody.size]
                val p2 = melody[(bar * 2 + 1) % melody.size]
                sax.note(barTick + TPQ / 2, 2, p1, 96, (TPQ * 1.3).toLong())
                sax.note(barTick + TPQ * 2L, 2, p2, 102, (TPQ * 1.5).toLong())
            }

            // Swing ride pattern
            for (b in 0 until 4) {
                val t = barTick + b * TPQ
                drums.note(t, 9, 51, 72, 120)
                if (b % 2 == 1) {
                    drums.note(t + (TPQ * 2) / 3, 9, 51, 56, 100)
                    drums.note(t, 9, 44, 62, 100)
                }
                if (b == 0) drums.note(t, 9, 36, 72, 150)
            }
        }
        return encodeSmf(listOf(meta, keys, bass, sax, vib, drums))
    }

    private fun buildNusantaraPop(): ByteArray {
        val bpm = 128
        val meta = TrackBuilder("Tempo & Markers")
            .tempo(0, bpm)
            .timeSig(0, 4, 4)
            .marker(0, "Intro")
            .marker(TPQ * 16L, "Verse")
            .marker(TPQ * 32L, "Reff")

        val guitar = TrackBuilder("Steel Acoustic").program(0, 0, 25)
        val bass = TrackBuilder("Pick Bass").program(0, 1, 34)
        val brass = TrackBuilder("Pop Brass").program(0, 2, 61)
        val strings = TrackBuilder("Strings Ensemble").program(0, 3, 48)
        val flute = TrackBuilder("Suling / Flute").program(0, 4, 73)
        val drums = TrackBuilder("Pop Kit")

        // G - D - Em - C
        val chords = listOf(
            intArrayOf(55, 59, 62, 67),
            intArrayOf(50, 54, 57, 62),
            intArrayOf(52, 55, 59, 64),
            intArrayOf(48, 52, 55, 60)
        )
        val roots = intArrayOf(43, 38, 40, 36)

        for (bar in 0 until 16) {
            val chord = chords[bar % 4]
            val root = roots[bar % 4]
            val barTick = bar * 4L * TPQ
            val isReff = bar >= 8

            // Acoustic arpeggio strums
            for (i in 0 until 8) {
                val n = chord[i % chord.size]
                guitar.note(barTick + i * (TPQ / 2L), 0, n, 82, 220)
            }
            // Driving bass
            for (b in 0 until 4) {
                bass.note(barTick + b * TPQ, 1, root, if (b == 0) 104 else 90, 360)
                if (isReff) {
                    bass.note(barTick + b * TPQ + TPQ / 2, 1, root, 76, 200)
                }
            }
            // Strings lift in Reff
            if (isReff) {
                for (n in chord) {
                    strings.note(barTick, 3, n + 12, 68, TPQ * 4L - 40)
                }
                // Brass stabs
                brass.note(barTick, 2, chord[0] + 12, 92, 260)
                brass.note(barTick, 2, chord[1] + 12, 92, 260)
                brass.note(barTick + TPQ * 2L + TPQ / 2, 2, chord[2] + 12, 96, 260)
            }
            // Catchy flute melody
            val motif = if (isReff) intArrayOf(79, 81, 83, 79, 78, 76, 74, 79) else intArrayOf(74, 76, 79, 74)
            for (m in motif.indices) {
                val stepLen = (TPQ * 4L) / motif.size
                flute.note(barTick + m * stepLen, 4, motif[m], if (isReff) 106 else 88, (stepLen * 0.85).toLong())
            }
            // Pop drum beat
            for (step in 0 until 8) {
                val t = barTick + step * (TPQ / 2L)
                drums.note(t, 9, if (step == 7 && isReff) 46 else 42, if (step % 2 == 0) 78 else 56, 110)
                if (step == 0 || step == 4 || (isReff && step == 5)) drums.note(t, 9, 36, 114, 180)
                if (step == 2 || step == 6) drums.note(t, 9, 38, 108, 180)
            }
            if (bar == 8) drums.note(barTick, 9, 49, 112, 420)
        }
        return encodeSmf(listOf(meta, guitar, bass, brass, strings, flute, drums))
    }

    private fun encodeSmf(tracks: List<TrackBuilder>): ByteArray {
        val out = ByteArrayOutputStream()
        // MThd header
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        writeInt32(out, 6)
        writeInt16(out, 1) // Format 1
        writeInt16(out, tracks.size)
        writeInt16(out, TPQ)

        for (tb in tracks) {
            val data = tb.build()
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            writeInt32(out, data.size)
            out.write(data)
        }
        return out.toByteArray()
    }

    private class TrackBuilder(private val trackName: String) {
        private data class Ev(val tick: Long, val order: Int, val bytes: ByteArray)
        private val events = mutableListOf<Ev>()

        init {
            val nameBytes = trackName.toByteArray(Charsets.UTF_8)
            val arr = ByteArray(3 + nameBytes.size)
            arr[0] = 0xFF.toByte()
            arr[1] = 0x03
            arr[2] = nameBytes.size.toByte()
            System.arraycopy(nameBytes, 0, arr, 3, nameBytes.size)
            events.add(Ev(0L, 0, arr))
        }

        fun tempo(tick: Long, bpm: Int): TrackBuilder {
            val us = 60_000_000 / bpm
            events.add(
                Ev(tick, 0, byteArrayOf(0xFF.toByte(), 0x51, 0x03, ((us shr 16) and 0xFF).toByte(), ((us shr 8) and 0xFF).toByte(), (us and 0xFF).toByte()))
            )
            return this
        }

        fun timeSig(tick: Long, num: Int, den: Int): TrackBuilder {
            val denPow = when (den) { 2 -> 1; 4 -> 2; 8 -> 3; else -> 2 }
            events.add(
                Ev(tick, 0, byteArrayOf(0xFF.toByte(), 0x58, 0x04, num.toByte(), denPow.toByte(), 24, 8))
            )
            return this
        }

        fun marker(tick: Long, text: String): TrackBuilder {
            val b = text.toByteArray(Charsets.UTF_8)
            val arr = ByteArray(3 + b.size)
            arr[0] = 0xFF.toByte(); arr[1] = 0x06; arr[2] = b.size.toByte()
            System.arraycopy(b, 0, arr, 3, b.size)
            events.add(Ev(tick, 1, arr))
            return this
        }

        fun program(tick: Long, channel: Int, prog: Int): TrackBuilder {
            events.add(Ev(tick, 1, byteArrayOf((0xC0 or (channel and 0x0F)).toByte(), (prog and 0x7F).toByte())))
            return this
        }

        fun note(tick: Long, channel: Int, pitch: Int, velocity: Int, duration: Long) {
            val ch = channel and 0x0F
            val p = pitch.coerceIn(0, 127)
            val v = velocity.coerceIn(1, 127)
            events.add(Ev(tick, 3, byteArrayOf((0x90 or ch).toByte(), p.toByte(), v.toByte())))
            events.add(Ev(tick + duration.coerceAtLeast(30), 2, byteArrayOf((0x80 or ch).toByte(), p.toByte(), 0)))
        }

        fun build(): ByteArray {
            val sorted = events.sortedWith(compareBy<Ev> { it.tick }.thenBy { it.order })
            val out = ByteArrayOutputStream()
            var lastTick = 0L
            for (ev in sorted) {
                writeVlq(out, (ev.tick - lastTick).coerceAtLeast(0L))
                lastTick = ev.tick
                out.write(ev.bytes)
            }
            writeVlq(out, 0L)
            out.write(byteArrayOf(0xFF.toByte(), 0x2F, 0x00))
            return out.toByteArray()
        }
    }

    private fun writeVlq(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = IntArray(4)
        var idx = 0
        buf[idx++] = (v and 0x7F).toInt()
        v = v ushr 7
        while (v > 0) {
            buf[idx++] = ((v and 0x7F).toInt() or 0x80)
            v = v ushr 7
        }
        for (i in idx - 1 downTo 0) out.write(buf[i])
    }

    private fun writeInt32(out: ByteArrayOutputStream, v: Int) {
        out.write((v shr 24) and 0xFF)
        out.write((v shr 16) and 0xFF)
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeInt16(out: ByteArrayOutputStream, v: Int) {
        out.write((v shr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}

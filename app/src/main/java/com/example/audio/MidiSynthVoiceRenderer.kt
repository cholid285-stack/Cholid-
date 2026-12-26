package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared polyphonic MIDI voice engine used by both real-time AudioTrack playback
 * and faster-than-real-time offline audio export (M4A/MP3/WAV).
 */
class MidiSynthVoiceRenderer(
    private val sampleRate: Int,
    maxPolyphony: Int = 64
) {
    @Volatile var maxVoices: Int = maxPolyphony.coerceIn(16, 128)
    @Volatile var soundFonts: List<Sf2SoundFont> = emptyList()
    @Volatile var transposeSemitones: Int = 0

    // Channel state (16 MIDI channels)
    val channelVolume = FloatArray(16) { 0.85f }        // User mixer fader 0..1.25f
    val channelPan = FloatArray(16) { 0.0f }            // User mixer pan -1..+1
    val channelMuted = BooleanArray(16) { false }
    val channelSolo = BooleanArray(16) { false }
    val channelProgram = IntArray(16) { 0 }
    val channelBank = IntArray(16) { i -> if (i == 9) 128 else 0 }
    val channelBankMsb = IntArray(16) { 0 }
    val channelBankLsb = IntArray(16) { 0 }
    val channelPresetLocked = BooleanArray(16) { false }
    val channelCc7Vol = FloatArray(16) { 100f / 127f }
    val channelCc11Expr = FloatArray(16) { 1f }
    val channelCc10Pan = FloatArray(16) { 0f }
    val channelPitchBend = FloatArray(16) { 0f }        // -2..+2 semitones
    val channelSustain = BooleanArray(16) { false }
    val channelPeak = FloatArray(16) { 0f }

    private val voices = Array(128) { Voice() }
    private var voiceAgeCounter = 0L
    private var maxActiveVoiceIdx = -1

    // Independent per-channel EQ + Reverb + Chorus (lazily allocated only when enabled)
    private val channelFxSettings = Array(16) { ChannelFxSettings() }
    private val channelDspChains = arrayOfNulls<StudioDspChain>(16)
    @Volatile private var hasAnyChannelFx = false
    private var chScratchL = FloatArray(0)
    private var chScratchR = FloatArray(0)

    fun setChannelFx(channel: Int, settings: ChannelFxSettings) {
        val ch = channel.coerceIn(0, 15)
        channelFxSettings[ch] = settings
        if (settings.hasActiveProcessing) {
            val dsp = channelDspChains[ch] ?: StudioDspChain(sampleRate).also {
                it.masterGain = 1f
                it.limiterEnabled = false
                channelDspChains[ch] = it
            }
            dsp.updateEq(settings.eq)
            dsp.updateReverb(settings.reverb)
            dsp.updateChorus(settings.chorus)
        } else {
            channelDspChains[ch]?.let {
                it.updateEq(settings.eq)
                it.updateReverb(settings.reverb)
                it.updateChorus(settings.chorus)
                it.reset()
            }
        }
        var any = false
        for (i in 0 until 16) {
            if (channelFxSettings[i].hasActiveProcessing) {
                any = true
                break
            }
        }
        hasAnyChannelFx = any
    }

    fun getChannelFx(channel: Int): ChannelFxSettings = channelFxSettings[channel.coerceIn(0, 15)]

    fun resetChannelDsp() {
        for (ch in 0 until 16) {
            channelDspChains[ch]?.reset()
        }
    }

    fun resetChannelControllers(keepMixerSettings: Boolean = true) {
        for (ch in 0 until 16) {
            channelCc7Vol[ch] = 100f / 127f
            channelCc11Expr[ch] = 1f
            channelCc10Pan[ch] = 0f
            channelPitchBend[ch] = 0f
            channelSustain[ch] = false
            channelPeak[ch] = 0f
            if (!channelPresetLocked[ch]) {
                channelBankMsb[ch] = 0
                channelBankLsb[ch] = 0
                channelBank[ch] = if (ch == 9) 128 else 0
            }
            if (!keepMixerSettings) {
                channelVolume[ch] = 0.85f
                channelPan[ch] = 0f
                channelMuted[ch] = false
                channelSolo[ch] = false
                channelPresetLocked[ch] = false
                channelBankMsb[ch] = 0
                channelBankLsb[ch] = 0
                channelBank[ch] = if (ch == 9) 128 else 0
            }
        }
        allNotesOffImmediate()
    }

    fun applyInitialChannelInfo(info: MidiChannelInfo) {
        val ch = info.channel.coerceIn(0, 15)
        if (!channelPresetLocked[ch]) {
            channelBankMsb[ch] = info.initialBankMsb.coerceIn(0, 127)
            channelBankLsb[ch] = info.initialBankLsb.coerceIn(0, 127)
            channelBank[ch] = info.initialBank
            channelProgram[ch] = info.initialProgram.coerceIn(0, 127)
        }
    }

    fun setChannelPresetOverride(channel: Int, bank: Int, program: Int, locked: Boolean) {
        val ch = channel.coerceIn(0, 15)
        channelBank[ch] = bank.coerceIn(0, 16383)
        if (bank == 128) {
            channelBankMsb[ch] = 127
            channelBankLsb[ch] = 0
        } else {
            channelBankMsb[ch] = bank.coerceIn(0, 127)
            channelBankLsb[ch] = 0
        }
        channelProgram[ch] = program.coerceIn(0, 127)
        channelPresetLocked[ch] = locked
    }

    fun allNotesOffImmediate() {
        for (v in voices) v.active = false
        maxActiveVoiceIdx = -1
        channelPeak.fill(0f)
        resetChannelDsp()
    }

    fun releaseAllNotes() {
        for (v in voices) {
            if (v.active && !v.releasing) {
                v.releasing = true
                v.sustained = false
            }
        }
    }

    fun applyMidiEvent(ev: MidiEvent) {
        val ch = ev.channel.coerceIn(0, 15)
        when (ev.type) {
            MidiEventType.NOTE_ON -> noteOn(ch, ev.data1, ev.data2)
            MidiEventType.NOTE_OFF -> noteOff(ch, ev.data1)
            MidiEventType.PROGRAM_CHANGE -> {
                if (!channelPresetLocked[ch]) {
                    channelProgram[ch] = ev.data1.coerceIn(0, 127)
                }
            }
            MidiEventType.CONTROL_CHANGE -> {
                when (ev.data1) {
                    0 -> if (!channelPresetLocked[ch]) {
                        channelBankMsb[ch] = ev.data2.coerceIn(0, 127)
                        channelBank[ch] = MidiBankRouter.displayBank(ch, channelBankMsb[ch], channelBankLsb[ch])
                    }
                    32 -> if (!channelPresetLocked[ch]) {
                        channelBankLsb[ch] = ev.data2.coerceIn(0, 127)
                        channelBank[ch] = MidiBankRouter.displayBank(ch, channelBankMsb[ch], channelBankLsb[ch])
                    }
                    7 -> channelCc7Vol[ch] = (ev.data2 / 127f).coerceIn(0f, 1f)
                    10 -> channelCc10Pan[ch] = ((ev.data2 - 64) / 64f).coerceIn(-1f, 1f)
                    11 -> channelCc11Expr[ch] = (ev.data2 / 127f).coerceIn(0f, 1f)
                    64 -> {
                        val down = ev.data2 >= 64
                        channelSustain[ch] = down
                        if (!down) {
                            for (v in voices) {
                                if (v.active && v.channel == ch && v.sustained) {
                                    v.sustained = false
                                    v.releasing = true
                                }
                            }
                        }
                    }
                    121 -> {
                        channelPitchBend[ch] = 0f
                        channelCc11Expr[ch] = 1f
                        channelSustain[ch] = false
                        for (v in voices) {
                            if (v.active && v.channel == ch && v.sustained) {
                                v.sustained = false
                                v.releasing = true
                            }
                        }
                    }
                    120, 123 -> {
                        for (v in voices) {
                            if (v.active && v.channel == ch) {
                                if (ev.data1 == 120) v.active = false else v.releasing = true
                            }
                        }
                    }
                }
            }
            MidiEventType.PITCH_BEND -> {
                val bend14 = ((ev.data2 and 0x7F) shl 7) or (ev.data1 and 0x7F)
                channelPitchBend[ch] = ((bend14 - 8192) / 8192f) * 2f
            }
            MidiEventType.TEMPO -> {}
        }
    }

    fun noteOn(
        channel: Int,
        pitch: Int,
        velocity: Int,
        auditionBypassTranspose: Boolean = false,
        bankOverride: Int? = null,
        programOverride: Int? = null
    ) {
        if (velocity <= 0) {
            noteOff(channel, pitch)
            return
        }
        val ch = channel.coerceIn(0, 15)
        val explicitBank = bankOverride ?: if (channelPresetLocked[ch]) channelBank[ch] else null
        val isDrum = explicitBank == 128 ||
            (explicitBank == null && MidiBankRouter.isDrumBank(ch, channelBankMsb[ch]))
        val effectivePitch = if (isDrum || auditionBypassTranspose) {
            pitch.coerceIn(0, 127)
        } else {
            (pitch + transposeSemitones).coerceIn(12, 115)
        }
        val velNorm = (velocity / 127f).coerceIn(0.08f, 1f)
        val stack = soundFonts
        val prog = programOverride ?: channelProgram[ch]

        // Two-pass priority stack: exact (bank, program) across #1->#2->..., then safe fallback across #1->#2->...
        val match = MidiBankRouter.resolveAcrossStack(
            soundFonts = stack,
            channel = ch,
            bankMsb = channelBankMsb[ch],
            bankLsb = channelBankLsb[ch],
            program = prog,
            explicitBankOverride = explicitBank
        )
        if (match != null && match.soundFont.hasSamples) {
            val sf2 = match.soundFont
            val keyZones = match.preset.zonesForKey(effectivePitch)
            if (keyZones.isNotEmpty()) {
                val headers = sf2.sampleHeaders
                val headerCount = headers.size
                val store = sf2.sampleStore
                val storeSize = store.size
                var hasVelMatch = false
                for (i in keyZones.indices) {
                    val z = keyZones[i]
                    if (velocity in z.velLow..z.velHigh && z.sampleIndex in 0 until headerCount) {
                        hasVelMatch = true
                        break
                    }
                }
                var triggered = false
                for (i in keyZones.indices) {
                    val z = keyZones[i]
                    if (z.sampleIndex !in 0 until headerCount) continue
                    if (hasVelMatch && velocity !in z.velLow..z.velHigh) continue
                    val hdr = headers[z.sampleIndex]
                    val start = (hdr.start + z.startOffset).coerceIn(0, storeSize - 1)
                    val end = (hdr.end + z.endOffset).coerceIn(start + 1, storeSize)
                    val loopStart = (hdr.loopStart + z.loopStartOffset).coerceIn(start, end)
                    val loopEnd = (hdr.loopEnd + z.loopEndOffset).coerceIn(loopStart, end)
                    val rootKey = if (z.rootKeyOverride in 0..127) z.rootKeyOverride else hdr.originalPitch
                    val semitoneDiff = (effectivePitch - rootKey) + z.coarseTune +
                        (z.fineTune + hdr.pitchCorrection) / 100.0
                    val ratio = (hdr.sampleRate.toDouble() / sampleRate.toDouble()) * 2.0.pow(semitoneDiff / 12.0)

                    val v = allocateVoice()
                    v.resetSf2(
                        age = ++voiceAgeCounter,
                        channel = ch,
                        pitch = pitch,
                        effectivePitch = effectivePitch,
                        isDrum = isDrum,
                        velocity = velNorm,
                        ownerSf2 = sf2,
                        sampleStore = store,
                        start = start,
                        end = end,
                        loopStart = loopStart,
                        loopEnd = loopEnd,
                        hasLoop = (z.sampleMode == 1 || z.sampleMode == 3) && (loopEnd - loopStart > 16),
                        basePhaseInc = ratio.coerceIn(0.02, 16.0),
                        zonePan = z.pan,
                        attenLinear = 10f.pow(-z.attenuationDb / 20f).coerceIn(0.02f, 1.4f),
                        attackSec = z.attackSec,
                        decaySec = z.decaySec,
                        sustainLevel = z.sustainLevel,
                        releaseSec = if (isDrum) max(z.releaseSec, 0.25f) else z.releaseSec,
                        sampleRate = sampleRate
                    )
                    triggered = true
                }
                if (triggered) return
            }
        }

        // Built-in musical multi-instrument synthesizer fallback
        val v = allocateVoice()
        v.resetSynth(
            age = ++voiceAgeCounter,
            channel = ch,
            pitch = pitch,
            effectivePitch = effectivePitch,
            program = prog,
            isDrum = isDrum,
            velocity = velNorm,
            sampleRate = sampleRate
        )
    }

    fun noteOff(channel: Int, pitch: Int) {
        val ch = channel.coerceIn(0, 15)
        if (ch == 9) return // Standard drums play naturally to decay
        val sustain = channelSustain[ch]
        for (v in voices) {
            if (v.active && v.channel == ch && !v.isDrum && v.pitch == pitch && !v.releasing) {
                if (sustain) {
                    v.sustained = true
                } else {
                    v.releasing = true
                }
            }
        }
    }

    private fun allocateVoice(): Voice {
        val limit = maxVoices.coerceIn(16, voices.size)
        var bestIdx = 0
        var bestScore = Long.MAX_VALUE
        for (i in 0 until limit) {
            val v = voices[i]
            if (!v.active) {
                if (i > maxActiveVoiceIdx) maxActiveVoiceIdx = i
                return v
            }
            // Prefer stealing releasing and quieter voices first, then oldest voices
            val score = (if (v.releasing) v.age - 1_000_000_000L else v.age) +
                (if (v.releasing && v.env < 0.15f) -500_000_000L else 0L)
            if (score < bestScore) {
                bestScore = score
                bestIdx = i
            }
        }
        if (bestIdx > maxActiveVoiceIdx) maxActiveVoiceIdx = bestIdx
        return voices[bestIdx]
    }

    fun renderBlock(
        left: FloatArray,
        right: FloatArray,
        frames: Int,
        applyMixerMuteSoloPanVol: Boolean = true
    ) {
        left.fill(0f, 0, frames)
        right.fill(0f, 0, frames)

        var anySolo = false
        if (applyMixerMuteSoloPanVol) {
            for (ch in 0 until 16) {
                if (channelSolo[ch]) {
                    anySolo = true
                    break
                }
            }
        }

        // Decay VU meter peaks smoothly
        val peakDecay = 0.86f
        for (ch in 0 until 16) {
            channelPeak[ch] *= peakDecay
        }

        val limit = min(maxVoices.coerceIn(16, voices.size), maxActiveVoiceIdx + 1)
        val masterScale = 0.42f // Fuller studio body; protected by auto-leveler & soft limiter
        val processPerChFx = hasAnyChannelFx

        if (limit <= 0) return

        if (!processPerChFx) {
            // Fast zero-overhead path when no per-channel EQ/FX is active
            var highestStillActive = -1
            for (vi in 0 until limit) {
                val v = voices[vi]
                if (!v.active) continue
                val ch = v.channel
                val isAudible = if (!applyMixerMuteSoloPanVol) true else if (anySolo) channelSolo[ch] else !channelMuted[ch]
                renderVoiceInto(v, ch, frames, left, right, isAudible, applyMixerMuteSoloPanVol, masterScale)
                if (v.active) highestStillActive = vi
            }
            maxActiveVoiceIdx = highestStillActive
            return
        }

        // Per-channel EQ/FX path: dry channels sum straight into output; FX-enabled channels
        // render into a reusable scratch buffer, run through their own DSP chain, then sum to output.
        if (chScratchL.size < frames) {
            chScratchL = FloatArray(frames)
            chScratchR = FloatArray(frames)
        }

        var fxChannelMask = 0
        var highestStillActive = -1
        for (vi in 0 until limit) {
            val v = voices[vi]
            if (!v.active) continue
            val ch = v.channel
            if (channelFxSettings[ch].hasActiveProcessing) {
                fxChannelMask = fxChannelMask or (1 shl ch)
                highestStillActive = vi
            } else {
                val isAudible = if (!applyMixerMuteSoloPanVol) true else if (anySolo) channelSolo[ch] else !channelMuted[ch]
                renderVoiceInto(v, ch, frames, left, right, isAudible, applyMixerMuteSoloPanVol, masterScale)
                if (v.active) highestStillActive = vi
            }
        }

        for (ch in 0 until 16) {
            val fx = channelFxSettings[ch]
            if (!fx.hasActiveProcessing) continue
            val dsp = channelDspChains[ch] ?: continue
            val hasVoices = (fxChannelMask and (1 shl ch)) != 0
            val keepTail = fx.reverb.enabled && fx.reverb.mix > 0.005f
            if (!hasVoices && !keepTail) continue

            val isAudible = if (!applyMixerMuteSoloPanVol) true else if (anySolo) channelSolo[ch] else !channelMuted[ch]
            chScratchL.fill(0f, 0, frames)
            chScratchR.fill(0f, 0, frames)

            if (hasVoices) {
                for (vi in 0 until limit) {
                    val v = voices[vi]
                    if (!v.active || v.channel != ch) continue
                    renderVoiceInto(v, ch, frames, chScratchL, chScratchR, isAudible, applyMixerMuteSoloPanVol, masterScale)
                    if (v.active && vi > highestStillActive) highestStillActive = vi
                }
            }

            if (isAudible) {
                dsp.processInPlace(chScratchL, chScratchR, frames, applyEffects = true, applyMasterStage = false)
                var fxPeak = 0f
                for (i in 0 until frames) {
                    val l = chScratchL[i]
                    val r = chScratchR[i]
                    left[i] += l
                    right[i] += r
                    val p = max(abs(l), abs(r))
                    if (p > fxPeak) fxPeak = p
                }
                if (fxPeak > channelPeak[ch]) {
                    channelPeak[ch] = fxPeak.coerceAtMost(1.2f)
                }
            }
        }
        maxActiveVoiceIdx = highestStillActive
    }

    private fun renderVoiceInto(
        v: Voice,
        ch: Int,
        frames: Int,
        outL: FloatArray,
        outR: FloatArray,
        isAudible: Boolean,
        applyMixerMuteSoloPanVol: Boolean,
        masterScale: Float
    ) {
        val userVol = if (applyMixerMuteSoloPanVol) channelVolume[ch] else 0.85f
        val sf2Vol = if (v.isSf2) (v.ownerSf2?.volume ?: 1f).coerceIn(0f, 2f) else 1f
        val chGain = channelCc7Vol[ch] * channelCc11Expr[ch] * userVol * masterScale * sf2Vol
        val combinedPan = (channelCc10Pan[ch] + (if (applyMixerMuteSoloPanVol) channelPan[ch] else 0f) + v.zonePan)
            .coerceIn(-1f, 1f)
        val panAngle = (combinedPan + 1f) * (PI.toFloat() * 0.25f)
        val panL = cos(panAngle.toDouble()).toFloat() * 1.15f
        val panR = sin(panAngle.toDouble()).toFloat() * 1.15f
        val bend = channelPitchBend[ch]
        val pitchMul = if (v.isDrum || bend == 0f) 1.0 else 2.0.pow(bend.toDouble() / 12.0)

        var chBlockPeak = 0f
        if (v.isSf2) {
            chBlockPeak = v.renderSf2Block(
                frames = frames,
                pitchMul = pitchMul,
                gainL = chGain * panL,
                gainR = chGain * panR,
                chGain = chGain,
                outL = outL,
                outR = outR,
                isAudible = isAudible
            )
        } else {
            for (i in 0 until frames) {
                if (!v.active) break
                val sample = v.nextSample(pitchMul, sampleRate)
                val out = sample * chGain
                val absOut = abs(out)
                if (absOut > chBlockPeak) chBlockPeak = absOut
                if (isAudible) {
                    outL[i] += out * panL
                    outR[i] += out * panR
                }
            }
        }

        if (isAudible && chBlockPeak > channelPeak[ch]) {
            channelPeak[ch] = chBlockPeak.coerceAtMost(1.2f)
        }
    }

    private class Voice {
        var active = false
        var age = 0L
        var channel = 0
        var pitch = 60
        var effectivePitch = 60
        var velocity = 0.8f
        var releasing = false
        var sustained = false
        var zonePan = 0f
        var attenLinear = 1f

        // Mode
        var isSf2 = false
        var isDrum = false
        var synthFamily = 0 // 0 piano, 1 organ, 2 guitar, 3 bass, 4 strings/pad, 5 brass, 6 lead, 7 bell

        // SF2 state
        var ownerSf2: Sf2SoundFont? = null
        var sampleStore: Sf2SampleStore? = null
        var start = 0
        var end = 0
        var loopStart = 0
        var loopEnd = 0
        var hasLoop = false
        var phase = 0.0
        var phaseInc = 1.0

        // Synth state
        var baseFreq = 440.0
        var synthPhase = 0.0
        var elapsedSec = 0f
        var noiseState = 123456789

        // ADSR envelope
        var env = 0f
        var envStage = 0 // 0 atk, 1 dec, 2 sus, 3 rel
        var attackRate = 0.01f
        var decayRate = 0.001f
        var sustainLevel = 0.7f
        var releaseRate = 0.002f

        fun resetSf2(
            age: Long,
            channel: Int,
            pitch: Int,
            effectivePitch: Int,
            isDrum: Boolean,
            velocity: Float,
            ownerSf2: Sf2SoundFont,
            sampleStore: Sf2SampleStore,
            start: Int,
            end: Int,
            loopStart: Int,
            loopEnd: Int,
            hasLoop: Boolean,
            basePhaseInc: Double,
            zonePan: Float,
            attenLinear: Float,
            attackSec: Float,
            decaySec: Float,
            sustainLevel: Float,
            releaseSec: Float,
            sampleRate: Int
        ) {
            this.active = true
            this.isSf2 = true
            this.isDrum = isDrum
            this.ownerSf2 = ownerSf2
            this.age = age
            this.channel = channel
            this.pitch = pitch
            this.effectivePitch = effectivePitch
            this.velocity = velocity
            this.releasing = false
            this.sustained = false
            this.sampleStore = sampleStore
            this.start = start
            this.end = end
            this.loopStart = loopStart
            this.loopEnd = loopEnd
            this.hasLoop = hasLoop
            this.phase = start.toDouble()
            this.phaseInc = basePhaseInc
            this.zonePan = zonePan
            this.attenLinear = attenLinear
            this.env = 0f
            this.envStage = 0
            this.attackRate = 1f / max(attackSec * sampleRate, 4f)
            this.decayRate = 1f / max(decaySec * sampleRate, 16f)
            this.sustainLevel = sustainLevel
            this.releaseRate = 1f / max(releaseSec * sampleRate, 24f)
        }

        fun resetSynth(
            age: Long,
            channel: Int,
            pitch: Int,
            effectivePitch: Int,
            program: Int,
            isDrum: Boolean,
            velocity: Float,
            sampleRate: Int
        ) {
            this.active = true
            this.isSf2 = false
            this.ownerSf2 = null
            this.isDrum = isDrum
            this.age = age
            this.channel = channel
            this.pitch = pitch
            this.effectivePitch = effectivePitch
            this.velocity = velocity
            this.releasing = false
            this.sustained = false
            this.zonePan = 0f
            this.attenLinear = 1f
            this.baseFreq = 440.0 * 2.0.pow((effectivePitch - 69) / 12.0)
            this.synthPhase = 0.0
            this.elapsedSec = 0f
            this.noiseState = (age.toInt() * 1103515245) + 12345
            this.env = 0f
            this.envStage = 0

            this.synthFamily = when {
                isDrum -> -1
                program in 0..7 -> 0    // Piano
                program in 8..15 -> 7   // Chromatic/Bell
                program in 16..23 -> 1  // Organ
                program in 24..31 -> 2  // Guitar
                program in 32..39 -> 3  // Bass
                program in 40..55 -> 4  // Strings / Ensemble
                program in 56..63 -> 5  // Brass
                program in 64..79 -> 6  // Reed / Pipe / Lead
                program in 80..87 -> 6  // Synth Lead
                program in 88..95 -> 4  // Pad
                else -> 2               // Ethnic / plucked
            }

            val (atk, dec, sus, rel) = when (synthFamily) {
                -1 -> Quad(0.001f, 0.16f, 0f, 0.18f)       // Drums
                0 -> Quad(0.004f, 0.55f, 0.25f, 0.32f)     // Piano
                1 -> Quad(0.008f, 0.08f, 0.90f, 0.14f)     // Organ
                2 -> Quad(0.003f, 0.42f, 0.18f, 0.22f)     // Guitar
                3 -> Quad(0.004f, 0.35f, 0.52f, 0.16f)     // Bass
                4 -> Quad(0.110f, 0.35f, 0.85f, 0.48f)     // Strings/Pad
                5 -> Quad(0.032f, 0.22f, 0.78f, 0.22f)     // Brass
                6 -> Quad(0.014f, 0.20f, 0.72f, 0.24f)     // Lead
                else -> Quad(0.002f, 0.70f, 0.08f, 0.35f)  // Bell
            }
            this.attackRate = 1f / max(atk * sampleRate, 4f)
            this.decayRate = 1f / max(dec * sampleRate, 16f)
            this.sustainLevel = sus
            this.releaseRate = 1f / max(rel * sampleRate, 24f)
        }

        /**
         * Register-hoisted SF2 block renderer using direct ShortArray/ShortBuffer reads
         * so large 500MB–2GB+ SoundFonts stream smoothly with minimal ART overhead.
         */
        fun renderSf2Block(
            frames: Int,
            pitchMul: Double,
            gainL: Float,
            gainR: Float,
            chGain: Float,
            outL: FloatArray,
            outR: FloatArray,
            isAudible: Boolean
        ): Float {
            val store = sampleStore ?: run { active = false; return 0f }
            val endIdx = end
            val endMinus1 = endIdx - 1
            val loopS = loopStart
            val loopE = loopEnd
            val loopLen = (loopE - loopS).coerceAtLeast(1)
            val looping = hasLoop
            val inc = phaseInc * pitchMul
            var curPhase = phase
            val scale = (attenLinear * velocity * chGain) / 32768f
            val scaleL = (attenLinear * velocity * gainL) / 32768f
            val scaleR = (attenLinear * velocity * gainR) / 32768f

            var curEnv = env
            var curStage = if (releasing && envStage != 3) 3 else envStage
            val atkRate = attackRate
            val decRate = decayRate
            val susLvl = sustainLevel
            val relRate = releaseRate
            val rawArr = store.rawArray()
            var mappedBuf = if (rawArr == null) store.mappedChunkFor(curPhase.toInt()) else null
            var chunkStart = if (rawArr == null) store.chunkStartSample(curPhase.toInt()) else 0
            var chunkEnd = if (rawArr == null) store.chunkEndSample(curPhase.toInt()) else endIdx

            var blockPeak = 0f
            var stillActive = true

            for (i in 0 until frames) {
                val idx = curPhase.toInt()
                if (idx >= endMinus1) {
                    stillActive = false
                    break
                }
                val s0: Float
                val s1: Float
                if (rawArr != null) {
                    s0 = rawArr[idx].toFloat()
                    s1 = rawArr[if (idx + 1 <= endMinus1) idx + 1 else endMinus1].toFloat()
                } else {
                    val idx1 = if (idx + 1 <= endMinus1) idx + 1 else endMinus1
                    if (idx < chunkStart || idx >= chunkEnd) {
                        mappedBuf = store.mappedChunkFor(idx)
                        chunkStart = store.chunkStartSample(idx)
                        chunkEnd = store.chunkEndSample(idx)
                    }
                    val buf = mappedBuf ?: run { stillActive = false; break }
                    s0 = buf.get(idx - chunkStart).toFloat()
                    s1 = if (idx1 < chunkEnd) buf.get(idx1 - chunkStart).toFloat() else store.getSample(idx1).toFloat()
                }
                val frac = (curPhase - idx).toFloat()
                val raw = s0 + (s1 - s0) * frac

                curPhase += inc
                if (looping && curPhase >= loopE) {
                    curPhase -= loopLen
                    if (curPhase < loopS) curPhase = loopS.toDouble()
                }

                when (curStage) {
                    0 -> {
                        curEnv += atkRate
                        if (curEnv >= 1f) {
                            curEnv = 1f
                            curStage = 1
                        }
                    }
                    1 -> {
                        curEnv -= decRate * (1f - susLvl + 0.05f)
                        if (curEnv <= susLvl) {
                            curEnv = susLvl
                            curStage = 2
                        }
                    }
                    2 -> curEnv = susLvl
                    else -> {
                        curEnv -= relRate * max(curEnv, 0.08f)
                        if (curEnv <= 0.001f) {
                            curEnv = 0f
                            stillActive = false
                        }
                    }
                }

                val peakSample = abs(raw * curEnv * scale)
                if (peakSample > blockPeak) blockPeak = peakSample
                if (isAudible) {
                    val envRaw = raw * curEnv
                    outL[i] += envRaw * scaleL
                    outR[i] += envRaw * scaleR
                }
                if (!stillActive) break
            }

            this.phase = curPhase
            this.env = curEnv
            this.envStage = curStage
            this.active = stillActive
            return blockPeak
        }

        fun nextSample(pitchMul: Double, sampleRate: Int): Float {
            if (isSf2) {
                val store = sampleStore ?: run { active = false; return 0f }
                val idx = phase.toInt()
                if (idx >= end - 1) {
                    active = false
                    return 0f
                }
                val s0 = store.getSample(idx).toFloat()
                val s1 = store.getSample((idx + 1).coerceAtMost(end - 1)).toFloat()
                val frac = (phase - idx).toFloat()
                val raw = ((s0 + (s1 - s0) * frac) / 32768f) * attenLinear

                phase += phaseInc * pitchMul
                if (hasLoop && phase >= loopEnd) {
                    val loopLen = (loopEnd - loopStart).coerceAtLeast(1)
                    phase -= loopLen
                    if (phase < loopStart) phase = loopStart.toDouble()
                }
                val e = stepEnvelope()
                return raw * e * velocity
            }

            // Built-in synth
            elapsedSec += 1f / sampleRate
            if (isDrum) {
                return renderDrum(sampleRate) * velocity
            }

            val freq = baseFreq * pitchMul
            synthPhase += freq / sampleRate
            if (synthPhase >= 1.0) synthPhase -= 1.0
            val p = synthPhase
            val w = 2.0 * PI * p

            val raw = when (synthFamily) {
                0 -> { // Warm Electric/Acoustic Piano
                    val decayTone = exp(-elapsedSec * 2.2)
                    (sin(w) * 0.65 + sin(w * 2.0) * 0.25 * decayTone + sin(w * 3.0) * 0.14 * decayTone + sin(w * 4.0) * 0.05 * decayTone).toFloat()
                }
                1 -> { // Drawbar Organ
                    (sin(w) * 0.50 + sin(w * 2.0) * 0.30 + sin(w * 3.0) * 0.18 + sin(w * 4.0) * 0.10).toFloat()
                }
                2 -> { // Plucked Guitar
                    val brightness = exp(-elapsedSec * 5.0)
                    val tri = (2.0 * abs(2.0 * p - 1.0) - 1.0)
                    (sin(w) * 0.55 + tri * 0.38 * brightness + sin(w * 3.0) * 0.16 * brightness).toFloat()
                }
                3 -> { // Punchy Finger Bass
                    val brightness = exp(-elapsedSec * 4.0)
                    (sin(w) * 0.78 + sin(w * 2.0) * 0.28 * brightness + (2.0 * p - 1.0) * 0.12 * brightness).toFloat()
                }
                4 -> { // Lush Strings / Pad (detuned pair)
                    val det = sin(w * 1.004) * 0.32 + sin(w * 0.996) * 0.32
                    val saw = (2.0 * p - 1.0) * 0.18
                    (sin(w) * 0.35 + det + saw).toFloat() * 0.72f
                }
                5 -> { // Warm Brass
                    val bloom = min(1.0, elapsedSec * 12.0)
                    val saw = (2.0 * p - 1.0) * 0.42 * bloom
                    (sin(w) * 0.48 + saw + sin(w * 2.0) * 0.22 * bloom).toFloat()
                }
                6 -> { // Expressive Lead / Reed
                    val vibrato = sin(elapsedSec * 5.5 * 2.0 * PI) * 0.04
                    val sq = if (p < 0.5) 0.35 else -0.35
                    (sin(w + vibrato) * 0.52 + sq * 0.52 + sin(w * 2.0) * 0.16).toFloat()
                }
                else -> { // Bell / Vibraphone
                    (sin(w) * 0.65 + sin(w * 2.756) * 0.25 * exp(-elapsedSec * 3.0) + sin(w * 5.4) * 0.12 * exp(-elapsedSec * 6.0)).toFloat()
                }
            }

            val e = stepEnvelope()
            return raw * e * velocity
        }

        private fun renderDrum(sampleRate: Int): Float {
            val t = elapsedSec
            return when (pitch) {
                35, 36 -> { // Kick drum
                    if (t > 0.38f) { active = false; return 0f }
                    val f = 52.0 + 135.0 * exp(-t * 28.0)
                    synthPhase += f / sampleRate
                    val body = sin(2.0 * PI * synthPhase) * exp(-t * 9.5)
                    val click = noise() * exp(-t * 95.0) * 0.35
                    (body * 1.35 + click).toFloat()
                }
                38, 40 -> { // Snare drum
                    if (t > 0.28f) { active = false; return 0f }
                    val tone = sin(2.0 * PI * 185.0 * t) * exp(-t * 22.0) * 0.55
                    val snap = noise() * exp(-t * 14.0) * 0.85
                    (tone + snap).toFloat()
                }
                42, 44 -> { // Closed Hi-Hat
                    if (t > 0.09f) { active = false; return 0f }
                    (noise() * exp(-t * 48.0) * 0.55).toFloat()
                }
                46 -> { // Open Hi-Hat
                    if (t > 0.32f) { active = false; return 0f }
                    (noise() * exp(-t * 9.0) * 0.45).toFloat()
                }
                49, 51, 57 -> { // Crash / Ride
                    if (t > 0.85f) { active = false; return 0f }
                    (noise() * exp(-t * 3.8) * 0.42).toFloat()
                }
                37, 39 -> { // Rimshot / Clap
                    if (t > 0.16f) { active = false; return 0f }
                    (noise() * exp(-t * 24.0) * 0.72).toFloat()
                }
                else -> { // Toms / percussion
                    if (t > 0.32f) { active = false; return 0f }
                    val f = 90.0 + ((pitch - 40).coerceIn(0, 30) * 6.0) + 55.0 * exp(-t * 18.0)
                    synthPhase += f / sampleRate
                    (sin(2.0 * PI * synthPhase) * exp(-t * 10.5) * 0.95).toFloat()
                }
            }
        }

        private fun noise(): Double {
            noiseState = noiseState * 1664525 + 1013904223
            return ((noiseState ushr 9).toDouble() / 8388608.0) * 2.0 - 1.0
        }

        private fun stepEnvelope(): Float {
            if (releasing && envStage != 3) {
                envStage = 3
            }
            when (envStage) {
                0 -> {
                    env += attackRate
                    if (env >= 1f) {
                        env = 1f
                        envStage = 1
                    }
                }
                1 -> {
                    env -= decayRate * (1f - sustainLevel + 0.05f)
                    if (env <= sustainLevel) {
                        env = sustainLevel
                        envStage = 2
                    }
                }
                2 -> {
                    env = sustainLevel
                }
                3 -> {
                    env -= releaseRate * max(env, 0.08f)
                    if (env <= 0.001f) {
                        env = 0f
                        active = false
                    }
                }
            }
            return env
        }

        private data class Quad(val a: Float, val b: Float, val c: Float, val d: Float)
    }
}

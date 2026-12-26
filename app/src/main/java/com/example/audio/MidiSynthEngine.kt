package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max

data class PlaybackTelemetry(
    val isPlaying: Boolean = false,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val currentBpm: Double = 120.0,
    val masterPeakL: Float = 0f,
    val masterPeakR: Float = 0f,
    val channelPeaks: FloatArray = FloatArray(16),
    val activeNotes: Set<Int> = emptySet(),
    val reffLoopEnabled: Boolean = false,
    val reachedEnd: Boolean = false
) {
    override fun equals(other: Any?): Boolean = false
    override fun hashCode(): Int = super.hashCode()
}

class MidiSynthEngine(
    sampleRateHz: Int = 44_100,
    bufferFrames: Int = 512
) {
    @Volatile var sampleRate: Int = sampleRateHz
        private set
    @Volatile var blockFrames: Int = bufferFrames.coerceIn(256, 2048)

    private var renderer = MidiSynthVoiceRenderer(sampleRate)
    private var dsp = StudioDspChain(sampleRate)

    @Volatile private var song: MidiSong? = null
    @Volatile private var eventIndex = 0
    @Volatile private var positionSec = 0.0
    @Volatile private var isPlaying = false
    @Volatile private var tempoScale = 1.0
    @Volatile private var currentBpm = 120.0
    @Volatile private var reffLoopEnabled = false
    @Volatile private var reffStartSec = 0.0
    @Volatile private var reffEndSec = 0.0
    @Volatile private var autoLoopSong = false

    @Volatile private var eqSettings = EqSettings()
    @Volatile private var reverbSettings = ReverbSettings()
    @Volatile private var chorusSettings = ChorusSettings()
    private val channelFxStates = Array(16) { ChannelFxSettings() }
    @Volatile private var limiterEnabled = true
    @Volatile private var masterGain = 1.0f
    @Volatile private var autoLevelEnabled = true
    @Volatile private var weakBoostDb = 6.0f
    @Volatile private var warmthEnabled = true
    @Volatile private var activeSoundFonts: List<Sf2SoundFont> = emptyList()

    private val activeNoteSet = BooleanArray(128)
    private val noteRefCounts = IntArray(128)
    private val syncLock = Any()

    private var audioThread: Thread? = null
    @Volatile private var threadRunning = false

    private val _telemetry = MutableStateFlow(PlaybackTelemetry())
    val telemetry: StateFlow<PlaybackTelemetry> = _telemetry.asStateFlow()

    var onSongEnded: (() -> Unit)? = null

    init {
        dsp.updateEq(eqSettings)
        dsp.updateReverb(reverbSettings)
        dsp.updateChorus(chorusSettings)
        startAudioThread()
    }

    fun reconfigureAudio(newSampleRate: Int, newBufferFrames: Int) {
        if (newSampleRate == sampleRate && newBufferFrames == blockFrames) return
        stopAudioThread()
        sampleRate = newSampleRate
        blockFrames = newBufferFrames.coerceIn(256, 2048)
        renderer = MidiSynthVoiceRenderer(sampleRate).also { r ->
            r.soundFonts = activeSoundFonts
            for (ch in 0 until 16) {
                r.setChannelFx(ch, channelFxStates[ch])
            }
        }
        dsp = StudioDspChain(sampleRate).also { d ->
            d.updateEq(eqSettings)
            d.updateReverb(reverbSettings)
            d.updateChorus(chorusSettings)
            d.updateDynamics(autoLevelEnabled, weakBoostDb, warmthEnabled)
            d.limiterEnabled = limiterEnabled
            d.masterGain = masterGain
        }
        startAudioThread()
    }

    fun loadSong(newSong: MidiSong, preserveMixer: Boolean = false) {
        synchronized(syncLock) {
            song = newSong
            eventIndex = 0
            positionSec = 0.0
            currentBpm = newSong.baseBpm
            reffStartSec = newSong.suggestedReffSec
            reffEndSec = (newSong.suggestedReffSec + 16.0).coerceAtMost(newSong.durationSec)
            noteRefCounts.fill(0)
            activeNoteSet.fill(false)
            renderer.resetChannelControllers(keepMixerSettings = preserveMixer)
            for (info in newSong.channels) {
                renderer.applyInitialChannelInfo(info)
            }
            dsp.reset()
        }
        pushTelemetry(reachedEnd = false)
        prewarmCurrentSong()
    }

    fun play() {
        synchronized(syncLock) {
            val s = song ?: return
            if (positionSec >= s.durationSec - 0.1) {
                seekInternal(0.0)
            }
            isPlaying = true
        }
        pushTelemetry()
    }

    fun pause() {
        synchronized(syncLock) {
            isPlaying = false
            renderer.releaseAllNotes()
        }
        pushTelemetry()
    }

    fun togglePlayPause() {
        if (isPlaying) pause() else play()
    }

    fun stop() {
        synchronized(syncLock) {
            isPlaying = false
            seekInternal(0.0)
            renderer.allNotesOffImmediate()
        }
        pushTelemetry()
    }

    fun seekTo(sec: Double) {
        synchronized(syncLock) {
            seekInternal(sec)
        }
        pushTelemetry()
    }

    private fun seekInternal(targetSec: Double) {
        val s = song ?: return
        val clamped = targetSec.coerceIn(0.0, s.durationSec)
        renderer.allNotesOffImmediate()
        noteRefCounts.fill(0)
        activeNoteSet.fill(false)
        positionSec = clamped
        eventIndex = 0
        currentBpm = s.baseBpm

        // Reset CCs and non-locked bank/program before replaying events so backward seek never leaves stale state
        renderer.resetChannelControllers(keepMixerSettings = true)
        for (info in s.channels) {
            renderer.applyInitialChannelInfo(info)
        }

        // Fast-forward non-note state (program changes, CC, tempo) up to seek point
        val evs = s.events
        while (eventIndex < evs.size && evs[eventIndex].timeSec < clamped) {
            val ev = evs[eventIndex]
            when (ev.type) {
                MidiEventType.PROGRAM_CHANGE,
                MidiEventType.CONTROL_CHANGE,
                MidiEventType.PITCH_BEND -> renderer.applyMidiEvent(ev)
                MidiEventType.TEMPO -> currentBpm = ev.tempoBpm
                else -> {}
            }
            eventIndex++
        }
    }

    fun setReffMarkers(startSec: Double, endSec: Double? = null) {
        val dur = song?.durationSec ?: 1.0
        reffStartSec = startSec.coerceIn(0.0, max(dur - 0.5, 0.0))
        reffEndSec = (endSec ?: (reffStartSec + 16.0)).coerceIn(reffStartSec + 2.0, dur)
    }

    fun jumpToReff(reffSec: Double) {
        synchronized(syncLock) {
            reffStartSec = reffSec
            val dur = song?.durationSec ?: (reffSec + 16.0)
            reffEndSec = (reffSec + 16.0).coerceAtMost(dur)
            seekInternal(reffSec)
            isPlaying = true
        }
        pushTelemetry()
    }

    fun setReffLoopEnabled(enabled: Boolean) {
        reffLoopEnabled = enabled
        pushTelemetry()
    }

    fun setTempoScale(scale: Double) {
        tempoScale = scale.coerceIn(0.5, 2.0)
        pushTelemetry()
    }

    fun setTranspose(semitones: Int) {
        renderer.transposeSemitones = semitones.coerceIn(-12, 12)
    }

    fun setMaxPolyphony(voices: Int) {
        renderer.maxVoices = voices.coerceIn(16, 128)
    }

    fun setAutoLoopSong(loop: Boolean) {
        autoLoopSong = loop
    }

    fun setMasterGain(gain: Float) {
        masterGain = gain.coerceIn(0f, 1.5f)
        dsp.masterGain = masterGain
    }

    fun setLimiterEnabled(enabled: Boolean) {
        limiterEnabled = enabled
        dsp.limiterEnabled = enabled
    }

    fun updateSf2Dynamics(autoLevel: Boolean, boostDb: Float, warmth: Boolean) {
        autoLevelEnabled = autoLevel
        weakBoostDb = boostDb.coerceIn(0f, 12f)
        warmthEnabled = warmth
        dsp.updateDynamics(autoLevelEnabled, weakBoostDb, warmthEnabled)
    }

    fun setSoundFonts(sf2List: List<Sf2SoundFont>) {
        activeSoundFonts = sf2List
        renderer.soundFonts = sf2List
        prewarmCurrentSong()
    }

    /**
     * Gently touches the opening OS pages of samples used by the current song on a background
     * daemon thread so large memory-mapped SF2s play smoothly with zero page-fault lag.
     */
    fun prewarmCurrentSong() {
        val s = song ?: return
        val stack = activeSoundFonts
        if (stack.isEmpty() || stack.none { it.isMemoryMapped }) return
        Thread({
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                val visitedPresets = HashSet<String>()
                var totalBudget = 24 * 1024 * 1024 // Gentle 24 MB OS page-cache cap
                for (chInfo in s.channels) {
                    if (totalBudget <= 0) break
                    if (chInfo.noteCount <= 0) continue
                    val match = MidiBankRouter.resolveAcrossStack(
                        soundFonts = stack,
                        channel = chInfo.channel,
                        bankMsb = chInfo.initialBankMsb,
                        bankLsb = chInfo.initialBankLsb,
                        program = chInfo.initialProgram
                    ) ?: continue
                    val key = "${match.stackIndex}_${match.preset.bank}_${match.preset.program}"
                    if (!visitedPresets.add(key)) continue
                    totalBudget -= match.soundFont.prewarmPresetSamples(
                        preset = match.preset,
                        maxSamplesToTouchPerZone = 4096,
                        budgetBytes = totalBudget
                    )
                }
            }
        }, "MidiCraft-Sf2Prewarm").apply {
            isDaemon = true
            start()
        }
    }

    fun updateMixerChannel(state: MixerChannelState) {
        val ch = state.channel.coerceIn(0, 15)
        renderer.channelVolume[ch] = state.volume.coerceIn(0f, 1.25f)
        renderer.channelPan[ch] = state.pan.coerceIn(-1f, 1f)
        renderer.channelMuted[ch] = state.muted
        renderer.channelSolo[ch] = state.solo
        renderer.setChannelPresetOverride(ch, state.bank, state.program, state.programLocked)
    }

    fun setChannelPresetOverride(channel: Int, bank: Int, program: Int, locked: Boolean) {
        synchronized(syncLock) {
            renderer.setChannelPresetOverride(channel, bank, program, locked)
        }
    }

    fun updateEq(settings: EqSettings) {
        eqSettings = settings
        dsp.updateEq(settings)
    }

    fun updateReverb(settings: ReverbSettings) {
        reverbSettings = settings
        dsp.updateReverb(settings)
    }

    fun updateChorus(settings: ChorusSettings) {
        chorusSettings = settings
        dsp.updateChorus(settings)
    }

    fun updateChannelFx(channel: Int, settings: ChannelFxSettings) {
        val ch = channel.coerceIn(0, 15)
        channelFxStates[ch] = settings
        synchronized(syncLock) {
            renderer.setChannelFx(ch, settings)
        }
    }

    fun auditionNoteOn(
        channel: Int,
        pitch: Int,
        velocity: Int = 100,
        programOverride: Int? = null,
        bankOverride: Int? = null
    ) {
        synchronized(syncLock) {
            renderer.noteOn(
                channel = channel,
                pitch = pitch,
                velocity = velocity,
                auditionBypassTranspose = true,
                bankOverride = bankOverride,
                programOverride = programOverride
            )
        }
    }

    fun auditionNoteOff(channel: Int, pitch: Int) {
        synchronized(syncLock) {
            renderer.noteOff(channel, pitch)
        }
    }

    private fun startAudioThread() {
        if (threadRunning) return
        threadRunning = true
        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            // Generous safety ring buffer (~95–150ms) absorbs rare mmap flash-storage page faults
            // on 500MB–2GB+ SF2 files without crackling or stutter.
            val targetBufBytes = max(minBuf * 3, max(blockFrames * 16, 16_384))
            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(targetBufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                null
            }

            try {
                track?.play()
            } catch (_: Throwable) {}

            val left = FloatArray(blockFrames)
            val right = FloatArray(blockFrames)
            val pcmOut = ShortArray(blockFrames * 2)
            var lastEmitMs = 0L

            while (threadRunning) {
                val frames = blockFrames
                val blockSec = (frames.toDouble() / sampleRate.toDouble()) * tempoScale
                var endedThisBlock = false

                synchronized(syncLock) {
                    val s = song
                    if (isPlaying && s != null) {
                        val nextTime = positionSec + blockSec
                        val evs = s.events
                        while (eventIndex < evs.size && evs[eventIndex].timeSec <= nextTime) {
                            val ev = evs[eventIndex++]
                            when (ev.type) {
                                MidiEventType.TEMPO -> currentBpm = ev.tempoBpm
                                MidiEventType.NOTE_ON -> {
                                    noteRefCounts[ev.data1]++
                                    activeNoteSet[ev.data1] = true
                                    renderer.applyMidiEvent(ev)
                                }
                                MidiEventType.NOTE_OFF -> {
                                    if (noteRefCounts[ev.data1] > 0) noteRefCounts[ev.data1]--
                                    if (noteRefCounts[ev.data1] == 0) activeNoteSet[ev.data1] = false
                                    renderer.applyMidiEvent(ev)
                                }
                                else -> renderer.applyMidiEvent(ev)
                            }
                        }
                        positionSec = nextTime

                        if (reffLoopEnabled && positionSec >= reffEndSec) {
                            seekInternal(reffStartSec)
                        } else if (positionSec >= s.durationSec + 0.6) {
                            if (autoLoopSong) {
                                seekInternal(0.0)
                            } else {
                                isPlaying = false
                                positionSec = s.durationSec
                                renderer.releaseAllNotes()
                                endedThisBlock = true
                            }
                        }
                    }
                    renderer.renderBlock(left, right, frames, applyMixerMuteSoloPanVol = true)
                }

                dsp.processInPlace(left, right, frames, applyEffects = true)

                var peakL = 0f
                var peakR = 0f
                var outIdx = 0
                for (i in 0 until frames) {
                    val l = left[i]
                    val r = right[i]
                    val al = abs(l)
                    val ar = abs(r)
                    if (al > peakL) peakL = al
                    if (ar > peakR) peakR = ar
                    pcmOut[outIdx++] = (l.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    pcmOut[outIdx++] = (r.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                }

                if (track != null && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.write(pcmOut, 0, pcmOut.size)
                } else {
                    Thread.sleep((frames * 1000L) / sampleRate)
                }

                val now = System.currentTimeMillis()
                val hasSignal = isPlaying || peakL > 0.002f || peakR > 0.002f || endedThisBlock
                if (hasSignal && (now - lastEmitMs >= 32L || endedThisBlock)) {
                    lastEmitMs = now
                    pushTelemetry(peakL, peakR, endedThisBlock)
                    if (endedThisBlock) {
                        onSongEnded?.invoke()
                    }
                } else if (!hasSignal && now - lastEmitMs >= 350L) {
                    lastEmitMs = now
                    pushTelemetry(0f, 0f, false)
                }
            }

            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {}
        }, "MidiCraft-AudioEngine").apply {
            isDaemon = true
            start()
        }
    }

    private fun pushTelemetry(peakL: Float = 0f, peakR: Float = 0f, reachedEnd: Boolean = false) {
        val peaksCopy = renderer.channelPeak.copyOf()
        val activeSet = HashSet<Int>(16)
        for (i in 0 until 128) {
            if (activeNoteSet[i]) activeSet.add(i)
        }
        _telemetry.value = PlaybackTelemetry(
            isPlaying = isPlaying,
            positionSec = positionSec,
            durationSec = song?.durationSec ?: 0.0,
            currentBpm = currentBpm * tempoScale,
            masterPeakL = peakL,
            masterPeakR = peakR,
            channelPeaks = peaksCopy,
            activeNotes = activeSet,
            reffLoopEnabled = reffLoopEnabled,
            reachedEnd = reachedEnd
        )
    }

    private fun stopAudioThread() {
        threadRunning = false
        audioThread?.join(1500)
        audioThread = null
    }

    fun release() {
        stopAudioThread()
    }
}

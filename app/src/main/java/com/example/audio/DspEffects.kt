package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Stereo studio DSP chain:
 * 7-band RBJ Biquad Graphic EQ -> Stereo Feedback Chorus -> 8-Comb/4-Allpass Freeverb Hall -> Soft Limiter.
 */
class StudioDspChain(private val sampleRate: Int) {

    // 7-band EQ
    private val bands = Array(EqBands.FREQUENCIES_HZ.size) { i ->
        BiquadStereo(EqBands.FREQUENCIES_HZ[i].toDouble(), sampleRate.toDouble(), i)
    }
    @Volatile var eqEnabled: Boolean = true
    @Volatile private var eqNeedsUpdate: Boolean = false
    private val pendingGains = FloatArray(EqBands.FREQUENCIES_HZ.size)

    // Stereo Chorus (subtle widening, off by default for tight punch)
    @Volatile var chorusEnabled: Boolean = false
    @Volatile var chorusRateHz: Float = 0.65f
    @Volatile var chorusDepth: Float = 0.30f
    @Volatile var chorusMix: Float = 0.10f
    private val chorusBufSize = (sampleRate * 0.08).toInt().coerceAtLeast(2048)
    private val chorusBufL = FloatArray(chorusBufSize)
    private val chorusBufR = FloatArray(chorusBufSize)
    private var chorusWritePos = 0
    private var chorusPhase = 0.0

    // Stereo Freeverb Hall Reverb (full 8 parallel combs + 4 series allpasses per side)
    @Volatile var reverbEnabled: Boolean = true
    @Volatile var reverbRoomSize: Float = 0.30f
    @Volatile var reverbDamping: Float = 0.72f
    @Volatile var reverbMix: Float = 0.09f
    private val scale = sampleRate / 44100.0
    private val stereoSpread = 23
    private val baseCombLengths = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val baseAllpassLengths = intArrayOf(556, 441, 341, 225)

    private val combsL = baseCombLengths.map { CombFilter((it * scale).toInt().coerceAtLeast(64)) }
    private val combsR = baseCombLengths.map { CombFilter(((it + stereoSpread) * scale).toInt().coerceAtLeast(64)) }
    private val allpassesL = baseAllpassLengths.map { AllpassFilter((it * scale).toInt().coerceAtLeast(32)) }
    private val allpassesR = baseAllpassLengths.map { AllpassFilter(((it + stereoSpread) * scale).toInt().coerceAtLeast(32)) }

    // Analog body/warmth low-mid shelf (~190 Hz, +2.6 dB) + subtle glue saturation
    @Volatile var warmthEnabled: Boolean = true
    private val warmthShelf = BiquadStereo(190.0, sampleRate.toDouble(), 0).apply {
        setGainDb(2.6)
    }

    // Automatic SF2 Leveler: boosts weak SF2 output and smoothly tames overly loud SF2s
    @Volatile var autoLevelEnabled: Boolean = true
    @Volatile var weakBoostDb: Float = 6.0f
    @Volatile var currentAutoGain: Float = 1.0f
        private set
    private var envRms = 0.0f
    private var smoothGain = 1.0f

    @Volatile var limiterEnabled: Boolean = true
    @Volatile var masterGain: Float = 1.0f

    fun updateEq(settings: EqSettings) {
        eqEnabled = settings.enabled
        synchronized(pendingGains) {
            for (i in pendingGains.indices) {
                pendingGains[i] = settings.gainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
            }
            eqNeedsUpdate = true
        }
    }

    fun updateReverb(settings: ReverbSettings) {
        reverbEnabled = settings.enabled
        reverbRoomSize = settings.roomSize.coerceIn(0f, 1f)
        reverbDamping = settings.damping.coerceIn(0f, 1f)
        reverbMix = settings.mix.coerceIn(0f, 1f)
    }

    fun updateChorus(settings: ChorusSettings) {
        chorusEnabled = settings.enabled
        chorusRateHz = settings.rateHz.coerceIn(0.1f, 5f)
        chorusDepth = settings.depth.coerceIn(0f, 1f)
        chorusMix = settings.mix.coerceIn(0f, 1f)
    }

    fun updateDynamics(autoLevel: Boolean, boostDb: Float, warmth: Boolean) {
        autoLevelEnabled = autoLevel
        weakBoostDb = boostDb.coerceIn(0f, 12f)
        warmthEnabled = warmth
    }

    fun reset() {
        bands.forEach { it.reset() }
        warmthShelf.reset()
        chorusBufL.fill(0f)
        chorusBufR.fill(0f)
        chorusWritePos = 0
        chorusPhase = 0.0
        combsL.forEach { it.reset() }
        combsR.forEach { it.reset() }
        allpassesL.forEach { it.reset() }
        allpassesR.forEach { it.reset() }
        envRms = 0f
        smoothGain = 1f
        currentAutoGain = 1f
    }

    fun processInPlace(
        left: FloatArray,
        right: FloatArray,
        frames: Int,
        applyEffects: Boolean = true,
        applyMasterStage: Boolean = true
    ) {
        if (eqNeedsUpdate) {
            synchronized(pendingGains) {
                for (i in bands.indices) {
                    bands[i].setGainDb(pendingGains[i].toDouble())
                }
                eqNeedsUpdate = false
            }
        }

        val doEq = applyEffects && eqEnabled
        val doChorus = applyEffects && chorusEnabled && chorusMix > 0.005f
        val doReverb = applyEffects && reverbEnabled && reverbMix > 0.005f

        // Tight default Freeverb curve: subtle & non-bouncy at low/default settings, lush hall when raised
        val feedback = (0.38f + reverbRoomSize * 0.58f).coerceIn(0.32f, 0.90f)
        val damp1 = (0.18f + reverbDamping * 0.65f).coerceIn(0.15f, 0.85f)
        val damp2 = 1f - damp1
        val revInputGain = 0.028f
        val revWetGain = reverbMix * 1.25f
        val revDryGain = 1f - reverbMix * 0.25f

        // Chorus tuning: clean stereo widening without detune mud
        val chPhaseInc = (2.0 * PI * chorusRateHz) / sampleRate
        val chBaseDelay = (0.014f * sampleRate).coerceIn(8f, chorusBufSize * 0.45f)
        val chModAmp = (0.0055f * sampleRate * chorusDepth).coerceIn(0f, chorusBufSize * 0.25f)
        val chWet = chorusMix * 0.65f
        val chDry = 1f - chorusMix * 0.22f
        val chFeedback = (0.10f + chorusDepth * 0.10f).coerceIn(0f, 0.24f)

        val doWarmth = applyMasterStage && warmthEnabled
        val doAutoLevel = applyMasterStage && autoLevelEnabled
        val maxBoostLinear = 10.0.pow(weakBoostDb.coerceIn(0f, 12f) / 20.0).toFloat()
        val targetRms = 0.22f
        val noiseGate = 0.008f
        val rmsCoeff = exp(-1.0 / (sampleRate * 0.045)).toFloat()
        val gainAttackCoeff = exp(-1.0 / (sampleRate * 0.012)).toFloat()
        val gainReleaseCoeff = exp(-1.0 / (sampleRate * 0.240)).toFloat()

        val gain = masterGain
        val useLimiter = limiterEnabled
        val n = frames.coerceAtMost(minOf(left.size, right.size))

        for (i in 0 until n) {
            var l = sanitize(left[i])
            var r = sanitize(right[i])

            if (doEq) {
                for (b in bands.indices) {
                    val band = bands[b]
                    l = band.processL(l)
                    r = band.processR(r)
                }
            }

            if (doChorus) {
                val modL = (sin(chorusPhase) * chModAmp).toFloat()
                val modR = (cos(chorusPhase) * chModAmp).toFloat()
                val delayL = (chBaseDelay + modL).coerceIn(2f, chorusBufSize - 3f)
                val delayR = (chBaseDelay + modR).coerceIn(2f, chorusBufSize - 3f)
                val delayedL = readDelayLinear(chorusBufL, chorusWritePos, delayL)
                val delayedR = readDelayLinear(chorusBufR, chorusWritePos, delayR)

                // Light feedback keeps chorus warm and musical
                chorusBufL[chorusWritePos] = (l + delayedR * chFeedback).coerceIn(-2f, 2f)
                chorusBufR[chorusWritePos] = (r + delayedL * chFeedback).coerceIn(-2f, 2f)

                l = l * chDry + delayedL * chWet
                r = r * chDry + delayedR * chWet

                chorusPhase += chPhaseInc
                if (chorusPhase >= 2.0 * PI) chorusPhase -= 2.0 * PI
                chorusWritePos++
                if (chorusWritePos >= chorusBufSize) chorusWritePos = 0
            }

            if (doReverb) {
                val monoIn = (l + r) * revInputGain
                var wetL = 0f
                var wetR = 0f
                for (c in combsL.indices) {
                    wetL += combsL[c].process(monoIn, feedback, damp1, damp2)
                    wetR += combsR[c].process(monoIn, feedback, damp1, damp2)
                }
                for (a in allpassesL.indices) {
                    wetL = allpassesL[a].process(wetL)
                    wetR = allpassesR[a].process(wetR)
                }
                l = l * revDryGain + wetL * revWetGain
                r = r * revDryGain + wetR * revWetGain
            }

            if (doWarmth) {
                l = warmthShelf.processL(l)
                r = warmthShelf.processR(r)
            }

            if (doAutoLevel) {
                val energy = 0.5f * (l * l + r * r)
                val rmsPrev = envRms * envRms
                val nextMs = rmsPrev * rmsCoeff + energy * (1f - rmsCoeff)
                envRms = sqrt(nextMs.coerceAtLeast(0f))

                val desiredGain = if (envRms < noiseGate) {
                    1.0f
                } else if (envRms < targetRms) {
                    // Gently boost quiet SF2s up to weakBoostDb without over-amplifying tail noise
                    val ratio = (targetRms / envRms).coerceAtMost(maxBoostLinear)
                    1.0f + (ratio - 1.0f) * 0.90f
                } else {
                    // Automatically reduce overly loud SF2s smoothly (~3:1 compressor curve)
                    val overRatio = targetRms / envRms
                    overRatio.pow(0.75f).coerceIn(0.28f, 1.0f)
                }

                val c = if (desiredGain < smoothGain) gainAttackCoeff else gainReleaseCoeff
                smoothGain = smoothGain * c + desiredGain * (1f - c)
                l *= smoothGain
                r *= smoothGain
            }

            if (applyMasterStage) {
                l *= gain
                r *= gain

                if (doWarmth) {
                    // Subtle harmonic glue for richer, fuller SF2 tone
                    val drive = 1.12
                    l = (tanh(l.toDouble() * drive) / tanh(drive)).toFloat()
                    r = (tanh(r.toDouble() * drive) / tanh(drive)).toFloat()
                }

                if (useLimiter) {
                    l = if (abs(l) > 0.78f) tanh(l.toDouble()).toFloat() else l
                    r = if (abs(r) > 0.78f) tanh(r.toDouble()).toFloat() else r
                } else {
                    l = l.coerceIn(-1f, 1f)
                    r = r.coerceIn(-1f, 1f)
                }
            }

            left[i] = sanitize(l)
            right[i] = sanitize(r)
        }
        currentAutoGain = if (doAutoLevel) smoothGain else 1f
    }

    private fun sanitize(x: Float): Float {
        return if (x.isFinite()) x.coerceIn(-4f, 4f) else 0f
    }

    private fun readDelayLinear(buf: FloatArray, writePos: Int, delaySamples: Float): Float {
        val size = buf.size
        var readPos = writePos - delaySamples
        while (readPos < 0f) readPos += size
        while (readPos >= size) readPos -= size
        val idx0 = readPos.toInt()
        val idx1 = if (idx0 + 1 >= size) 0 else idx0 + 1
        val frac = readPos - idx0
        return buf[idx0] + (buf[idx1] - buf[idx0]) * frac
    }

    private class CombFilter(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0
        private var filterStore = 0f

        fun process(input: Float, feedback: Float, damp1: Float, damp2: Float): Float {
            val out = buf[idx]
            var nextStore = (out * damp2) + (filterStore * damp1)
            if (abs(nextStore) < 1e-18f || !nextStore.isFinite()) nextStore = 0f
            filterStore = nextStore
            val writeVal = input + filterStore * feedback
            buf[idx] = if (writeVal.isFinite()) writeVal.coerceIn(-4f, 4f) else 0f
            idx++
            if (idx >= buf.size) idx = 0
            return if (out.isFinite()) out else 0f
        }

        fun reset() {
            buf.fill(0f)
            idx = 0
            filterStore = 0f
        }
    }

    private class AllpassFilter(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0

        fun process(input: Float): Float {
            val bufOut = buf[idx]
            val out = -input + bufOut
            val writeVal = input + bufOut * 0.5f
            buf[idx] = if (writeVal.isFinite()) writeVal.coerceIn(-4f, 4f) else 0f
            idx++
            if (idx >= buf.size) idx = 0
            return if (out.isFinite()) out else 0f
        }

        fun reset() {
            buf.fill(0f)
            idx = 0
        }
    }

    private class BiquadStereo(
        private val freqHz: Double,
        private val sampleRate: Double,
        private val index: Int
    ) {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0

        private var lx1 = 0.0
        private var lx2 = 0.0
        private var ly1 = 0.0
        private var ly2 = 0.0

        private var rx1 = 0.0
        private var rx2 = 0.0
        private var ry1 = 0.0
        private var ry2 = 0.0

        fun setGainDb(db: Double) {
            if (abs(db) < 0.05) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val a = 10.0.pow(db / 40.0)
            val safeFreq = freqHz.coerceIn(20.0, sampleRate * 0.45)
            val w0 = 2.0 * PI * safeFreq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)

            val normB0: Double
            val normB1: Double
            val normB2: Double
            val normA0: Double
            val normA1: Double
            val normA2: Double

            when (index) {
                0 -> { // Low shelf (RBJ slope S = 1.0)
                    val s = sqrt(2.0 * a) * sinW0
                    normB0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + s)
                    normB1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    normB2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - s)
                    normA0 = (a + 1.0) + (a - 1.0) * cosW0 + s
                    normA1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    normA2 = (a + 1.0) + (a - 1.0) * cosW0 - s
                }
                EqBands.FREQUENCIES_HZ.lastIndex -> { // High shelf (RBJ slope S = 1.0)
                    val s = sqrt(2.0 * a) * sinW0
                    normB0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + s)
                    normB1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    normB2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - s)
                    normA0 = (a + 1.0) - (a - 1.0) * cosW0 + s
                    normA1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    normA2 = (a + 1.0) - (a - 1.0) * cosW0 - s
                }
                else -> { // Peaking EQ
                    val q = 1.25
                    val alpha = sinW0 / (2.0 * q)
                    normB0 = 1.0 + alpha * a
                    normB1 = -2.0 * cosW0
                    normB2 = 1.0 - alpha * a
                    normA0 = 1.0 + alpha / a
                    normA1 = -2.0 * cosW0
                    normA2 = 1.0 - alpha / a
                }
            }
            if (normA0 != 0.0 && normA0.isFinite()) {
                b0 = normB0 / normA0
                b1 = normB1 / normA0
                b2 = normB2 / normA0
                a1 = normA1 / normA0
                a2 = normA2 / normA0
            }
        }

        fun processL(input: Float): Float {
            val x = input.toDouble()
            var y = b0 * x + b1 * lx1 + b2 * lx2 - a1 * ly1 - a2 * ly2
            if (!y.isFinite() || abs(y) < 1e-18) y = 0.0
            lx2 = lx1; lx1 = x; ly2 = ly1; ly1 = y
            return y.toFloat()
        }

        fun processR(input: Float): Float {
            val x = input.toDouble()
            var y = b0 * x + b1 * rx1 + b2 * rx2 - a1 * ry1 - a2 * ry2
            if (!y.isFinite() || abs(y) < 1e-18) y = 0.0
            rx2 = rx1; rx1 = x; ry2 = ry1; ry1 = y
            return y.toFloat()
        }

        fun reset() {
            lx1 = 0.0; lx2 = 0.0; ly1 = 0.0; ly2 = 0.0
            rx1 = 0.0; rx2 = 0.0; ry1 = 0.0; ry2 = 0.0
        }
    }
}

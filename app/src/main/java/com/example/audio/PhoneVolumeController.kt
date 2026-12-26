package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

/**
 * Controls the real Android media stream volume (AudioManager.STREAM_MUSIC) and stays
 * synchronized with hardware volume buttons.
 */
@Stable
class PhoneVolumeState internal constructor(
    private val audioManager: AudioManager?
) {
    val maxVolume: Int = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

    var volumeFrac: Float by mutableFloatStateOf(readCurrentFrac())
        private set

    var volumeStep: Int by mutableIntStateOf(readCurrentStep())
        private set

    private var lastNonZeroFrac: Float = volumeFrac.takeIf { it > 0.02f } ?: 0.6f

    private fun readCurrentStep(): Int {
        return runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVolume * 0.6f).roundToInt()
        }.getOrDefault((maxVolume * 0.6f).roundToInt()).coerceIn(0, maxVolume)
    }

    private fun readCurrentFrac(): Float {
        return (readCurrentStep().toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
    }

    fun refreshFromSystem() {
        val step = readCurrentStep()
        volumeStep = step
        val frac = (step.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
        volumeFrac = frac
        if (frac > 0.02f) lastNonZeroFrac = frac
    }

    fun updateVolumeFrac(frac: Float) {
        val clamped = frac.coerceIn(0f, 1f)
        val step = (clamped * maxVolume).roundToInt().coerceIn(0, maxVolume)
        volumeFrac = clamped
        volumeStep = step
        if (clamped > 0.02f) lastNonZeroFrac = clamped
        runCatching {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
        }
    }

    fun toggleMute() {
        if (volumeStep > 0) {
            if (volumeFrac > 0.02f) lastNonZeroFrac = volumeFrac
            updateVolumeFrac(0f)
        } else {
            updateVolumeFrac(lastNonZeroFrac.coerceIn(0.15f, 1f))
        }
    }
}

@Composable
fun rememberPhoneVolumeState(): PhoneVolumeState {
    val context = LocalContext.current
    val audioManager = remember(context) {
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()
    }
    val state = remember(audioManager) { PhoneVolumeState(audioManager) }

    DisposableEffect(context, state) {
        state.refreshFromSystem()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    state.refreshFromSystem()
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
            true
        }.getOrDefault(false)

        onDispose {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }
    return state
}

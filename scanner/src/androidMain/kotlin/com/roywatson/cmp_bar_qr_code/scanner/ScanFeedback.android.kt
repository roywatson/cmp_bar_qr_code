package com.roywatson.cmp_bar_qr_code.scanner

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
public actual fun rememberScanFeedback(): ScanFeedback {
    val context = LocalContext.current
    val beeper = remember { Beeper() }
    return remember(context, beeper) {
        val audio = context.getSystemService(AudioManager::class.java)
        val vibrator = context.vibrator()?.takeIf { it.hasVibrator() }
        object : ScanFeedback {
            override fun confirm(withSound: Boolean) {
                vibrator?.buzz()
                // Silent and vibrate modes mean no beep, as the silent switch does on iOS.
                if (withSound && audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                    beeper.beep()
                }
            }
        }
    }
}

/**
 * Owns the [ToneGenerator], releasing it when the composition forgets it, or abandons it
 * before it was ever remembered. Kept private, so it is only ever remembered in one place.
 *
 * Plays on the media stream, like most scanner apps: the notification stream is often
 * turned right down. Some devices refuse a ToneGenerator (no audio hardware, too many in
 * use): then there is no beep.
 */
private class Beeper : RememberObserver {
    private val tones = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, BeepVolume) }.getOrNull()

    fun beep() {
        tones?.startTone(ToneGenerator.TONE_PROP_BEEP, BeepMillis)
    }

    override fun onRemembered() {}
    override fun onForgotten() = release()
    override fun onAbandoned() = release()

    private fun release() {
        tones?.release()
    }
}

private fun Context.vibrator(): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        getSystemService(Vibrator::class.java)
    }

/**
 * A double pulse, which stands out more than one long buzz.
 *
 * It is tagged as a notification vibration. Untagged, Android treats a short vibration as
 * touch feedback, which follows the "system vibration" (touch) intensity, a setting many
 * people turn down; notification intensity is the one people set to notice. Notification
 * vibrations are also muted in silent mode, like the beep.
 */
private fun Vibrator.buzz() {
    // The module declares VIBRATE, but an app can remove it with tools:node="remove". It then
    // throws SecurityException: skip the buzz, don't crash.
    runCatching {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> vibrate(
                doublePulse(),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION),
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> @Suppress("DEPRECATION") vibrate(
                doublePulse(),
                NotificationAudioAttributes,
            )
            else -> @Suppress("DEPRECATION") vibrate(pulseTimings(), -1, NotificationAudioAttributes)
        }
    }
}

/** Off/on timings, starting with the initial delay. A fresh array each time: arrays are mutable. */
private fun pulseTimings() = longArrayOf(0, PulseMillis, PulseGapMillis, PulseMillis)

@RequiresApi(Build.VERSION_CODES.O)
private fun Vibrator.doublePulse(): VibrationEffect {
    val amplitude =
        if (hasAmplitudeControl()) BuzzAmplitude else VibrationEffect.DEFAULT_AMPLITUDE
    return VibrationEffect.createWaveform(pulseTimings(), intArrayOf(0, amplitude, 0, amplitude), -1)
}

private val NotificationAudioAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

/** Percent of the media stream's current volume. */
private const val BeepVolume = 80
private const val BeepMillis = 150
private const val PulseMillis = 80L
private const val PulseGapMillis = 60L

/**
 * 1–255, or VibrationEffect.DEFAULT_AMPLITUDE (-1) to let the vendor scale it by the
 * user's vibration-intensity setting. Ignored where the motor has no amplitude control.
 */
private const val BuzzAmplitude = 255

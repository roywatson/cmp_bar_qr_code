package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Desktop [ScanFeedback]: sound only, as desktops don't vibrate. */
@Composable
public actual fun rememberScanFeedback(): ScanFeedback {
    val tone = remember { TonePlayer() }
    return remember(tone) {
        object : ScanFeedback {
            override fun confirm(withSound: Boolean) {
                if (withSound) tone.play()
            }
        }
    }
}

/**
 * `Toolkit.beep()` would play the OS alert sound, which reads as "error". Instead a short
 * scanner-style tone is synthesized once into a [Clip], so each beep is just a rewind and
 * play. The clip is closed when the composition forgets this player, or abandons it
 * before it was ever remembered. Kept private, so it is only ever remembered in one place.
 */
private class TonePlayer : RememberObserver {
    // No audio device (a headless CI box, say): fall back to silence.
    private val clip = runCatching { toneClip() }.getOrNull()

    fun play() {
        clip ?: return
        clip.stop()
        clip.framePosition = 0
        clip.start()
    }

    override fun onRemembered() {}
    override fun onForgotten() = release()
    override fun onAbandoned() = release()

    private fun release() {
        clip?.close()
    }
}

private const val SampleRate = 44_100f
private const val ToneHz = 2_400.0
private const val ToneMillis = 120
private const val FadeMillis = 5
private const val ToneAmplitude = 0.4

/** A sine tone, faded in and out so it starts and stops without a click. */
private fun toneClip(): Clip {
    val samples = (SampleRate * ToneMillis / 1000).toInt()
    val fade = (SampleRate * FadeMillis / 1000).toInt()
    val pcm = ByteArray(samples * 2) // 16-bit mono, little-endian
    for (i in 0 until samples) {
        val envelope = min(1.0, min(i, samples - 1 - i).toDouble() / fade)
        val value = (sin(2 * PI * ToneHz * i / SampleRate) * envelope * ToneAmplitude * Short.MAX_VALUE).toInt()
        pcm[2 * i] = value.toByte()
        pcm[2 * i + 1] = (value shr 8).toByte()
    }
    val format = AudioFormat(SampleRate, 16, 1, true, false)
    return AudioSystem.getClip().apply { open(format, pcm, 0, pcm.size) }
}

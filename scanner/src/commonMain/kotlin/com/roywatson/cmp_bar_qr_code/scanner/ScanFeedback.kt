package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable

/**
 * Confirms a successful scan with a vibration and, optionally, a short tone, using each
 * platform's own facilities so it feels native and follows the device's quiet settings:
 * - Android: a double pulse from the `Vibrator` (the module's manifest declares the
 *   `VIBRATE` permission it needs), and a `ToneGenerator` beep on the media stream,
 *   played only when the ringer is in normal mode.
 * - iOS: Compose's confirm haptic, and a system sound, which follows the ringer volume
 *   and the silent switch.
 * - Desktop: no vibration; a synthesized tone through Java Sound.
 *
 * Android buzzes the vibrator directly instead of using Compose's haptic feedback: there,
 * the confirm haptic is a faint touch tick that is easy to miss while aiming a camera.
 *
 * [confirm] returns immediately and never throws: whatever the device lacks is skipped.
 */
public interface ScanFeedback {
    /** Vibrates, and also plays the tone if [withSound]. Call it once per new scan. */
    public fun confirm(withSound: Boolean)
}

/** Creates a [ScanFeedback] scoped to the composition; its resources are released when it leaves. */
@Composable
public expect fun rememberScanFeedback(): ScanFeedback

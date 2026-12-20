package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import platform.AudioToolbox.AudioServicesPlaySystemSound

@Composable
public actual fun rememberScanFeedback(): ScanFeedback {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) {
        object : ScanFeedback {
            override fun confirm(withSound: Boolean) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                // System sounds need no setup or teardown, and respect the silent switch.
                if (withSound) AudioServicesPlaySystemSound(TinkSoundId)
            }
        }
    }
}

/** The short "Tink" system sound. */
private const val TinkSoundId: UInt = 1057u

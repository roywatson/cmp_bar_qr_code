package com.roywatson.cmp_bar_qr_code.scanner

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Native detectors re-report the same symbol on every frame. This emits a symbol once,
 * then suppresses it for as long as it keeps being seen — a repeat is one whose
 * [Barcode.format] and [Barcode.value] were last seen less than [window] ago.
 * Holding a code in view therefore emits it once; it is emitted again only after it has
 * been out of view for at least [window]. Each code is tracked separately, so several
 * codes in view at once (reported in turn, frame after frame) are each emitted once.
 * Lives in common so no platform has to reinvent debouncing.
 *
 * [timeSource] is injectable so the behavior can be tested without real delays.
 */
public fun Flow<Barcode>.distinctWithin(
    window: Duration,
    timeSource: TimeSource = TimeSource.Monotonic,
): Flow<Barcode> = flow {
    val lastSeen = mutableMapOf<Pair<BarcodeFormat, String>, TimeMark>()
    collect { barcode ->
        // Forget codes that have been out of view for the whole window.
        lastSeen.values.removeAll { it.elapsedNow() >= window }
        val key = barcode.format to barcode.value
        if (key !in lastSeen) emit(barcode)
        // Refresh on every sighting, so a code held in view stays suppressed.
        lastSeen[key] = timeSource.markNow()
    }
}

/**
 * The stream each platform session publishes its results to. Detectors report on every
 * frame, so a collector that falls behind loses the oldest results instead of stalling
 * the camera.
 */
internal fun resultsFlow(): MutableSharedFlow<Barcode> = MutableSharedFlow(
    extraBufferCapacity = 32,
    onBufferOverflow = BufferOverflow.DROP_OLDEST,
)

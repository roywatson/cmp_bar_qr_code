package com.roywatson.cmp_bar_qr_code.scanner

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class DistinctWithinTest {

    private val qr = Barcode(BarcodeFormat.QR_CODE, "https://example.com")
    private val ean = Barcode(BarcodeFormat.EAN_13, "4006381333931")
    private val window = 2.seconds

    /** Feeds [frames] through [distinctWithin]; each frame is (time since previous frame, barcode). */
    private suspend fun scan(vararg frames: Pair<Duration, Barcode>): List<Barcode> {
        val time = TestTimeSource()
        val upstream = flow {
            frames.forEach { (gap, barcode) ->
                time += gap
                emit(barcode)
            }
        }
        return upstream.distinctWithin(window, time).toList()
    }

    @Test
    fun repeatsInsideTheWindowAreSuppressed() = runTest {
        val out = scan(0.seconds to qr, 100.milliseconds to qr, 100.milliseconds to qr)
        assertEquals(listOf(qr), out)
    }

    @Test
    fun codeHeldInViewIsEmittedOnlyOnce() = runTest {
        // Seen every 500 ms for 10 s: each sighting is within the window of the previous one.
        val frames = Array(21) { i -> (if (i == 0) 0.seconds else 500.milliseconds) to qr }
        assertEquals(listOf(qr), scan(*frames))
    }

    @Test
    fun codeIsEmittedAgainAfterBeingOutOfViewForTheWindow() = runTest {
        val out = scan(0.seconds to qr, window to qr)
        assertEquals(listOf(qr, qr), out)
    }

    @Test
    fun twoCodesInViewAreEachEmittedOnlyOnce() = runTest {
        // Both codes in every frame: the detector reports them in turn, A, B, A, B, …
        val frames = Array(40) { i ->
            (if (i == 0) 0.seconds else 50.milliseconds) to (if (i % 2 == 0) qr else ean)
        }
        assertEquals(listOf(qr, ean), scan(*frames))
    }

    @Test
    fun anotherCodeInBetweenDoesNotResetSuppression() = runTest {
        val out = scan(0.seconds to qr, 100.milliseconds to ean, 100.milliseconds to qr)
        assertEquals(listOf(qr, ean), out)
    }

    @Test
    fun eachCodeHasItsOwnWindow() = runTest {
        // qr leaves view; ean stays. Once qr has been gone for the window, it counts again.
        val out = scan(
            0.seconds to qr,
            100.milliseconds to ean,
            1.seconds to ean,
            1.seconds to ean,
            100.milliseconds to qr,
        )
        assertEquals(listOf(qr, ean, qr), out)
    }

    @Test
    fun sameValueInADifferentFormatIsNotARepeat() = runTest {
        val asCode128 = Barcode(BarcodeFormat.CODE_128, qr.value)
        val out = scan(0.seconds to qr, 10.milliseconds to asCode128)
        assertEquals(listOf(qr, asCode128), out)
    }
}

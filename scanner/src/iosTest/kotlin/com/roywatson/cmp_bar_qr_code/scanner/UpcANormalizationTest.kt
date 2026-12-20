package com.roywatson.cmp_bar_qr_code.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** iOS reports UPC-A symbols as EAN-13 with a leading 0; [normalizedFor] undoes that. */
class UpcANormalizationTest {

    private val upcAsEan = Barcode(BarcodeFormat.EAN_13, "0036000291452")
    private val realEan = Barcode(BarcodeFormat.EAN_13, "4006381333931")

    @Test
    fun leadingZeroEan13IsReportedAsUpcAWhenRequested() {
        assertEquals(
            Barcode(BarcodeFormat.UPC_A, "036000291452"),
            upcAsEan.normalizedFor(CommonFormats),
        )
    }

    @Test
    fun leadingZeroEan13StaysEan13WhenUpcAIsNotRequested() {
        assertEquals(upcAsEan, upcAsEan.normalizedFor(setOf(BarcodeFormat.EAN_13)))
    }

    @Test
    fun otherEan13sStayEan13() {
        assertEquals(realEan, realEan.normalizedFor(CommonFormats))
    }

    @Test
    fun ean13IsDroppedWhenOnlyUpcAIsRequested() {
        val upcOnly = setOf(BarcodeFormat.UPC_A)
        assertNull(realEan.normalizedFor(upcOnly))
        assertEquals(BarcodeFormat.UPC_A, upcAsEan.normalizedFor(upcOnly)?.format)
    }

    @Test
    fun unrequestedFormatsAreDropped() {
        assertNull(Barcode(BarcodeFormat.QR_CODE, "hi").normalizedFor(setOf(BarcodeFormat.EAN_13)))
    }
}

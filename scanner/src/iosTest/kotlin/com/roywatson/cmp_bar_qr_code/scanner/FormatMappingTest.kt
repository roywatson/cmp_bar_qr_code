package com.roywatson.cmp_bar_qr_code.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FormatMappingTest {

    @Test
    fun everyPlatformFormatCanBeRequested() {
        val unmapped = PlatformFormats.filter { it.toMetadataType() == null }
        assertTrue(unmapped.isEmpty(), "PlatformFormats lists formats AVFoundation can't decode: $unmapped")
    }

    @Test
    fun everyRequestableFormatIsReportedAsItself() {
        // UPC-A is the documented exception: iOS reports it as EAN-13 (see UpcANormalizationTest).
        val mismatched = BarcodeFormat.entries.filter { format ->
            if (format == BarcodeFormat.UPC_A) return@filter false
            val native = format.toMetadataType() ?: return@filter false
            native.toBarcodeFormat() != format
        }
        assertTrue(mismatched.isEmpty(), "These formats come back from AVFoundation as something else: $mismatched")
    }

    @Test
    fun upcAIsRequestedAsEan13() {
        assertEquals(BarcodeFormat.EAN_13, BarcodeFormat.UPC_A.toMetadataType()?.toBarcodeFormat())
    }
}

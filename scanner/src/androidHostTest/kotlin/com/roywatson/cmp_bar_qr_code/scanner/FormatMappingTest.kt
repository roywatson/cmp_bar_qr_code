package com.roywatson.cmp_bar_qr_code.scanner

import kotlin.test.Test
import kotlin.test.assertTrue

class FormatMappingTest {

    @Test
    fun everyPlatformFormatCanBeRequested() {
        val unmapped = PlatformFormats.filter { it.toMlKitFormat() == null }
        assertTrue(unmapped.isEmpty(), "PlatformFormats lists formats ML Kit can't decode: $unmapped")
    }

    @Test
    fun everyRequestableFormatIsReportedAsItself() {
        val mismatched = BarcodeFormat.entries.filter { format ->
            val native = format.toMlKitFormat() ?: return@filter false
            native.toBarcodeFormat() != format
        }
        assertTrue(mismatched.isEmpty(), "These formats come back from ML Kit as something else: $mismatched")
    }
}

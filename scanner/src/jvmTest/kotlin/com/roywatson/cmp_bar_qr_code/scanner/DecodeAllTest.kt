package com.roywatson.cmp_bar_qr_code.scanner

import com.google.zxing.MultiFormatReader
import com.google.zxing.client.j2se.MatrixToImageWriter
import com.google.zxing.multi.GenericMultipleBarcodeReader
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.google.zxing.BarcodeFormat as ZxingFormat

/** Desktop decoding finds every code in a frame, like ML Kit and AVFoundation. */
class DecodeAllTest {

    private val reader = GenericMultipleBarcodeReader(MultiFormatReader())

    /** A white frame with a QR code for each of [values], side by side. */
    private fun frameWithQrCodes(vararg values: String): BufferedImage {
        val size = 200
        val gap = 100
        val frame = BufferedImage(values.size * (size + gap) + gap, size + 2 * gap, BufferedImage.TYPE_INT_RGB)
        val g = frame.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, frame.width, frame.height)
        values.forEachIndexed { i, value ->
            val matrix = QRCodeWriter().encode(value, ZxingFormat.QR_CODE, size, size)
            g.drawImage(MatrixToImageWriter.toBufferedImage(matrix), gap + i * (size + gap), gap, null)
        }
        g.dispose()
        return frame
    }

    @Test
    fun findsEveryCodeInTheFrame() {
        val found = reader.decodeAll(frameWithQrCodes("first", "second"), QrOnly)
        assertEquals(setOf("first", "second"), found.map { it.value }.toSet())
        assertTrue(found.all { it.format == BarcodeFormat.QR_CODE })
    }

    @Test
    fun findsNothingWhenTheFormatIsNotRequested() {
        val found = reader.decodeAll(frameWithQrCodes("first"), setOf(BarcodeFormat.EAN_13))
        assertEquals(emptyList(), found)
    }

    @Test
    fun emptyFrameDecodesToNothing() {
        assertEquals(emptyList(), reader.decodeAll(frameWithQrCodes(), QrOnly))
    }
}

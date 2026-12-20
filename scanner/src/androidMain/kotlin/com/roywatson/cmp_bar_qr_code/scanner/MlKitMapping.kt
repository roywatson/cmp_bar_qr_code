package com.roywatson.cmp_bar_qr_code.scanner

import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode as MlBarcode

/*
 * The entire barcode-vs-QR distinction, in one place: our [BarcodeFormat] set maps to
 * ML Kit's format flags going in, and ML Kit's result maps back to our [Barcode]
 * coming out. Nothing else about the Android pipeline cares which symbologies are on.
 */

/** ML Kit decodes exactly the common set — Android has no platform-only extras. */
public actual val PlatformFormats: Set<BarcodeFormat> = CommonFormats

internal fun Set<BarcodeFormat>.toScannerOptions(): BarcodeScannerOptions {
    val flags = mapNotNull { it.toMlKitFormat() }
    val builder = BarcodeScannerOptions.Builder()
    // ML Kit needs at least one format. With none requestable, scan all and let the
    // session's result filter drop everything — so you only ever get what you asked for.
    return if (flags.isEmpty()) {
        builder.setBarcodeFormats(MlBarcode.FORMAT_ALL_FORMATS).build()
    } else {
        builder.setBarcodeFormats(flags.first(), *flags.drop(1).toIntArray()).build()
    }
}

/** Maps a native ML Kit result down to the platform-agnostic [Barcode]. */
internal fun MlBarcode.toDomain(): Barcode? {
    val format = format.toBarcodeFormat() ?: return null
    val text = rawValue ?: displayValue ?: return null
    return Barcode(format = format, value = text)
}

internal fun BarcodeFormat.toMlKitFormat(): Int? = when (this) {
    BarcodeFormat.QR_CODE -> MlBarcode.FORMAT_QR_CODE
    BarcodeFormat.DATA_MATRIX -> MlBarcode.FORMAT_DATA_MATRIX
    BarcodeFormat.AZTEC -> MlBarcode.FORMAT_AZTEC
    BarcodeFormat.PDF_417 -> MlBarcode.FORMAT_PDF417
    BarcodeFormat.EAN_13 -> MlBarcode.FORMAT_EAN_13
    BarcodeFormat.EAN_8 -> MlBarcode.FORMAT_EAN_8
    BarcodeFormat.UPC_A -> MlBarcode.FORMAT_UPC_A
    BarcodeFormat.UPC_E -> MlBarcode.FORMAT_UPC_E
    BarcodeFormat.CODE_128 -> MlBarcode.FORMAT_CODE_128
    BarcodeFormat.CODE_39 -> MlBarcode.FORMAT_CODE_39
    BarcodeFormat.CODE_93 -> MlBarcode.FORMAT_CODE_93
    BarcodeFormat.CODABAR -> MlBarcode.FORMAT_CODABAR
    BarcodeFormat.ITF -> MlBarcode.FORMAT_ITF
    // Not supported by ML Kit.
    BarcodeFormat.MICRO_QR, BarcodeFormat.MICRO_PDF_417, BarcodeFormat.MAXICODE,
    BarcodeFormat.GS1_DATABAR, BarcodeFormat.GS1_DATABAR_EXPANDED,
    BarcodeFormat.GS1_DATABAR_LIMITED, BarcodeFormat.CODE_39_MOD_43,
    BarcodeFormat.ITF_14 -> null
}

internal fun Int.toBarcodeFormat(): BarcodeFormat? = when (this) {
    MlBarcode.FORMAT_QR_CODE -> BarcodeFormat.QR_CODE
    MlBarcode.FORMAT_DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
    MlBarcode.FORMAT_AZTEC -> BarcodeFormat.AZTEC
    MlBarcode.FORMAT_PDF417 -> BarcodeFormat.PDF_417
    MlBarcode.FORMAT_EAN_13 -> BarcodeFormat.EAN_13
    MlBarcode.FORMAT_EAN_8 -> BarcodeFormat.EAN_8
    MlBarcode.FORMAT_UPC_A -> BarcodeFormat.UPC_A
    MlBarcode.FORMAT_UPC_E -> BarcodeFormat.UPC_E
    MlBarcode.FORMAT_CODE_128 -> BarcodeFormat.CODE_128
    MlBarcode.FORMAT_CODE_39 -> BarcodeFormat.CODE_39
    MlBarcode.FORMAT_CODE_93 -> BarcodeFormat.CODE_93
    MlBarcode.FORMAT_CODABAR -> BarcodeFormat.CODABAR
    MlBarcode.FORMAT_ITF -> BarcodeFormat.ITF
    else -> null
}

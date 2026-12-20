package com.roywatson.cmp_bar_qr_code.scanner

import com.google.zxing.Result
import com.google.zxing.BarcodeFormat as ZxingFormat

/*
 * The barcode-vs-QR distinction for desktop, in one place: our [BarcodeFormat] set maps
 * to ZXing's format enum going in (as decode hints), and ZXing's result maps back coming out.
 */

/** ZXing adds MaxiCode and GS1 DataBar (RSS-14 / RSS Expanded) to the common set. */
public actual val PlatformFormats: Set<BarcodeFormat> = CommonFormats + setOf(
    BarcodeFormat.MAXICODE,
    BarcodeFormat.GS1_DATABAR,
    BarcodeFormat.GS1_DATABAR_EXPANDED,
)

internal fun BarcodeFormat.toZxing(): ZxingFormat? = when (this) {
    BarcodeFormat.QR_CODE -> ZxingFormat.QR_CODE
    BarcodeFormat.DATA_MATRIX -> ZxingFormat.DATA_MATRIX
    BarcodeFormat.AZTEC -> ZxingFormat.AZTEC
    BarcodeFormat.PDF_417 -> ZxingFormat.PDF_417
    BarcodeFormat.EAN_13 -> ZxingFormat.EAN_13
    BarcodeFormat.EAN_8 -> ZxingFormat.EAN_8
    BarcodeFormat.UPC_A -> ZxingFormat.UPC_A
    BarcodeFormat.UPC_E -> ZxingFormat.UPC_E
    BarcodeFormat.CODE_128 -> ZxingFormat.CODE_128
    BarcodeFormat.CODE_39 -> ZxingFormat.CODE_39
    BarcodeFormat.CODE_93 -> ZxingFormat.CODE_93
    BarcodeFormat.CODABAR -> ZxingFormat.CODABAR
    BarcodeFormat.ITF -> ZxingFormat.ITF
    BarcodeFormat.MAXICODE -> ZxingFormat.MAXICODE
    BarcodeFormat.GS1_DATABAR -> ZxingFormat.RSS_14
    BarcodeFormat.GS1_DATABAR_EXPANDED -> ZxingFormat.RSS_EXPANDED
    // Not supported by ZXing.
    BarcodeFormat.MICRO_QR, BarcodeFormat.MICRO_PDF_417, BarcodeFormat.GS1_DATABAR_LIMITED,
    BarcodeFormat.CODE_39_MOD_43, BarcodeFormat.ITF_14 -> null
}

internal fun Result.toDomain(): Barcode? {
    val format = barcodeFormat.toBarcodeFormat() ?: return null
    return Barcode(format = format, value = text)
}

internal fun ZxingFormat.toBarcodeFormat(): BarcodeFormat? = when (this) {
    ZxingFormat.QR_CODE -> BarcodeFormat.QR_CODE
    ZxingFormat.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
    ZxingFormat.AZTEC -> BarcodeFormat.AZTEC
    ZxingFormat.PDF_417 -> BarcodeFormat.PDF_417
    ZxingFormat.EAN_13 -> BarcodeFormat.EAN_13
    ZxingFormat.EAN_8 -> BarcodeFormat.EAN_8
    ZxingFormat.UPC_A -> BarcodeFormat.UPC_A
    ZxingFormat.UPC_E -> BarcodeFormat.UPC_E
    ZxingFormat.CODE_128 -> BarcodeFormat.CODE_128
    ZxingFormat.CODE_39 -> BarcodeFormat.CODE_39
    ZxingFormat.CODE_93 -> BarcodeFormat.CODE_93
    ZxingFormat.CODABAR -> BarcodeFormat.CODABAR
    ZxingFormat.ITF -> BarcodeFormat.ITF
    ZxingFormat.MAXICODE -> BarcodeFormat.MAXICODE
    ZxingFormat.RSS_14 -> BarcodeFormat.GS1_DATABAR
    ZxingFormat.RSS_EXPANDED -> BarcodeFormat.GS1_DATABAR_EXPANDED
    else -> null // UPC_EAN_EXTENSION is only ever reported as metadata, never standalone.
}

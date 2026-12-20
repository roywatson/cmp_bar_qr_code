package com.roywatson.cmp_bar_qr_code.scanner

/**
 * Every symbology at least one engine (ML Kit, AVFoundation, ZXing) can decode.
 * A QR code is simply one 2D member of this set — barcode and QR scanning are the
 * same pipeline differing only by which of these formats you enable.
 *
 * Requesting a format the current platform can't decode is harmless: it is silently
 * skipped. See [CommonFormats] and [PlatformFormats] for the two ready-made choices.
 *
 * Unlike the rest of the project's constants (PascalCase, per the Compose API
 * guidelines), the entries keep the SCREAMING_SNAKE names ML Kit and ZXing use, so the
 * mapping tables read one to one.
 */
public enum class BarcodeFormat {
    // ── Common to all platforms ──────────────────────────────────────────────
    // 2D
    QR_CODE, DATA_MATRIX, AZTEC, PDF_417,
    // retail 1D
    EAN_13, EAN_8, UPC_A, UPC_E,
    // general 1D
    CODE_128, CODE_39, CODE_93, CODABAR, ITF,

    // ── Platform-specific ────────────────────────────────────────────────────
    /** iOS only. */
    MICRO_QR,
    /** iOS only. */
    MICRO_PDF_417,
    /** Desktop (ZXing) only. */
    MAXICODE,
    /** iOS and desktop (ZXing's RSS-14). */
    GS1_DATABAR,
    /** iOS and desktop (ZXing's RSS Expanded). */
    GS1_DATABAR_EXPANDED,
    /** iOS only. */
    GS1_DATABAR_LIMITED,
    /** iOS only. */
    CODE_39_MOD_43,
    /** iOS only (elsewhere ITF-14 symbols decode as [ITF]). */
    ITF_14,
}

/**
 * The symbologies every platform can decode — choose this when the app must behave
 * identically everywhere. (iOS has no UPC-A type and reports those symbols as EAN-13
 * with a leading 0; the iOS session converts them back to UPC-A when it is requested.)
 */
public val CommonFormats: Set<BarcodeFormat> = setOf(
    BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
    BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
    BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93,
    BarcodeFormat.CODABAR, BarcodeFormat.ITF,
)

/**
 * Everything the *current* platform's engine can decode — choose this to let each
 * platform use its full range. A superset of [CommonFormats] on every platform.
 */
public expect val PlatformFormats: Set<BarcodeFormat>

/** Make the app QR-only. */
public val QrOnly: Set<BarcodeFormat> = setOf(BarcodeFormat.QR_CODE)

/**
 * A single decoded symbol, mapped down from each platform's native result type. Only
 * what every platform reports the same way: the symbology and the decoded text.
 */
public data class Barcode(
    val format: BarcodeFormat,
    val value: String,
)

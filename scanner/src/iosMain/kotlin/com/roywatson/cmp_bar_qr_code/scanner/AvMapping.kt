package com.roywatson.cmp_bar_qr_code.scanner

import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceInUseByAnotherClient
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableInBackground
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps
import platform.AVFoundation.AVMetadataObjectType
import platform.AVFoundation.AVMetadataObjectTypeAztecCode
import platform.AVFoundation.AVMetadataObjectTypeCodabarCode
import platform.AVFoundation.AVMetadataObjectTypeCode128Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Code
import platform.AVFoundation.AVMetadataObjectTypeCode39Mod43Code
import platform.AVFoundation.AVMetadataObjectTypeCode93Code
import platform.AVFoundation.AVMetadataObjectTypeDataMatrixCode
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeGS1DataBarCode
import platform.AVFoundation.AVMetadataObjectTypeGS1DataBarExpandedCode
import platform.AVFoundation.AVMetadataObjectTypeGS1DataBarLimitedCode
import platform.AVFoundation.AVMetadataObjectTypeITF14Code
import platform.AVFoundation.AVMetadataObjectTypeInterleaved2of5Code
import platform.AVFoundation.AVMetadataObjectTypeMicroPDF417Code
import platform.AVFoundation.AVMetadataObjectTypeMicroQRCode
import platform.AVFoundation.AVMetadataObjectTypePDF417Code
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.Foundation.NSError

/*
 * The barcode-vs-QR distinction for iOS, in one place: our [BarcodeFormat] set maps to
 * AVFoundation metadata-object types going in, and the detected type maps back coming out.
 *
 * Note: iOS has no dedicated UPC-A type — it reports UPC-A symbols as EAN-13 with a
 * leading 0 — so requesting [BarcodeFormat.UPC_A] requests EAN-13, and [normalizedFor]
 * turns the results back into UPC-A.
 */

/**
 * AVFoundation adds Micro QR, Micro PDF417, GS1 DataBar (all three), Code 39 Mod 43
 * and ITF-14 to the common set. (The DataBar and Micro types need iOS 15.4+.)
 */
public actual val PlatformFormats: Set<BarcodeFormat> = CommonFormats + setOf(
    BarcodeFormat.MICRO_QR,
    BarcodeFormat.MICRO_PDF_417,
    BarcodeFormat.GS1_DATABAR,
    BarcodeFormat.GS1_DATABAR_EXPANDED,
    BarcodeFormat.GS1_DATABAR_LIMITED,
    BarcodeFormat.CODE_39_MOD_43,
    BarcodeFormat.ITF_14,
)

internal fun BarcodeFormat.toMetadataType(): AVMetadataObjectType = when (this) {
    BarcodeFormat.QR_CODE -> AVMetadataObjectTypeQRCode
    BarcodeFormat.DATA_MATRIX -> AVMetadataObjectTypeDataMatrixCode
    BarcodeFormat.AZTEC -> AVMetadataObjectTypeAztecCode
    BarcodeFormat.PDF_417 -> AVMetadataObjectTypePDF417Code
    BarcodeFormat.EAN_13 -> AVMetadataObjectTypeEAN13Code
    BarcodeFormat.EAN_8 -> AVMetadataObjectTypeEAN8Code
    BarcodeFormat.UPC_A -> AVMetadataObjectTypeEAN13Code // See normalizedFor.
    BarcodeFormat.UPC_E -> AVMetadataObjectTypeUPCECode
    BarcodeFormat.CODE_128 -> AVMetadataObjectTypeCode128Code
    BarcodeFormat.CODE_39 -> AVMetadataObjectTypeCode39Code
    BarcodeFormat.CODE_93 -> AVMetadataObjectTypeCode93Code
    BarcodeFormat.CODABAR -> AVMetadataObjectTypeCodabarCode
    BarcodeFormat.ITF -> AVMetadataObjectTypeInterleaved2of5Code
    BarcodeFormat.MICRO_QR -> AVMetadataObjectTypeMicroQRCode
    BarcodeFormat.MICRO_PDF_417 -> AVMetadataObjectTypeMicroPDF417Code
    BarcodeFormat.GS1_DATABAR -> AVMetadataObjectTypeGS1DataBarCode
    BarcodeFormat.GS1_DATABAR_EXPANDED -> AVMetadataObjectTypeGS1DataBarExpandedCode
    BarcodeFormat.GS1_DATABAR_LIMITED -> AVMetadataObjectTypeGS1DataBarLimitedCode
    BarcodeFormat.CODE_39_MOD_43 -> AVMetadataObjectTypeCode39Mod43Code
    BarcodeFormat.ITF_14 -> AVMetadataObjectTypeITF14Code
    BarcodeFormat.MAXICODE -> null // Not supported by AVFoundation.
}

/**
 * Brings an iOS result in line with ML Kit and ZXing: an EAN-13 with a leading 0 is a
 * UPC-A symbol, so it is reported as UPC-A (12 digits) when UPC-A was requested. Results
 * in formats that weren't requested — EAN-13s when only UPC-A was — return null.
 */
internal fun Barcode.normalizedFor(formats: Set<BarcodeFormat>): Barcode? {
    val isUpcA = format == BarcodeFormat.EAN_13 && value.length == 13 && value.startsWith('0')
    val result = if (isUpcA && BarcodeFormat.UPC_A in formats) {
        copy(format = BarcodeFormat.UPC_A, value = value.drop(1))
    } else {
        this
    }
    return result.takeIf { it.format in formats }
}

internal fun AVMetadataObjectType.toBarcodeFormat(): BarcodeFormat? = when (this) {
    AVMetadataObjectTypeQRCode -> BarcodeFormat.QR_CODE
    AVMetadataObjectTypeDataMatrixCode -> BarcodeFormat.DATA_MATRIX
    AVMetadataObjectTypeAztecCode -> BarcodeFormat.AZTEC
    AVMetadataObjectTypePDF417Code -> BarcodeFormat.PDF_417
    AVMetadataObjectTypeEAN13Code -> BarcodeFormat.EAN_13
    AVMetadataObjectTypeEAN8Code -> BarcodeFormat.EAN_8
    AVMetadataObjectTypeUPCECode -> BarcodeFormat.UPC_E
    AVMetadataObjectTypeCode128Code -> BarcodeFormat.CODE_128
    AVMetadataObjectTypeCode39Code -> BarcodeFormat.CODE_39
    AVMetadataObjectTypeCode93Code -> BarcodeFormat.CODE_93
    AVMetadataObjectTypeCodabarCode -> BarcodeFormat.CODABAR
    AVMetadataObjectTypeInterleaved2of5Code -> BarcodeFormat.ITF
    AVMetadataObjectTypeMicroQRCode -> BarcodeFormat.MICRO_QR
    AVMetadataObjectTypeMicroPDF417Code -> BarcodeFormat.MICRO_PDF_417
    AVMetadataObjectTypeGS1DataBarCode -> BarcodeFormat.GS1_DATABAR
    AVMetadataObjectTypeGS1DataBarExpandedCode -> BarcodeFormat.GS1_DATABAR_EXPANDED
    AVMetadataObjectTypeGS1DataBarLimitedCode -> BarcodeFormat.GS1_DATABAR_LIMITED
    AVMetadataObjectTypeCode39Mod43Code -> BarcodeFormat.CODE_39_MOD_43
    AVMetadataObjectTypeITF14Code -> BarcodeFormat.ITF_14
    else -> null
}

/**
 * Maps why AVFoundation interrupted the capture session to our error, or null when there's
 * nothing to tell the user. The session resumes by itself when the interruption ends.
 */
internal fun interruptionError(reason: Long?): CameraError? = when (reason) {
    AVCaptureSessionInterruptionReasonVideoDeviceInUseByAnotherClient,
    AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps,
    -> CameraError.InUse
    // The app is leaving the screen.
    AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableInBackground -> null
    // System pressure (the device too hot), or a reason newer than this code.
    else -> CameraError.Stopped(IllegalStateException("AVCaptureSession interrupted, reason $reason"))
}

/** Maps a capture-session runtime error to ours, keeping the [NSError]'s details for the log. */
internal fun runtimeError(error: NSError?): CameraError =
    CameraError.Stopped(IllegalStateException("AVCaptureSession runtime error: ${error.describe()}"))

/**
 * Maps why the camera couldn't be made a capture input (access restricted, say, or a
 * hardware fault) to ours, keeping the [NSError]'s details for the log.
 */
internal fun openError(error: NSError?): CameraError =
    CameraError.OpenFailed(IllegalStateException("AVCaptureDeviceInput failed: ${error.describe()}"))

private fun NSError?.describe(): String = "${this?.localizedDescription} (${this?.domain} ${this?.code})"

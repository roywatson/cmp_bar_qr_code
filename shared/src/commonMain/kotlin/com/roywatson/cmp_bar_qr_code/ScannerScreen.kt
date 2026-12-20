package com.roywatson.cmp_bar_qr_code

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.roywatson.cmp_bar_qr_code.resources.Res
import com.roywatson.cmp_bar_qr_code.resources.camera_error_access_hint
import com.roywatson.cmp_bar_qr_code.resources.camera_error_in_use
import com.roywatson.cmp_bar_qr_code.resources.camera_error_no_camera
import com.roywatson.cmp_bar_qr_code.resources.camera_error_open_failed
import com.roywatson.cmp_bar_qr_code.resources.camera_error_stopped
import com.roywatson.cmp_bar_qr_code.resources.toggle_beep
import com.roywatson.cmp_bar_qr_code.resources.toggle_qr_only
import com.roywatson.cmp_bar_qr_code.resources.toggle_torch
import com.roywatson.cmp_bar_qr_code.scanner.Barcode
import com.roywatson.cmp_bar_qr_code.scanner.BarcodeFormat
import com.roywatson.cmp_bar_qr_code.scanner.CameraError
import com.roywatson.cmp_bar_qr_code.scanner.CameraPreview
import com.roywatson.cmp_bar_qr_code.scanner.CommonFormats
import com.roywatson.cmp_bar_qr_code.scanner.QrOnly
import com.roywatson.cmp_bar_qr_code.scanner.ScanFeedback
import com.roywatson.cmp_bar_qr_code.scanner.ScannerSession
import com.roywatson.cmp_bar_qr_code.scanner.distinctWithin
import com.roywatson.cmp_bar_qr_code.scanner.rememberScanFeedback
import com.roywatson.cmp_bar_qr_code.scanner.rememberScannerSession
import kotlin.time.Duration.Companion.seconds
import org.jetbrains.compose.resources.stringResource

/**
 * The entire scanning experience — one common composable, zero platform code in sight.
 *
 * [formats] picks the symbologies:
 * - [CommonFormats] (default): only those every platform decodes, so behavior is identical everywhere.
 * - [com.roywatson.cmp_bar_qr_code.scanner.PlatformFormats]: each platform's full range.
 * - [QrOnly]: QR codes only.
 *
 * On screen, a "QR only" toggle switches to [QrOnly] while it's on (whatever [formats]
 * is), and a "Torch" toggle appears when the camera has one. Both are plain session
 * settings.
 *
 * Each new scan is confirmed with a vibration (where the device has one) and, unless the
 * "Beep" toggle is off, a short tone: see [ScanFeedback].
 *
 * [session] is the camera and [feedback] the scan confirmation; the defaults are the
 * platform's. Passing others, as the tests do with fakes, runs the whole screen without a
 * camera, a vibrator or a speaker.
 */
@Composable
fun ScannerScreen(
    modifier: Modifier = Modifier,
    formats: Set<BarcodeFormat> = CommonFormats,
    session: ScannerSession = rememberScannerSession(initialFormats = formats),
    feedback: ScanFeedback = rememberScanFeedback(),
) {
    var qrOnly by rememberSaveable { mutableStateOf(false) }
    var torchOn by rememberSaveable { mutableStateOf(false) }
    var beepOn by rememberSaveable { mutableStateOf(true) }
    val activeFormats = if (qrOnly) QrOnly else formats

    // Push later changes to the session after composition, never during it.
    SideEffect {
        session.formats = activeFormats
        session.torchOn = torchOn
    }

    LifecycleStartEffect(session) {
        session.start()
        onStopOrDispose { session.stop() }
    }

    val scans = remember(session) { session.results.distinctWithin(2.seconds) }
    // Saved, so turning the phone to read a long value doesn't lose it.
    var latest by rememberSaveable(stateSaver = BarcodeSaver) { mutableStateOf<Barcode?>(null) }
    // Read the current values per scan, so a change doesn't restart collection.
    val currentFeedback by rememberUpdatedState(feedback)
    val beepEnabled by rememberUpdatedState(beepOn)
    // Restart on a format change, so a code still in view shows again straight away. A
    // result the new formats exclude goes, or the toggle would look broken; one they still
    // include stays, as does one restored after a rotation. Results only arrive while the
    // camera runs, so there's nothing to collect while stopped.
    LaunchedEffect(scans, activeFormats) {
        if (latest?.format !in activeFormats) latest = null
        scans.collect {
            latest = it
            currentFeedback.confirm(withSound = beepEnabled)
        }
    }

    Box(modifier) {
        CameraPreview(session, Modifier.fillMaxSize())
        ScanControls(
            qrOnly = qrOnly,
            onQrOnlyChange = { qrOnly = it },
            torchOn = torchOn,
            torchAvailable = session.torchAvailable,
            onTorchChange = { torchOn = it },
            beepOn = beepOn,
            onBeepChange = { beepOn = it },
            modifier = Modifier.align(Alignment.TopCenter),
        )
        session.cameraError?.let { CameraErrorMessage(it, Modifier.align(Alignment.Center)) }
        latest?.let { ResultBanner(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun ScanControls(
    qrOnly: Boolean,
    onQrOnlyChange: (Boolean) -> Unit,
    torchOn: Boolean,
    torchAvailable: Boolean,
    onTorchChange: (Boolean) -> Unit,
    beepOn: Boolean,
    onBeepChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        shape = RoundedCornerShape(50),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = qrOnly,
                onClick = { onQrOnlyChange(!qrOnly) },
                label = { Text(stringResource(Res.string.toggle_qr_only)) },
            )
            if (torchAvailable) {
                FilterChip(
                    selected = torchOn,
                    onClick = { onTorchChange(!torchOn) },
                    label = { Text(stringResource(Res.string.toggle_torch)) },
                )
            }
            FilterChip(
                selected = beepOn,
                onClick = { onBeepChange(!beepOn) },
                label = { Text(stringResource(Res.string.toggle_beep)) },
            )
        }
    }
}

@Composable
private fun ResultBanner(barcode: Barcode, modifier: Modifier = Modifier) {
    // Edge-to-edge: keep the banner clear of the nav/gesture bar and display cutouts,
    // while the camera preview behind it still fills the whole screen.
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
            // Screen readers announce each new result, as the vibration and beep do.
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(barcode.format.displayName, style = MaterialTheme.typography.labelMedium)
            // Selectable, so the value can be copied. Payloads can be long (a PDF417 licence, a
            // QR code full of text), so the whole value scrolls within a few lines, keeping the
            // camera visible. Truncating instead would leave the rest unselectable.
            // A fresh scroll position for each result, or a new long value could start part
            // way down where the last one was left.
            val scrollState = remember(barcode) { ScrollState(initial = 0) }
            SelectionContainer {
                Text(
                    text = barcode.value,
                    modifier = Modifier
                        .heightIn(max = ValueMaxHeight)
                        .verticalScroll(scrollState),
                )
            }
        }
    }
}

/** About three lines of body text. */
private val ValueMaxHeight = 72.dp

/** Saves a result as its format's name and its value, both plain strings. */
private val BarcodeSaver = Saver<Barcode?, List<String>>(
    save = { barcode -> barcode?.let { listOf(it.format.name, it.value) } },
    restore = { (format, value) -> Barcode(BarcodeFormat.valueOf(format), value) },
)

/** Symbology names are proper names, the same in every language, so they aren't string resources. */
private val BarcodeFormat.displayName: String
    get() = when (this) {
        BarcodeFormat.QR_CODE -> "QR code"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix"
        BarcodeFormat.AZTEC -> "Aztec"
        BarcodeFormat.PDF_417 -> "PDF417"
        BarcodeFormat.EAN_13 -> "EAN-13"
        BarcodeFormat.EAN_8 -> "EAN-8"
        BarcodeFormat.UPC_A -> "UPC-A"
        BarcodeFormat.UPC_E -> "UPC-E"
        BarcodeFormat.CODE_128 -> "Code 128"
        BarcodeFormat.CODE_39 -> "Code 39"
        BarcodeFormat.CODE_93 -> "Code 93"
        BarcodeFormat.CODABAR -> "Codabar"
        BarcodeFormat.ITF -> "ITF"
        BarcodeFormat.MICRO_QR -> "Micro QR"
        BarcodeFormat.MICRO_PDF_417 -> "MicroPDF417"
        BarcodeFormat.MAXICODE -> "MaxiCode"
        BarcodeFormat.GS1_DATABAR -> "GS1 DataBar"
        BarcodeFormat.GS1_DATABAR_EXPANDED -> "GS1 DataBar Expanded"
        BarcodeFormat.GS1_DATABAR_LIMITED -> "GS1 DataBar Limited"
        BarcodeFormat.CODE_39_MOD_43 -> "Code 39 mod 43"
        BarcodeFormat.ITF_14 -> "ITF-14"
    }

@Composable
private fun CameraErrorMessage(error: CameraError, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(32.dp)
            // Announced by screen readers, like results: the camera view alone says nothing.
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = cameraErrorText(error),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun cameraErrorText(error: CameraError): String {
    val problem = stringResource(
        when (error) {
            is CameraError.NoCamera -> Res.string.camera_error_no_camera
            is CameraError.OpenFailed -> Res.string.camera_error_open_failed
            is CameraError.Stopped -> Res.string.camera_error_stopped
            CameraError.InUse -> Res.string.camera_error_in_use
        },
    )
    // Only set on macOS, which reports a refused camera as a missing or unopenable one.
    if (!error.mayBeAccessDenied) return problem
    return problem + "\n" + stringResource(Res.string.camera_error_access_hint)
}

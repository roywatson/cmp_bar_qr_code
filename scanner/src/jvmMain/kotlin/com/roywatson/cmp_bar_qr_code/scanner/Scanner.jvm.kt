package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.github.eduramiba.webcamcapture.drivers.NativeDriver
import com.github.sarxos.webcam.Webcam
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.client.j2se.BufferedImageLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.awt.image.BufferedImage

/**
 * webcam-capture's built-in driver loads BridJ, whose macOS library is Intel-only, so it
 * fails on Apple Silicon. Swap in the native driver (AVFoundation on macOS, Nokhwa on
 * Windows/Linux) once, before the first [Webcam] call, so BridJ is never loaded.
 */
private val nativeDriverInstalled: Unit by lazy { Webcam.setDriver(NativeDriver()) }

/**
 * Desktop [ScannerSession]. There is no first-party JVM camera API, so this grabs frames
 * from `webcam-capture`, decodes them with ZXing, and — since there is also no native
 * preview surface — publishes the latest frame as an [ImageBitmap] for us to draw.
 */
private class DesktopScannerSession(initialFormats: Set<BarcodeFormat>) : ScannerSession {

    private val _results = resultsFlow()
    override val results: Flow<Barcode> = _results

    // Read fresh on every frame (from the capture thread), so changing them takes
    // effect without a restart.
    @Volatile override var formats: Set<BarcodeFormat> = initialFormats
    override var torchOn: Boolean = false // Webcams have no torch; no-op on desktop.

    override var cameraError: CameraError? by mutableStateOf(null)
        private set

    /** Shows [error], or clears it when null, and logs it. */
    private fun reportError(error: CameraError?) {
        error?.let(::logCameraError)
        cameraError = error
    }

    /** Latest camera frame, drawn by [CameraPreview]. */
    val frame = mutableStateOf<ImageBitmap?>(null)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var captureJob: Job? = null

    /** The most recently stopped run, which may still be closing the webcam. */
    private var stoppedJob: Job? = null

    // start() and stop() are called on the main thread (see ScannerSession).
    override fun start() {
        if (captureJob != null) return
        val previous = stoppedJob
        captureJob = scope.launch {
            // webcam.image blocks and ignores cancellation, so a run stopped moments ago may
            // not have closed the webcam yet. Wait for it, or its close() would shut ours.
            previous?.join()
            capture()
        }
    }

    override fun stop() {
        stoppedJob = captureJob?.apply { cancel() } ?: stoppedJob
        captureJob = null
        frame.value = null
    }

    /**
     * The session has left the composition: stops the camera, in case its caller didn't,
     * and ends the scope. A run still waiting for a frame closes the webcam when it returns.
     */
    fun release() {
        stop()
        scope.cancel()
    }

    private suspend fun capture() {
        val webcam = try {
            nativeDriverInstalled
            Webcam.getDefault()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Also catches native-library load failures (an Error, not an Exception).
            reportError(CameraError.OpenFailed(t, mayBeAccessDenied = isMacOs))
            return
        }
        if (webcam == null) {
            reportError(CameraError.NoCamera(mayBeAccessDenied = isMacOs))
            return
        }
        try {
            if (!webcam.open()) {
                reportError(CameraError.OpenFailed(mayBeAccessDenied = isMacOs))
                return
            }
            reportError(null)
            // Finds every code in the frame, as ML Kit and AVFoundation do, not just the first.
            val reader = GenericMultipleBarcodeReader(MultiFormatReader())
            while (true) {
                val image = webcam.image
                // Stopped while waiting for that frame: don't draw it.
                currentCoroutineContext().ensureActive()
                if (image != null) {
                    frame.value = image.toComposeImageBitmap()
                    reader.decodeAll(image, formats).forEach { _results.tryEmit(it) }
                }
                delay(FrameIntervalMillis)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Without this the preview would just freeze.
            reportError(CameraError.Stopped(t))
        } finally {
            webcam.close()
            frame.value = null
        }
    }
}

private const val FrameIntervalMillis = 16L // ~60 fps ceiling; ZXing decode is the real throttle.

/**
 * macOS gates camera access per app, and the native driver reports a refusal as a missing
 * or unopenable camera; [CameraError.mayBeAccessDenied] lets the UI point to the setting.
 */
private val isMacOs = System.getProperty("os.name").orEmpty().startsWith("Mac")

/** Decode every symbol in one frame, restricted to [formats]; empty when none is found. */
internal fun GenericMultipleBarcodeReader.decodeAll(
    image: BufferedImage,
    formats: Set<BarcodeFormat>,
): List<Barcode> {
    // Formats ZXing can't decode are skipped. An empty hint list makes ZXing try
    // everything, so results are also filtered — you only get what you asked for.
    val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to formats.mapNotNull { it.toZxing() })
    val bitmap = BinaryBitmap(HybridBinarizer(BufferedImageLuminanceSource(image)))
    return try {
        decodeMultiple(bitmap, hints).mapNotNull { it.toDomain()?.takeIf { b -> b.format in formats } }
    } catch (_: NotFoundException) {
        emptyList()
    }
}

@Composable
public actual fun rememberScannerSession(initialFormats: Set<BarcodeFormat>): ScannerSession {
    val session = remember { DesktopScannerSession(initialFormats) }
    DisposableEffect(session) {
        onDispose { session.release() }
    }
    return session
}

@Composable
public actual fun CameraPreview(session: ScannerSession, modifier: Modifier) {
    if (session !is DesktopScannerSession) {
        Box(modifier) // Not ours (e.g. a test fake): there is no camera to show.
        return
    }
    val bitmap = session.frame.value
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            // Mirrored, like a mirror or any video-call app: a laptop webcam faces the user,
            // so moving a code left should move it left on screen. Only the drawing is
            // flipped; ZXing decodes the original frame.
            modifier = modifier.graphicsLayer { scaleX = -1f },
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(modifier) // Blank while the webcam warms up.
    }
}

// No logging library to tie the module to: standard error is where a desktop app's
// diagnostics go, and what a launcher or IDE shows.
internal actual fun logCameraError(error: CameraError) {
    System.err.println("Scanner: camera error: $error")
    error.cause?.printStackTrace()
}

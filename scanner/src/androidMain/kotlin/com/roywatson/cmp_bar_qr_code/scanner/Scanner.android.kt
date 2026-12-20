package com.roywatson.cmp_bar_qr_code.scanner

import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraState
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Android [ScannerSession]: holds the decoded-results stream and the live-settable
 * knobs. The camera itself is bound in [CameraPreview]; this type is just the
 * platform-agnostic contract's state.
 */
private class AndroidScannerSession(initialFormats: Set<BarcodeFormat>) : ScannerSession {
    private val _results = resultsFlow()
    override val results: Flow<Barcode> = _results

    // Backed by Compose state, so CameraPreview swaps the detector / reapplies the torch on change.
    override var formats: Set<BarcodeFormat> by mutableStateOf(initialFormats)
    override var torchOn: Boolean by mutableStateOf(false)
    override var cameraError: CameraError? by mutableStateOf(null)
        private set
    override var torchAvailable: Boolean by mutableStateOf(false)
        private set

    /** The camera is bound: clears any earlier error, and records whether it has a torch. */
    fun cameraBound(hasFlashUnit: Boolean) {
        reportError(null)
        torchAvailable = hasFlashUnit
    }

    /** Shows [error], or clears it when null, and logs it. */
    fun reportError(error: CameraError?) {
        error?.let(::logCameraError)
        cameraError = error
    }

    override fun start() {}   // CameraX binds to the composition lifecycle in CameraPreview.
    override fun stop() {}

    fun emit(barcode: Barcode) {
        if (barcode.format in formats) _results.tryEmit(barcode)
    }
}

@Composable
public actual fun rememberScannerSession(initialFormats: Set<BarcodeFormat>): ScannerSession =
    remember { AndroidScannerSession(initialFormats) }

@Composable
public actual fun CameraPreview(session: ScannerSession, modifier: Modifier) {
    if (session !is AndroidScannerSession) {
        Box(modifier) // Not ours (e.g. a test fake): there is no camera to show.
        return
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    // Bind the camera once. A format change swaps only the ML Kit detector (its formats are
    // fixed when it is created), so the camera stays bound and the preview doesn't blink.
    // Everything bound here is released in `finally`, when the preview leaves.
    LaunchedEffect(lifecycleOwner) {
        val cameraProvider = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            session.reportError(CameraError.OpenFailed(e))
            return@LaunchedEffect
        }
        // Prefer the back camera, the one meant for scanning. Otherwise any camera will do, as
        // the manifest says: a Chromebook or a tablet may have only a front or a USB one.
        // Ask, rather than read a missing camera from bindToLifecycle's exceptions: it throws
        // the same IllegalArgumentException for a camera setup the device can't support.
        val cameraSelector = try {
            if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                cameraProvider.availableCameraInfos.firstOrNull()?.cameraSelector
            }
        } catch (e: CameraInfoUnavailableException) {
            session.reportError(CameraError.OpenFailed(e))
            return@LaunchedEffect
        }
        if (cameraSelector == null) {
            session.reportError(CameraError.NoCamera())
            return@LaunchedEffect
        }
        val preview = Preview.Builder().build().apply {
            surfaceProvider = previewView.surfaceProvider
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        // Frames are analyzed off the main thread, one at a time.
        val analysisExecutor = Executors.newSingleThreadExecutor()
        try {
            camera = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                analysis,
            )
            session.cameraBound(hasFlashUnit = camera?.cameraInfo?.hasFlashUnit() == true)
            snapshotFlow { session.formats }.collectLatest { formats ->
                val scanner = BarcodeScanning.getClient(formats.toScannerOptions())
                analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    imageProxy.analyzeWith(scanner, session::emit)
                }
                try {
                    awaitCancellation()
                } finally {
                    // Close the detector once the analyzer has stopped handing it frames.
                    // ML Kit may still be working on the last one; that task then fails, and
                    // the frame is released in its completion listener all the same.
                    analysis.clearAnalyzer()
                    analysisExecutor.execute { scanner.close() }
                }
            }
        } catch (e: CancellationException) {
            throw e // The preview left the screen: not an error.
        } catch (e: Exception) {
            // A camera exists (checked above), so this is a failure to set it up, such as a
            // use-case combination the device can't support. Say so, rather than crash.
            session.reportError(CameraError.OpenFailed(e))
        } finally {
            cameraProvider.unbind(preview, analysis)
            camera = null
            // Queued detector closes still run after shutdown.
            analysisExecutor.shutdown()
        }
    }

    // CameraX reports the camera's state as it changes. Two things need it:
    // - Errors after binding: another app taking the camera, say. CameraX keeps trying to
    //   reopen it, so an error is shown until the camera opens again.
    // - The torch: CameraX turns it off whenever it closes the camera (the app going to the
    //   background, say), and leaves it off when the camera reopens. So apply the setting
    //   each time the camera opens, as well as whenever it changes.
    DisposableEffect(camera, lifecycleOwner) {
        val boundCamera = camera ?: return@DisposableEffect onDispose {}
        val cameraState = boundCamera.cameraInfo.cameraState
        var hasOpened = false
        // The same error comes with each state while CameraX retries: report it once.
        var reportedError: CameraState.StateError? = null
        val observer = Observer<CameraState> { state ->
            val error = state.error
            if (state.type == CameraState.Type.OPEN) {
                hasOpened = true
                reportedError = null
                session.reportError(null)
                boundCamera.cameraControl.enableTorch(session.torchOn)
            } else if (error != null && error != reportedError) {
                reportedError = error
                session.reportError(error.toCameraError(wasOpen = hasOpened))
            }
        }
        cameraState.observe(lifecycleOwner, observer)
        onDispose { cameraState.removeObserver(observer) }
    }

    LaunchedEffect(session.torchOn) {
        camera?.cameraControl?.enableTorch(session.torchOn)
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/**
 * Feed one camera frame to ML Kit, emit any decoded symbols, and release the frame.
 * ML Kit decodes asynchronously; the frame stays open until its task completes. A frame
 * that fails to decode is simply skipped — the next one arrives a few milliseconds later.
 *
 * The listeners run on whichever ML Kit thread finishes the task, not on the main thread
 * (the `Task` default). The camera has only a few analysis buffers: if releasing a frame
 * had to wait for the main thread, a busy main thread (a debugger attached, a slow
 * recomposition) would leave them all held, and the camera, preview included, would stall.
 */
private fun ImageProxy.analyzeWith(scanner: BarcodeScanner, onBarcode: (Barcode) -> Unit) {
    val mediaImage = image
    if (mediaImage == null) {
        close()
        return
    }
    val input = InputImage.fromMediaImage(mediaImage, imageInfo.rotationDegrees)
    scanner.process(input)
        .addOnSuccessListener(DirectExecutor) { results ->
            results.forEach { it.toDomain()?.let(onBarcode) }
        }
        .addOnCompleteListener(DirectExecutor) { close() }
}

/**
 * Maps a CameraX camera error to ours: [CameraError.InUse] when another app has the camera,
 * otherwise a failure to open or a stop, depending on whether the camera had opened.
 */
internal fun CameraState.StateError.toCameraError(wasOpen: Boolean): CameraError = when (code) {
    CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE -> CameraError.InUse
    else -> {
        // The code (a CameraState.ERROR_* constant) is what a log reader needs.
        val detail = IllegalStateException("CameraX camera error $code", cause)
        if (wasOpen) CameraError.Stopped(detail) else CameraError.OpenFailed(detail)
    }
}

/** Runs a listener on the thread that completes the task. */
private val DirectExecutor = Executor(Runnable::run)

internal actual fun logCameraError(error: CameraError) {
    Log.w(LogTag, "Camera error: $error", error.cause)
}

private const val LogTag = "Scanner"

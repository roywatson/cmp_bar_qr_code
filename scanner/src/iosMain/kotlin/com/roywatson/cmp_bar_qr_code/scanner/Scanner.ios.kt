package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.Flow
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureSessionErrorKey
import platform.AVFoundation.AVCaptureSessionInterruptionEndedNotification
import platform.AVFoundation.AVCaptureSessionInterruptionReasonKey
import platform.AVFoundation.AVCaptureSessionRuntimeErrorNotification
import platform.AVFoundation.AVCaptureSessionWasInterruptedNotification
import platform.AVFoundation.AVErrorMediaServicesWereReset
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureTorchModeOff
import platform.AVFoundation.AVCaptureTorchModeOn
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectType
import platform.AVFoundation.hasTorch
import platform.AVFoundation.torchMode
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSError
import platform.Foundation.NSLog
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.QuartzCore.CATransaction
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceOrientationDidChangeNotification
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

/**
 * iOS [ScannerSession]: an [AVCaptureSession] whose [AVCaptureMetadataOutput] streams
 * decoded symbols. The camera preview is rendered by [CameraPreview]; everything above
 * the [ScannerSession] contract stays in common code.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class IosScannerSession(initialFormats: Set<BarcodeFormat>) : ScannerSession {

    val captureSession = AVCaptureSession()

    // All capture-session and device work happens on this serial queue, as Apple
    // recommends: opening the camera can block, and the queue keeps changes in order.
    // `device`, `configured` and `detectorTypes` are only touched on it. The main-thread
    // settings (`formats`, `torchOn`) are read on the main thread and passed in.
    private val sessionQueue = dispatch_queue_create("com.roywatson.scanner.session", null)
    private val metadataOutput = AVCaptureMetadataOutput()
    private var device: AVCaptureDevice? = null
    private var configured = false

    /** The types the detector is set up for. Only ever widened: see [applyFormats]. */
    private var detectorTypes: Set<AVMetadataObjectType> = emptySet()

    private val _results = resultsFlow()
    override val results: Flow<Barcode> = _results

    // Called on the main queue, where formats is also set (see ScannerSession).
    private val delegate = MetadataDelegate { barcode ->
        barcode.normalizedFor(formats)?.let { _results.tryEmit(it) }
    }

    val previewLayer: AVCaptureVideoPreviewLayer by lazy {
        AVCaptureVideoPreviewLayer(session = captureSession).apply {
            videoGravity = AVLayerVideoGravityResizeAspectFill
        }
    }

    override var formats: Set<BarcodeFormat> = initialFormats
        set(value) {
            // Callers may set an equal set on every recomposition; only a real change
            // should touch the running capture session.
            if (value == field) return
            field = value
            dispatch_async(sessionQueue) { if (configured) applyFormats(value) }
        }

    override var torchOn: Boolean = false
        set(value) {
            if (value == field) return
            field = value
            dispatch_async(sessionQueue) { applyTorch(value) }
        }

    override var cameraError: CameraError? by mutableStateOf(null)
        private set

    override var torchAvailable: Boolean by mutableStateOf(false)
        private set

    /**
     * True once the camera is attached, which is when [previewLayer] gets the connection
     * whose rotation [PreviewUIView] sets. Observable from Compose.
     */
    var previewConnected: Boolean by mutableStateOf(false)
        private set

    /** Whether the caller wants the camera running: between [start] and [stop]. Main thread only. */
    private var shouldRun = false

    // startRunning / stopRunning are idempotent, so no need to probe the running state.
    override fun start() {
        shouldRun = true
        // A later change to either is queued by its setter, after this.
        val formats = formats
        val torchOn = torchOn
        dispatch_async(sessionQueue) {
            configureIfNeeded(formats)
            if (configured) {
                captureSession.startRunning()
                // The torch only lights on a running session, so (re)apply it now — this
                // also honours a torchOn set before the camera was configured.
                applyTorch(torchOn)
                // Running again clears a runtime error. (While another app has the camera
                // the session doesn't run, and its error stays.)
                if (captureSession.running) postCameraError(null)
            }
        }
    }

    override fun stop() {
        shouldRun = false
        dispatch_async(sessionQueue) { captureSession.stopRunning() }
    }

    /**
     * Starts reporting what happens to the running camera: runtime errors, and
     * interruptions such as another app taking it. Call [stopObservingSession] to stop.
     */
    fun observeSession() {
        val center = NSNotificationCenter.defaultCenter
        fun observe(name: String?, handle: (NSNotification?) -> Unit): NSObjectProtocol =
            center.addObserverForName(
                name = name,
                `object` = captureSession,
                queue = NSOperationQueue.mainQueue,
                usingBlock = handle,
            )
        sessionObservers = listOf(
            observe(AVCaptureSessionRuntimeErrorNotification) { note ->
                onRuntimeError(note?.userInfo?.get(AVCaptureSessionErrorKey) as? NSError)
            },
            observe(AVCaptureSessionWasInterruptedNotification) { note ->
                val reason = note?.userInfo?.get(AVCaptureSessionInterruptionReasonKey) as? NSNumber
                interruptionError(reason?.longValue)?.let(::postCameraError)
            },
            // The session resumes by itself.
            observe(AVCaptureSessionInterruptionEndedNotification) { postCameraError(null) },
        )
    }

    fun stopObservingSession() {
        sessionObservers.forEach(NSNotificationCenter.defaultCenter::removeObserver)
        sessionObservers = emptyList()
    }

    private var sessionObservers: List<NSObjectProtocol> = emptyList()

    private fun onRuntimeError(error: NSError?) {
        postCameraError(runtimeError(error))
        // As Apple advises: after a media services reset, the session can simply be
        // started again, if it should be running. start() clears the error once it runs.
        if (error?.code == AVErrorMediaServicesWereReset && shouldRun) start()
    }

    /** Runs on [sessionQueue]. */
    private fun configureIfNeeded(formats: Set<BarcodeFormat>) {
        if (configured) return
        val camera = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        if (camera == null) {
            postCameraError(CameraError.NoCamera())
            return
        }
        val input = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            AVCaptureDeviceInput.deviceInputWithDevice(camera, error.ptr) ?: run {
                postCameraError(openError(error.value))
                return
            }
        }
        if (!captureSession.canAddInput(input) || !captureSession.canAddOutput(metadataOutput)) {
            val detail = IllegalStateException("AVCaptureSession can't add the camera or the metadata output")
            postCameraError(CameraError.OpenFailed(detail))
            return
        }

        captureSession.beginConfiguration()
        captureSession.addInput(input)
        captureSession.addOutput(metadataOutput)
        // Delegate must be set (and object types read) only after the output is added.
        metadataOutput.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
        device = camera
        val hasTorch = camera.hasTorch
        applyFormats(formats)
        captureSession.commitConfiguration()
        dispatch_async(dispatch_get_main_queue()) {
            torchAvailable = hasTorch
            previewConnected = true
        }
        configured = true
        postCameraError(null)
    }

    /**
     * Runs on [sessionQueue]. Changing `metadataObjectTypes` on a running session rebuilds
     * the capture pipeline, which blinks the preview. So the detector's types are only
     * ever added to, never removed: results are filtered by [formats] anyway (in
     * [normalizedFor]), so a narrower set, such as QR only, needs no change here.
     */
    private fun applyFormats(formats: Set<BarcodeFormat>) {
        val available = metadataOutput.availableMetadataObjectTypes
        // Only request types the hardware actually offers, or AVFoundation throws.
        val wanted = formats.mapNotNull { it.toMetadataType() }.filter { available.contains(it) }
        if (detectorTypes.containsAll(wanted)) return
        detectorTypes = detectorTypes + wanted
        metadataOutput.metadataObjectTypes = detectorTypes.toList()
    }

    /**
     * Logs [error], and sets [cameraError] to it (null clears it) on the main thread, as it
     * is Compose state.
     */
    private fun postCameraError(error: CameraError?) {
        error?.let(::logCameraError)
        dispatch_async(dispatch_get_main_queue()) { cameraError = error }
    }

    /** Runs on [sessionQueue]. */
    private fun applyTorch(on: Boolean) {
        val camera = device ?: return
        if (!camera.hasTorch) return
        if (camera.lockForConfiguration(null)) {
            camera.torchMode = if (on) AVCaptureTorchModeOn else AVCaptureTorchModeOff
            camera.unlockForConfiguration()
        }
    }
}

/** Bridges AVFoundation's Obj-C delegate callback into a plain Kotlin lambda. */
private class MetadataDelegate(
    private val onBarcode: (Barcode) -> Unit,
) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection,
    ) {
        didOutputMetadataObjects.forEach { obj ->
            val code = obj as? AVMetadataMachineReadableCodeObject ?: return@forEach
            val value = code.stringValue ?: return@forEach
            code.type.toBarcodeFormat()?.let { onBarcode(Barcode(it, value)) }
        }
    }
}

@Composable
public actual fun rememberScannerSession(initialFormats: Set<BarcodeFormat>): ScannerSession {
    val session = remember { IosScannerSession(initialFormats) }
    DisposableEffect(session) {
        session.observeSession()
        onDispose {
            // Its caller may not have stopped it: don't leave the camera running.
            session.stop()
            session.stopObservingSession()
        }
    }
    return session
}

@OptIn(ExperimentalForeignApi::class)
@Composable
public actual fun CameraPreview(session: ScannerSession, modifier: Modifier) {
    if (session !is IosScannerSession) {
        Box(modifier) // Not ours (e.g. a test fake): there is no camera to show.
        return
    }
    UIKitView(
        factory = { PreviewUIView(session.previewLayer) },
        modifier = modifier,
        // The layer has no connection to rotate until the camera is attached, which is
        // usually after the first layout.
        update = { view -> if (session.previewConnected) view.updateRotation() },
        onRelease = { view -> view.release() },
    )
}

/**
 * A UIView that keeps the capture preview layer sized to its bounds and the right way up.
 * The layer doesn't turn its image when the interface rotates, so without
 * [updateRotation] the preview is sideways in landscape.
 */
@OptIn(ExperimentalForeignApi::class)
private class PreviewUIView(
    private val previewLayer: AVCaptureVideoPreviewLayer,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    // A 180° turn (landscape left to landscape right) doesn't change our bounds, so
    // layoutSubviews doesn't run; listen for device rotation too. Dispatched once more so
    // it runs after UIKit has updated the interface orientation for the same event.
    private val orientationObserver = NSNotificationCenter.defaultCenter.addObserverForName(
        name = UIDeviceOrientationDidChangeNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue,
    ) { _ -> dispatch_async(dispatch_get_main_queue()) { updateRotation() } }

    init {
        layer.addSublayer(previewLayer)
        UIDevice.currentDevice.beginGeneratingDeviceOrientationNotifications()
    }

    fun release() {
        NSNotificationCenter.defaultCenter.removeObserver(orientationObserver)
        UIDevice.currentDevice.endGeneratingDeviceOrientationNotifications()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // Resize without an implicit animation, so the preview doesn't lag rotations.
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        previewLayer.setFrame(bounds)
        CATransaction.commit()
        updateRotation()
    }

    /**
     * Turns the back camera's image upright for the current interface orientation. The
     * sensor's natural orientation is landscape-right (0°); portrait is a quarter turn.
     */
    fun updateRotation() {
        val connection = previewLayer.connection ?: return
        val angle = when (window?.windowScene?.interfaceOrientation) {
            UIInterfaceOrientationLandscapeRight -> 0.0
            UIInterfaceOrientationLandscapeLeft -> 180.0
            UIInterfaceOrientationPortraitUpsideDown -> 270.0
            else -> 90.0 // Portrait, or not in a window yet.
        }
        if (connection.isVideoRotationAngleSupported(angle)) {
            connection.videoRotationAngle = angle
        }
    }
}

internal actual fun logCameraError(error: CameraError) {
    NSLog("Scanner: camera error: %@", error.toString())
}

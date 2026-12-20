package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow

/**
 * The platform camera pipeline, expressed as a common contract. Common code talks to
 * this interface only; the platform `actual`s implement it (build the camera, run the
 * native detector, map results to [Barcode]). Nothing platform-specific leaks above it.
 *
 * Use it from the main thread, as Compose does: set its properties and call [start] and
 * [stop] there.
 */
public interface ScannerSession {
    /**
     * Decoded symbols as they are detected. A hot stream: it emits only while the camera
     * is running, and a collector sees only what is decoded after it starts collecting.
     */
    public val results: Flow<Barcode>

    /**
     * Which symbologies to detect. Can be changed while the camera runs: the change applies
     * from the next frames, without restarting the camera. Setting an equal set does nothing,
     * so it is safe to set on every recomposition.
     */
    public var formats: Set<BarcodeFormat>

    /** Torch / flashlight. Has no effect unless [torchAvailable]. */
    public var torchOn: Boolean

    /**
     * Whether the running camera has a torch. False until the camera starts, and always
     * false on desktop. Observable from Compose.
     */
    public val torchAvailable: Boolean get() = false

    /**
     * Why the camera can't run, or null while all is well. Observable from Compose. Some
     * errors clear by themselves, such as [CameraError.InUse] once the camera is free.
     */
    public val cameraError: CameraError? get() = null

    /**
     * Start and stop the camera. On Android the camera is bound to [CameraPreview]'s
     * lifecycle instead, so these do nothing there.
     */
    public fun start()
    public fun stop()
}

/**
 * Why the camera can't run. The UI turns it into a message, so the platform layer has no
 * user-facing text. The sessions log each error, with its [cause], as they raise it.
 */
public sealed interface CameraError {
    /** What went wrong underneath, where there is something to say. For logs, not for display. */
    public val cause: Throwable? get() = null

    /**
     * True where the OS asks for camera access by itself and reports a refusal as this
     * error, so the user should be pointed to the privacy settings. Only macOS does this:
     * on Android and iOS the app asks for permission before the camera starts.
     */
    public val mayBeAccessDenied: Boolean get() = false

    /** No camera was found. */
    public data class NoCamera(override val mayBeAccessDenied: Boolean = false) : CameraError

    /** A camera exists but couldn't be opened or set up. */
    public data class OpenFailed(
        override val cause: Throwable? = null,
        override val mayBeAccessDenied: Boolean = false,
    ) : CameraError

    /** The camera was running and stopped unexpectedly. */
    public data class Stopped(override val cause: Throwable) : CameraError

    /**
     * Another app has the camera, such as a second app in Split View on an iPad. Clears
     * once the camera is free again. Android and iOS only: desktop drivers can't tell.
     */
    public data object InUse : CameraError
}

/** Writes [error] to the platform log, with its cause. The UI shows the error without detail. */
internal expect fun logCameraError(error: CameraError)

/**
 * Creates the platform camera pipeline, scoped to the composition, initially
 * detecting [initialFormats]. Change [ScannerSession.formats] afterwards to reconfigure.
 * When it leaves the composition the camera is stopped, even if [ScannerSession.stop]
 * wasn't called.
 */
@Composable
public expect fun rememberScannerSession(initialFormats: Set<BarcodeFormat> = CommonFormats): ScannerSession

/**
 * Renders the native camera preview surface for [session]. A session that wasn't made
 * by [rememberScannerSession] (a test fake, say) has no camera, so it renders as an
 * empty box rather than failing.
 */
@Composable
public expect fun CameraPreview(session: ScannerSession, modifier: Modifier = Modifier)

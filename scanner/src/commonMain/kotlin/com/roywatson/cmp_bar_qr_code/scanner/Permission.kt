package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable

/** Camera authorization state, normalized across platforms. */
public enum class CameraPermission {
    /** The app may use the camera. */
    Granted,

    /** The user refused. See [CameraPermissionController.canAskAgain] for what can follow. */
    Denied,

    /**
     * Not granted, and not known to be refused. On Android this also covers an earlier
     * refusal once the app has restarted: Android can't tell the two apart without asking.
     */
    NotDetermined,
}

/**
 * The one genuinely irreducible platform difference: Android runtime permission,
 * iOS `AVCaptureDevice` authorization. On desktop [status] is always
 * [CameraPermission.Granted]: Windows and Linux don't gate the camera per app, and macOS
 * asks by itself the first time the camera opens, so a refusal there shows up as a
 * camera error instead.
 */
public interface CameraPermissionController {
    /** Current state. Observable from Compose, and refreshed when the app returns to the foreground. */
    public val status: CameraPermission

    /**
     * Whether [request] can still show the system prompt. False once the user has
     * denied for good — from then on only [openSettings] can grant access.
     */
    public val canAskAgain: Boolean

    /**
     * Shows the system prompt and suspends until the user answers, then returns the new
     * [status]. Returns straight away if access is already granted, or, once the user has
     * refused for good, with [CameraPermission.Denied] and no prompt.
     */
    public suspend fun request(): CameraPermission

    /** Opens this app's page in the system settings, where the user can grant access. */
    public fun openSettings()
}

@Composable
public expect fun rememberCameraPermissionController(): CameraPermissionController

package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable

// Windows and Linux don't gate camera access per app. macOS does, but it asks by itself
// the first time the camera opens (using NSCameraUsageDescription in the packaged app,
// or on behalf of the terminal/IDE under `gradlew run`); a refusal surfaces as a
// ScannerSession.cameraError with mayBeAccessDenied set, and the screen points the user
// to System Settings.
private object DesktopCameraPermissionController : CameraPermissionController {
    override val status: CameraPermission = CameraPermission.Granted
    override val canAskAgain: Boolean = false
    override suspend fun request(): CameraPermission = CameraPermission.Granted
    override fun openSettings() {} // Never needed: status is always Granted.
}

@Composable
public actual fun rememberCameraPermissionController(): CameraPermissionController =
    DesktopCameraPermissionController

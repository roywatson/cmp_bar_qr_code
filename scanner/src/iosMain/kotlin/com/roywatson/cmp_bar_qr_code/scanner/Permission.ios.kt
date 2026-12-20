package com.roywatson.cmp_bar_qr_code.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

@Composable
public actual fun rememberCameraPermissionController(): CameraPermissionController {
    val statusState = remember { mutableStateOf(currentCameraPermission()) }

    // The user may have changed access in Settings while we were away.
    LifecycleResumeEffect(Unit) {
        statusState.value = currentCameraPermission()
        onPauseOrDispose {}
    }

    return remember {
        object : CameraPermissionController {
            override val status: CameraPermission get() = statusState.value

            // iOS shows its prompt exactly once; after that only Settings can change it.
            override val canAskAgain: Boolean
                get() = statusState.value == CameraPermission.NotDetermined

            override suspend fun request(): CameraPermission {
                if (statusState.value == CameraPermission.Granted) return CameraPermission.Granted
                return suspendCancellableCoroutine { cont ->
                    AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                        val result =
                            if (granted) CameraPermission.Granted else CameraPermission.Denied
                        dispatch_async(dispatch_get_main_queue()) { statusState.value = result }
                        cont.resume(result)
                    }
                }
            }

            override fun openSettings() {
                val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
                UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null)
            }
        }
    }
}

private fun currentCameraPermission(): CameraPermission =
    when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
        AVAuthorizationStatusAuthorized -> CameraPermission.Granted
        AVAuthorizationStatusNotDetermined -> CameraPermission.NotDetermined
        else -> CameraPermission.Denied
    }

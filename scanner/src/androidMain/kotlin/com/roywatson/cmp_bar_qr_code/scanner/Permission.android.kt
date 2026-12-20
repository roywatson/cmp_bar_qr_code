package com.roywatson.cmp_bar_qr_code.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CompletableDeferred

@Composable
public actual fun rememberCameraPermissionController(): CameraPermissionController {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // Saveable, so a denial survives rotation instead of re-prompting.
    val statusState = rememberSaveable { mutableStateOf(context.cameraPermissionStatus()) }
    val pending = remember { PendingRequest() }

    // Android only lets us re-prompt after a denial while it still wants a rationale;
    // after a second denial the system dialog no longer appears. The rationale flag isn't
    // observable, so mirror it in state: a second denial leaves the status unchanged
    // (Denied -> Denied), and without this the screen would never recompose to offer Settings.
    fun canAskAgainNow(status: CameraPermission): Boolean =
        status == CameraPermission.NotDetermined ||
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
    val canAskAgainState = remember { mutableStateOf(canAskAgainNow(statusState.value)) }

    // The user may have granted (or revoked) access in Settings while we were away.
    LifecycleResumeEffect(Unit) {
        val current = context.cameraPermissionStatus()
        if (current == CameraPermission.Granted || statusState.value == CameraPermission.Granted) {
            statusState.value = current
        }
        canAskAgainState.value = canAskAgainNow(statusState.value)
        onPauseOrDispose {}
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val result = if (granted) CameraPermission.Granted else CameraPermission.Denied
        statusState.value = result
        canAskAgainState.value = canAskAgainNow(result)
        pending.deferred?.complete(result)
        pending.deferred = null
    }

    return remember {
        object : CameraPermissionController {
            override val status: CameraPermission get() = statusState.value

            override val canAskAgain: Boolean get() = canAskAgainState.value

            override suspend fun request(): CameraPermission {
                if (statusState.value == CameraPermission.Granted) return CameraPermission.Granted
                // A request is already showing (a double tap, say): wait for its answer.
                pending.deferred?.let { return it.await() }
                val deferred = CompletableDeferred<CameraPermission>()
                pending.deferred = deferred
                launcher.launch(Manifest.permission.CAMERA)
                return deferred.await()
            }

            override fun openSettings() {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}

/** The request waiting for the system dialog's answer. Nothing draws from it, so it isn't snapshot state. */
private class PendingRequest {
    var deferred: CompletableDeferred<CameraPermission>? = null
}

private fun Context.cameraPermissionStatus(): CameraPermission =
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        CameraPermission.Granted
    } else {
        CameraPermission.NotDetermined
    }

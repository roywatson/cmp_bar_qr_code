package com.roywatson.cmp_bar_qr_code

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.roywatson.cmp_bar_qr_code.resources.Res
import com.roywatson.cmp_bar_qr_code.resources.permission_allow
import com.roywatson.cmp_bar_qr_code.resources.permission_open_settings
import com.roywatson.cmp_bar_qr_code.resources.permission_required
import com.roywatson.cmp_bar_qr_code.scanner.CameraPermission
import com.roywatson.cmp_bar_qr_code.scanner.CameraPermissionController
import com.roywatson.cmp_bar_qr_code.scanner.rememberCameraPermissionController
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun App() = AppTheme {
    val permission = rememberCameraPermissionController()
    when (permission.status) {
        CameraPermission.Granted -> ScannerScreen(Modifier.fillMaxSize())
        else -> PermissionGate(permission)
    }
}

/** Material 3, following the system's light or dark setting. */
@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
        content = content,
    )
}

/** Asks for camera access, and explains what to do when it's refused. Internal for its tests. */
@Composable
internal fun PermissionGate(controller: CameraPermissionController) {
    // Prompt automatically only once; after a denial, wait for the user to act. Saved, so a
    // rotation while the prompt is showing doesn't ask again: Android answers a second
    // request made during the first with an instant denial.
    var prompted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!prompted && controller.status == CameraPermission.NotDetermined) {
            prompted = true
            controller.request()
        }
    }
    val scope = rememberCoroutineScope()

    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(Res.string.permission_required),
                textAlign = TextAlign.Center,
            )
            if (controller.status == CameraPermission.Denied) {
                if (controller.canAskAgain) {
                    Button(onClick = { scope.launch { controller.request() } }) {
                        Text(stringResource(Res.string.permission_allow))
                    }
                } else {
                    Button(onClick = controller::openSettings) {
                        Text(stringResource(Res.string.permission_open_settings))
                    }
                }
            }
        }
    }
}

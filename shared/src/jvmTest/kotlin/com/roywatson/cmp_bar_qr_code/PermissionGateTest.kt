package com.roywatson.cmp_bar_qr_code

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.roywatson.cmp_bar_qr_code.scanner.CameraPermission
import com.roywatson.cmp_bar_qr_code.scanner.CameraPermissionController
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The screen shown before the camera, run on the desktop JVM against a fake controller.
 * What it decides is common; the platform controllers underneath are checked on devices.
 */
@OptIn(ExperimentalTestApi::class)
class PermissionGateTest {

    @Test
    fun asksOnItsOwnOnceWhenNotYetAsked() = runComposeUiTest {
        val controller = FakePermissionController(CameraPermission.NotDetermined)
        setContent { PermissionGate(controller) }
        waitForIdle()

        assertEquals(1, controller.requests)
        // The system dialog is showing: nothing to tap yet.
        onNodeWithText("Allow camera access").assertDoesNotExist()
        onNodeWithText("Open settings").assertDoesNotExist()
    }

    @Test
    fun doesNotAskAgainAfterRecreation() = runComposeUiTest {
        // As when the phone rotates while the system dialog is showing.
        val controller = FakePermissionController(CameraPermission.NotDetermined)
        val recreation = Recreation(this)
        recreation.setContent { PermissionGate(controller) }
        waitForIdle()

        recreation.recreate()

        assertEquals(1, controller.requests)
    }

    @Test
    fun doesNotAskOnItsOwnAfterARefusal() = runComposeUiTest {
        val controller = FakePermissionController(CameraPermission.Denied)
        setContent { PermissionGate(controller) }
        waitForIdle()

        assertEquals(0, controller.requests)
    }

    @Test
    fun aRefusalOffersToAskAgainWhileTheSystemCan() = runComposeUiTest {
        val controller = FakePermissionController(CameraPermission.Denied, canAskAgain = true)
        setContent { PermissionGate(controller) }

        onNodeWithText("Open settings").assertDoesNotExist()
        onNodeWithText("Allow camera access").performClick()
        waitForIdle()

        assertEquals(1, controller.requests)
    }

    @Test
    fun aRefusalForGoodOffersTheSettings() = runComposeUiTest {
        val controller = FakePermissionController(CameraPermission.Denied, canAskAgain = false)
        setContent { PermissionGate(controller) }

        onNodeWithText("Allow camera access").assertDoesNotExist()
        onNodeWithText("Open settings").performClick()

        assertEquals(1, controller.settingsOpened)
    }

    @Test
    fun theButtonFollowsTheController() = runComposeUiTest {
        // Android only learns that a refusal is final after the next one.
        val controller = FakePermissionController(CameraPermission.Denied, canAskAgain = true)
        setContent { PermissionGate(controller) }
        onNodeWithText("Allow camera access").assertExists()

        controller.canAskAgain = false

        onNodeWithText("Allow camera access").assertDoesNotExist()
        onNodeWithText("Open settings").assertExists()
    }
}

/** Counts requests and visits to the settings; the test sets the status and whether it can ask. */
private class FakePermissionController(
    status: CameraPermission,
    canAskAgain: Boolean = true,
) : CameraPermissionController {
    override var status: CameraPermission by mutableStateOf(status)
    override var canAskAgain: Boolean by mutableStateOf(canAskAgain)

    var requests = 0
        private set
    var settingsOpened = 0
        private set

    /** Answers at once, leaving the status as it is: the tests are about what the screen asks. */
    override suspend fun request(): CameraPermission {
        requests++
        return status
    }

    override fun openSettings() {
        settingsOpened++
    }
}

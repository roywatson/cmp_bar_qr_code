package com.roywatson.cmp_bar_qr_code

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.roywatson.cmp_bar_qr_code.scanner.Barcode
import com.roywatson.cmp_bar_qr_code.scanner.BarcodeFormat
import com.roywatson.cmp_bar_qr_code.scanner.CameraError
import com.roywatson.cmp_bar_qr_code.scanner.CommonFormats
import com.roywatson.cmp_bar_qr_code.scanner.QrOnly
import com.roywatson.cmp_bar_qr_code.scanner.ScanFeedback
import com.roywatson.cmp_bar_qr_code.scanner.ScannerSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The common scanner UI, run on the desktop JVM against a fake camera. The same screen
 * runs on every platform, so this covers what the user sees everywhere; the platform
 * cameras are covered by the scanner module's tests and by running the apps.
 */
@OptIn(ExperimentalTestApi::class)
class ScannerScreenTest {

    @Test
    fun startsTheCameraWhileShown() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)
        waitForIdle()
        assertTrue(session.running)
    }

    @Test
    fun showsTheSymbologyAndValueOfAScan() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)

        scan(session, Barcode(BarcodeFormat.EAN_13, "4006381333931"))

        onNodeWithText("EAN-13").assertIsDisplayed()
        onNodeWithText("4006381333931").assertIsDisplayed()
    }

    @Test
    fun eachNewScanIsConfirmedWithSound() = runComposeUiTest {
        val session = FakeScannerSession()
        val feedback = RecordingFeedback()
        showScreen(session, feedback)

        scan(session, Barcode(BarcodeFormat.QR_CODE, "first"))
        scan(session, Barcode(BarcodeFormat.QR_CODE, "second"))
        waitForIdle()

        assertEquals(listOf(true, true), feedback.confirmations)
    }

    @Test
    fun aCodeStillInViewIsConfirmedOnce() = runComposeUiTest {
        val session = FakeScannerSession()
        val feedback = RecordingFeedback()
        showScreen(session, feedback)

        // Detectors report a code on every frame while it's in view.
        repeat(3) { scan(session, Barcode(BarcodeFormat.QR_CODE, "same")) }
        waitForIdle()

        assertEquals(listOf(true), feedback.confirmations)
    }

    @Test
    fun turningBeepOffConfirmsWithoutSound() = runComposeUiTest {
        val session = FakeScannerSession()
        val feedback = RecordingFeedback()
        showScreen(session, feedback)

        onNodeWithText("Beep").performClick()
        waitForIdle() // Let the screen recompose with the new setting.
        scan(session, Barcode(BarcodeFormat.QR_CODE, "quiet"))
        waitForIdle()

        assertEquals(listOf(false), feedback.confirmations)
    }

    @Test
    fun qrOnlyNarrowsTheFormatsAndBack() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)

        onNodeWithText("QR only").performClick()
        waitForIdle()
        assertEquals(QrOnly, session.formats)

        onNodeWithText("QR only").performClick()
        waitForIdle()
        assertEquals(CommonFormats, session.formats)
    }

    @Test
    fun aResultTheNewFormatsExcludeIsCleared() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)
        scan(session, Barcode(BarcodeFormat.CODE_128, "ABC-123"))
        onNodeWithText("ABC-123").assertIsDisplayed()

        onNodeWithText("QR only").performClick()

        onNodeWithText("ABC-123").assertDoesNotExist()
    }

    @Test
    fun aResultTheNewFormatsStillIncludeStays() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)
        scan(session, Barcode(BarcodeFormat.QR_CODE, "https://example.com"))

        onNodeWithText("QR only").performClick()
        waitForIdle()

        onNodeWithText("https://example.com").assertIsDisplayed()
    }

    @Test
    fun theResultSurvivesRecreation() = runComposeUiTest {
        val session = FakeScannerSession()
        val recreation = Recreation(this)
        recreation.setContent { ScannerScreen(session = session, feedback = RecordingFeedback()) }
        scan(session, Barcode(BarcodeFormat.EAN_13, "4006381333931"))
        onNodeWithText("4006381333931").assertIsDisplayed()

        recreation.recreate()

        onNodeWithText("EAN-13").assertIsDisplayed()
        onNodeWithText("4006381333931").assertIsDisplayed()
    }

    @Test
    fun torchToggleAppearsOnlyWithATorch() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)
        onNodeWithText("Torch").assertDoesNotExist()

        session.torchAvailable = true
        onNodeWithText("Torch").performClick()
        waitForIdle()

        assertTrue(session.torchOn)
    }

    @Test
    fun showsEachCameraError() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)

        session.cameraError = CameraError.NoCamera()
        onNodeWithText("No camera available on this device.").assertIsDisplayed()

        session.cameraError = CameraError.OpenFailed()
        onNodeWithText("Couldn't open the camera.").assertIsDisplayed()

        session.cameraError = CameraError.Stopped(IllegalStateException("unplugged"))
        onNodeWithText("The camera stopped unexpectedly.").assertIsDisplayed()

        session.cameraError = CameraError.InUse
        onNodeWithText("Another app is using the camera.").assertIsDisplayed()

        session.cameraError = null
        onNodeWithText("Another app is using the camera.").assertDoesNotExist()
    }

    @Test
    fun pointsToPrivacySettingsOnlyWhenAccessMayBeDenied() = runComposeUiTest {
        val session = FakeScannerSession()
        showScreen(session)

        session.cameraError = CameraError.NoCamera()
        onNodeWithText("System Settings", substring = true).assertDoesNotExist()

        session.cameraError = CameraError.NoCamera(mayBeAccessDenied = true)
        onNodeWithText("System Settings", substring = true).assertIsDisplayed()
    }

    @Test
    fun stopsTheCameraWhenRemoved() = runComposeUiTest {
        val session = FakeScannerSession()
        var shown by mutableStateOf(true)
        setContent { if (shown) ScannerScreen(session = session, feedback = RecordingFeedback()) }
        waitForIdle()

        shown = false
        waitForIdle()

        assertFalse(session.running)
    }
}

/** Shows the screen on fakes: no camera, and no vibration or sound during the test run. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.showScreen(
    session: FakeScannerSession,
    feedback: RecordingFeedback = RecordingFeedback(),
) {
    setContent { ScannerScreen(session = session, feedback = feedback) }
}

/** Waits until the screen is collecting results, as a real camera's would be, then delivers [barcode]. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.scan(session: FakeScannerSession, barcode: Barcode) {
    waitUntil { session.emitted.subscriptionCount.value > 0 }
    session.emitted.tryEmit(barcode)
}

/** Records each confirmation's `withSound` instead of vibrating or beeping. */
private class RecordingFeedback : ScanFeedback {
    val confirmations = mutableListOf<Boolean>()

    override fun confirm(withSound: Boolean) {
        confirmations += withSound
    }
}

/** A [ScannerSession] with no camera: the test pushes results and errors into it. */
private class FakeScannerSession : ScannerSession {
    val emitted = MutableSharedFlow<Barcode>(extraBufferCapacity = 8)
    override val results: Flow<Barcode> = emitted

    override var formats: Set<BarcodeFormat> by mutableStateOf(CommonFormats)
    override var torchOn: Boolean by mutableStateOf(false)
    override var torchAvailable: Boolean by mutableStateOf(false)
    override var cameraError: CameraError? by mutableStateOf(null)

    var running = false
        private set

    override fun start() {
        running = true
    }

    override fun stop() {
        running = false
    }
}

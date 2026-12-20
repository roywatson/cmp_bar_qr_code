package com.roywatson.cmp_bar_qr_code.scanner

import androidx.camera.core.CameraState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** How CameraX's camera-state errors become [CameraError]s. */
class CameraErrorMappingTest {

    @Test
    fun anotherAppHoldingTheCameraIsInUse() {
        for (code in listOf(CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE)) {
            assertEquals(CameraError.InUse, CameraState.StateError.create(code).toCameraError(wasOpen = false))
            assertEquals(CameraError.InUse, CameraState.StateError.create(code).toCameraError(wasOpen = true))
        }
    }

    @Test
    fun otherErrorsBeforeOpeningAreOpenFailures() {
        val error = CameraState.StateError.create(CameraState.ERROR_CAMERA_DISABLED)
        assertIs<CameraError.OpenFailed>(error.toCameraError(wasOpen = false))
    }

    @Test
    fun otherErrorsAfterOpeningAreStops() {
        val error = CameraState.StateError.create(CameraState.ERROR_CAMERA_FATAL_ERROR)
        assertIs<CameraError.Stopped>(error.toCameraError(wasOpen = true))
    }

    @Test
    fun theCauseCarriesTheCodeAndTheOriginalCause() {
        val original = RuntimeException("camera service died")
        val error = CameraState.StateError.create(CameraState.ERROR_CAMERA_FATAL_ERROR, original)

        val cause = error.toCameraError(wasOpen = true).cause!!

        assertTrue(cause.message!!.contains("${CameraState.ERROR_CAMERA_FATAL_ERROR}"))
        assertSame(original, cause.cause)
    }
}

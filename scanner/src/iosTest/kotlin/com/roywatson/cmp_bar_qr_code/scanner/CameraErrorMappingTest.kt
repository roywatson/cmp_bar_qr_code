package com.roywatson.cmp_bar_qr_code.scanner

import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceInUseByAnotherClient
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableDueToSystemPressure
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableInBackground
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps
import platform.AVFoundation.AVErrorApplicationIsNotAuthorizedToUseDevice
import platform.AVFoundation.AVErrorMediaServicesWereReset
import platform.AVFoundation.AVFoundationErrorDomain
import platform.Foundation.NSError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How AVFoundation's interruptions and errors become [CameraError]s. */
class CameraErrorMappingTest {

    @Test
    fun anotherAppHoldingTheCameraIsInUse() {
        assertEquals(
            CameraError.InUse,
            interruptionError(AVCaptureSessionInterruptionReasonVideoDeviceInUseByAnotherClient),
        )
        assertEquals(
            CameraError.InUse,
            interruptionError(AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps),
        )
    }

    @Test
    fun goingToTheBackgroundIsNotAnError() {
        assertNull(interruptionError(AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableInBackground))
    }

    @Test
    fun otherInterruptionsAreStopsNamingTheReason() {
        val pressure = AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableDueToSystemPressure
        for (reason in listOf(pressure, 999L, null)) {
            val error = assertIs<CameraError.Stopped>(interruptionError(reason))
            assertTrue(error.cause.message!!.endsWith("reason $reason"))
        }
    }

    @Test
    fun runtimeErrorsAreStopsKeepingTheErrorDetails() {
        val nsError = NSError.errorWithDomain(AVFoundationErrorDomain, AVErrorMediaServicesWereReset, null)

        val error = assertIs<CameraError.Stopped>(runtimeError(nsError))

        assertTrue(error.cause.message!!.contains("$AVFoundationErrorDomain $AVErrorMediaServicesWereReset"))
    }

    @Test
    fun aRuntimeErrorWithoutDetailsIsStillAStop() {
        assertIs<CameraError.Stopped>(runtimeError(null))
    }

    @Test
    fun anOpenErrorKeepsTheErrorDetails() {
        val code = AVErrorApplicationIsNotAuthorizedToUseDevice
        val nsError = NSError.errorWithDomain(AVFoundationErrorDomain, code, null)

        val error = assertIs<CameraError.OpenFailed>(openError(nsError))

        assertTrue(error.cause!!.message!!.contains("$AVFoundationErrorDomain $code"))
    }
}

package com.carmore.app

import com.shilapi.xcertplay.airplay.ConnectionStep
import com.shilapi.xcertplay.orchestration.CarPlayStatus
import org.junit.Assert.*
import org.junit.Test

class R34WiredRecoveryTest {
    @Test fun onlyAnImmediateReopenWaitsForThePhoneToSettle() {
        assertEquals(0L, WiredRecovery.settleMillis(0, 200))
        assertEquals(1200L, WiredRecovery.settleMillis(100, 400))
        assertEquals(0L, WiredRecovery.settleMillis(100, 1800))
        assertEquals(0L, WiredRecovery.settleMillis(1000, 10))
    }

    @Test fun afterUsbGrantTemporaryControlAndDataFailuresCanRestartWithoutAttach() {
        for (kind in listOf("io", "timeout", "transport", "service_unavailable")) {
            val failure = CarPlayStatus.Failed("channel closed", failureKind = kind)
            for (phase in listOf("usb_open_data", "control_ready", "connecting_control", "attaching_network")) {
                assertTrue(WiredRecovery.retryable(failure, ConnectionStep.USB_GRANTED, phase))
            }
            assertTrue(WiredRecovery.retryable(failure, ConnectionStep.USB_REENUMERATING, "usb_reenumeration"))
        }
    }

    @Test fun neverRepeatOrBypassAPermissionDialogOrATrustRequest() {
        val failure = CarPlayStatus.Failed("test", failureKind = "io")
        for (step in listOf(null, ConnectionStep.USB_DENIED, ConnectionStep.USB_REQUESTED, ConnectionStep.USB_TIMEOUT))
            assertFalse(WiredRecovery.retryable(failure, step, "control_ready"))
        for (phase in listOf("pairing", "usb_permission", "mfi_waiting"))
            assertFalse(WiredRecovery.retryable(failure, ConnectionStep.USB_GRANTED, phase))
        for (message in listOf("Permission denied", "iPhone locked", "Trust pending"))
            assertFalse(WiredRecovery.retryable(failure.copy(message = message), ConnectionStep.USB_GRANTED, "usb_open_data"))
        assertFalse(WiredRecovery.retryable(failure.copy(failureKind = "permission"),
            ConnectionStep.USB_GRANTED, "attaching_network"))
    }
}

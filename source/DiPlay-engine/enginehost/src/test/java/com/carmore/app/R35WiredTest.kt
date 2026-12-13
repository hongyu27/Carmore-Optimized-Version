package com.carmore.app

import com.shilapi.xcertplay.airplay.ConnectionStep
import com.shilapi.xcertplay.orchestration.CarPlayStatus
import org.junit.Assert.*
import org.junit.Test

class R35WiredTest {
    @Test fun noEndlessReopensAfterThePhoneNeverStartedUsbData() {
        val failure = CarPlayStatus.Failed("The iPhone did not open CarPlay over USB in time", failureKind = "io")
        assertFalse(WiredRecovery.retryable(failure, ConnectionStep.USB_GRANTED, "control_ready"))
        assertTrue(WiredRecovery.retryable(failure.copy(message = "channel closed"), ConnectionStep.USB_GRANTED, "control_ready"))
    }
}

class R35UsbReopenTest {
    private val old = UsbNode("/usb/1", 1, 42)

    @Test fun onlyAnExplicitReturnToOneUnchangedPhoneWithPermissionCanRefresh() {
        val gate = UsbReopen()
        assertNull(gate.take(true))
        gate.disconnected(old)
        val ticket = gate.take(true)!!
        assertTrue(ticket.matches(old, true))
        assertFalse(ticket.matches(old, false))
        assertFalse(ticket.matches(null, true))
        assertFalse(ticket.matches(old.copy(name = "/usb/2", id = 2), true))
        assertFalse(ticket.matches(old.copy(product = 43), true))
        assertNull(gate.take(true))
        gate.disconnected(old)
        assertNull(gate.take(false))
        assertNull(gate.take(true))
    }

    @Test fun waitForTheNewNodeToSettleButStopOnRealUnplug() {
        var polls = 0
        val other = old.copy(name = "/usb/2", id = 2)
        val seen = listOf(old, null, null, other, other, other, other)
        assertEquals("changed", old.awaitReturn({ seen.getOrNull(polls) ?: if (polls > seen.lastIndex) other else null }, { polls++ }))
        assertTrue(polls >= 4)
        polls = 0
        assertEquals("absent", old.awaitReturn({ null }, { polls++ }))
        assertTrue(polls in 1..50)
        assertEquals("same", old.awaitReturn({ old }, {}))
    }
}

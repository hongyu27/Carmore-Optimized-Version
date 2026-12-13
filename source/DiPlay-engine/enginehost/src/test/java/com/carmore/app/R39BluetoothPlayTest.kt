package com.carmore.app

import org.junit.Assert.*
import org.junit.Test

class R39BluetoothPlayTest {
    @Test fun staleOrAmbiguousTargetCannotPlayEvenWithALateConnectionCallback() {
        for (current in listOf(true, false)) {
            var sends = 0
            val request = BluetoothPlayRequest()
            assertFalse(request.send(current, !current) { sends++ })
            assertFalse(request.send(true, true) { sends++ })
            assertEquals(0, sends)
        }
    }

    @Test fun aSingleExplicitActionOnlyEverSendsOnePlay() {
        var sends = 0
        val request = BluetoothPlayRequest()
        assertTrue(request.send(true, true) { sends++ })
        assertFalse(request.send(true, true) { sends++ })
        assertEquals(1, sends)
    }

    @Test fun timeoutOrCancellationCannotPlayOnLaterServiceReadiness() {
        val request = BluetoothPlayRequest()
        request.cancel()
        assertFalse(request.send(true, true) { error("late callback") })
    }

    @Test fun platformDenialDoesNotRetryOrReportPlaySent() {
        val request = BluetoothPlayRequest()
        assertFalse(request.send(true, true) { throw SecurityException() })
        assertFalse(request.send(true, true) { error("no retry") })
    }
}

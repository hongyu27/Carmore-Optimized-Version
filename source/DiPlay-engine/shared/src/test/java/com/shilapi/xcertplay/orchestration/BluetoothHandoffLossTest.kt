package com.shilapi.xcertplay.orchestration

import android.net.wifi.p2p.WifiP2pManager
import com.shilapi.xcertplay.airplay.WirelessNetworkEvent
import com.shilapi.xcertplay.network.P2pCreateRejected
import com.shilapi.xcertplay.transport.BluetoothRfcommStreamException
import com.shilapi.xcertplay.transport.Iap2LinkEngine
import com.shilapi.xcertplay.transport.WirelessLinkEnded
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class BluetoothHandoffLossTest {
    @Test fun wrappedDirectFailuresRetainTheSystemReasonAndKeepTransientFailuresRetryable() {
        fun failed(code: Int) = connectionFailureStatus(IOException("wrapper", P2pCreateRejected(code, "test")))
        assertEquals("permission", failed(WifiP2pManager.NO_PERMISSION).failureKind)
        val unsupported = failed(WifiP2pManager.P2P_UNSUPPORTED)
        assertEquals("p2p_unsupported", unsupported.failureKind)
        assertEquals(ConnectionFailureCause.WIFI_DIRECT_CHANNEL_UNAVAILABLE, unsupported.knownCause)
        val busy = failed(WifiP2pManager.BUSY)
        assertNull(busy.knownCause)
        assertEquals("p2p_busy", busy.failureKind)
        assertEquals("p2p_rejected", failed(WifiP2pManager.ERROR).failureKind)
        assertEquals("io", connectionFailureStatus(IOException("Wi-Fi P2P is unsupported")).failureKind)
        assertEquals("timeout", connectionFailureStatus(java.net.SocketTimeoutException()).failureKind)
    }

    @Test fun networkOrProtocolFailureIsNotBluetoothLoss() {
        assertNull(bluetoothLossEvent(IOException("AP changed")))
        assertNull(bluetoothLossEvent(SecurityException()))
        assertNull(bluetoothLossEvent(WirelessLinkEnded(Iap2LinkEngine.Event.Dead("invalid"))))
        assertNull(bluetoothLossEvent(BluetoothRfcommStreamException(
            BluetoothRfcommStreamException.Operation.READ, BluetoothRfcommStreamException.Reason.READ_FAILED,
            SecurityException())))
    }

    @Test fun endOfStreamResetAndMissingAcknowledgementAreDistinct() {
        fun event(reason: Iap2LinkEngine.LinkEnd) =
            bluetoothLossEvent(WirelessLinkEnded(Iap2LinkEngine.Event.Dead(null, reason)))
        assertEquals(WirelessNetworkEvent.BT_CONTROL_CLOSED, event(Iap2LinkEngine.LinkEnd.EOF))
        assertEquals(WirelessNetworkEvent.BT_CONTROL_RESET, event(Iap2LinkEngine.LinkEnd.RESET))
        assertEquals(WirelessNetworkEvent.BT_CONTROL_NO_ACK, event(Iap2LinkEngine.LinkEnd.NO_ACK))
        assertEquals(WirelessNetworkEvent.BT_CONTROL_IO, bluetoothLossEvent(BluetoothRfcommStreamException(
            BluetoothRfcommStreamException.Operation.READ, BluetoothRfcommStreamException.Reason.READ_FAILED)))
    }
}

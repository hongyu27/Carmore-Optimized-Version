package com.shilapi.xcertplay.orchestration

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.os.Looper
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R41BluetoothMediaTest {
    class Receiver(val phone: BluetoothDevice) : BluetoothProfile {
        var connected = true
        var restores = 0
        var drops = 0
        var slow = false
        var pendingStateReads = 0
        override fun getConnectionState(device: BluetoothDevice): Int {
            if (device != phone) return BluetoothProfile.STATE_DISCONNECTED
            if (connected) return BluetoothProfile.STATE_CONNECTED
            if (pendingStateReads > 0) {
                pendingStateReads--
                return BluetoothProfile.STATE_DISCONNECTING
            }
            return BluetoothProfile.STATE_DISCONNECTED
        }
        override fun getConnectedDevices() = if (connected) listOf(phone) else emptyList()
        override fun getDevicesMatchingConnectionStates(states: IntArray) =
            if (getConnectionState(phone) in states) listOf(phone) else emptyList()
        fun disconnect(device: BluetoothDevice): Boolean {
            check(device == phone)
            drops++
            if (!slow) connected = false
            return true
        }
        fun connect(device: BluetoothDevice): Boolean {
            check(device == phone)
            restores++
            connected = true
            return true
        }
    }

    private val app = RuntimeEnvironment.getApplication()
    private val adapter = app.getSystemService(BluetoothManager::class.java)!!.adapter!!
    private val phone = adapter.getRemoteDevice("02:00:00:00:00:01")
    private val sink = Receiver(phone)
    private val worker = WirelessBluetoothMedia::class.java.getDeclaredField("worker")
        .apply { isAccessible = true }.get(WirelessBluetoothMedia) as ScheduledExecutorService
    private val messages = java.util.concurrent.CopyOnWriteArrayList<String>()

    init {
        shadowOf(adapter).setEnabled(true)
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED)
        shadowOf(adapter).setProfileProxy(11, sink)
    }

    private fun drain() {
        repeat(3) {
            worker.submit {}.get(5, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun waitForTimers() {
        worker.schedule({}, 1450, TimeUnit.MILLISECONDS).get(5, TimeUnit.SECONDS)
        drain()
    }

    private fun acquire(id: Any) {
        WirelessBluetoothMedia.acquire(id, app, phone, { true }, { messages.add(it) })
        drain()
    }

    @Test fun quickReconnectMustNotRestoreDuringNextSession() {
        val first = Any()
        val second = Any()
        try {
            acquire(first)
            assertEquals(messages.toString(), 1, sink.drops)
            WirelessBluetoothMedia.release(first)
            acquire(second)
            WirelessBluetoothMedia.release(first)
            waitForTimers()
            assertEquals("Old session reconnected Bluetooth during new CarPlay session", 0, sink.restores)
        } finally {
            WirelessBluetoothMedia.release(second)
            waitForTimers()
        }
        assertEquals("Restore once on final exit", 1, sink.restores)
        assertEquals(1, sink.drops)
    }

    @Test fun acceptedRequestIsNotProofOfDisconnection() {
        sink.slow = true
        val owner = Any()
        try {
            acquire(owner)
            waitForTimers()
            assertEquals(1, sink.drops)
            assertEquals("requested", messages[1])
            assertEquals(true, messages[2].contains("phone_media=connected"))
            assertEquals(false, messages.any { it.contains("phone_media=disconnected") })
            sink.connected = false
            val observations = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
            WirelessBluetoothMedia.sample(Any()) { observations.add(it) }
            WirelessBluetoothMedia.sample(owner) { observations.add(it) }
            drain()
            assertEquals(listOf(false, true), observations.toList())
            assertEquals(true, messages.last().contains("phone_media=disconnected"))
            assertEquals(true, messages.last().contains("car_hfp="))
            assertEquals(false, messages.any { it.contains(phone.address) })
        } finally {
            WirelessBluetoothMedia.release(owner)
            waitForTimers()
        }
        assertEquals(1, sink.restores)
    }

    @Test fun theCarCanReclaimMusicWithoutAnAutomaticDisconnectLoop() {
        val owner = Any()
        val observed = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        try {
            acquire(owner)
            WirelessBluetoothMedia.sample(owner) { observed.add(it) }
            drain()
            sink.connected = true
            WirelessBluetoothMedia.sample(owner) { observed.add(it) }
            drain()
            assertEquals(listOf(true, false), observed.toList())
        } finally {
            WirelessBluetoothMedia.release(owner)
            waitForTimers()
        }
        assertEquals(0, sink.restores)
        assertEquals(1, sink.drops)
        assertEquals(BluetoothDevice.BOND_BONDED, phone.bondState)
        assertEquals(true, adapter.isEnabled)
    }

    @Test fun exitDuringAnAsynchronousDisconnectWaitsForCompletionBeforeRestoring() {
        val owner = Any()
        acquire(owner)
        worker.submit {
            sink.pendingStateReads = 1
            WirelessBluetoothMedia.release(owner)
        }.get(5, TimeUnit.SECONDS)
        waitForTimers()
        assertEquals(0, sink.restores)
        waitForTimers()
        assertEquals(1, sink.restores)
        assertEquals(1, sink.drops)
    }

    @Test fun neverTouchAnUnpairedOrExpiredPeer() {
        WirelessBluetoothMedia.acquire(Any(), app, phone, { false }, { messages.add(it) })
        drain()
        shadowOf(phone).setBondState(BluetoothDevice.BOND_NONE)
        acquire(Any())
        assertEquals(0, sink.drops)
        assertEquals(0, sink.restores)
    }

    @Test fun doNotRestoreIfPairingWasRemovedDuringProjection() {
        val owner = Any()
        acquire(owner)
        assertEquals(1, sink.drops)
        shadowOf(phone).setBondState(BluetoothDevice.BOND_NONE)
        WirelessBluetoothMedia.release(owner)
        waitForTimers()
        assertEquals(0, sink.restores)
    }

    @Test fun doNotConnectAnInitiallyDisconnectedPhone() {
        sink.connected = false
        val owner = Any()
        acquire(owner)
        WirelessBluetoothMedia.release(owner)
        waitForTimers()
        assertEquals(0, sink.restores)
        assertEquals(0, sink.drops)
    }
}

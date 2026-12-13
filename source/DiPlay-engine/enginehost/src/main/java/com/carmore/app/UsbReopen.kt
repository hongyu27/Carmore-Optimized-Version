package com.carmore.app

import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import com.shilapi.xcertplay.transport.IphoneCarPlayConfiguration

/** Process-local, single use. Only a manual exit from a working wired session arms this. */
internal class UsbReopen {
    private var pending: UsbNode? = null

    fun disconnected(node: UsbNode?) { pending = node }

    // Called on the UI thread. Even a switch to wireless consumes the previous exit.
    fun take(wired: Boolean): UsbNode? {
        val node = pending
        pending = null
        return node.takeIf { wired }
    }
}

private fun UsbManager.onlyApple(): UsbDevice? =
    deviceList.values.singleOrNull { it.vendorId == EngineHostActivity.APPLE_VENDOR_ID }

private fun UsbDevice.node() = UsbNode(deviceName, deviceId, productId)

internal fun UsbManager?.currentAppleNode(): UsbNode? =
    runCatching { this?.onlyApple()?.node() }.getOrNull()

/** Node names are ephemeral. Never store or print them, and never use a phone serial number. */
internal data class UsbNode(val name: String, val id: Int, val product: Int) {
    fun matches(current: UsbNode?, granted: Boolean) = granted && current == this

    // Some kernels reset the port in place, others replace the node. Wait off the UI thread.
    fun awaitReturn(read: () -> UsbNode?, sleep: (Long) -> Unit): String {
        var last: UsbNode? = null
        var stable = 0
        repeat(40) { tick ->
            sleep(125)
            val node = read()
            stable = if (node != null && node == last) stable + 1 else 0
            last = node
            if (stable >= 2 && node != this) return "changed"
            if (stable >= 2 && tick >= 7) return "same"
        }
        return when (last) { null -> "absent"; this -> "same"; else -> "changed" }
    }

    // Called once after awaitClosed and before CarPlayController starts using USB again.
    fun refresh(manager: UsbManager, log: (String) -> Unit) {
        val result = try {
            refreshPort(manager)
        } catch (_: SecurityException) {
            "denied"
        } catch (_: RuntimeException) {
            "unavailable"
        }
        log("usb refresh result=$result")
        if (result == "reset" || result == "profile" || result == "profile_reset" || result == "profile_confirmed") {
            val state = awaitReturn({ manager.currentAppleNode() }, Thread::sleep)
            log("usb refresh enumeration=$state")
        }
    }

    // Leave the network profile long enough for iOS to observe the end of the old link.
    // An immediate reset can undo the profile change. Fall back to reset on refusal only.
    private fun refreshPort(manager: UsbManager): String {
        val phone = manager.onlyApple() ?: return "no_single_phone"
        if (!matches(phone.node(), manager.hasPermission(phone))) return "changed_or_ungranted"
        val mode = IphoneCarPlayConfiguration.find(phone) ?: return "no_mode"
        if (!IphoneCarPlayConfiguration.isCarPlayMode(mode)) return "normal_mode"
        if (Thread.currentThread().isInterrupted) return "cancelled"
        val connection = manager.openDevice(phone) ?: return "open_failed"
        try {
            fun current() = !Thread.currentThread().isInterrupted &&
                matches(manager.currentAppleNode(), manager.hasPermission(phone))
            if (!current()) return "cancelled"
            // Release the old network function before the normal CarPlay mode request.
            // Use only a regular USBMUX / photo profile that this iPhone advertises.
            val ordinary = (0 until phone.configurationCount).map(phone::getConfiguration)
                .firstOrNull(::isOrdinaryProfile)
            val switched = ordinary != null && runCatching { connection.setConfiguration(ordinary) }.getOrDefault(false)
            if (switched) {
                Thread.sleep(1_500)
                if (!current()) return "profile"
                val value = ByteArray(1)
                // USB standard GET_CONFIGURATION. Some head units cannot read it back.
                val read = runCatching {
                    connection.controlTransfer(0x80, 8, 0, 0, value, 1, 500)
                }.getOrNull()
                if (read != 1) return "profile"
                if ((value[0].toInt() and 0xff) == ordinary!!.id) return "profile_confirmed"
            }
            // On Android 8.1 this per-device operation is available on some head units.
            // Other versions can deny it. Never force access, reset the bus or re-request consent.
            val reset = current() && runCatching {
                UsbDeviceConnection::class.java.getMethod("resetDevice").invoke(connection) == true
            }.getOrDefault(false)
            return when {
                switched && reset -> "profile_reset"
                switched -> "profile"
                reset -> "reset"
                else -> "unsupported"
            }
        } finally {
            connection.close()
        }
    }

    private fun isOrdinaryProfile(config: UsbConfiguration): Boolean {
        val mux = IphoneCarPlayConfiguration.usbMuxInterface(config) ?: return false
        return (0 until config.interfaceCount).all { i ->
            val part = config.getInterface(i)
            part === mux || (part.interfaceClass == 6 && part.interfaceSubclass == 1 && part.interfaceProtocol == 1)
        }
    }
}

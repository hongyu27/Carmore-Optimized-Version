package com.carmore.app

import android.hardware.usb.*
import android.os.Parcelable
import com.shilapi.xcertplay.transport.IphoneCarPlayConfiguration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowUsbManager
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [R35UsbPortTest.Port::class, R35UsbPortTest.Host::class])
class R35UsbPortTest {
    companion object {
        private val actions = mutableListOf<String>()
        private var supported = true
    }

    @Implements(UsbDeviceConnection::class)
    class Port {
        @Implementation fun setConfiguration(config: UsbConfiguration): Boolean {
            actions.add("select ${config.id}")
            return supported
        }
        @Implementation fun controlTransfer(type: Int, request: Int, value: Int, index: Int,
            data: ByteArray, length: Int, timeout: Int): Int {
            actions.add("read $type $request")
            data[0] = 9
            return 1
        }
        @Implementation fun resetDevice(): Boolean {
            actions.add("reset")
            if (!supported) throw SecurityException()
            return true
        }
        @Implementation fun close() { actions.add("close") }
    }

    @Implements(UsbManager::class)
    class Host : ShadowUsbManager() {
        @Implementation public override fun openDevice(device: UsbDevice): UsbDeviceConnection {
            actions.add("open")
            return ReflectionHelpers.callConstructor(UsbDeviceConnection::class.java,
                ReflectionHelpers.ClassParameter.from(UsbDevice::class.java, device))
        }
    }

    private val usb = RuntimeEnvironment.getApplication().getSystemService(UsbManager::class.java)!!

    private fun <T : Any> T.parts(method: String, values: Array<out Parcelable>): T = apply {
        this.javaClass.getMethod(method, Array<Parcelable>::class.java).invoke(this, values)
    }

    private fun profile(number: Int, vararg codes: Int): UsbConfiguration {
        val parts = codes.mapIndexed { index, code ->
            (UsbInterface::class.java.constructors.single { it.parameterCount == 6 }
                .newInstance(index, 0, null, code shr 16, (code shr 8) and 255, code and 255) as UsbInterface)
                .parts("setEndpoints", emptyArray<Parcelable>())
        }
        return (UsbConfiguration::class.java.constructors.single { it.parameterCount == 4 }
            .newInstance(number, null, 0, 0) as UsbConfiguration).parts("setInterfaces", parts.toTypedArray())
    }

    private fun phone(name: String): UsbDevice {
        val mux = 0xfffe02
        val ncm = 0x020d00
        val configs = arrayOf(profile(4, mux, ncm), profile(7, mux, 0xfffd01, ncm), profile(9, 0x060101, mux))
        return (UsbDevice::class.java.constructors.single { it.parameterCount == 10 }.newInstance(
            name, 0x05ac, 0x12a8, 0, 0, 0, "Apple", "iPhone", "1.0", null) as UsbDevice)
            .parts("setConfigurations", configs)
    }

    @Test fun grantedPhoneUsesOnlyTheAdvertisedNonNetworkProfileAndClosesEvenIfResetIsBlocked() {
        val phone = phone("/dev/bus/usb/001/007")
        shadowOf(usb).addOrUpdateUsbDevice(phone, true)
        assertTrue(IphoneCarPlayConfiguration.isCarPlayMode(IphoneCarPlayConfiguration.find(phone)!!))
        val node = usb.currentAppleNode()!!
        for (allowed in listOf(false, true)) {
            actions.clear()
            supported = allowed
            val events = mutableListOf<String>()
            node.refresh(usb, events::add)
            assertEquals(listOf("open", "select 9", if (allowed) "read 128 8" else "reset", "close"), actions)
            assertTrue(events.first().endsWith(if (allowed) "profile_confirmed" else "unsupported"))
            assertTrue(events.none { "/dev/" in it })
        }
    }

    @Test fun neverOpenOnRevokedGrantOrWhenTwoPhonesArePresent() {
        val phone = phone("/dev/bus/usb/001/002")
        shadowOf(usb).addOrUpdateUsbDevice(phone, false)
        val node = usb.currentAppleNode()!!
        actions.clear()
        node.refresh(usb) {}
        shadowOf(usb).addOrUpdateUsbDevice(phone, true)
        shadowOf(usb).addOrUpdateUsbDevice(phone("/dev/bus/usb/001/003"), true)
        node.refresh(usb) {}
        assertTrue(actions.isEmpty())
    }
}

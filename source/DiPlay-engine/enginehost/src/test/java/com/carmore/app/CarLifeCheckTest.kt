package com.carmore.app

import android.app.PendingIntent
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Parcelable
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [CarLifeCheckTest.Host::class])
class CarLifeCheckTest {
    @Implements(UsbManager::class)
    class Host {
        val devices = hashMapOf<String, UsbDevice>()
        val permissions = mutableMapOf<UsbDevice, Boolean?>()
        val queried = mutableListOf<UsbDevice>()
        var blocked = false
        var writes = 0

        @Implementation fun getDeviceList(): HashMap<String, UsbDevice> {
            if (blocked) throw SecurityException("private-host")
            return devices
        }
        @Implementation fun hasPermission(device: UsbDevice): Boolean {
            queried.add(device)
            return permissions[device] ?: throw SecurityException("private-permission")
        }
        @Implementation fun openDevice(device: UsbDevice): UsbDeviceConnection? { writes++; return null }
        @Implementation fun requestPermission(device: UsbDevice, intent: PendingIntent) { writes++ }
    }

    private val app = RuntimeEnvironment.getApplication()
    private val host = Shadow.extract<Host>(app.getSystemService(UsbManager::class.java)!!)

    private fun attach(vid: Int, pid: Int, permission: Boolean?, vararg interfaces: Int): UsbDevice {
        val path = "/dev/bus/usb/private-${host.devices.size}"
        val parts = interfaces.mapIndexed { index, code ->
            UsbInterface::class.java.constructors.single { it.parameterCount == 6 }
                .newInstance(index, 0, null, code shr 16, code shr 8 and 255, code and 255) as UsbInterface
        }
        val config = UsbConfiguration::class.java.constructors.single { it.parameterCount == 4 }
            .newInstance(1, null, 0, 0) as UsbConfiguration
        UsbConfiguration::class.java.getMethod("setInterfaces", Array<Parcelable>::class.java)
            .invoke(config, parts.toTypedArray())
        val device = UsbDevice::class.java.constructors.single { it.parameterCount == 10 }
            .newInstance(path, vid, pid, 0, 0, 0, "private-vendor", "private-phone", "1.0", "private-id") as UsbDevice
        UsbDevice::class.java.getMethod("setConfigurations", Array<Parcelable>::class.java)
            .invoke(device, arrayOf(config))
        host.devices[path] = device
        host.permissions[device] = permission
        return device
    }

    private fun scan() = CarLifeCheck.scan(app).also {
        assertEquals("CarLife 连接检查", it.title)
        assertFalse(it.toText().contains("private"))
        assertFalse(it.toText().contains("/dev/"))
        assertEquals(0, host.writes)
    }.sections.flatMap { it.rows }.toMap()

    @Test fun emptyAndUnreadableListsHaveDifferentAdvice() {
        val empty = scan()
        assertEquals("0 个", empty["可见 USB 设备"])
        assertTrue(empty.getValue("有线建议").contains("数据线"))
        host.blocked = true
        val blocked = scan()
        assertEquals("无法读取", blocked["可见 USB 设备"])
        assertEquals("无法读取", blocked["附件授权"])
        assertNotEquals(empty["有线建议"], blocked["有线建议"])
        assertTrue(blocked.getValue("安卓版本").contains("API 27"))
    }

    @Test fun onlyDataAccessoriesCountEvenWithDebugAndAudioInterfaces() {
        for (pid in listOf(0x2d00, 0x2d01, 0x2d04, 0x2d05)) {
            attach(0x18d1, pid, true, 0xff4201)
        }
        attach(0x18d1, 0x2d02, false)
        attach(0x18d1, 0x2d03, false, 0xff4201)
        val rows = scan()
        assertEquals("4 个", rows["安卓数据附件"])
        assertEquals("0 个", rows["疑似安卓手机"])
        assertEquals(4, host.queried.size)
        assertTrue(rows.getValue("有线建议").contains("多个"))
    }

    @Test fun peripheralsAppleDevicesAndImageOnlyInterfacesAreNotAndroidPhones() {
        attach(0x05ac, 0x12a8, true, 0x060101, 0xff4201)
        attach(0x0e8d, 0x7961, true, 0xff0000)
        attach(0x1234, 0x2d01, true, 0x030000)
        attach(0x1234, 0x0001, true, 0x060101)
        val rows = scan()
        assertEquals("0 个", rows["安卓数据附件"])
        assertEquals("0 个", rows["疑似安卓手机"])
        assertEquals("1 个", rows["相机或文件传输"])
        assertTrue(rows.getValue("说明").contains("不查这类设备的授权"))
        assertTrue(host.queried.isEmpty())
    }

    @Test fun mixedPermissionsAreNeverAttributedToASinglePhone() {
        attach(0x18d1, 0x2d01, true)
        attach(0x18d1, 0x2d01, false)
        attach(0x18d1, 0x2d01, null)
        attach(0x2717, 0xff48, false, 0x060101, 0xff4201)
        val rows = scan()
        assertEquals("已授权 1，未授权 1，未知 1", rows["附件授权"])
        assertEquals("未授权", rows["疑似手机授权"])
        assertEquals("1 个", rows["疑似安卓手机"])
        assertTrue(rows.getValue("有线建议").contains("多个"))
    }

    @Test fun theCurrentGrantIsCheckedAgainWithoutAssumingDenialOrProjection() {
        val device = attach(0x18d1, 0x2d01, null)
        val unknown = scan()
        assertEquals("未知", unknown["附件授权"])
        assertFalse(unknown.getValue("有线建议").contains("未授权"))
        host.permissions[device] = false
        assertTrue(scan().getValue("有线建议").contains("授权提示"))
        host.permissions[device] = true
        val granted = scan()
        assertEquals("已授权", granted["附件授权"])
        assertFalse(granted.getValue("有线建议").contains("投屏成功"))
        assertEquals("未知", unknown["附件授权"])
    }

    @Test fun ordinaryCandidateIsNotAnAccessoryEvenWhenGranted() {
        attach(0x2717, 0xff48, true, 0xff4201)
        val rows = scan()
        assertEquals("已授权", rows["疑似手机授权"])
        assertEquals("0 个", rows["安卓数据附件"])
        assertTrue(rows.getValue("有线建议").contains("附件模式"))
    }

    @Test fun graphicsHintsDistinguishLegacyUnknownAndListedSupport() {
        fun result(api: Int, gl: Int?, decoder: Boolean?) =
            CarLifeCheck.display(api, "private-release", gl, decoder, "1280 × 720").rows.toMap()
        val old = result(23, 0x10001, false)
        assertTrue(old.getValue("安卓版本").contains("7.0"))
        assertTrue(old.getValue("OpenGL ES").contains("低于 2.0"))
        assertFalse(old.getValue("安卓版本").contains("private"))
        assertEquals("系统未列出", old["H.264 解码"])
        val hidden = result(24, 0, null)
        assertEquals("无法读取", hidden["OpenGL ES"])
        assertEquals("无法读取", hidden["H.264 解码"])
        val current = result(33, 0x30002, true)
        assertEquals("3.2", current["OpenGL ES"])
        assertEquals("系统已列出", current["H.264 解码"])
    }
}

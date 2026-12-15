package com.carmore.app

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.os.Build
import com.shilapi.xcertplay.network.CarHotspotStatus

/** A point-in-time view of what Android exposes. No device probes or changes to either projection. */
internal object CarLifeCheck {
    private const val UNKNOWN = "无法读取"

    private enum class Kind { ACCESSORY, CANDIDATE, IMAGE, OTHER, UNKNOWN }
    private data class Observation(val kind: Kind, val granted: Boolean?)

    // Deliberately more conservative than the connection scanner. A vendor interface alone
    // can belong to the head unit's own peripherals. Image transfer can mean a camera.
    private fun kind(device: UsbDevice): Kind {
        if (device.vendorId == EngineHostActivity.APPLE_VENDOR_ID) return Kind.OTHER
        if (device.vendorId == 0x18d1) {
            when (device.productId) {
                0x2d00, 0x2d01, 0x2d04, 0x2d05 -> return Kind.ACCESSORY
                0x2d02, 0x2d03 -> return Kind.OTHER // Audio without accessory data.
            }
        }
        var image = device.deviceClass == UsbConstants.USB_CLASS_STILL_IMAGE
        for (index in 0 until device.interfaceCount) {
            val usb = device.getInterface(index)
            if (usb.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC &&
                usb.interfaceSubclass == 0x42 && usb.interfaceProtocol == 1) return Kind.CANDIDATE
            if (usb.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE) image = true
        }
        return if (image) Kind.IMAGE else Kind.OTHER
    }

    private fun devices(app: Context): List<Observation>? = runCatching {
        val manager = app.getSystemService(UsbManager::class.java) ?: return@runCatching null
        manager.deviceList.values.map { device ->
            val kind = runCatching { kind(device) }.getOrDefault(Kind.UNKNOWN)
            val granted = if (kind == Kind.ACCESSORY || kind == Kind.CANDIDATE) {
                runCatching { manager.hasPermission(device) }.getOrNull()
            } else null
            Observation(kind, granted)
        }
    }.getOrNull()

    private fun permissions(items: List<Observation>?): String {
        if (items == null) return UNKNOWN
        if (items.isEmpty()) return "无对应设备"
        if (items.size == 1) return when (items.single().granted) {
            true -> "已授权"
            false -> "未授权"
            null -> "未知"
        }
        val yes = items.count { it.granted == true }
        val no = items.count { it.granted == false }
        return "已授权 $yes，未授权 $no，未知 ${items.size - yes - no}"
    }

    private fun usbAdvice(items: List<Observation>?): String {
        if (items == null) return "系统未提供设备列表。请到 CarLife 的 USB 设备页查看。"
        if (items.isEmpty()) return "请检查 USB 数据口和数据线，插入已解锁的手机后再检查。"
        val possible = items.filter { it.kind == Kind.ACCESSORY || it.kind == Kind.CANDIDATE }
        if (possible.size > 1) return "发现多个可能的设备。请停车后只接一部手机再检查。"
        if (items.any { it.kind == Kind.UNKNOWN }) return "部分设备无法识别。请在 CarLife 里对比插线前后的设备列表。"
        val device = possible.singleOrNull()
            ?: return "暂未确认安卓数据附件。请打开手机上的 CarLife，对比插线前后的设备列表。"
        return when {
            device.granted == null -> "系统未提供授权状态。请在有线等待页查看提示。"
            !device.granted -> "请在有线等待页查看 USB 授权提示，确认是目标手机后再选择。"
            device.kind == Kind.CANDIDATE -> "设备还没进入附件模式。请解锁手机，打开 CarLife 后再检查。"
            else -> "车机已获附件访问权限。请看手机有无确认提示，再检查车机画面和触控。"
        }
    }

    private fun listed(value: Boolean?) = when (value) {
        true -> "系统已列出"
        false -> "系统未列出"
        null -> UNKNOWN
    }

    internal fun display(api: Int, release: String?, gl: Int?, avc: Boolean?, screen: String,
                         avcLabel: String = listed(avc)): HeadUnitSection {
        val version = release?.takeIf { Regex("[0-9]{1,2}(\\.[0-9]{1,2}){0,2}").matches(it) }
        val android = (version?.let { "$it · " } ?: "") + "API $api"
        val major = gl?.ushr(16) ?: 0
        val minor = (gl ?: 0) and 0xffff
        val graphics = when {
            major !in 1..9 || minor > 99 -> UNKNOWN
            major < 2 -> "$major.$minor，低于 2.0，可能无法显示"
            else -> "$major.$minor"
        }
        return HeadUnitSection("系统与画面", listOf(
            "安卓版本" to if (api < 24) "$android，建议安卓 7.0 及以上" else android,
            "应用显示区域" to screen,
            "OpenGL ES" to graphics,
            "H.264 解码" to avcLabel,
            "画面提示" to "建议支持 OpenGL ES 2.0 及以上和 H.264 解码。实际效果请看投屏画面。",
        ))
    }

    private fun network(app: Context): HeadUnitSection {
        fun state(read: () -> Boolean?) = when (runCatching(read).getOrNull()) {
            true -> "已开启"
            false -> "未显示为开启"
            null -> UNKNOWN
        }
        return HeadUnitSection("热点与 Wi-Fi", listOf(
            "车机热点" to state { CarHotspotStatus.isEnabled(app) },
            "车机 Wi-Fi" to state { app.getSystemService(WifiManager::class.java)?.isWifiEnabled },
            "连接建议" to "刚切换热点时，请稍后再检查。请在手机上确认已连到车机所在的网络。",
        ))
    }

    fun scan(context: Context): HeadUnitReport {
        val app = context.applicationContext
        val items = devices(app)
        val accessories = items?.filter { it.kind == Kind.ACCESSORY }
        val candidates = items?.filter { it.kind == Kind.CANDIDATE }
        fun count(n: Int?) = n?.let { "$it 个" } ?: UNKNOWN
        val host = runCatching { app.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }.getOrNull()
        val gl = runCatching { app.getSystemService(ActivityManager::class.java)?.deviceConfigurationInfo?.reqGlEsVersion }.getOrNull()
        val inventory = DecoderInventory.scan()
        val screen = HeadUnitCheck.read {
            app.resources.displayMetrics.run {
                if (widthPixels > 0 && heightPixels > 0) "$widthPixels × $heightPixels 像素" else null
            }
        }
        return HeadUnitReport(System.currentTimeMillis(), listOf(
            HeadUnitSection("有线连接", listOf(
                "USB 主机能力" to listed(host),
                "可见 USB 设备" to count(items?.size),
                "安卓数据附件" to count(accessories?.size),
                "疑似安卓手机" to count(candidates?.size),
                "相机或文件传输" to count(items?.count { it.kind == Kind.IMAGE }),
                "有线建议" to usbAdvice(items),
            )),
            display(Build.VERSION.SDK_INT, Build.VERSION.RELEASE, gl, inventory.avcListed, screen, inventory.avcLabel),
            HeadUnitSection("USB 授权", listOf(
                "附件授权" to permissions(accessories),
                "疑似手机授权" to permissions(candidates),
                "说明" to "有些手机只显示为「相机或文件传输」，这里不查这类设备的授权。",
            )),
            network(app),
        ), title = "CarLife 连接检查")
    }
}

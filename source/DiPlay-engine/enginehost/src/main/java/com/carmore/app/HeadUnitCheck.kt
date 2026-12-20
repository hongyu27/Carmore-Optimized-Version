package com.carmore.app

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.shilapi.xcertplay.media.OpusEncoderSupport
import com.shilapi.xcertplay.network.CarHotspotStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class HeadUnitSection(val title: String, val rows: List<Pair<String, String>>)

internal data class HeadUnitReport(
    val capturedAt: Long,
    val sections: List<HeadUnitSection>,
    val title: String = "车机配置检查",
) {
    // Export the displayed snapshot. No new measurements while the system picker is open.
    fun toText() = buildString {
        appendLine("CarMore $title")
        appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date(capturedAt)))
        for (section in sections) {
            appendLine()
            appendLine("【${section.title}】")
            for ((label, value) in section.rows) appendLine("$label  $value")
        }
    }
}

/** Explicit, read-only, off the UI thread. Never start Wi-Fi, open a device or capture sound. */
internal object HeadUnitCheck {
    private const val UNKNOWN = "无法读取"

    internal fun read(block: () -> String?): String =
        runCatching(block).getOrNull()?.takeIf { it.isNotBlank() } ?: UNKNOWN

    private fun yes(value: Boolean) = if (value) "是" else "否"
    private fun on(value: Boolean) = if (value) "已开启" else "已关闭"
    private fun available(value: Boolean) = if (value) "系统已列出" else "系统未列出"
    private fun mib(bytes: Long) = "${bytes / 1_048_576} MB"

    // Only short product labels. Do not read Build.SERIAL, fingerprint, host name or device name.
    internal fun modelField(raw: String?): String {
        if (raw == null || raw.isBlank() || raw == Build.UNKNOWN ||
            !Regex("[\\p{L}0-9_ .()+/-]{1,48}").matches(raw) ||
            Regex("(?i)[a-z0-9]{17}|[0-9]{9}|(?:[0-9]{1,3}\\.){3}[0-9]{1,3}|(?:[0-9a-f]{2}-){5}[0-9a-f]{2}").containsMatchIn(raw)
        ) return "未显示"
        return raw.trim()
    }

    internal fun volumeLabel(current: Int, maximum: Int) =
        if (maximum > 0 && current in 0..maximum) "$current / $maximum 格" else UNKNOWN

    private fun deviceType(type: Int) = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "内置扬声器"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "听筒"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "内置麦克风"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "蓝牙媒体"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "蓝牙通话"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有线耳机"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI"
        AudioDeviceInfo.TYPE_BUS -> "音频总线"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "线路"
        else -> "其他"
    }

    private fun androidAudio(audio: AudioManager?): HeadUnitSection {
        val stream = AudioManager.STREAM_MUSIC
        fun from(query: AudioManager.() -> String?) = read { audio?.query() }
        fun ports(flag: Int) = from {
            getDevices(flag).map { deviceType(it.type) }.distinct().sorted().joinToString("、").ifBlank { "系统未列出" }
        }
        val volume = from { volumeLabel(getStreamVolume(stream), getStreamMaxVolume(stream)) }
        val mute = runCatching { audio?.isStreamMute(stream) }.getOrNull()
        val fixed = runCatching { audio?.isVolumeFixed }.getOrNull()
        return HeadUnitSection("当前声音设置", listOf(
            "系统媒体音量" to volume,
            "静音 / 固定音量" to listOf(mute, fixed).joinToString(" / ") { it?.let(::yes) ?: UNKNOWN },
            "声音模式" to from { when (mode) {
                AudioManager.MODE_NORMAL -> "正常"
                AudioManager.MODE_RINGTONE -> "来电"
                AudioManager.MODE_IN_CALL -> "通话"
                AudioManager.MODE_IN_COMMUNICATION -> "语音通信"
                else -> "其他"
            } },
            "可用输出" to ports(AudioManager.GET_DEVICES_OUTPUTS),
            "可用输入" to ports(AudioManager.GET_DEVICES_INPUTS),
            "音量提示" to when {
                mute == true -> "系统媒体已静音。停车后先检查静音键。"
                fixed == true -> "系统采用固定音量，请在原车对应的音源中调节。"
                else -> "格数不代表原车功放音量。可用接口也不能证明实际音源。"
            },
        ))
    }

    private fun audioSupport(app: Context, audio: AudioManager?, codecs: Array<MediaCodecInfo>?): HeadUnitSection {
        fun codec(mime: String, encoder: Boolean = false): Boolean? = runCatching {
            codecs?.any { it.isEncoder == encoder && it.supportedTypes.any { s -> s.equals(mime, true) } }
        }.getOrNull()
        fun property(key: String, unit: String) = read {
            audio?.getProperty(key)?.toIntOrNull()?.takeIf { it > 0 }?.let { "$it $unit" }
        }
        val systemOpus = codec(MediaFormat.MIMETYPE_AUDIO_OPUS, true)
        val voice = runCatching { OpusEncoderSupport.isAvailable() }.getOrNull()
        return HeadUnitSection("无线音频能力", listOf(
            "Opus 语音编码" to when {
                voice == false -> "未确认可用，保留原语音格式"
                voice == null -> UNKNOWN
                systemOpus == true -> "系统列出编码器"
                systemOpus == false -> "软件编码自测通过"
                else -> "可用，来源未确认"
            },
            "音乐 AAC 解码" to (codec(MediaFormat.MIMETYPE_AUDIO_AAC)?.let(::available) ?: UNKNOWN),
            "语音 Opus 解码" to (codec(MediaFormat.MIMETYPE_AUDIO_OPUS)?.let(::available) ?: UNKNOWN),
            "麦克风权限" to read { if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED) "已授权" else "未授权" },
            "默认输出采样率" to property(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE, "Hz"),
            "默认缓冲区" to property(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER, "帧"),
            "低延迟音频" to read {
                if (app.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY))
                    "系统声明支持，实际延迟需试听" else "系统未声明，实际延迟需试听"
            },
        ))
    }

    private fun wireless(app: Context): HeadUnitSection {
        val settings = runCatching { WirelessCarPlaySettings.read(app) }.getOrNull()
        val wifi = runCatching { app.getSystemService(WifiManager::class.java) }.getOrNull()
        val adapter = runCatching { app.getSystemService(BluetoothManager::class.java)?.adapter }
        val btEnabled = runCatching { adapter.getOrNull()?.isEnabled }.getOrNull()
        return HeadUnitSection("无线连接与播放偏好", listOf(
            "无线 CarPlay" to read { settings?.let { on(it.enabled) } },
            "已选方式" to read { settings?.let { if (it.useWifiDirect) "Wi-Fi 直连" else "车机热点" } },
            "声音输出" to read { settings?.sound?.title },
            "用原车蓝牙播放" to read { settings?.let { on(it.useCarBluetooth) } },
            "已选方式所需权限" to read {
                settings?.let {
                    val missing = app.missingWirelessPermissions(it)
                    if (missing.isEmpty()) "无线运行时权限齐全" else missing.map { permission ->
                        when (permission) {
                            Manifest.permission.BLUETOOTH_CONNECT -> "蓝牙连接"
                            Manifest.permission.NEARBY_WIFI_DEVICES -> "附近的 Wi-Fi 设备"
                            Manifest.permission.ACCESS_LOCAL_NETWORK -> "本地网络"
                            else -> "定位权限"
                        }
                    }.distinct().joinToString("、", prefix = "缺少")
                }
            },
            "蓝牙适配器" to read { available(adapter.getOrThrow() != null) },
            "系统蓝牙开关" to (btEnabled?.let(::on) ?: UNKNOWN),
            // Only count existing bonds. Do not start discovery or export device identities.
            "蓝牙配对数量" to read {
                when (btEnabled) {
                    true -> try {
                        adapter.getOrNull()?.bondedDevices?.size?.let { "$it 个" }
                    } catch (_: SecurityException) {
                        // A restricted query cannot establish that there are no pairs.
                        null
                    }
                    false -> "蓝牙已关闭，未统计"
                    null -> null
                }
            },
            "车机热点状态" to read { CarHotspotStatus.isEnabled(app)?.let(::on) },
            "Wi-Fi 客户端" to read { wifi?.let { on(it.isWifiEnabled) } },
            "支持 5 GHz" to read { wifi?.let { yes(it.is5GHzBandSupported) } },
            "Wi-Fi 直连能力" to read { available(app.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) },
            "说明" to "客户端开关和 5 GHz 能力均不代表热点已开启。",
        ))
    }

    private fun usb(app: Context): HeadUnitSection {
        val manager = runCatching { app.getSystemService(UsbManager::class.java) }.getOrNull()
        // Device names and USB serials are not report fields. Apple vendor ID alone cannot identify an iPhone.
        val devices = runCatching { manager?.deviceList?.values?.toList() }.getOrNull()
        val apple = runCatching { devices?.filter { it.vendorId == EngineHostActivity.APPLE_VENDOR_ID } }.getOrNull()
        return HeadUnitSection("USB 连接", listOf(
            "USB 主机能力" to read { available(app.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) },
            "可见 USB 设备" to read { devices?.let { "${it.size} 个" } },
            "苹果 USB 设备" to read { apple?.let { "${it.size} 个" } },
            "苹果 USB 授权" to read {
                when {
                    apple == null || manager == null -> null
                    apple.isEmpty() -> "未检测到苹果 USB 设备"
                    else -> "${apple.count { manager.hasPermission(it) }} / ${apple.size} 已授权"
                }
            },
        ))
    }

    private fun display(app: Context): HeadUnitSection = HeadUnitSection("屏幕与投屏", listOf(
        "应用显示区域" to read { app.resources.displayMetrics.run { "$widthPixels × $heightPixels 像素" } },
        "逻辑密度" to read { "${app.resources.displayMetrics.densityDpi} dpi" },
        "画质 / 比例" to read { "${CarPlayQuality.read(app).title} / ${CarPlayDisplayScale.read(app)}%" },
    ))

    @Suppress("DEPRECATION")
    private fun system(app: Context): HeadUnitSection {
        val service = runCatching { app.getSystemService(ActivityManager::class.java) }.getOrNull()
        return HeadUnitSection("车机系统", listOf(
            "厂商" to read { modelField(Build.MANUFACTURER) },
            "型号" to read { modelField(Build.MODEL) },
            "硬件平台" to read { modelField(Build.HARDWARE) },
            "Android" to read { "${modelField(Build.VERSION.RELEASE)} · API ${Build.VERSION.SDK_INT}" },
            "应用版本" to read { app.packageManager.getPackageInfo(app.packageName, 0).let {
                "${modelField(it.versionName)} (${it.versionCode})" } },
            "处理器架构" to read { Build.SUPPORTED_ABIS.firstOrNull()?.let(::modelField) },
            "可用 / 总内存" to read { service?.let {
                val memory = ActivityManager.MemoryInfo().apply { it.getMemoryInfo(this) }
                if (memory.totalMem > 0) "${mib(memory.availMem)} / ${mib(memory.totalMem)}" else null
            } },
            "低内存设备" to read { service?.let { yes(it.isLowRamDevice) } },
            "存储剩余" to read { mib(StatFs(app.filesDir.absolutePath).availableBytes) },
            "外部存储状态" to read {
                when (Environment.getExternalStorageState()) {
                    Environment.MEDIA_MOUNTED -> "已挂载，可读写"
                    Environment.MEDIA_MOUNTED_READ_ONLY -> "只读"
                    Environment.MEDIA_UNMOUNTED -> "未挂载"
                    Environment.MEDIA_REMOVED -> "未检测到"
                    Environment.MEDIA_CHECKING -> "检查中"
                    Environment.MEDIA_BAD_REMOVAL, Environment.MEDIA_UNMOUNTABLE -> "不可用"
                    else -> null
                }
            },
        ))
    }

    // Keep the API groups independent so a vendor-specific failure leaves other results usable.
    fun scan(context: Context): HeadUnitReport {
        val app = context.applicationContext
        val audio = runCatching { app.getSystemService(AudioManager::class.java) }.getOrNull()
        val codecs = DecoderInventory.regularCodecs()
        return HeadUnitReport(System.currentTimeMillis(), listOf(
            RecentAudioCheck.read(app),
            runCatching { CarPlayRateCheck.scan(app, codecs) }.getOrElse {
                HeadUnitSection("CarPlay 60 帧检查", listOf("建议" to "无法读取，保留 30 帧。"))
            },
            androidAudio(audio), audioSupport(app, audio, codecs),
            wireless(app), usb(app), display(app), DecoderInventory.scan(codecs).section, system(app),
        ))
    }
}

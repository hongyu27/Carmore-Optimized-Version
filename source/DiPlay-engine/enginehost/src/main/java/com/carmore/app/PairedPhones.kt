package com.carmore.app

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** A fresh, read-only view of the phone choices. Reading it never starts discovery or requests access. */
internal class PairedPhones private constructor(
    val phones: List<Pair<String, String>>,
    private val unavailable: String? = null,
) {
    val emptyHint: String = unavailable ?: if (phones.isEmpty()) "请先在车机蓝牙中配对 iPhone" else ""

    fun selectedLabel(address: String?): String {
        if (address == null) return "自动选择"
        if (unavailable != null) return "已指定 · $unavailable"
        return phones.firstOrNull { it.second.equals(address, ignoreCase = true) }?.first
            ?: "未找到已选手机，请重新选择"
    }

    fun checkedIndex(address: String?, includeAuto: Boolean): Int {
        if (address == null) return if (includeAuto) 0 else -1
        val index = phones.indexOfFirst { it.second.equals(address, ignoreCase = true) }
        return if (index >= 0 && includeAuto) index + 1 else index
    }

    companion object {
        private const val NEED_PERMISSION = "请允许访问附近设备"

        fun read(context: Context): PairedPhones {
            try {
                if (Build.VERSION.SDK_INT >= 31 &&
                    context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                    return PairedPhones(emptyList(), NEED_PERMISSION)
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                    ?: return PairedPhones(emptyList(), "车机蓝牙不可用")
                if (!adapter.isEnabled) return PairedPhones(emptyList(), "请开启车机蓝牙")
                val candidates = adapter.bondedDevices.orEmpty().mapNotNull { device ->
                    val name = device.name.orEmpty().trim()
                    if (name.contains("iPhone", ignoreCase = true) ||
                        device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE)
                        (name.ifBlank { "已配对的手机" }) to device.address
                    else null
                }.sortedWith(compareBy({ it.first.lowercase() }, { it.second }))
                val counts = candidates.groupingBy { it.first.lowercase() }.eachCount()
                val used = mutableSetOf<String>()
                return PairedPhones(candidates.map { (name, address) ->
                    val key = name.lowercase()
                    if (counts[key] == 1) name to address else {
                        val label = "$name · ${address.takeLast(5)}"
                        var unique = label
                        var number = 2
                        while (!used.add(unique.lowercase())) unique = "$label (${number++})"
                        unique to address
                    }
                })
            } catch (_: SecurityException) {
                return PairedPhones(emptyList(), NEED_PERMISSION)
            } catch (_: RuntimeException) {
                return PairedPhones(emptyList(), "暂时无法读取已配对的手机")
            }
        }
    }
}

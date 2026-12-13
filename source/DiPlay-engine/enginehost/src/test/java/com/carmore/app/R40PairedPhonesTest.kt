package com.carmore.app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE)
class R40PairedPhonesTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val adapter get() = requireNotNull(app.getSystemService(BluetoothManager::class.java)?.adapter)
    private val saved = "02:00:00:00:00:01"

    private fun paired(name: String, address: String): BluetoothDevice =
        adapter.getRemoteDevice(address).also {
            shadowOf(it).setName(name)
            shadowOf(it).setBondState(BluetoothDevice.BOND_BONDED)
        }

    @Test fun onlyMatchingNamesNeedSuffixesAndSelectionUsesTheAddress() {
        shadowOf(adapter).setEnabled(true)
        val first = paired("iPhone", saved)
        val second = paired("iPhone", "02:00:00:00:00:02")
        val unique = paired("Work IPHONE", "02:00:00:00:00:03")
        val other = paired("Speaker", "02:00:00:00:00:04")
        shadowOf(adapter).setBondedDevices(mutableSetOf(unique, other, second, first))

        val choices = PairedPhones.read(app)
        assertEquals(listOf("iPhone · 00:01", "iPhone · 00:02", "Work IPHONE"), choices.phones.map { it.first })
        assertEquals(second.address, choices.phones[1].second)
        assertEquals("iPhone · 00:02", choices.selectedLabel(second.address))
        assertEquals("Work IPHONE", choices.selectedLabel(unique.address))
        assertEquals(2, choices.checkedIndex(second.address, includeAuto = true))
        assertEquals(1, choices.checkedIndex(second.address, includeAuto = false))
        assertEquals(-1, choices.checkedIndex(other.address, includeAuto = true))
        assertTrue(choices.selectedLabel(other.address).contains("重新选择"))
    }

    @Test fun automaticSelectionAndMissingSavedPhoneStayDistinct() {
        shadowOf(adapter).setEnabled(true)
        shadowOf(adapter).setBondedDevices(mutableSetOf())
        val choices = PairedPhones.read(app)
        assertTrue(choices.emptyHint.contains("配对"))
        assertEquals("自动选择", choices.selectedLabel(null))
        assertEquals(0, choices.checkedIndex(null, includeAuto = true))
        assertEquals(-1, choices.checkedIndex(null, includeAuto = false))
        assertEquals(-1, choices.checkedIndex(saved, includeAuto = true))
        assertEquals(-1, choices.checkedIndex(saved, includeAuto = false))
        assertTrue(choices.selectedLabel(saved).contains("重新选择"))
    }

    @Test fun bluetoothOffDoesNotSuggestTheSavedPhoneWasRemoved() {
        shadowOf(adapter).setEnabled(false)
        val choices = PairedPhones.read(app)
        assertTrue(choices.phones.isEmpty())
        assertTrue(choices.emptyHint.contains("开启"))
        assertTrue(choices.selectedLabel(saved).contains("已指定"))
        assertFalse(choices.selectedLabel(saved).contains("重新选择"))
        assertFalse(choices.selectedLabel(saved).contains(saved))
    }

    @Test @Config(sdk = [33], manifest = Config.NONE)
    fun missingPermissionDoesNotExposeTheSavedPhoneOrSelectAuto() {
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val choices = PairedPhones.read(app)
        assertTrue(choices.phones.isEmpty())
        assertTrue(choices.emptyHint.contains("附近设备"))
        assertTrue(choices.selectedLabel(saved).contains("已指定"))
        assertFalse(choices.selectedLabel(saved).contains(saved))
        assertEquals(-1, choices.checkedIndex(saved, includeAuto = true))
    }
}

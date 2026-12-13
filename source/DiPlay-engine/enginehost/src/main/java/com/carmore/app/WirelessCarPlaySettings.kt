package com.carmore.app

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.shilapi.xcertplay.network.CarHotspotSavedCredentials
import com.shilapi.xcertplay.orchestration.ManualHotspotSecurity
import com.shilapi.xcertplay.orchestration.ManualHotspotValidation
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

internal data class WirelessCarPlaySettings(
    val enabled: Boolean = false,
    val useWifiDirect: Boolean = false,
    val autoHotspot: Boolean = false,
    val manualHotspot: CarHotspotSavedCredentials? = null,
    val preferredPhone: String? = null,
    val isolateBluetoothMedia: Boolean = false,
    val launchOnBluetooth: Boolean = false,
    val sound: WirelessSound = WirelessSound.ENHANCED,
    val useCarBluetooth: Boolean = false,
) {
    fun save(context: Context) {
        val encoded = JSONObject()
            .put("enabled", enabled)
            .put("wifi_direct", useWifiDirect)
            .put("auto_hotspot", autoHotspot)
            .put("isolate_media", isolateBluetoothMedia)
            .put("sound", sound.name)
            .put("use_car_bluetooth", useCarBluetooth)
            .put("launch_on_bluetooth", launchOnBluetooth)
        manualHotspot?.let {
            encoded.put("ssid", it.ssid)
                .put("passphrase", it.passphrase)
                .put("security", it.security.name)
        }
        preferredPhone?.let { encoded.put("preferred_phone", it) }
        writePrivateSnapshot(File(context.filesDir, FILE_NAME), encoded.toString())
        context.sendBroadcast(Intent(ACTION_CHANGED).setPackage(context.packageName))
    }

    companion object {
        private const val FILE_NAME = "wireless-carplay-settings"
        internal const val ACTION_CHANGED = "com.carmore.app.WIRELESS_CARPLAY_SETTINGS_CHANGED"

        fun read(context: Context): WirelessCarPlaySettings {
            val stored = try {
                File(context.filesDir, FILE_NAME).readText()
            } catch (_: FileNotFoundException) {
                val legacy = context.getSharedPreferences("carmore_settings", Context.MODE_PRIVATE)
                return WirelessCarPlaySettings(
                    legacy.getBoolean("wireless_enabled", false),
                    legacy.getString("wireless_mode", "manual") == "p2p",
                )
            } catch (_: IOException) {
                return WirelessCarPlaySettings()
            }
            return decode(stored)
        }

        internal fun decode(stored: String): WirelessCarPlaySettings = when (stored) {
            "0:manual" -> WirelessCarPlaySettings()
            "1:manual" -> WirelessCarPlaySettings(enabled = true)
            "0:p2p" -> WirelessCarPlaySettings(useWifiDirect = true)
            "1:p2p" -> WirelessCarPlaySettings(enabled = true, useWifiDirect = true)
            else -> try {
                val values = JSONObject(stored)
                val ssid = values.optString("ssid", "")
                val passphrase = values.optString("passphrase", "")
                val security = ManualHotspotSecurity.entries.firstOrNull { it.name == values.optString("security") }
                val credentials = if (security != null && (security == ManualHotspotSecurity.OPEN) == passphrase.isEmpty() &&
                    ManualHotspotValidation.error(ssid, passphrase) == null) {
                    CarHotspotSavedCredentials(ssid, passphrase, security)
                } else null
                WirelessCarPlaySettings(
                    enabled = values.optBoolean("enabled"),
                    useWifiDirect = values.optBoolean("wifi_direct"),
                    autoHotspot = values.optBoolean("auto_hotspot"),
                    manualHotspot = credentials,
                    preferredPhone = values.optString("preferred_phone").takeIf(BluetoothAdapter::checkBluetoothAddress),
                    isolateBluetoothMedia = values.optBoolean("isolate_media"),
                    sound = WirelessSound.entries.firstOrNull { it.name == values.optString("sound") }
                        ?: WirelessSound.ENHANCED,
                    useCarBluetooth = values.optBoolean("use_car_bluetooth"),
                    launchOnBluetooth = values.optBoolean("launch_on_bluetooth"),
                )
            } catch (_: JSONException) {
                WirelessCarPlaySettings()
            }
        }

        fun register(context: Context, receiver: BroadcastReceiver) {
            val filter = IntentFilter(ACTION_CHANGED).apply { addAction(CarPlayDiagnostics.ACTION_SETTINGS_CHANGED) }
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter, "${context.packageName}.THEME_INTERNAL", null)
            }
        }
    }
}

// Only inputs used by a live connection matter. An unrelated preference must not stop music.
internal fun WirelessCarPlaySettings.canResumeWith(next: WirelessCarPlaySettings): Boolean =
    enabled && next.enabled && useWifiDirect == next.useWifiDirect &&
        preferredPhone == next.preferredPhone && audioPlan(true) == next.audioPlan(true) &&
        (useWifiDirect || (manualHotspot == next.manualHotspot && autoHotspot == next.autoHotspot))

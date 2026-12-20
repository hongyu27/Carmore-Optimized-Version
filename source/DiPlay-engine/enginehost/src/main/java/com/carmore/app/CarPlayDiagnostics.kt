package com.carmore.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Stores app-owned CarPlay events locally for diagnosis. Callers supply only structured metadata. */
internal object CarPlayDiagnostics {
    internal const val ACTION_SETTINGS_CHANGED = "com.carmore.app.CARPLAY_LOG_SETTINGS_CHANGED"
    private const val MAX_FILE_BYTES = 512 * 1024L
    private val writer = ThreadPoolExecutor(
        0, 1, 15, TimeUnit.SECONDS, ArrayBlockingQueue(48),
        { task -> Thread(task, "carmore-diagnostics").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy(),
    )

    fun enabled(context: Context): Boolean = try {
        File(context.filesDir, "carplay-log-setting").readText() == "on"
    } catch (_: FileNotFoundException) {
        context.getSharedPreferences("carmore_settings", Context.MODE_PRIVATE)
            .getBoolean("diagnostic_log", true)
    } catch (_: IOException) {
        false
    }

    fun setEnabled(context: Context, value: Boolean) {
        writePrivateSnapshot(File(context.filesDir, "carplay-log-setting"), if (value) "on" else "off")
        context.sendBroadcast(Intent(ACTION_SETTINGS_CHANGED).setPackage(context.packageName))
    }

    fun event(context: Context, stage: String) {
        val app = context.applicationContext
        val line = formatEvent(stage)
        writer.execute {
            if (enabled(app)) runCatching { append(app, line) }
        }
    }

    private fun bluetoothReceiverState(app: Context) = runCatching {
        val adapter = app.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
        // BluetoothProfile.A2DP_SINK is not exposed in the public SDK.
        try {
            adapter?.getProfileConnectionState(11)
        } catch (_: SecurityException) {
            // A permission revoked during a session is not a disconnect.
            null
        }
    }.getOrNull()

    fun bluetoothReceiverConnected(app: Context) =
        bluetoothReceiverState(app) == android.bluetooth.BluetoothProfile.STATE_CONNECTED

    // A system-wide disconnected state rules out any connected receiver. Permission
    // errors, a transition or another phone do not establish the current phone's route.
    fun checkReceiverDisconnected(app: Context, result: (Boolean) -> Unit) {
        writer.execute { result(bluetoothReceiverState(app) == android.bluetooth.BluetoothProfile.STATE_DISCONNECTED) }
    }

    // The car's A2DP receiver can be linked even when it is silent or linked to a different phone.
    // Query the system off the playback thread. Never query or persist a device name or address.
    fun sampleMusicLink(context: Context, playing: Boolean) {
        val app = context.applicationContext
        writer.execute {
            if (!enabled(app)) return@execute
            val state = bluetoothReceiverState(app)
            val link = when (state) {
                android.bluetooth.BluetoothProfile.STATE_CONNECTED -> "connected"
                android.bluetooth.BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
                android.bluetooth.BluetoothProfile.STATE_CONNECTING -> "connecting"
                android.bluetooth.BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
                else -> "unknown"
            }
            val stage = "music phone_playing=$playing car_a2dp_sink=$link"
            runCatching { append(app, formatEvent("$stage ${androidMusicVolume(app)}")) }
        }
    }

    fun sampleBluetoothSignal(context: Context, playing: Boolean, peer: String) {
        val relation = if (peer == "current" || peer == "other") peer else "unknown"
        val stage = "music source=car_a2dp_signal playing=$playing peer=$relation"
        if (!playing) return event(context, stage)
        val app = context.applicationContext
        val received = timestamp()
        writer.execute {
            if (!enabled(app)) return@execute
            runCatching { append(app, formatEvent("$stage ${androidMusicVolume(app)}", received)) }
        }
    }

    // Includes USB, so a user can compare the same system scale during both tests.
    fun sampleStreamVolume(context: Context) {
        val app = context.applicationContext
        val received = timestamp()
        writer.execute {
            if (!enabled(app)) return@execute
            runCatching { append(app, formatEvent("music stream_volume ${androidMusicVolume(app)}", received)) }
        }
    }

    // Android STREAM_MUSIC only. The car's separate amplifier can have a different level.
    private fun androidMusicVolume(app: Context): String {
        val audio = runCatching { app.getSystemService(AudioManager::class.java) }.getOrNull()
        fun read(query: AudioManager.() -> Any?) = runCatching { audio?.query() }.getOrNull() ?: "unknown"
        val stream = AudioManager.STREAM_MUSIC
        val volume = read { getStreamVolume(stream).takeIf { it >= 0 } }
        val maximum = read { getStreamMaxVolume(stream).takeIf { it > 0 } }
        val muted = read { isStreamMute(stream) }
        val fixed = read { isVolumeFixed }
        val mode = read { this.mode.takeIf { it >= 0 } }
        return "android_music_volume=$volume android_music_max=$maximum android_muted=$muted " +
            "android_fixed=$fixed android_mode=$mode"
    }

    fun sample(context: Context) {
        val app = context.applicationContext
        writer.execute {
            if (!enabled(app)) return@execute
            runCatching {
                val thermal = if (Build.VERSION.SDK_INT >= 29) {
                    app.getSystemService(PowerManager::class.java)?.currentThermalStatus
                } else null
                val batteryTemp = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it != -1 }
                append(app, formatEvent("resource pss_kib=${Debug.getPss()} thermal=${thermal ?: "unknown"} " +
                    "battery_temp_tenths_c=${batteryTemp ?: "unknown"}"))
            }
        }
    }

    private fun timestamp() = "${System.currentTimeMillis()} elapsed=${SystemClock.elapsedRealtime()}"

    private fun formatEvent(stage: String, time: String = timestamp()): String {
        val singleLine = stage.replace('\r', ' ').replace('\n', ' ').take(200)
        return "$time $singleLine\n"
    }

    private fun append(context: Context, line: String) {
        val current = currentLog(context)
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (current.length() + bytes.size > MAX_FILE_BYTES && !current.renameTo(previousLog(context))) return
        current.appendBytes(bytes)
    }

    fun export(context: Context, destination: OutputStream) {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val header = "CarMore ${info.versionName} (${info.versionCode}) · Android API ${Build.VERSION.SDK_INT} · ${Build.MODEL}\n" +
            "wall_time_ms elapsed_ms event\n"
        destination.write(header.toByteArray(Charsets.UTF_8))
        val logs = listOf(previousLog(context), currentLog(context))
        if (logs.none(File::isFile)) destination.write("暂无已记录的会话事件。\n".toByteArray(Charsets.UTF_8))
        for (file in logs) {
            try {
                file.inputStream().use { it.copyTo(destination, 8192) }
            } catch (_: FileNotFoundException) {
                // The controller may rotate a file while the settings process exports.
            }
        }
    }

    private fun currentLog(context: Context) = File(context.filesDir, "carplay-session.log")
    private fun previousLog(context: Context) = File(context.filesDir, "carplay-session.previous.log")
}

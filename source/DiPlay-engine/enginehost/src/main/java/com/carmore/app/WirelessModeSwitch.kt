package com.carmore.app

import android.content.Context
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import com.shilapi.xcertplay.network.CarHotspotStatus
import com.shilapi.xcertplay.network.CarHotspotTethering
import com.shilapi.xcertplay.network.CarHotspotTethering.Result
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Shared by the home screen, a settings tap and a fresh wireless projection. */
internal object WirelessModeSwitch {
    enum class Source { HOME, SETTINGS, PROJECTION }

    interface Radio {
        fun carLifeBusy(): Boolean = false
        fun wifi(): Boolean
        fun wifiChanging(): Boolean = false
        fun hotspot(): Boolean?
        fun permitted(): Boolean
        fun directSupported(): Boolean
        fun stopHotspot(): Boolean
        fun hotspotReleased(): Boolean = hotspot() != true
        fun startHotspot(cancelled: () -> Boolean): Result
        fun startWifi(): Boolean
    }

    private val generation = AtomicInteger()
    private val worker = Executors.newSingleThreadExecutor()

    fun cancel() { generation.incrementAndGet() }

    fun request(context: Context, direct: Boolean, finished: (Result) -> Unit) {
        val id = generation.incrementAndGet()
        val app = context.applicationContext
        worker.execute {
            val result = match(app, direct, Source.SETTINGS) { generation.get() != id }
            // Android may claim the network while the settings row is disabled.
            // Always let that row finish, but never report stale success.
            finished(if (generation.get() == id) result else Result.CANCELLED)
        }
    }

    fun onHomeEntry(context: Context, left: () -> Boolean, finished: (Boolean, Result) -> Unit) {
        val app = context.applicationContext
        val id = generation.get()
        worker.execute {
            val settings = WirelessCarPlaySettings.read(app)
            if (!settings.enabled || left() || generation.get() != id) return@execute
            val direct = settings.useWifiDirect
            val result = match(app, direct, Source.HOME) { left() || generation.get() != id }
            if (!left() && generation.get() == id) finished(direct, result)
        }
    }

    // The shell and :diplay run in different processes. The second caller must
    // observe the settled hardware after the first one, even on a very fast tap.
    fun match(app: Context, direct: Boolean, source: Source, cancelled: () -> Boolean): Result {
        fun stale(): Boolean {
            if (Thread.currentThread().isInterrupted || cancelled()) return true
            val current = WirelessCarPlaySettings.read(app)
            if (!current.enabled || current.useWifiDirect != direct) return true
            if (source == Source.SETTINGS) return false
            return app.getSystemService(UsbManager::class.java)?.deviceList?.values
                ?.any { it.vendorId == EngineHostActivity.APPLE_VENDOR_ID } == true ||
                (source == Source.HOME && HomeWirelessEntry.projectionRunning(app))
        }

        val result = try {
            serialized(app, ::stale) {
                val radio = AndroidRadio(app, source)
                // Settings and :diplay do not share the home screen's cached mode.
                // Check after taking the lock, then again at each actual change.
                if (radio.carLifeBusy()) return@serialized Result.CANCELLED
                // On firmware hiding the AP state, a saved manual configuration may
                // still work. Do not cycle an invisible AP just to discover its state.
                if (!direct && source != Source.SETTINGS && radio.hotspot() == null) {
                    CarPlayDiagnostics.event(app, "mode_switch source=$source hotspot=unknown")
                    Result.UNSUPPORTED
                } else switch(radio, direct, ::stale)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            Result.CANCELLED
        } catch (_: SecurityException) {
            Result.PERMISSION_REQUIRED
        } catch (_: Exception) {
            Result.FAILED
        }
        CarPlayDiagnostics.event(app, "mode_switch source=$source direct=$direct result=$result")
        return result
    }

    internal fun serialized(app: Context, cancelled: () -> Boolean, run: () -> Result): Result {
        if (cancelled()) return Result.CANCELLED
        RandomAccessFile(File(app.filesDir, "wireless-radio.lock"), "rw").use { file ->
            val deadline = System.nanoTime() + 20_000_000_000L
            while (!cancelled()) {
                val lock = try { file.channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                if (lock != null) {
                    try {
                        return if (cancelled()) Result.CANCELLED else run()
                    } finally { lock.release() }
                }
                if (System.nanoTime() >= deadline) return Result.TIMED_OUT
                Thread.sleep(100)
            }
        }
        return Result.CANCELLED
    }

    fun problem(direct: Boolean, result: Result): SetupIssue? = when (result) {
        Result.READY, Result.CANCELLED -> null
        Result.PERMISSION_REQUIRED -> if (direct) SetupIssue.DIRECT_PERMISSION else SetupIssue.HOTSPOT_PERMISSION
        Result.UNSUPPORTED -> if (direct) SetupIssue.DIRECT_UNAVAILABLE else SetupIssue.HOTSPOT_START_FAILED
        else -> if (direct) SetupIssue.DIRECT_START_FAILED else SetupIssue.HOTSPOT_START_FAILED
    }

    internal fun switch(radio: Radio, direct: Boolean, cancelled: () -> Boolean,
                        wait: () -> Unit = { Thread.sleep(200) }): Result {
        if (cancelled()) return Result.CANCELLED
        if (direct && !radio.directSupported()) return Result.UNSUPPORTED
        // Android 8 reports both ENABLING and DISABLING as "off". Wait for
        // a settled state, including changes already under way when we entered.
        fun changing() = radio.wifiChanging() || (radio.hotspot() != true && !radio.hotspotReleased())
        var polls = 0
        while (changing()) {
            if (cancelled()) return Result.CANCELLED
            if (++polls > 30) return Result.TIMED_OUT
            wait()
        }
        if (cancelled()) return Result.CANCELLED
        val hotspot = radio.hotspot() == true
        // Let Android hand Wi-Fi over to its existing AP. Never write credentials
        // or turn off a working network before permission has been granted.
        if (!direct) {
            if (radio.carLifeBusy()) return Result.CANCELLED
            return if (hotspot) Result.READY else radio.startHotspot(cancelled)
        }
        if (hotspot) {
            if (!radio.permitted()) return Result.PERMISSION_REQUIRED
            if (cancelled() || radio.carLifeBusy()) return Result.CANCELLED
            if (!radio.stopHotspot()) return Result.FAILED
            // Once Android has accepted stop, keep the lock through shutdown even if
            // home loses focus. A subsequent projection must not submit a second stop.
            for (step in 1..25) {
                if (radio.hotspotReleased()) break
                wait()
            }
            if (!radio.hotspotReleased()) return Result.TIMED_OUT
        }
        if (cancelled()) return Result.CANCELLED
        // Android 8 can restore Wi-Fi itself after tethering stops.
        polls = 0
        while (radio.wifiChanging()) {
            if (cancelled()) return Result.CANCELLED
            if (++polls > 30) return Result.TIMED_OUT
            wait()
        }
        if (cancelled() || radio.carLifeBusy()) return Result.CANCELLED
        if (radio.wifi()) return Result.READY
        if (!radio.startWifi()) return Result.FAILED
        repeat(40) {
            if (cancelled()) return Result.CANCELLED
            wait()
            if (radio.wifi()) return Result.READY
        }
        return Result.TIMED_OUT
    }

    private class AndroidRadio(private val app: Context, private val source: Source) : Radio {
        private val manager = app.getSystemService(WifiManager::class.java)
        // Worker only. Keep service queries out of the lock/radio polling loops.
        override fun carLifeBusy() = StartupRouter.androidOwnsConnection(app).also {
            if (it) CarPlayDiagnostics.event(app, "mode_switch source=$source blocked=carlife")
        }
        override fun wifi() = manager?.isWifiEnabled == true
        override fun wifiChanging() = when (manager?.wifiState) {
            WifiManager.WIFI_STATE_DISABLING, WifiManager.WIFI_STATE_ENABLING -> true
            else -> false
        }
        override fun directSupported() = manager != null && app.getSystemService(WifiP2pManager::class.java) != null
        override fun hotspot() = CarHotspotStatus.isEnabled(app)
        override fun permitted() = CarHotspotTethering.permitted(app)
        override fun startHotspot(cancelled: () -> Boolean) =
            CarHotspotTethering.enable(app, isCancelled = cancelled, log = {})

        @Suppress("DEPRECATION")
        override fun startWifi() = (manager?.setWifiEnabled(true) == true).also {
            CarPlayDiagnostics.event(app, "mode_switch source=$source start_wifi_accepted=$it")
        }

        override fun hotspotReleased(): Boolean {
            // isWifiApEnabled becomes false already at DISABLING (10), when Android 8 can
            // still reject setWifiEnabled. Wait for DISABLED (11) or FAILED (14).
            val state = runCatching {
                WifiManager::class.java.getMethod("getWifiApState").invoke(manager) as? Int
            }.getOrNull()
            return when (state) {
                11, 14 -> true
                10, 12, 13 -> false
                else -> super.hotspotReleased()
            }
        }

        override fun stopHotspot(): Boolean {
            if (Build.VERSION.SDK_INT !in 26..29) return false
            val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return false
            // ConnectivityManager.TETHERING_WIFI = 0. Leave USB and Bluetooth tethering alone.
            return runCatching {
                ConnectivityManager::class.java.getMethod("stopTethering", Int::class.javaPrimitiveType)
                    .invoke(connectivity, 0)
            }.isSuccess.also {
                CarPlayDiagnostics.event(app, "mode_switch source=$source stop_hotspot_requested=$it")
            }
        }
    }
}

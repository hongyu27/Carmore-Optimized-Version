package com.carmore.app

import android.app.Activity
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import android.view.View

/** Only a new connection to the chosen phone while the CarMore home screen has focus. */
internal class CarPlayHomeBluetooth(private val home: Activity) : BroadcastReceiver(), View.OnAttachStateChangeListener {
    private var registered = false
    private var lastPhone: BluetoothDevice? = null
    private var lastLaunch = 0L

    private companion object {
        // Android Automotive receives audio and acts as the hands-free client.
        val profileActions = setOf(
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
            "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
            "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED",
        )
    }

    fun install(decor: View) {
        decor.addOnAttachStateChangeListener(this)
        if (decor.isAttachedToWindow) onViewAttachedToWindow(decor)
    }

    override fun onViewAttachedToWindow(v: View) {
        if (registered) return
        val filter = IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply {
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            profileActions.forEach(::addAction)
        }
        registered = runCatching {
            // The Bluetooth system app may be running under a separate UID.
            if (Build.VERSION.SDK_INT >= 33) home.registerReceiver(this, filter, Context.RECEIVER_EXPORTED)
            else home.registerReceiver(this, filter)
        }.isSuccess
    }

    override fun onViewDetachedFromWindow(v: View) {
        if (registered) home.unregisterReceiver(this)
        registered = false
    }

    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (home.isFinishing || home.isDestroyed) return
        val phone = runCatching {
            intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        }.getOrNull() ?: return
        val source = when (intent.action) {
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (phone == lastPhone) lastPhone = null
                return
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> "link"
            BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, -1)) {
                    BluetoothAdapter.STATE_CONNECTED -> "adapter"
                    BluetoothAdapter.STATE_DISCONNECTED -> {
                        if (phone == lastPhone) lastPhone = null
                        return
                    }
                    else -> return
                }
            }
            in profileActions -> {
                // Losing media alone is normal during CarPlay. Never rearm on that signal.
                if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) != BluetoothProfile.STATE_CONNECTED) return
                "profile"
            }
            else -> return
        }
        if (!home.hasWindowFocus()) return
        val now = SystemClock.elapsedRealtime()
        if (phone == lastPhone && now - lastLaunch < 30_000L) return
        val settings = WirelessCarPlaySettings.read(home)
        if (!settings.enabled || !settings.launchOnBluetooth || settings.preferredPhone == null) return
        // Restoring isolated media on a manual exit is not a new phone connection.
        if (settings.audioPlan(true).isolate && (intent.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED ||
            intent.action == "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED")) return
        if (Build.VERSION.SDK_INT >= 31 &&
            home.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val allowed = try {
            phone.address == settings.preferredPhone && phone.bondState == BluetoothDevice.BOND_BONDED &&
                home.getSystemService(UsbManager::class.java)?.deviceList?.values
                    ?.none { it.vendorId == EngineHostActivity.APPLE_VENDOR_ID } != false
        } catch (_: SecurityException) {
            // A passive Bluetooth notification should never open a permission dialog.
            return
        } catch (_: RuntimeException) {
            return
        }
        if (!allowed || StartupRouter.blockAutomaticEntry(home)) return
        val launched = runCatching { home.startActivity(Intent(home, EngineHostActivity::class.java)) }.isSuccess
        if (launched) {
            lastLaunch = now
            lastPhone = phone
        }
        CarPlayDiagnostics.event(home, "home_bluetooth source=$source launch=$launched")
    }
}

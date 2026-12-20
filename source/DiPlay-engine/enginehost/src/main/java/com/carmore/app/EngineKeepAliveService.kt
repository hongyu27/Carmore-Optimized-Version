package com.carmore.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper

/** Keeps the :diplay process alive while CarPlay is supposed to stay connected. */
class EngineKeepAliveService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sampleResources = object : Runnable {
        override fun run() {
            if (!CarPlayDiagnostics.enabled(this@EngineKeepAliveService)) return
            CarPlayDiagnostics.sample(this@EngineKeepAliveService)
            mainHandler.postDelayed(this, 60_000L)
        }
    }

    private val wirelessSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WirelessCarPlaySettings.ACTION_CHANGED ->
                    EngineHostActivity.stopHeldWirelessIfDisabled(this@EngineKeepAliveService)
                CarPlayDiagnostics.ACTION_SETTINGS_CHANGED -> refreshSampling()
            }
        }
    }

    private val heldUsbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
            if (device.vendorId == EngineHostActivity.APPLE_VENDOR_ID &&
                !StartupRouter.androidOwnsConnection(this@EngineKeepAliveService)) {
                EngineHostActivity.heldAppleUsbAttached()
            }
        }
    }

    // System Bluetooth runs in a separate process. These optional, privileged-sender
    // broadcasts are evidence only; they must never launch a page or control playback.
    private var musicReceiverRegistered = false
    private val musicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!musicReceiverRegistered) return
            val playing = runCatching { carBluetoothPlaying(intent) }.getOrNull() ?: return
            val peer = broadcastPeer(intent) { EngineHostActivity.musicBroadcastPeer(it) }
            CarPlayDiagnostics.sampleBluetoothSignal(context, playing, peer)
        }
    }

    private fun listenForMusic(enabled: Boolean) {
        if (musicReceiverRegistered == enabled) return
        if (!enabled) {
            unregisterReceiver(musicReceiver)
            musicReceiverRegistered = false
            return
        }
        val filter = IntentFilter(A2DP_SINK_PLAYING)
        val permission = "android.permission.BLUETOOTH_PRIVILEGED"
        musicReceiverRegistered = runCatching {
            if (Build.VERSION.SDK_INT >= 33)
                registerReceiver(musicReceiver, filter, permission, null, Context.RECEIVER_EXPORTED)
            else registerReceiver(musicReceiver, filter, permission, null)
        }.isSuccess
    }

    private fun refreshSampling() {
        mainHandler.removeCallbacks(sampleResources)
        val enabled = CarPlayDiagnostics.enabled(this)
        listenForMusic(enabled)
        if (enabled) mainHandler.post(sampleResources)
    }

    override fun onCreate() {
        super.onCreate()
        WirelessCarPlaySettings.register(this, wirelessSettingsReceiver)
        val usbFilter = IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(heldUsbReceiver, usbFilter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(heldUsbReceiver, usbFilter, "android.permission.MANAGE_USB", null)
        startForegroundCompat()
        CarPlayDiagnostics.event(this, "keep_alive started")
        refreshSampling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(sampleResources)
        listenForMusic(false)
        unregisterReceiver(wirelessSettingsReceiver)
        unregisterReceiver(heldUsbReceiver)
        CarPlayDiagnostics.event(this, "keep_alive stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = when (intent?.action) {
        AppleHandoff.ACTION -> AppleHandoff.endpoint(applicationContext) { EngineHostActivity.releaseHeldForAndroid(it) }
        CarPlayReturn.ACTION -> CarPlayReturn.endpoint(applicationContext) {
            EngineHostActivity.returnableSession(applicationContext, it)
        }
        else -> null
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, "CarPlay connection", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL)
        } else {
            Notification.Builder(this)
        }
        val openCarPlay = PendingIntent.getActivity(
            this, 0, Intent(this, EngineHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = builder
            .setContentIntent(openCarPlay)
            .setContentTitle("CarPlay")
            .setContentText("CarPlay 连接保持中")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val A2DP_SINK_PLAYING = "android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED"

        internal fun carBluetoothPlaying(intent: Intent): Boolean? {
            if (intent.action != A2DP_SINK_PLAYING) return null
            return when (intent.getIntExtra(android.bluetooth.BluetoothProfile.EXTRA_STATE, -1)) {
                android.bluetooth.BluetoothA2dp.STATE_PLAYING -> true
                android.bluetooth.BluetoothA2dp.STATE_NOT_PLAYING -> false
                else -> null
            }
        }

        // Compare while this session is current. Never retain the Intent or device on the writer.
        internal fun broadcastPeer(intent: Intent, identify: (BluetoothDevice) -> String): String {
            @Suppress("DEPRECATION")
            return runCatching {
                intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.let(identify)
            }.getOrNull() ?: "unknown"
        }

        private const val CHANNEL = "carmore_engine_keepalive"
        private const val NOTIFICATION_ID = 0x0CA7
    }
}

package com.carmore.app

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.Handler
import android.os.Looper

/** One playback request, never a global headset key, toggle or automatic retry. Main thread only. */
internal class BluetoothPlayRequest {
    private var used = false

    fun cancel() { used = true }

    fun send(current: Boolean, matching: Boolean, play: () -> Unit): Boolean {
        if (used) return false
        used = true
        if (!current || !matching) return false
        return try { play(); true } catch (_: RuntimeException) { false }
    }
}

/** Talk only to the system's Bluetooth receiver. A generic media action can hit another player. */
internal class BluetoothMusic(
    private val app: Context,
    private val current: () -> Boolean,
    private val matching: (List<BluetoothDevice>) -> Boolean,
    private val beforePlay: () -> Unit,
    private val complete: (Result) -> Unit,
) {
    enum class Result { SENT, NO_SERVICE, NO_RECEIVER, NOT_CONNECTED, WRONG_PHONE, FAILED, TIMEOUT, CANCELLED }

    private val main = Handler(Looper.getMainLooper())
    private val request = BluetoothPlayRequest()
    private var adapter: BluetoothAdapter? = null
    private var receiver: BluetoothProfile? = null
    private var browser: MediaBrowser? = null
    private var done = false
    private val timeout = Runnable { finish(Result.TIMEOUT) }

    fun start() {
        if (done || !current()) return cancel()
        if (!systemPlayerAvailable()) return finish(Result.NO_SERVICE)
        main.postDelayed(timeout, 4_500)
        val started = runCatching {
            adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
            adapter?.getProfileProxy(app, listener, SINK) == true
        }.getOrDefault(false)
        if (!started) finish(Result.NO_RECEIVER)
    }

    fun cancel() = finish(Result.CANCELLED)

    private fun systemPlayerAvailable() = runCatching {
        val info = app.packageManager.getServiceInfo(player, 0)
        val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        info.exported && info.enabled && info.applicationInfo.flags and system != 0
    }.getOrDefault(false)

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            main.post {
                if (done || receiver != null || profile != SINK) {
                    if (proxy !== receiver) release(profile, proxy)
                    return@post
                }
                receiver = proxy
                if (!current()) return@post cancel()
                phoneError()?.let { return@post finish(it) }
                try {
                    browser = MediaBrowser(app, player, connection, null)
                    browser?.connect()
                } catch (_: RuntimeException) {
                    finish(Result.NO_SERVICE)
                }
            }
        }
        override fun onServiceDisconnected(profile: Int) {
            main.post { if (profile == SINK) finish(Result.NO_RECEIVER) }
        }
    }

    private fun phoneError(): Result? = runCatching {
        val devices = receiver?.connectedDevices ?: return@runCatching Result.NO_RECEIVER
        when {
            devices.isEmpty() -> Result.NOT_CONNECTED
            !matching(devices) -> Result.WRONG_PHONE
            else -> null
        }
    }.getOrDefault(Result.NO_RECEIVER)

    private val connection = object : MediaBrowser.ConnectionCallback() {
        override fun onConnectionFailed() = finish(Result.NO_SERVICE)
        override fun onConnectionSuspended() = finish(Result.NO_SERVICE)
        override fun onConnected() {
            if (done || !current()) return cancel()
            val controls = runCatching {
                val media = MediaController(app, checkNotNull(browser).sessionToken)
                if (media.packageName == player.packageName) media.transportControls else null
            }.getOrNull() ?: return finish(Result.NO_SERVICE)
            // The phone or session can change while binding the media service.
            phoneError()?.let { return finish(it) }
            if (!current()) return cancel()
            try {
                beforePlay()
            } catch (_: RuntimeException) {
                return finish(Result.FAILED)
            }
            // Releasing focus can coincide with a pause or the first CarPlay audio packet.
            if (done || !current()) return cancel()
            val sent = request.send(true, true) { controls.play() }
            finish(if (sent) Result.SENT else Result.FAILED)
        }
    }

    private fun release(profile: Int, proxy: BluetoothProfile) {
        runCatching { adapter?.closeProfileProxy(profile, proxy) }
    }

    private fun finish(result: Result) {
        if (done) return
        done = true
        request.cancel()
        main.removeCallbacks(timeout)
        runCatching { browser?.disconnect() }
        browser = null
        receiver?.let { release(SINK, it) }
        receiver = null
        complete(result)
    }

    companion object {
        // BluetoothProfile.A2DP_SINK on Android 8.1 is absent from the public SDK.
        private const val SINK = 11
        private val player = ComponentName("com.android.bluetooth",
            "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService")
    }
}

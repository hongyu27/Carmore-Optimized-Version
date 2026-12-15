package com.carmore.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock

/** One explicit request from the home screen to a running, private :diplay service. */
internal object AppleHandoff {
    const val ACTION = "com.carmore.app.RELEASE_HELD_FOR_ANDROID"
    private const val RELEASE = 1
    private const val RELEASED = 2
    private const val FAILED = 3
    private const val TOKEN = "hold"
    private const val DEADLINE = "until"
    internal const val TIMEOUT_MS = 10_000L

    fun blockUsbEntry(context: Context, intent: Intent?): Boolean =
        (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED ||
            intent?.component?.className == "com.carmore.app.AppleUsbEntry") &&
            StartupRouter.androidOwnsConnection(context)

    fun releaseForAndroid(home: Activity, token: String?, done: (Boolean) -> Unit) {
        // Bind only for the exact hold the driver agreed to end.
        if (token == null || home.isFinishing || home.isDestroyed || token != StartupRouter.heldToken(home)) {
            done(false)
            return
        }
        Request(home, token, done).bind()
    }

    private class Request(
        private val home: Activity,
        private val token: String,
        private val done: (Boolean) -> Unit,
    ) : ServiceConnection {
        private val app = home.applicationContext
        private val main = Handler(Looper.getMainLooper())
        private val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        private val timeout = Runnable { finish(false) }
        private var finished = false
        private var sent = false

        fun bind() {
            main.postDelayed(timeout, TIMEOUT_MS)
            val service = Intent(app, EngineKeepAliveService::class.java).setAction(ACTION)
            // No BIND_AUTO_CREATE. A stale marker must never start a new CarPlay process.
            if (!runCatching { app.bindService(service, this, 0) }.getOrDefault(false)) finish(false)
        }

        private fun finish(released: Boolean) {
            if (finished) return
            finished = true
            main.removeCallbacks(timeout)
            runCatching { app.unbindService(this) }
            done(released && SystemClock.elapsedRealtime() < deadline && !home.isFinishing && !home.isDestroyed &&
                StartupRouter.heldToken(app) == null)
        }

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (finished || sent) return
            if (home.isFinishing || home.isDestroyed || SystemClock.elapsedRealtime() >= deadline ||
                token != StartupRouter.heldToken(app)) return finish(false)
            sent = true
            val request = Message.obtain(null, RELEASE).apply {
                data = Bundle().apply {
                    putString(TOKEN, token)
                    putLong(DEADLINE, deadline)
                }
                replyTo = Messenger(Handler(Looper.getMainLooper()) { reply ->
                    finish(reply.sendingUid == Process.myUid() && reply.what == RELEASED)
                    true
                })
            }
            runCatching { Messenger(service).send(request) }.onFailure { finish(false) }
        }

        // Stopping the service and delivering its final reply use separate Binder channels.
        // After dispatch, only the reply (or our deadline) decides whether it is safe to switch.
        override fun onServiceDisconnected(name: ComponentName) { if (!sent) finish(false) }
        override fun onBindingDied(name: ComponentName) { if (!sent) finish(false) }
        override fun onNullBinding(name: ComponentName) = finish(false)
    }

    fun endpoint(context: Context, release: ((Boolean) -> Unit) -> Unit): IBinder =
        Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.sendingUid != Process.myUid() || message.what != RELEASE) return@Handler true
            val reply = message.replyTo ?: return@Handler true
            val token = message.data.getString(TOKEN)
            val deadline = message.data.getLong(DEADLINE)
            fun answer(ok: Boolean) {
                runCatching { reply.send(Message.obtain(null, if (ok) RELEASED else FAILED)) }
            }
            // Reject stale deliveries, including a request from a previous hold of the same phone.
            if (token == null || SystemClock.elapsedRealtime() >= deadline || token != StartupRouter.heldToken(context))
                answer(false)
            else release(::answer)
            true
        }).binder
}

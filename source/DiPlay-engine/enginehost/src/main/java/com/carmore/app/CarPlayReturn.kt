package com.carmore.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import java.lang.ref.WeakReference
import java.util.UUID

/** “后台保持” opens home deliberately. Only a subsequent external visit may resume that hold. */
internal class HomeReturnVisits(private var stoppedHold: String? = null) {
    var hold: String? = null
        private set
    var eligible = false
        private set
    private var internal = false

    fun resume(current: String?) {
        hold = current
        eligible = !internal && (current == null || current == stoppedHold)
        stoppedHold = null
        internal = false
    }

    fun stop() {
        stoppedHold = hold
    }

    fun internalPage() {
        internal = true
        cancel()
    }

    fun cancel() {
        eligible = false
    }
}

/** Main thread, :diplay only. An offer cannot transfer to a new phone, activity or controller session. */
internal class ReturnOffer {
    private var id: String? = null
    private var hold: String? = null
    private var deadline = 0L
    private var session = WeakReference<Any>(null)

    fun issue(live: Any, token: String?, until: Long): String {
        session = WeakReference(live)
        hold = token
        deadline = until
        return UUID.randomUUID().toString().also { id = it }
    }

    fun consume(key: String?, live: Any?, token: String?, now: Long): Boolean {
        if (key == null || key != id) return false
        id = null
        return now < deadline && hold == token && live != null && session.get() === live
    }
}

/** Ask the already running private engine. A service notification alone is not a live projection. */
internal object CarPlayReturn {
    const val ACTION = "com.carmore.app.RESTORE_LIVE_CARPLAY"
    private const val HOLD = "hold"
    private const val KEY = "offer"
    private const val UNTIL = "until"
    private const val TIMEOUT = 1_500L
    private val offer = ReturnOffer()

    fun request(home: Activity, hold: String?, stillHome: () -> Boolean) {
        val app = home.applicationContext
        val main = Handler(Looper.getMainLooper())
        val until = SystemClock.elapsedRealtime() + TIMEOUT
        val connection = object : ServiceConnection {
            var done = false
            val timeout = Runnable { finish(null) }

            fun finish(key: String?) {
                if (done) return
                done = true
                main.removeCallbacks(timeout)
                runCatching { app.unbindService(this) }
                if (key == null || SystemClock.elapsedRealtime() >= until || !stillHome()) return
                val intent = Intent(home, EngineHostActivity::class.java).setAction(ACTION)
                    .putExtra(KEY, key).putExtra(HOLD, hold)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION)
                val opened = runCatching { home.startActivity(intent) }.isSuccess
                CarPlayDiagnostics.event(home, "home restore held=${hold != null} opened=$opened")
            }

            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                if (done || SystemClock.elapsedRealtime() >= until || !stillHome()) return finish(null)
                val request = Message.obtain().apply {
                    data.putLong(UNTIL, until)
                    data.putString(HOLD, hold)
                    replyTo = Messenger(Handler(Looper.getMainLooper()) { reply ->
                        finish(if (reply.sendingUid == Process.myUid()) reply.data.getString(KEY) else null)
                        true
                    })
                }
                runCatching { Messenger(service).send(request) }.onFailure { finish(null) }
            }
            override fun onServiceDisconnected(name: ComponentName) = finish(null)
            override fun onBindingDied(name: ComponentName) = finish(null)
            override fun onNullBinding(name: ComponentName) = finish(null)
        }
        main.postDelayed(connection.timeout, TIMEOUT)
        val service = Intent(app, EngineKeepAliveService::class.java).setAction(ACTION)
        // No BIND_AUTO_CREATE. Never start a service to find out whether a session exists.
        if (!runCatching { app.bindService(service, connection, 0) }.getOrDefault(false)) connection.finish(null)
    }

    fun endpoint(context: Context, liveSession: (String?) -> Any?): IBinder =
        Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.sendingUid != Process.myUid()) return@Handler true
            val reply = message.replyTo ?: return@Handler true
            val hold = message.data.getString(HOLD)
            val until = message.data.getLong(UNTIL)
            val response = Message.obtain()
            if (SystemClock.elapsedRealtime() < until && StartupRouter.mayRestoreApple(context, hold)) {
                liveSession(hold)?.let { response.data.putString(KEY, offer.issue(it, hold, until)) }
            }
            runCatching { reply.send(response) }
            true
        }).binder

    fun <T : Any> accept(context: Context, intent: Intent, creating: Boolean, liveSession: (String?) -> T?): T? {
        val hold = intent.getStringExtra(HOLD)
        // A paused host must already exist. Only a held controller needs a new UI.
        if (creating != (hold != null) || !StartupRouter.mayRestoreApple(context, hold)) return null
        val live = liveSession(hold)
        return if (offer.consume(intent.getStringExtra(KEY), live, hold, SystemClock.elapsedRealtime())) live else null
    }

    fun stillHeld(context: Context, intent: Intent): Boolean =
        intent.getStringExtra(HOLD)?.let { StartupRouter.mayRestoreApple(context, it) } == true
}

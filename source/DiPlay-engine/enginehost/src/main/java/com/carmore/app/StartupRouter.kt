package com.carmore.app

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import java.io.File
import java.lang.ref.WeakReference
import java.util.UUID

/** Routes the app to the start page selected in Settings → 启动时进入. */
object StartupRouter {

    private const val PREFS = "carmore_settings"
    private const val KEY_STARTUP_MODE = "startup_mode"
    private const val APPLE_ACTIVITY = "com.carmore.app.EngineHostActivity"

    internal const val RETURN_HOME = "com.unifiedconnect.RETURN_HOME"
    private const val HOME = "com.unifiedconnect.app.UnifiedMainActivity"
    private const val ROUTED = "com.carmore.app.startup_handled"
    private const val SKIP_GUIDE = "com.carmore.app.skip_guide"
    private const val BIND_GRACE = 21_000L // shell bind timeout is 20 s
    private const val EXIT_GRACE = 10_000L
    internal const val HOLD_MS = 10 * 60_000L

    // The shell and projection run in separate processes. SharedPreferences would cache stale values.
    private fun marker(context: Context) = File(context.filesDir, "carplay-home-return")

    private fun boot(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)

    private fun running(context: Context, suffix: String, pid: Int? = null): Boolean {
        if (pid == Process.myPid()) return true
        val processes = runCatching {
            context.getSystemService(ActivityManager::class.java)?.runningAppProcesses
        }.getOrNull() ?: return true // Never clear a possibly live selection if process visibility is restricted.
        return processes.any {
            it.uid == context.applicationInfo.uid && it.processName == context.packageName + suffix &&
                (if (pid != null) it.pid == pid else it.importance < ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED)
        }
    }

    private fun stamp(context: Context, kind: String) =
        "${SystemClock.elapsedRealtime()},$kind,${System.currentTimeMillis()},${boot(context)}," +
            "${Process.myPid()},${SystemClock.uptimeMillis()}"

    // Only the process that recorded a pause can keep it alive. A force-stop invalidates
    // both the pending connection and a previous hold, even within their normal timeout.
    private fun validStamp(context: Context, file: File, owner: String): String? = runCatching {
        if (!file.exists()) return null
        val value = file.readText()
        val fields = value.split(',')
        val previousBoot = fields.getOrNull(3)?.toIntOrNull() ?: -1
        if (previousBoot >= 0 && boot(context).let { it >= 0 && it != previousBoot }) return null
        val limit = when (fields[1]) {
            "hold" -> HOLD_MS
            "android" -> BIND_GRACE
            "disconnect" -> EXIT_GRACE
            "closing" -> Long.MAX_VALUE
            else -> return null
        }
        // Hold expiry is scheduled with Handler.postDelayed. Use that same clock
        // across deep sleep and GPS clock corrections, while accepting 115 markers.
        val since = fields.getOrNull(5)?.toLongOrNull()
        val age = if (since != null) SystemClock.uptimeMillis() - since
            else SystemClock.elapsedRealtime() - fields[0].toLong()
        if (age !in 0 until limit) return null
        if (since == null && kotlin.math.abs(System.currentTimeMillis() - fields[2].toLong()) >= limit) return null
        value.takeIf { running(context, owner, fields.getOrNull(4)?.toIntOrNull()) }
    }.getOrNull()

    internal fun blockAutomaticEntry(context: Context) = validStamp(context, marker(context), ":diplay") != null

    internal fun heldToken(context: Context) =
        validStamp(context, marker(context), ":diplay")?.takeIf { it.split(',')[1] == "hold" }

    // The shell can be reclaimed while the private engine keeps playing. The
    // launcher then creates a new home, with no previous onStop in this process.
    // Capture the original intent before applyIfNeeded rewrites its action.
    internal fun launcherHold(home: Activity): String? {
        val entry = home.intent ?: return null
        if (entry.action != Intent.ACTION_MAIN || !entry.hasCategory(Intent.CATEGORY_LAUNCHER) ||
            entry.getBooleanExtra(ROUTED, false) ||
            entry.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return heldToken(home)
    }

    private fun pending(context: Context) = File(context.filesDir, "android-start-pending")
    private fun closing(context: Context) = File(context.filesDir, "carplay-closing")
    private var currentHome = WeakReference<Activity>(null)
    private var selectedAndroid: String? = null
    @Volatile private var androidHome = WeakReference<Activity>(null)

    internal fun markClosing(context: Context): String {
        val token = stamp(context, "closing")
        runCatching { writePrivateSnapshot(closing(context), token) }
        return token
    }

    // Both calls run on the projection main thread. An older teardown may not
    // release the guard for a newer session.
    internal fun closed(context: Context, token: String) {
        runCatching { closing(context).let { if (it.readText() == token) it.delete() } }
    }

    internal fun appleClosing(context: Context) = validStamp(context, closing(context), ":diplay") != null

    internal fun claimHome(home: Activity) {
        if (isCurrentHome(home)) return
        currentHome = WeakReference(home)
        val mode = home.getSharedPreferences("unified_mode", Context.MODE_PRIVATE).getString("mode", "")
        selectedAndroid = if (mode == "android") pendingAndroid(home) else null
    }

    internal fun isCurrentHome(home: Activity) = currentHome.get() === home

    internal fun pendingAndroid(context: Context) = validStamp(context, pending(context), "")

    internal fun modeChanged(home: Activity, android: Boolean) {
        if (!isCurrentHome(home)) return
        if (android) {
            // Reuse the guard when the shell confirms the selection. A later clear
            // must only end that request, even if another tap is already pending.
            selectedAndroid = pendingAndroid(home) ?: beginAndroid(home)
        } else {
            selectedAndroid?.let { endPending(home, it) }
            selectedAndroid = null
        }
    }

    // Only the home process's main thread writes this marker. The projection process
    // reads it, including while the home is waiting for an Apple release reply.
    internal fun beginAndroid(home: Activity, afterRelease: String? = null): String? {
        if (afterRelease != null && pendingAndroid(home) != afterRelease) return null
        androidHome = WeakReference(home)
        WirelessModeSwitch.cancel()
        // Keep the 116 stamp fields readable. Two taps can have identical clock values.
        // After a successful release give the same request a full shell bind window.
        val id = afterRelease?.substringAfterLast(',') ?: UUID.randomUUID().toString()
        val token = stamp(home, "android") + "," + id
        return runCatching {
            writePrivateSnapshot(pending(home), token)
            token
        }.getOrNull()
    }

    internal fun endPending(context: Context, token: String) {
        // Keep androidHome until the page is destroyed. Cancelling a request must not
        // let a passive Bluetooth event pull the user away from a manual return.
        runCatching { pending(context).let { if (it.readText() == token) it.delete() } }
    }

    private fun modeCall(context: Context, method: String, arg: String? = null): Bundle? = runCatching {
        context.contentResolver.call(Uri.parse("content://${context.packageName}.mode"), method, arg, null)
    }.getOrNull()

    // The CarLife boot/USB receivers share :carlife with the runtime. Only the
    // actual service counts. Android O and later still expose the app's own services.
    @Suppress("DEPRECATION")
    private fun serviceRunning(context: Context, name: String, process: String): Boolean {
        val services = runCatching {
            context.getSystemService(ActivityManager::class.java)?.getRunningServices(Int.MAX_VALUE)
        }.getOrNull() ?: return running(context, process)
        return services.any {
            it.uid == context.applicationInfo.uid && it.pid > 0 && it.restarting == 0L &&
                it.process == context.packageName + process && it.service?.className == name
        }
    }

    internal fun appleBusy(context: Context) = appleClosing(context) ||
        serviceRunning(context, EngineKeepAliveService::class.java.name, ":diplay")

    // USB events arrive in :diplay. Do not rely on a SharedPreferences cache or
    // wake a stale engine. The pending guard also covers the pre-bind interval.
    internal fun androidOwnsConnection(context: Context): Boolean {
        if (pendingAndroid(context) != null) return true
        return serviceRunning(context, "com.unifiedconnect.app.AndroidRuntimeService", ":carlife")
    }

    internal fun suppressHomeRadio(context: Context): Boolean =
        androidHome.get()?.let { it === context || it.applicationContext === context } == true ||
            context.getSharedPreferences("unified_mode", Context.MODE_PRIVATE).getString("mode", "") == "android" ||
            pendingAndroid(context) != null || blockAutomaticEntry(context) || appleClosing(context)

    // A hold may be resumed only for the exact home visit that observed it. Never
    // treat a disconnect, a pending CarLife selection or a teardown as an idle home.
    internal fun mayRestoreApple(context: Context, hold: String?): Boolean {
        val current = validStamp(context, marker(context), ":diplay")
        return current == hold && (current == null || current.split(',')[1] == "hold") &&
            !appleClosing(context) && !androidOwnsConnection(context)
    }

    internal fun mayRestoreFromHome(home: Activity, hold: String?) =
        isCurrentHome(home) && androidHome.get() !== home &&
            home.getSharedPreferences("unified_mode", Context.MODE_PRIVATE).getString("mode", "") != "android" &&
            mayRestoreApple(home, hold)

    internal fun forgetHome(home: Activity) {
        if (isCurrentHome(home)) {
            currentHome.clear()
            selectedAndroid = null
        }
        if (androidHome.get() === home) androidHome.clear()
    }

    internal fun clearReturn(context: Context) {
        runCatching { marker(context).delete() }
    }

    internal fun returnHome(activity: Activity, held: Boolean) {
        val reason = if (held) "hold" else "disconnect"
        val saved = runCatching {
            writePrivateSnapshot(marker(activity), stamp(activity, reason))
        }.isSuccess
        val opened = runCatching {
            activity.startActivity(Intent(RETURN_HOME).setClassName(activity, HOME)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }.isSuccess
        CarPlayDiagnostics.event(activity, "home return reason=$reason opened=$opened saved=$saved")
        activity.finish()
    }

    @JvmStatic
    fun applyFirstRunGuide(activity: Activity) {
        if (activity.intent?.getBooleanExtra(SKIP_GUIDE, false) == true) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("first_run_done", false)) return
        val mode = prefs.getString(KEY_STARTUP_MODE, "home") ?: "home"
        if (mode != "home") return
        prefs.edit().putBoolean("first_run_done", true).apply()
        AlertDialog.Builder(activity, SettingsTheme.dialogTheme(activity))
            .setTitle("首次使用提示")
            .setMessage(
                "连接 CarPlay 需要：\n" +
                    "1. 允许“录音”权限（麦克风）；\n" +
                    "2. 允许建立 VPN 连接（CarPlay 网络通道）；\n" +
                    "3. iPhone 使用原装或 MFi 认证数据线。\n\n" +
                    "安卓手机请先安装并打开 CarLife。",
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    @JvmStatic
    fun applyIfNeeded(activity: Activity) {
        val entry = activity.intent ?: return
        val action = entry.action
        if (action != Intent.ACTION_MAIN && action != RETURN_HOME && action != null) {
            entry.putExtra(SKIP_GUIDE, true)
            return // In particular, leave the shell's explicit RESTART_MODE intact.
        }
        val repeat = entry.getBooleanExtra(ROUTED, false) ||
            entry.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        entry.putExtra(ROUTED, true)
        // RETURN_HOME suppresses the legacy last_mode fallback, but it also tells the
        // shell to STOP a selected runtime. Do not send it for an Android startup.
        entry.action = RETURN_HOME
        if (action == RETURN_HOME) {
            entry.putExtra(SKIP_GUIDE, true)
            return
        }
        val state = modeCall(activity, "read")
        val selected = state?.getString("mode")
            ?: activity.getSharedPreferences("unified_mode", Context.MODE_PRIVATE).getString("mode", "").orEmpty()
        if (repeat || blockAutomaticEntry(activity)) {
            entry.putExtra(SKIP_GUIDE, true)
            if (selected == "android" && androidOwnsConnection(activity)) entry.action = Intent.ACTION_MAIN
            return
        }

        val target = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STARTUP_MODE, "home")
        if (selected.isNotEmpty()) {
            val active = when (selected) {
                "android" -> androidOwnsConnection(activity)
                "apple" -> running(activity, ":diplay")
                else -> true
            }
            if (active) {
                entry.action = Intent.ACTION_MAIN
                entry.putExtra(SKIP_GUIDE, true)
                return
            }
            // A killed runtime leaves its mode behind. Compare-and-clear only the
            // stale mode, never an intervening selection or a live service.
            if (selected != target || selected != "android" || state?.getString("stop_status") != "running") {
                if (modeCall(activity, "clear", selected)?.getString("mode") != "") return
            }
        }

        if (target == "android") {
            if (appleBusy(activity)) {
                Toast.makeText(activity, "苹果连接仍在使用，请先断开再切换。", Toast.LENGTH_LONG).show()
                return
            }
            val token = beginAndroid(activity)
            val reply = if (token != null) modeCall(activity, "select", "android") else null
            val ready = reply?.getBoolean("accepted") == true && reply.getString("mode") == "android"
            if (ready) {
                // Re-selecting a stale "android" value after a force-stop does not
                // fire a SharedPreferences change. Record the confirmed request too.
                if (isCurrentHome(activity) && pendingAndroid(activity) == token) selectedAndroid = token
                // The unmodified home now binds AndroidRuntimeService, waits for its
                // ready reply, then opens CarLife once, just like a manual selection.
                entry.action = Intent.ACTION_MAIN
            } else {
                if (token != null) endPending(activity, token)
                Toast.makeText(activity, "暂时无法启动 CarLife，请点安卓手机重试。", Toast.LENGTH_LONG).show()
            }
            CarPlayDiagnostics.event(activity, "startup android selected=$ready")
            return
        }
        // A live engine will be queried after home gets focus. A regular startup
        // intent here would also start a fresh connection if that session ended.
        if (target != "apple" || androidOwnsConnection(activity) || appleBusy(activity)) return
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(activity, APPLE_ACTIVITY)
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        val opened = runCatching { activity.startActivity(intent) }.isSuccess
        if (opened) activity.overridePendingTransition(0, 0)
        CarPlayDiagnostics.event(activity, "startup apple opened=$opened")
    }
}

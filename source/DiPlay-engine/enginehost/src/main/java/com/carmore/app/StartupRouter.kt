package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import java.io.File

/** Routes the app to the start page selected in Settings → 启动时进入. */
object StartupRouter {

    private const val PREFS = "carmore_settings"
    private const val KEY_STARTUP_MODE = "startup_mode"
    private const val APPLE_ACTIVITY = "com.carmore.app.EngineHostActivity"
    private const val ANDROID_ACTIVITY = "com.baidu.carlifevehicle.CarlifeActivity"

    internal const val RETURN_HOME = "com.unifiedconnect.RETURN_HOME"
    private const val HOME = "com.unifiedconnect.app.UnifiedMainActivity"
    private const val ROUTED = "com.carmore.app.startup_handled"
    private const val SKIP_GUIDE = "com.carmore.app.skip_guide"
    private const val EXIT_GRACE = 10_000L
    internal const val HOLD_MS = 10 * 60_000L

    // The shell and projection run in separate processes. SharedPreferences would cache stale values.
    private fun marker(context: Context) = File(context.filesDir, "carplay-home-return")

    private fun boot(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)

    internal fun blockAutomaticEntry(context: Context): Boolean = runCatching {
        val file = marker(context)
        if (!file.exists()) return false
        val fields = file.readText().split(',')
        // A car reboot resets uptime. The old ten-minute hold cannot survive it.
        val previousBoot = fields.getOrNull(3)?.toIntOrNull() ?: -1
        if (previousBoot >= 0 && boot(context).let { it >= 0 && it != previousBoot }) return false
        val age = SystemClock.elapsedRealtime() - fields[0].toLong()
        val limit = if (fields[1] == "hold") HOLD_MS else EXIT_GRACE
        age in 0 until limit && kotlin.math.abs(System.currentTimeMillis() - fields[2].toLong()) < limit
    }.getOrDefault(false)

    internal fun clearReturn(context: Context) {
        runCatching { marker(context).delete() }
    }

    internal fun returnHome(activity: Activity, held: Boolean) {
        val reason = if (held) "hold" else "disconnect"
        val saved = runCatching {
            writePrivateSnapshot(marker(activity), "${SystemClock.elapsedRealtime()},$reason,${System.currentTimeMillis()},${boot(activity)}")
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
        // The shell checks this action *after* this hook. Suppress its second,
        // independent last_mode launch, even when the requested startup page is home.
        entry.action = RETURN_HOME
        val returning = action == RETURN_HOME || entry.getBooleanExtra(ROUTED, false) ||
            entry.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 || blockAutomaticEntry(activity)
        entry.putExtra(ROUTED, true)
        if (returning) {
            entry.putExtra(SKIP_GUIDE, true)
            CarPlayDiagnostics.event(activity, "startup stay_home")
            return
        }
        val mode = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STARTUP_MODE, "home") ?: "home"
        val target = when (mode) {
            "apple" -> APPLE_ACTIVITY
            "android" -> ANDROID_ACTIVITY
            else -> return
        }
        val intent = Intent().apply {
            setClassName(activity, target)
            this.action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        val opened = runCatching { activity.startActivity(intent) }.isSuccess
        if (opened) activity.overridePendingTransition(0, 0)
        CarPlayDiagnostics.event(activity, "startup target=$mode opened=$opened")
    }
}

package com.carmore.app

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.ViewTreeObserver
import android.widget.Toast
import com.shilapi.xcertplay.network.CarHotspotTethering.Result

/**
 * Installed in the shell's onCreate. Wait for a real foreground home screen, including
 * a warm return with no new launch intent. Merely drawing the home view is not an entry.
 */
internal class HomeWirelessEntry(private val home: Activity) :
    Application.ActivityLifecycleCallbacks, ViewTreeObserver.OnWindowFocusChangeListener {
    private val decor = home.window.decorView
    private var resumed = false
    private var handled = false
    private val returns = HomeReturnVisits(StartupRouter.launcherHold(home))
    private var dismissSwitchPrompt: (() -> Unit)? = null
    @Volatile private var visit = 0
    private val modes = home.getSharedPreferences("unified_mode", Context.MODE_PRIVATE)
    private val modeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "mode" && StartupRouter.isCurrentHome(home)) {
            val android = modes.getString("mode", "") == "android"
            StartupRouter.modeChanged(home, android)
            if (!android) disarmLegacyResume()
        }
    }

    // Warm launcher intents go straight to the fixed shell's onNewIntent. Its only
    // fallback when idle is last_mode. A manual return must leave that path idle,
    // without touching the driver's startup_mode or the active service's mode.
    private fun disarmLegacyResume() {
        if (modes.getString("mode", "").isNullOrEmpty() && modes.contains("last_mode"))
            modes.edit().remove("last_mode").apply()
    }

    fun install() {
        disarmLegacyResume()
        modes.registerOnSharedPreferenceChangeListener(modeListener)
        dismissSwitchPrompt = HomePhoneSwitch.install(home, { visit }, returns::cancel)
        home.application.registerActivityLifecycleCallbacks(this)
    }

    private val check = Runnable {
        if (!resumed || handled || !home.hasWindowFocus() || home.isFinishing || home.isDestroyed)
            return@Runnable
        handled = true
        val current = visit
        val hold = returns.hold
        if (returns.eligible && (hold != null || StartupRouter.appleBusy(home)) &&
            StartupRouter.mayRestoreFromHome(home, hold)) {
            CarPlayReturn.request(home, hold) {
                current == visit && resumed && returns.eligible && home.hasWindowFocus() &&
                    !home.isFinishing && !home.isDestroyed && StartupRouter.mayRestoreFromHome(home, hold)
            }
            return@Runnable
        }
        if (StartupRouter.suppressHomeRadio(home)) return@Runnable
        WirelessModeSwitch.onHomeEntry(home.applicationContext, { current != visit }) { direct, result ->
            val hint = WirelessModeSwitch.problem(direct, result) ?: return@onHomeEntry
            decor.post {
                if (current == visit && resumed && home.hasWindowFocus() && !home.isFinishing && !home.isDestroyed)
                    Toast.makeText(home, hint.hint, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        decor.removeCallbacks(check)
        // Ignore fleeting home windows on the way to CarLife or the Apple activity.
        if (hasFocus && resumed && !handled) decor.postDelayed(check, 350)
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity !== home) {
            // Settings, diagnostics and tutorials live in this process. Projection
            // activities live in separate processes and do not enter this branch.
            returns.internalPage()
            return
        }
        if (resumed) return
        StartupRouter.claimHome(home)
        returns.resume(StartupRouter.heldToken(home))
        resumed = true
        handled = false
        decor.viewTreeObserver.addOnWindowFocusChangeListener(this)
        onWindowFocusChanged(home.hasWindowFocus())
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity !== home) return
        resumed = false
        visit++
        dismissSwitchPrompt?.invoke()
        decor.removeCallbacks(check)
        decor.viewTreeObserver.removeOnWindowFocusChangeListener(this)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (activity !== home) return
        if (resumed) onActivityPaused(activity)
        modes.unregisterOnSharedPreferenceChangeListener(modeListener)
        StartupRouter.forgetHome(home)
        home.application.unregisterActivityLifecycleCallbacks(this)
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) {
        if (activity === home) returns.stop()
    }

    companion object {
        // The shell's ModeProvider lives in this process. A persisted selection alone
        // can outlive a car restart, so confirm that the selected runtime still exists.
        fun projectionRunning(app: Context): Boolean {
            if (StartupRouter.suppressHomeRadio(app)) return true
            val prefs = app.getSharedPreferences("unified_mode", Context.MODE_PRIVATE)
            if (prefs.getString("stop_status", null) != "running") return false
            val process = when (prefs.getString("mode", null)) {
                "android" -> ":carlife"
                "apple" -> ":diplay"
                else -> return false
            }
            val running = app.getSystemService(ActivityManager::class.java)?.runningAppProcesses ?: return true
            return running.any {
                it.uid == app.applicationInfo.uid && it.processName == app.packageName + process &&
                    it.importance < ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
            }
        }
    }
}

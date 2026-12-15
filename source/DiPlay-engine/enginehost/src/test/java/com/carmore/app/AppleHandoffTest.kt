package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.os.Looper
import android.os.Messenger
import android.widget.Button
import android.widget.TextView
import android.widget.FrameLayout
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [AppleHandoffTest.LocalMessenger::class])
class AppleHandoffTest {
    // The default ShadowMessenger only records send(). Exercise Android's local binder delivery.
    @Implements(Messenger::class)
    class LocalMessenger

    // Robolectric records bindService in the started-services queue too. Observe the real calls
    // before forwarding them, so an accidental start or BIND_AUTO_CREATE cannot hide in that queue.
    class Calls(base: Context) : ContextWrapper(base) {
        val binds = mutableListOf<Pair<Intent, Int>>()
        val starts = mutableListOf<Intent>()
        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            binds += service to flags
            return super.bindService(service, conn, flags)
        }
        override fun startService(service: Intent): ComponentName? {
            starts += service
            return super.startService(service)
        }
        override fun startForegroundService(service: Intent): ComponentName? {
            starts += service
            return super.startForegroundService(service)
        }
    }

    // Match the fixed shell's actual names and reflection signatures.
    class Card(home: Activity) : FrameLayout(home) {
        @JvmField val E0 = TextView(home).apply { text = "点击开始连接" }
        init { addView(E0) }
    }

    class Shell : Activity() {
        lateinit var O0: TextView
        lateinit var T0: TextView
        lateinit var card: Card
        @JvmField var c = ""
        var failEntry = false
        lateinit var K0: Button
        lateinit var L0: Button
        lateinit var calls: Calls
        val entries = mutableListOf<Pair<Boolean, String>>()
        override fun onCreate(state: Bundle?) {
            super.onCreate(state)
            calls = Calls(super.getApplicationContext())
            K0 = Button(this)
            L0 = Button(this)
            O0 = TextView(this)
            T0 = TextView(this).apply { text = "正在启动…" }
            card = Card(this).apply { addView(L0) }
        }
        override fun getApplicationContext(): Context =
            if (::calls.isInitialized) calls else super.getApplicationContext()
        fun l(restart: Boolean, mode: String) {
            check(!failEntry)
            entries += restart to mode
            c = mode
            O0.text = "正在准备连接模块…"
        }
    }

    private val controller = Robolectric.buildActivity(Shell::class.java).setup()
    private val home = controller.get()
    private val app = shadowOf(home.application)
    private val main = shadowOf(Looper.getMainLooper())
    private val results = mutableListOf<Boolean>()

    private fun returnToHome(held: Boolean) {
        val engine = Robolectric.buildActivity(Activity::class.java).setup().get()
        StartupRouter.returnHome(engine, held)
        shadowOf(engine).nextStartedActivity
        controller.windowFocusChanged(true)
    }

    private fun endpoint(release: ((Boolean) -> Unit) -> Unit) {
        app.setComponentNameAndServiceForBindService(
            ComponentName(home, EngineKeepAliveService::class.java), AppleHandoff.endpoint(home, release),
        )
    }

    private fun bind(release: ((Boolean) -> Unit) -> Unit) {
        endpoint(release)
        AppleHandoff.releaseForAndroid(home, StartupRouter.heldToken(home)) { results += it }
    }

    private fun assertBoundOnlyToExistingService() {
        val (intent, flags) = home.calls.binds.single()
        assertEquals(ComponentName(home, EngineKeepAliveService::class.java), intent.component)
        assertEquals(AppleHandoff.ACTION, intent.action)
        assertEquals(0, flags and Context.BIND_AUTO_CREATE)
        assertTrue(home.calls.starts.isEmpty())
    }

    @Test fun onlyAndroidBindingGetsTheCarLifeStatus() {
        HomePhoneSwitch.install(home)
        home.c = "apple"
        home.O0.text = "正在准备连接模块…"
        assertEquals("正在准备连接模块…", home.O0.text.toString())
        assertEquals("正在启动…", home.T0.text.toString())
        home.c = "android"
        home.O0.text = "正在准备连接模块…"
        assertEquals("正在启动 CarLife，请稍候…", home.O0.text.toString())
        assertEquals("正在启动 CarLife，请稍候…", home.T0.text.toString())
        home.O0.text = "无法绑定连接模块。"
        assertEquals("CarLife 服务暂不可用，请点「重试释放」。", home.O0.text.toString())
        assertEquals("正在启动…", home.T0.text.toString())
        home.O0.text = "正在断开连接并释放资源…"
        assertEquals("正在断开连接并释放资源…", home.O0.text.toString())
        home.O0.text = "正在准备连接模块…"
        home.c = "apple"
        home.O0.text = "正在准备连接模块…"
        assertEquals("正在启动…", home.T0.text.toString())
    }

    @Test fun shellErrorDoesNotBlameAnAppleConnection() {
        HomePhoneSwitch.install(home)
        home.failEntry = true
        home.L0.performClick()
        assertTrue(ShadowToast.getTextOfLatestToast().toString().contains("未能打开 CarLife"))
        assertFalse(StartupRouter.androidOwnsConnection(home))
    }

    @Test fun idleAndManualDisconnectNeverStartOrBindAnEngine() {
        StartupRouter.clearReturn(home)
        bind { fail("no hold") }
        returnToHome(false)
        bind { fail("disconnect is not a hold") }
        main.idle()
        assertEquals(listOf(false, false), results)
        assertTrue(app.boundServiceConnections.isEmpty())
        assertTrue(app.unboundServiceConnections.isEmpty())
        assertTrue(home.calls.binds.isEmpty())
        assertTrue(home.calls.starts.isEmpty())
    }

    @Test fun waitsForTheReleaseAcknowledgementAndUnbindsOnce() {
        returnToHome(true)
        lateinit var reply: (Boolean) -> Unit
        bind { reply = it }
        main.idle()
        assertTrue(results.isEmpty())
        StartupRouter.clearReturn(home)
        reply(true)
        main.idleFor(12, TimeUnit.SECONDS)
        assertEquals(listOf(true), results)
        assertEquals(1, app.unboundServiceConnections.size)
        assertBoundOnlyToExistingService()
    }

    private fun prompt() = requireNotNull(ShadowAlertDialog.getLatestAlertDialog()).also {
        assertTrue(it.isShowing)
        assertEquals("切换", it.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        assertEquals("取消", it.getButton(AlertDialog.BUTTON_NEGATIVE).text.toString())
    }

    @Test fun cancelAndBackKeepAppleHeldAndNeverStartAnAndroidRequest() {
        returnToHome(true)
        val hold = requireNotNull(StartupRouter.heldToken(home))
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        val first = prompt()
        home.L0.performClick()
        assertSame(first, prompt())
        assertNull(StartupRouter.pendingAndroid(home))
        assertTrue(home.calls.binds.isEmpty())
        first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        main.idle()
        assertFalse(first.isShowing)
        home.L0.performClick()
        val next = prompt()
        assertNotSame(first, next)
        next.cancel()
        main.idle()
        assertTrue(home.entries.isEmpty())
        assertTrue(home.calls.binds.isEmpty())
        assertTrue(home.calls.starts.isEmpty())
        assertNull(StartupRouter.pendingAndroid(home))
        assertEquals(hold, StartupRouter.heldToken(home))
        assertTrue(home.K0.isEnabled && home.L0.isEnabled)
    }

    @Test fun aReplacedHoldCannotBeReleasedByConfirmingThePreviousPrompt() {
        returnToHome(true)
        val old = requireNotNull(StartupRouter.heldToken(home))
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        val dialog = prompt()
        main.idleFor(1, TimeUnit.SECONDS)
        returnToHome(true)
        val current = requireNotNull(StartupRouter.heldToken(home))
        assertNotEquals(old, current)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        main.idle()
        assertNull(StartupRouter.pendingAndroid(home))
        assertTrue(home.calls.binds.isEmpty())
        assertTrue(home.entries.isEmpty())
        assertEquals(current, StartupRouter.heldToken(home))
    }

    @Test fun leavingHomeDismissesPromptAndInvalidatesQueuedConfirmation() {
        returnToHome(true)
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            entry.onActivityResumed(home)
            home.L0.performClick()
            val dialog = prompt()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            entry.onActivityPaused(home)
            main.idle()
            assertFalse(dialog.isShowing)
            assertTrue(home.calls.binds.isEmpty())
            assertNull(StartupRouter.pendingAndroid(home))
            assertTrue(home.entries.isEmpty())
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun confirmationCannotReplaceANewerAndroidRequest() {
        returnToHome(true)
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        val newer = requireNotNull(StartupRouter.beginAndroid(home))
        prompt().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        main.idle()
        assertTrue(home.calls.binds.isEmpty())
        assertEquals(newer, StartupRouter.pendingAndroid(home))
        assertTrue(home.entries.isEmpty())
    }

    @Test fun androidButtonWaitsForReleaseAndRepeatedTapsOnlyEnterOnce() {
        returnToHome(true)
        lateinit var reply: (Boolean) -> Unit
        endpoint { reply = it }
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        home.L0.performClick()
        val confirm = prompt().getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.performClick()
        confirm.performClick()
        main.idle()
        assertTrue(home.entries.isEmpty())
        assertTrue(StartupRouter.androidOwnsConnection(home))
        assertFalse(home.K0.isEnabled)
        assertFalse(home.L0.isEnabled)
        assertEquals("正在断开苹果连接…", home.card.E0.text.toString())
        assertBoundOnlyToExistingService()
        StartupRouter.clearReturn(home)
        reply(true)
        reply(true)
        main.idle()
        assertEquals(listOf(false to "android"), home.entries)
        assertEquals("点击开始连接", home.card.E0.text.toString())
        assertEquals("正在启动 CarLife，请稍候…", home.O0.text.toString())
        assertTrue(home.K0.isEnabled)
        assertTrue(home.L0.isEnabled)
        assertEquals(1, app.unboundServiceConnections.size)
    }

    @Test fun timeoutRestoresButtonsAndLateReleaseCannotTriggerShell() {
        returnToHome(true)
        lateinit var reply: (Boolean) -> Unit
        endpoint { reply = it }
        home.K0.isEnabled = false
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        prompt().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        main.idleFor(11, TimeUnit.SECONDS)
        assertEquals("点击开始连接", home.card.E0.text.toString())
        assertTrue(ShadowToast.getTextOfLatestToast().toString().contains("超时"))
        assertTrue(home.entries.isEmpty())
        assertFalse(StartupRouter.androidOwnsConnection(home))
        assertFalse(home.K0.isEnabled)
        assertTrue(home.L0.isEnabled)
        StartupRouter.clearReturn(home)
        reply(true)
        main.idle()
        assertTrue(home.entries.isEmpty())
        assertBoundOnlyToExistingService()
    }

    @Test fun aLateReplyCannotReopenAndroidAfterTimeout() {
        returnToHome(true)
        lateinit var reply: (Boolean) -> Unit
        bind { reply = it }
        main.idleFor(11, TimeUnit.SECONDS)
        assertEquals(listOf(false), results)
        reply(true)
        main.idle()
        assertEquals(listOf(false), results)
        assertEquals(1, app.unboundServiceConnections.size)
    }

    @Test fun cancelledHoldCannotCloseADifferentSession() {
        returnToHome(true)
        app.setBindServiceCallsOnServiceConnectedDirectly(false)
        bind { fail("hold was cancelled before binding completed") }
        StartupRouter.clearReturn(home)
        main.idle()
        assertEquals(listOf(false), results)
    }

    @Test fun noHeldControllerIsNeverAnAcknowledgedRelease() {
        returnToHome(true)
        bind { EngineHostActivity.releaseHeldForAndroid(it) }
        main.idle()
        assertEquals(listOf(false), results)
        assertNotNull(StartupRouter.heldToken(home))
    }

    @Test fun startupPreferenceAloneDoesNotBlockAnAppleCableOrManualEntry() {
        home.getSharedPreferences("carmore_settings", 0).edit().putString("startup_mode", "android").apply()
        val usb = Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED).setClassName(home, "com.carmore.app.AppleUsbEntry")
        assertFalse(AppleHandoff.blockUsbEntry(home, usb))
        assertFalse(AppleHandoff.blockUsbEntry(home, Intent(home, EngineHostActivity::class.java)))
    }

    @Test fun quickTapAfterDisconnectCannotRaceAppleTeardownOrBindStoppedService() {
        returnToHome(false)
        HomePhoneSwitch.install(home)
        val first = StartupRouter.markClosing(home)
        main.idleFor(1, TimeUnit.SECONDS)
        val second = StartupRouter.markClosing(home)
        StartupRouter.closed(home, first)
        home.L0.performClick()
        assertTrue(home.entries.isEmpty())
        assertTrue(home.calls.binds.isEmpty())
        assertTrue(home.calls.starts.isEmpty())
        StartupRouter.closed(home, second)
        home.L0.performClick()
        assertEquals(listOf(false to "android"), home.entries)
    }
}

package com.carmore.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Looper
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], manifest = Config.NONE, shadows = [AppleHandoffTest.LocalMessenger::class])
class AndroidStartGenerationTest {
    private val controller = Robolectric.buildActivity(AppleHandoffTest.Shell::class.java).setup()
    private val home = controller.get()
    private val main = shadowOf(Looper.getMainLooper())
    private val pending = File(home.filesDir, "android-start-pending")
    private val usb = Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED)
    private lateinit var reply: (Boolean) -> Unit

    private fun startHandoff(visit: () -> Int = { 0 }) {
        val engine = Robolectric.buildActivity(Activity::class.java).setup().get()
        StartupRouter.returnHome(engine, true)
        shadowOf(engine).nextStartedActivity
        controller.windowFocusChanged(true)
        shadowOf(home.application).setComponentNameAndServiceForBindService(
            ComponentName(home, EngineKeepAliveService::class.java),
            AppleHandoff.endpoint(home) { reply = it },
        )
        HomePhoneSwitch.install(home, visit)
        home.L0.performClick()
        assertFalse(AppleHandoff.blockUsbEntry(home, usb))
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        main.idle()
        assertTrue(AppleHandoff.blockUsbEntry(home, usb))
    }

    @Test fun simultaneousStartsHaveIndependentGuardsAndOnlyTheOwnerCanEndItsOwn() {
        val first = requireNotNull(StartupRouter.beginAndroid(home))
        val second = requireNotNull(StartupRouter.beginAndroid(home))
        assertNotEquals(first, second)
        StartupRouter.endPending(home, first)
        assertEquals(second, pending.readText())
        assertTrue(AppleHandoff.blockUsbEntry(home, usb))
        StartupRouter.endPending(home, second)
        assertFalse(AppleHandoff.blockUsbEntry(home, usb))
        // Declining an Android startup must still leave the driver on the home screen.
        assertTrue(StartupRouter.suppressHomeRadio(home))
    }

    @Test fun replyForAnEarlierAttemptOnTheSamePageCannotReopenOrOverwriteTheNewOne() {
        startHandoff()
        val second = requireNotNull(StartupRouter.beginAndroid(home))
        StartupRouter.clearReturn(home)
        reply(true)
        main.idle()
        assertTrue(home.entries.isEmpty())
        assertEquals(second, pending.readText())
        assertTrue(home.L0.isEnabled)
    }

    @Test fun timeoutFromTheOldPageCannotRemoveTheNewPagesUsbGuard() {
        startHandoff()
        controller.windowFocusChanged(false)
        val fresh = Robolectric.buildActivity(AppleHandoffTest.Shell::class.java).setup().get()
        HomePhoneSwitch.install(fresh)
        val second = requireNotNull(StartupRouter.beginAndroid(fresh))
        main.idleFor(11, TimeUnit.SECONDS)
        assertEquals(second, pending.readText())
        assertTrue(AppleHandoff.blockUsbEntry(fresh, usb))
        assertTrue(home.entries.isEmpty())
        assertTrue(fresh.entries.isEmpty())
        main.idleFor(11, TimeUnit.SECONDS)
        assertFalse(AppleHandoff.blockUsbEntry(fresh, usb))
    }

    @Test fun oldHomeCannotRestartAndroidEvenIfFocusReturnsBeforeItsReply() {
        startHandoff()
        val fresh = Robolectric.buildActivity(AppleHandoffTest.Shell::class.java).setup().get()
        HomePhoneSwitch.install(fresh)
        controller.windowFocusChanged(true)
        StartupRouter.clearReturn(home)
        reply(true)
        main.idle()
        home.L0.performClick()
        assertTrue(home.entries.isEmpty())
    }

    @Test fun modeListenerPreservesTheGuardWhileSelectingThenEndsItOnManualReturn() {
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            val token = requireNotNull(StartupRouter.beginAndroid(home))
            val prefs = home.getSharedPreferences("unified_mode", 0)
            prefs.edit().putString("mode", "android").putString("last_mode", "android").commit()
            main.idle()
            assertEquals(token, pending.readText())
            prefs.edit().putString("mode", "").commit()
            main.idle()
            assertFalse(AppleHandoff.blockUsbEntry(home, usb))
            assertFalse(prefs.contains("last_mode"))
            assertTrue(StartupRouter.suppressHomeRadio(home))
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun delayedModeClearOnlyReleasesTheSelectionThatListenerSaw() {
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            val prefs = home.getSharedPreferences("unified_mode", 0)
            prefs.edit().putString("mode", "android").commit()
            main.idle()
            val first = pending.readText()
            val next = requireNotNull(StartupRouter.beginAndroid(home))
            prefs.edit().putString("mode", "").commit()
            main.idle()
            assertNotEquals(first, next)
            assertEquals(next, pending.readText())
            assertTrue(AppleHandoff.blockUsbEntry(home, usb))
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun queuedDirectTapsOnlyEnterTheShellOnce() {
        controller.windowFocusChanged(true)
        HomePhoneSwitch.install(home)
        home.L0.performClick()
        home.L0.performClick()
        main.idle()
        assertEquals(listOf(false to "android"), home.entries)
    }

    @Test fun leavingAndReturningToTheSamePageCancelsTheEarlierSwitch() {
        var visit = 0
        startHandoff { visit }
        visit++
        StartupRouter.clearReturn(home)
        reply(true)
        main.idle()
        assertTrue(home.entries.isEmpty())
        assertFalse(AppleHandoff.blockUsbEntry(home, usb))
        assertTrue(home.L0.isEnabled)
    }
}

package com.carmore.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.Messenger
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
@Config(sdk = [27], manifest = Config.NONE, shadows = [CarPlayReturnTest.LocalMessenger::class])
class CarPlayReturnTest {
    @Implements(Messenger::class)
    class LocalMessenger

    private val controller = Robolectric.buildActivity(AppleHandoffTest.Shell::class.java).setup()
    private val home = controller.get()
    private val main = shadowOf(Looper.getMainLooper())
    private val live = Any()

    private fun mark(held: Boolean): String? {
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        StartupRouter.returnHome(host, held)
        shadowOf(host).nextStartedActivity
        controller.windowFocusChanged(true)
        return StartupRouter.heldToken(home)
    }

    private fun endpoint(session: Any?) {
        shadowOf(home.application).setComponentNameAndServiceForBindService(
            ComponentName(home, EngineKeepAliveService::class.java), CarPlayReturn.endpoint(home) { session },
        )
    }

    @Test fun holdingStaysOnHomeUntilItActuallyLeavesAndReturnsFromOutside() {
        val visits = HomeReturnVisits()
        visits.resume(null)
        assertTrue(visits.eligible)
        visits.stop()
        visits.resume("first")
        assertFalse(visits.eligible)
        visits.resume("first") // focus or permission prompt
        assertFalse(visits.eligible)
        visits.stop()
        visits.internalPage()
        visits.resume("first")
        assertFalse(visits.eligible)
        visits.stop()
        visits.resume("first")
        assertTrue(visits.eligible)
        visits.cancel()
        assertFalse(visits.eligible)
        visits.stop()
        visits.resume("second")
        assertFalse(visits.eligible)
        visits.internalPage()
        visits.resume(null)
        assertFalse(visits.eligible)
    }

    @Test fun offerIsShortLivedSingleUseAndBoundToTheSameSessionAndHold() {
        val offer = ReturnOffer()
        val old = offer.issue(live, "one", 5)
        val fresh = offer.issue(live, "two", 6)
        assertFalse(offer.consume(old, live, "one", 1))
        assertTrue(offer.consume(fresh, live, "two", 2))
        assertFalse(offer.consume(fresh, live, "two", 3))
        assertFalse(offer.consume(offer.issue(live, null, 5), live, null, 5))
        assertFalse(offer.consume(offer.issue(live, "one", 5), live, null, 2))
        assertFalse(offer.consume(offer.issue(live, null, 5), Any(), null, 2))
        assertFalse(offer.consume(offer.issue(live, null, 5), null, null, 2))
    }

    @Test fun freshLauncherAfterShellReclaimDiffersFromAnExplicitHomeOrRecreation() {
        val token = mark(true)!!
        home.intent = Intent(StartupRouter.RETURN_HOME)
        assertNull(StartupRouter.launcherHold(home))
        home.intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val visit = HomeReturnVisits(StartupRouter.launcherHold(home))
        StartupRouter.applyIfNeeded(home)
        visit.resume(token)
        assertTrue(visit.eligible)
        assertNull(StartupRouter.launcherHold(home))
        home.intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(StartupRouter.launcherHold(home))
    }

    @Test fun firstHoldDoesNothingDesktopReturnUsesOnlyTheRunningService() {
        val token = mark(true)!!
        endpoint(live)
        val entry = HomeWirelessEntry(home)
        entry.install()
        try {
            entry.onActivityResumed(home)
            main.idleFor(450, TimeUnit.MILLISECONDS)
            assertTrue(home.calls.binds.isEmpty())
            assertNull(shadowOf(home).nextStartedActivity)
            entry.onActivityPaused(home)
            entry.onActivityStopped(home)
            entry.onActivityResumed(home)
            main.idleFor(450, TimeUnit.MILLISECONDS)
            val (intent, flags) = home.calls.binds.single()
            assertEquals(CarPlayReturn.ACTION, intent.action)
            assertEquals(0, flags and Context.BIND_AUTO_CREATE)
            assertTrue(home.calls.starts.isEmpty())
            val target = shadowOf(home).nextStartedActivity
            assertEquals(CarPlayReturn.ACTION, target.action)
            assertEquals(EngineHostActivity::class.java.name, target.component?.className)
            assertSame(live, CarPlayReturn.accept(home, target, true) { if (it == token) live else null })
            assertNull(CarPlayReturn.accept(home, target, true) { live })
            assertNull(shadowOf(home).nextStartedActivity)
        } finally {
            entry.onActivityDestroyed(home)
        }
    }

    @Test fun pausedHostOfferCannotCreateANewActivityOrOpenANewConnection() {
        endpoint(live)
        CarPlayReturn.request(home, null) { true }
        main.idle()
        val target = shadowOf(home).nextStartedActivity
        assertNull(CarPlayReturn.accept(home, target, true) { live })
        assertSame(live, CarPlayReturn.accept(home, target, false) { live })
        val stale = Robolectric.buildActivity(EngineHostActivity::class.java, target).create()
        assertTrue(stale.get().isFinishing)
        stale.destroy()
    }

    @Test fun lateReplyCannotTakeOverAfterUserLeavesOrChangesPhone() {
        val hold = mark(true)!!
        StartupRouter.claimHome(home)
        endpoint(live)
        CarPlayReturn.request(home, hold) { false }
        main.idle()
        assertNull(shadowOf(home).nextStartedActivity)
        assertTrue(StartupRouter.mayRestoreFromHome(home, hold))
        CarPlayReturn.request(home, hold) { StartupRouter.mayRestoreFromHome(home, hold) }
        val pending = StartupRouter.beginAndroid(home)!!
        main.idle()
        assertFalse(StartupRouter.mayRestoreApple(home, hold))
        assertNull(shadowOf(home).nextStartedActivity)
        StartupRouter.endPending(home, pending)
        assertFalse(StartupRouter.mayRestoreFromHome(home, hold))
    }

    @Test fun noSessionDisconnectOrTeardownNeverAuthorizesARequest() {
        endpoint(null)
        CarPlayReturn.request(home, null) { true }
        main.idle()
        assertNull(shadowOf(home).nextStartedActivity)
        val closing = StartupRouter.markClosing(home)
        assertFalse(StartupRouter.mayRestoreApple(home, null))
        StartupRouter.closed(home, closing)
        val hold = mark(true)!!
        endpoint(live)
        CarPlayReturn.request(home, hold) { true }
        main.idle()
        val intent = shadowOf(home).nextStartedActivity
        mark(false)
        assertFalse(StartupRouter.mayRestoreApple(home, null))
        assertNull(CarPlayReturn.accept(home, intent, true) { live })
        val stale = Robolectric.buildActivity(EngineHostActivity::class.java, intent).create()
        assertTrue(stale.get().isFinishing)
        stale.destroy()
        assertTrue(StartupRouter.blockAutomaticEntry(home))
    }
}

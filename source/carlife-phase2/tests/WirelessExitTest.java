package com.carmore.carlife;

import android.content.Context;
import android.os.SystemClock;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** JVM tests for U006. No Android framework, network access or real-time sleeps. */
public final class WirelessExitTest {
    private static final String A = "192.168.43.21", B = "192.168.43.32";
    private static final Context app = new Context();
    private static int checks;
    private static boolean v13;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        checks++;
    }

    // Load the test and its stubs in an isolated namespace to simulate an engine
    // restart without writing reset hooks into the production state machine.
    private static void restart(long saved, boolean denied) throws Exception {
        URL root = WirelessExitTest.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader engine = new URLClassLoader(new URL[]{root}, null)) {
            engine.loadClass(WirelessExitTest.class.getName())
                    .getMethod("coldStart", long.class, boolean.class).invoke(null, saved, denied);
        }
        checks++;
    }

    public static void coldStart(long saved, boolean denied) {
        app.saved = saved;
        app.denied = denied;
        WirelessExit.restore(app);
        boolean stopped = denied || saved == 1;
        check(stopped == WirelessExit.held(), "restore manual stop");
        check(!WirelessExit.pending(), "requests are never persisted");
        if (stopped) {
            check(!WirelessExit.claim(A) && !WirelessExit.connected(app, A), "old session after restart");
            check(WirelessExit.press(0) == 2 && WirelessExit.held(), "no address retained");
        }
    }

    private static void normalAndStopped() throws Exception {
        WirelessExit.restore(app);
        check(!WirelessExit.held() && !WirelessExit.offer(A), "normal startup");
        check(WirelessExit.claim(A) && WirelessExit.connected(app, A), "original discovery");
        check(!WirelessExit.failed() && !WirelessExit.held(), "accidental loss can recover");
        check(WirelessExit.press(-1) == WirelessExit.HOTSPOT && WirelessExit.press(-1) == 0, "double tap");
        SystemClock.now += 1500;
        check(WirelessExit.press(-1) == WirelessExit.HOTSPOT, "next intentional selection");
        check(app.writes == 0, "normal flow did not change stored state");
        WirelessExit.pause(app, A);
        check(app.saved == 1 && WirelessExit.held(), "manual stop saved");
        for (int state : new int[]{13, 12, 13}) {
            WirelessExit.network(state);
            WirelessExit.restore(app);
            check(!WirelessExit.claim(A) && !WirelessExit.connected(app, A), "passive restore");
        }
        check(WirelessExit.offer(A) && WirelessExit.held(), "offer is not consent");
        restart(app.saved, false);
        restart(-1, true);
        SystemClock.now += 3600000;
        check(WirelessExit.held() && !WirelessExit.pending(), "no timed auto-resume");
        check(!WirelessExit.claim(A) && !WirelessExit.connected(app, A), "late channel completion");
        check(app.writes == 1, "passive events did not write");
    }

    private static void phoneConfirmation() throws Exception {
        WirelessExit.pause(app, A);
        check(WirelessExit.offer(B), "new candidate");
        long shown = WirelessExit.requestId();
        check(shown != 0 && WirelessExit.remainingMs() == 30000, "new request lifetime");
        check(WirelessExit.press(0) == 0 && !WirelessExit.claim(B), "unseen request");
        SystemClock.now += 29999;
        check(!WirelessExit.offer(B) && !WirelessExit.offer(A), "repeat and competing offers");
        check(WirelessExit.requestId() == shown && WirelessExit.remainingMs() == 1, "frozen offer");
        SystemClock.now++;
        check(!WirelessExit.pending() && WirelessExit.press(shown) == 0, "expired confirmation");
        if (v13) {
            check(!WirelessExit.offer(B), "same search is quiet after expiry");
            SystemClock.now += 45000;
        }
        check(WirelessExit.offer(B) && WirelessExit.requestId() != shown, "fresh offer");
        check(WirelessExit.press(shown) == 0, "old UI cannot approve new offer");
        long fresh = WirelessExit.requestId();
        check(WirelessExit.press(fresh) == WirelessExit.CONFIRM && !WirelessExit.pending(), "approve visible request");
        check(WirelessExit.press(fresh) == 0 && !WirelessExit.offer(A), "duplicate action");
        check(!WirelessExit.connected(app, A) && app.saved == 1, "no channels yet");
        check(!WirelessExit.claim(A) && WirelessExit.claim(B), "approved peer only");
        check(!WirelessExit.claim(B) && !WirelessExit.typed(A), "one attempt only");
        restart(app.saved, false);
        check(WirelessExit.mayFinish() && app.saved == 1, "TCP connect does not release saved pause");
        check(!WirelessExit.connected(app, A) && app.saved == 1, "another peer cannot lift pause");
        check(WirelessExit.connected(app, B) && app.saved == 0, "valid phone reply lifts pause");
        restart(app.saved, false);
        check(!WirelessExit.failed() && WirelessExit.claim(B), "normal recovery after success");
    }

    private static void headUnitClick() {
        WirelessExit.pause(app, A);
        SystemClock.now += 119999;
        check(WirelessExit.press(0) == 1, "recent peer usable");
        Queue<Runnable> jobs = new ArrayDeque<>();
        WirelessExit.dispatch(jobs::add, peer -> {
            check(A.equals(peer) && WirelessExit.claim(peer), "one directed attempt");
        });
        check(jobs.size() == 1 && app.saved == 1, "click queues work without clearing stop");
        jobs.remove().run();
        check(WirelessExit.failed() && WirelessExit.held(), "failed attempts return to hold");
        check(!WirelessExit.connected(app, A) && !WirelessExit.claim(A), "late success after failure");
        SystemClock.now += 1500;
        check(WirelessExit.press(0) == 2 && WirelessExit.held(), "expired peer needs fresh offer");
        WirelessExit.pause(app, A);
        check(WirelessExit.press(0) == 1, "click for stale worker test");
        WirelessExit.dispatch(jobs::add, peer -> { throw new AssertionError("old worker ran"); });
        WirelessExit.pause(app, B);
        check(WirelessExit.press(0) == 1, "new click after another exit");
        jobs.remove().run();
        check(!WirelessExit.claim(A), "previous generation cannot connect");
        WirelessExit.dispatch(jobs::add, peer -> { throw new AssertionError("expired grant"); });
        SystemClock.now += 8000;
        jobs.remove().run();
        check(WirelessExit.held() && !WirelessExit.claim(B), "grant expiry");
        check(WirelessExit.press(0) == 1, "retry after expiry");
        WirelessExit.dispatch(jobs::add, null);
        check(jobs.isEmpty() && WirelessExit.held(), "lost listener");
    }

    private static void addressAndSwitching() {
        WirelessExit.pause(app, null);
        for (String invalid : new String[]{null, "", "localhost", "::1", "8.8.8.8", "127.0.0.1",
                "10.1.2.0", "10.1.2.255", "10.1.2.256", "10.2.3", "10..2.3", "10.1.2.3.4",
                "10.1.02.3", "10.1.2.-1", "10.1.2.3 ", "172.15.0.4", "172.32.0.5", "192.169.0.3"}) {
            check(!WirelessExit.offer(invalid) && !WirelessExit.typed(invalid), "invalid address");
        }
        for (String valid : new String[]{"10.0.0.1", "172.16.0.2", "172.31.1.2", "169.254.2.1", B}) {
            check(WirelessExit.offer(valid), "local address accepted");
            long id = WirelessExit.requestId();
            WirelessExit.switchAway();
            check(WirelessExit.held() && WirelessExit.press(id) == 0, "old request after switch");
        }
        check(WirelessExit.typed(A) && !WirelessExit.typed(B), "explicit manual entry");
        WirelessExit.switchAway();
        check(WirelessExit.held() && !WirelessExit.connected(app, A), "old completion after switch");
        app.denied = true;
        WirelessExit.pause(app, null);
        check(WirelessExit.held() && !WirelessExit.claim(B), "storage error still blocks");
        app.denied = false;
    }

    private static void manualFeedback() {
        WirelessExit.pause(app, A);
        check(WirelessExit.retryRemainingMs() == 120000, "retry has an expiry");
        check(WirelessExit.press(-1) == WirelessExit.WAIT && WirelessExit.held(),
                "tap on hotspot selection is not a retry of a previous peer");
        check(WirelessExit.press(-1) == 0, "wait hint is debounced");
        check(WirelessExit.press(0) == WirelessExit.RETRY && WirelessExit.claim(A), "retry displayed");
        CountDownLatch first = new CountDownLatch(6);
        WirelessExit.beginChannels(first);
        WirelessExit.channelException(first, "Cmd", new java.net.ConnectException(A));
        WirelessExit.channelException(first, "Media", new java.net.SocketTimeoutException(B));
        String message = WirelessExit.failChannels(first);
        check(message.contains("first=Cmd") && message.contains("error=connect")
                && message.contains("exceptions=2") && !message.contains(A) && !message.contains(B),
                "one sanitized summary per attempt");
        check(WirelessExit.held() && WirelessExit.retryFailed(), "failed retry asks for phone");
        check(WirelessExit.failed() && WirelessExit.retryFailed(), "generic cleanup keeps feedback");
        check(WirelessExit.offer(B), "fresh phone request after failure");
        SystemClock.now += 1500;
        check(WirelessExit.press(WirelessExit.requestId()) == WirelessExit.CONFIRM
                && !WirelessExit.retryFailed() && WirelessExit.claim(B), "confirmation wins over previous peer");
        CountDownLatch second = new CountDownLatch(6);
        WirelessExit.beginChannels(second);
        WirelessExit.channelException(first, "Cmd", new java.net.ConnectException(A));
        WirelessExit.channelException(second, B, new java.net.SocketTimeoutException(A));
        message = WirelessExit.failChannels(second);
        check(message.contains("first=other") && message.contains("error=timeout")
                && message.contains("exceptions=1") && !message.contains(A) && !message.contains(B),
                "late workers and unknown labels cannot leak into diagnostic");
        SystemClock.now += 1500;
        check(WirelessExit.retryRemainingMs() == 0 && WirelessExit.press(0) == WirelessExit.WAIT
                && !WirelessExit.claim(A), "do not silently go back to A after confirming B");
        WirelessExit.pause(app, A);
        check(!WirelessExit.retryFailed() && WirelessExit.press(0) == WirelessExit.RETRY
                && WirelessExit.claim(A), "fresh session clears error");
        check(WirelessExit.failChannels(null).contains("stage=address"), "address failure");
        WirelessExit.network(10);
        check(!WirelessExit.retryFailed() && WirelessExit.retryRemainingMs()==0, "network loss supersedes feedback");
    }

    private static void hotspotChanges() {
        for (int state : new int[]{10, 11, 14}) {
            WirelessExit.pause(app, A);
            check(WirelessExit.offer(B), "pending phone before hotspot loss");
            long id = WirelessExit.requestId();
            WirelessExit.network(state);
            WirelessExit.network(13);
            check(WirelessExit.press(id) == 0 && WirelessExit.press(0) == 2, "invalidate both addresses");
            WirelessExit.pause(app, A);
            check(WirelessExit.press(0) == 1, "approved before hotspot loss");
            WirelessExit.network(state);
            check(WirelessExit.held() && !WirelessExit.claim(A), "cancel queued retry");
            WirelessExit.pause(app, A);
            check(WirelessExit.press(0) == 1 && WirelessExit.claim(A), "dialing before hotspot loss");
            WirelessExit.network(state);
            check(!WirelessExit.connected(app, A) && WirelessExit.held(), "old success after hotspot loss");
        }
    }

    private static void race() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 100; round++) {
                WirelessExit.pause(app, A);
                check(WirelessExit.press(0) == 1, "authorize one peer");
                CountDownLatch ready = new CountDownLatch(1);
                Future<Boolean> incoming = pool.submit(() -> { ready.await(); return WirelessExit.claim(A); });
                Future<Boolean> direct = pool.submit(() -> { ready.await(); return WirelessExit.claim(A); });
                ready.countDown();
                check(incoming.get(5, TimeUnit.SECONDS) ^ direct.get(5, TimeUnit.SECONDS),
                        "exactly one of UDP and directed retry wins");
                WirelessExit.pause(app, null);
                check(!WirelessExit.connected(app, A) && WirelessExit.held(), "exit beats late completion");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    public static void main(String[] args) throws Exception {
        v13 = args.length > 0 && "v13".equals(args[0]);
        SystemClock.now = 1000;
        normalAndStopped();
        phoneConfirmation();
        WirelessExit.pause(app, null);
        check(WirelessExit.press(0) == 1 && WirelessExit.claim(B), "exit delivered just after EOF");
        check(WirelessExit.connected(app, B), "valid reply after EOF retry");
        WirelessExit.network(11);
        WirelessExit.pause(app, null);
        check(WirelessExit.press(0) == 2, "cannot reuse confirmed address after hotspot loss");
        headUnitClick();
        addressAndSwitching();
        race();
        hotspotChanges();
        manualFeedback();
        System.out.println("Wireless manual exit and reconnect checks passed: " + checks);
    }
}

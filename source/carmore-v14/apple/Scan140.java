package com.carmore.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicReference;

/** Observe system scan completions briefly on the original receiver. No scan or result access. */
public final class Scan140 extends BroadcastReceiver implements Runnable {
    private static final long WINDOW_MS = 300_000L;
    private static final long INTERVAL_MS = 2_000L;
    private static final AtomicReference<Scan140> wanted = new AtomicReference<>();
    private static Scan140 active; // main looper only

    private final WeakReference<Object> owner;
    private final WeakReference<Context> source;
    private final Handler main;
    private Context app;
    private boolean finished;
    private long start;
    private long last;
    private int count;

    private Scan140(Context context, Object manager) {
        source = new WeakReference<>(context);
        owner = new WeakReference<>(manager);
        main = new Handler(Looper.getMainLooper());
    }

    // Manager callbacks can hold the P2P lock. Only publish intent and enqueue here.
    public static void begin(Context context, Object manager) {
        if (context == null || manager == null || Build.VERSION.SDK_INT != 27
                || Build.MODEL == null || !"B9560".equalsIgnoreCase(Build.MODEL.trim())) return;
        try {
            Scan140 task = new Scan140(context, manager);
            Scan140 previous;
            do {
                previous = wanted.get();
                if (previous != null && previous.owner.get() == manager) return;
            } while (!wanted.compareAndSet(previous, task));
            if (!task.main.post(task)) wanted.compareAndSet(task, null);
        } catch (RuntimeException ignored) {
            // Diagnostics cannot veto group setup.
        }
    }

    public static void end(Object manager) {
        if (manager == null) return;
        Scan140 task = wanted.get();
        if (task == null || task.owner.get() != manager || !wanted.compareAndSet(task, null)) return;
        try {
            task.main.post(task);
        } catch (RuntimeException ignored) {
            // An already registered observer also owns an expiry callback.
        }
    }

    @Override public void run() {
        // Reconcile even if both begin and end for the replacing manager have run
        // before the main thread catches up. A stale close never retires its successor.
        if (active != null && (active != wanted.get() || active.owner.get() == null))
            active.stop("end");
        if (finished || wanted.get() != this || owner.get() == null) return;
        if (active == this) {
            stop("timeout");
            return;
        }
        Context context = source.get();
        if (context == null) return;
        try {
            app = context.getApplicationContext();
            if (app == null || wanted.get() != this) return;
            start = SystemClock.elapsedRealtime();
            app.registerReceiver(this, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
            active = this;
            if (wanted.get() != this || !main.postDelayed(this, WINDOW_MS)) {
                stop("end");
                return;
            }
            emit("begin", 0, "");
        } catch (RuntimeException unavailable) {
            stop("unavailable");
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (active != this || finished) return;
        if (wanted.get() != this || owner.get() == null) {
            stop("end");
            return;
        }
        long age = SystemClock.elapsedRealtime() - start;
        if (age >= WINDOW_MS) {
            stop("timeout");
            return;
        }
        if (intent == null || !WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction())) return;
        try {
            int updated = intent.hasExtra(WifiManager.EXTRA_RESULTS_UPDATED)
                    ? (intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ? 1 : 0) : -1;
            if (++count > 1 && age - last < INTERVAL_MS) return;
            last = age;
            emit("result", age, " updated=" + updated);
        } catch (RuntimeException ignored) {
            // Ignore unreadable extras. Never export the broadcast or exception.
        }
    }

    private void stop(String reason) {
        if (finished) return;
        finished = true;
        if (active == this) active = null;
        main.removeCallbacks(this);
        if (app == null) return;
        try {
            app.unregisterReceiver(this);
        } catch (RuntimeException ignored) {
            // Includes registration denied or already released by the system.
        }
        emit(reason, SystemClock.elapsedRealtime() - start, "");
        app = null;
    }

    private void emit(String state, long age, String suffix) {
        try {
            CarPlayDiagnostics.INSTANCE.event(app, "music scan140 state=" + state
                    + " ageMs=" + age + " count=" + count + suffix);
        } catch (RuntimeException ignored) {
            // The existing asynchronous logger owns the user's logging preference.
        }
    }
}

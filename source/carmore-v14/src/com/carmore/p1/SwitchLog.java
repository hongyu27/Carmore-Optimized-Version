// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Process-local, short-lived writer for the shared, app-private switch journal. */
public final class SwitchLog {
    private SwitchLog() {}

    private static final ThreadPoolExecutor WRITER = new ThreadPoolExecutor(
            1, 1, 5, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(64),
            task -> {
                Thread thread = new Thread(task, "CarMore-switch-log");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.DiscardPolicy());
    static { WRITER.allowCoreThreadTimeOut(true); }

    /** Only fixed status codes can reach disk. Never enqueue an Activity or block the caller. */
    public static void mark(Context c, String code) {
        if (c == null || LogBook.SwitchJournal.label(code) == null) return;
        try {
            Context app = c.getApplicationContext();
            if (app == null) return;
            long wall = System.currentTimeMillis(), boot = SystemClock.elapsedRealtime();
            WRITER.execute(() -> {
                try { LogBook.SwitchJournal.append(app.getFilesDir(), wall, boot, code); }
                catch (RuntimeException ignored) { /* Package storage may be unavailable. */ }
            });
        } catch (RuntimeException ignored) {
            // Diagnostics must never affect mode selection, startup or cleanup.
        }
    }
}

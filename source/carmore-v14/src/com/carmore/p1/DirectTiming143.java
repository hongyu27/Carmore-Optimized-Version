// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

/** Per round. Only the main thread advances the schedule, using monotonic milliseconds. */
final class DirectTiming143 {
    // Same final probe and response budget as 142. Some phones answer with an
    // explicit empty proto field while DHCP is pending and never push an update.
    private static final int[] NORMAL  = {0, 1300, 2600, 3900, 5200};
    private static final int[] PENDING = {0, 1000, 2000, 3500, 5200};
    private static final int TIMEOUT = 8200;
    private static final int FOCUS_WAIT = 1200;
    private volatile int count;
    private long start, last, due, focusUntil = -1;
    private boolean pending;
    private volatile boolean closed;

    int count() { return count; }
    boolean canWrite(int ticket) { return !closed && ticket != 0 && ticket == count; }

    /** Zero means timeout. Do not replay missed ticks if the UI thread was busy. */
    int probe(long now) {
        if (closed || count == NORMAL.length || (count > 0 && now >= start + TIMEOUT)) return 0;
        if (count == 0) start = now;
        last = now;
        ++count;
        due = next();
        return count;
    }

    private long next() {
        long deadline = start + TIMEOUT;
        if (count == NORMAL.length) return deadline;
        long slot = start + (pending ? PENDING : NORMAL)[count];
        return Math.min(deadline, Math.max(last + 1000, slot));
    }

    /** Reschedule only once, and only if the explicit pending reply helps. */
    boolean empty() {
        if (closed || count == 0 || pending || count == NORMAL.length) return false;
        pending = true;
        long earlier = next();
        if (earlier >= due) return false;
        due = earlier;
        return true;
    }

    long delay(long now) { return Math.max(0, due - now); }
    void finish() { closed = true; }

    // A system P2P dialog may still hold focus when the peer reports its IP.
    // No authorization is minted here. The caller rechecks every other guard.
    long focusDelay(long now, boolean focused) {
        if (focusUntil >= 0 && now >= focusUntil) return -1;
        if (focused) return 0;
        if (focusUntil < 0) focusUntil = now + FOCUS_WAIT;
        return Math.min(100, focusUntil - now);
    }
}

package com.carmore.carlife;

import android.os.SystemClock;

/** One cheap summary per existing health tick. Never retain input or USB buffers.
 * The UI owns DOWN counters. Channel 6 updates USB counters under its original
 * write lock. A concurrent sample may lag one event, never block either writer. */
public final class TouchTiming {
    private static volatile TouchTiming current;
    private final boolean wired;
    private volatile int seen, blocked, count, errors;
    private volatile long maxDispatch, maxWait, maxWrite;
    private long started;

    private TouchTiming(boolean wired) { this.wired = wired; }
    static void open(int mode) { current = new TouchTiming(mode == 2); }

    static void received(long time, boolean accepted) {
        TouchTiming t = current;
        if (t != null) t.down(time, accepted);
    }

    void down(long time, boolean accepted) {
        seen++;
        if (!accepted) blocked++;
        maxDispatch = Math.max(maxDispatch, SystemClock.uptimeMillis() - time);
    }

    // The four-byte big-endian channel number is the only field read.
    public static TouchTiming usb(byte[] header) {
        TouchTiming t = current;
        return t != null && t.wired && header != null && header.length >= 8
                && (header[0] | header[1] | header[2]) == 0 && header[3] == 6 ? t : null;
    }

    public void acquired(long before) {
        started = SystemClock.elapsedRealtime();
        maxWait = Math.max(maxWait, started - before);
    }

    public void complete(int result) {
        maxWrite = Math.max(maxWrite, SystemClock.elapsedRealtime() - started);
        if (result < 0) errors++;
        count++;
    }

    static String summary() {
        TouchTiming t = current;
        if (t == null) return "";
        return " downSeen=" + t.seen + " downBlocked=" + t.blocked + " downMaxMs=" + t.maxDispatch
            + (t.wired ? " usb6Count=" + t.count + " usb6LockMs=" + t.maxWait
                + " usb6WriteMs=" + t.maxWrite + " usb6Errors=" + t.errors : "");
    }
}

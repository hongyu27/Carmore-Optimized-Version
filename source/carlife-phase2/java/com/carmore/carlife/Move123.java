package com.carmore.carlife;

import android.view.MotionEvent;

/** Ownership: producer under the queue lock, then the sender after pollFirst.
 * No MotionEvent, socket, device identity, or coordinates enter diagnostics. */
public final class Move123 {
    public int x, y, px, py;
    private final long down;
    private final int first, second, count, device, source;
    private static volatile int merged, peak, pressure;

    private Move123(int x, MotionEvent e, int y, int px, int py) {
        this.x = x;
        this.y = y;
        this.px = px;
        this.py = py;
        down = e.getDownTime();
        count = e.getPointerCount();
        first = e.getPointerId(0);
        second = count > 1 ? e.getPointerId(1) : -1;
        device = e.getDeviceId();
        source = e.getSource();
    }

    public static Move123 sample(int x, MotionEvent e, int y, int px, int py) {
        return new Move123(x, e, y, px, py);
    }

    // Only the immediate unsent tail can be updated. Leave unsupported layouts alone.
    public boolean merge(Move123 next) {
        if (count > 2 || count != next.count || down != next.down ||
                device != next.device || source != next.source ||
                first != next.first || second != next.second) return false;
        x = next.x;
        y = next.y;
        px = next.px;
        py = next.py;
        merged++;
        return true;
    }

    // All writes are serialized by the manager's queue lock.
    public static void depth(int size) {
        if (size > peak) peak = size;
    }

    public static void pressure() {
        pressure++;
    }

    public static String summary() {
        return " touchMerged=" + merged + " touchPeak=" + peak + " touchPressure=" + pressure;
    }
}

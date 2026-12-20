package com.carmore.carlife;

import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/** One instance per CarLife touch manager. Called only on the Android UI thread. */
public final class TouchGuard {
    private int active;
    private final int[] offset = new int[2];

    /** Drain the local detector's delayed click/long-press callbacks. This event
     * is never forwarded to the touch socket or through the projection listener. */
    public void reset(GestureDetector detector) {
        active = 0;
        if (detector == null) return;
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        try {
            detector.onTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    // Use the rectangle actually applied by CarlifeActivity.k, including its rounding.
    // Like 116, fall back to the full container on axes with no layout rectangle.
    static boolean inside(float coordinate, int origin, int span, int container) {
        if (span <= 0) {
            origin = 0;
            span = container;
        }
        return span > 0 && coordinate >= origin && coordinate < (long) origin + span;
    }

    /** Both the gesture detector and modern multi-touch sender call this for each axis. */
    public static int pixel(float coordinate, int origin, int span, int container, int encoded) {
        if (encoded <= 0 || (span <= 0 && container <= 0)) return 0;
        // Keep the original single-precision arithmetic and truncation within the picture.
        float value = span > 0 ? ((coordinate - origin) / span) * encoded
                : coordinate * encoded / container;
        return Math.max(0, Math.min(encoded - 1, (int) value));
    }

    // Return the set to send for THIS event. An up still includes the lifted finger.
    // A rejected first down rejects the entire stream until the next real down.
    int select(int action, int id, boolean inPicture) {
        int bit = 1 << id;
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                active = inPicture ? bit : 0;
                return active;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (active == 0 || !inPicture) return 0;
                active |= bit;
                return active;
            case MotionEvent.ACTION_POINTER_UP:
                if ((active & bit) == 0) return 0;
                int before = active;
                active &= ~bit;
                return before;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                int last = active;
                active = 0;
                return last;
            default:
                return active;
        }
    }

    static int actionForSubset(int masked, int count, int index) {
        if (masked == MotionEvent.ACTION_POINTER_UP && count == 1) return MotionEvent.ACTION_UP;
        if (masked == MotionEvent.ACTION_POINTER_DOWN || masked == MotionEvent.ACTION_POINTER_UP)
            return masked | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
        return masked;
    }

    /** windowContainer is non-null only for the Activity's window-relative fallback. */
    public MotionEvent filter(MotionEvent event, View windowContainer, int left, int top,
                              int width, int height, int containerW, int containerH,
                              int encodedW, int encodedH, boolean modern) {
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        int count = event.getPointerCount();
        if (index >= count) return null;
        int dx = 0, dy = 0;
        if (windowContainer != null) {
            windowContainer.getLocationInWindow(offset);
            dx = offset[0];
            dy = offset[1];
        }
        boolean starts = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN;
        boolean valid = starts && encodedW > 0 && encodedH > 0
                && inside(event.getX(index) - dx, left, width, containerW)
                && inside(event.getY(index) - dy, top, height, containerH);
        // The multi-touch wire has only X/Y and pointerX/pointerY. Sending
        // ACTION_POINTER_DOWN(2) with two points leaves the peer out of sync.
        // Reject only the extra contact; keep its ID out until the next DOWN.
        if (modern && action == MotionEvent.ACTION_POINTER_DOWN && Integer.bitCount(active) >= 2) return null;
        int selected = select(action, event.getPointerId(index), valid);
        if (action == MotionEvent.ACTION_DOWN) TouchTiming.received(event.getEventTime(), selected != 0);
        if (selected == 0) return null;

        int kept = 0;
        for (int i = 0; i < count; i++)
            if ((selected & (1 << event.getPointerId(i))) != 0) kept++;
        if (kept == 0) return null;
        if (kept == count) {
            // No copies on the normal full-screen path. Never modify a framework event.
            if (dx == 0 && dy == 0) return event;
            MotionEvent copy = MotionEvent.obtain(event);
            copy.offsetLocation(-dx, -dy);
            return copy;
        }

        // A secondary contact started in a black bar. Exclude it for its lifetime,
        // even if it crosses into the image or Android changes pointer indices.
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[kept];
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[kept];
        int outputIndex = 0;
        for (int i = 0, j = 0; i < count; i++) {
            if ((selected & (1 << event.getPointerId(i))) == 0) continue;
            if (i == index) outputIndex = j;
            event.getPointerProperties(i, properties[j] = new MotionEvent.PointerProperties());
            event.getPointerCoords(i, coords[j] = new MotionEvent.PointerCoords());
            coords[j].x -= dx;
            coords[j].y -= dy;
            j++;
        }
        return MotionEvent.obtain(event.getDownTime(), event.getEventTime(),
                actionForSubset(action, kept, outputIndex), kept, properties, coords,
                event.getMetaState(), event.getButtonState(), event.getXPrecision(), event.getYPrecision(),
                event.getDeviceId(), event.getEdgeFlags(), event.getSource(), event.getFlags());
    }
}

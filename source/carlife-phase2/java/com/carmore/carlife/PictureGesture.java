package com.carmore.carlife;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/** Per input manager. Keep no View or framework MotionEvent references between calls. */
public final class PictureGesture {
    private final int[] xy = new int[2];
    private int dx, dy;
    private boolean active, modern;
    private float x, y;

    // The full-size overlay is normally aligned with the video parent. Only copy
    // events when the two origins actually differ. Preserve both pointer IDs.
    public MotionEvent local(MotionEvent event, View overlay, View parent) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dx = dy = 0;
            if (overlay != null && parent != null && overlay != parent) {
                overlay.getLocationInWindow(xy);
                dx = xy[0];
                dy = xy[1];
                parent.getLocationInWindow(xy);
                dx -= xy[0];
                dy -= xy[1];
            }
        }
        if (dx == 0 && dy == 0) return event;
        MotionEvent copy = MotionEvent.obtain(event);
        copy.offsetLocation(dx,dy);
        return copy;
    }

    public void accept(MotionEvent filtered, boolean multi) {
        int action = filtered.getActionMasked();
        modern = multi;
        active = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
        if (active) {
            // On POINTER_UP both coordinates still exist. A resize before
            // the next MOVE must cancel at the finger that is still down.
            int index = action == MotionEvent.ACTION_POINTER_UP && filtered.getActionIndex() == 0
                    && filtered.getPointerCount() > 1 ? 1 : 0;
            x = filtered.getX(index);
            y = filtered.getY(index);
        }
    }

    public boolean modern() { return modern; }
    public void clear() { active = false; }

    public MotionEvent cancel() {
        if (!active) return null;
        active = false;
        long now = SystemClock.uptimeMillis();
        return MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,x,y,0);
    }
}

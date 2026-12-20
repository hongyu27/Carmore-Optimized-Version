package com.carmore.carlife;

import android.view.MotionEvent;
import android.view.View;
import static android.view.MotionEvent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={24,27,34}, manifest=Config.NONE)
public class TouchMotionTest {
    final TouchGuard guard = new TouchGuard();

    static MotionEvent event(int action, int... ys) {
        PointerCoords[] coords = new PointerCoords[ys.length];
        PointerProperties[] props = new PointerProperties[ys.length];
        for (int i=0;i<ys.length;i++) {
            coords[i] = new PointerCoords();
            coords[i].x = 330 + 105*i;
            coords[i].y = ys[i];
            props[i] = new PointerProperties();
            props[i].id = 7+i;
            props[i].toolType = TOOL_TYPE_FINGER;
        }
        return MotionEvent.obtain(123, 456, action, ys.length, props, coords, 0, 0, 1f, 1f, 0, 0, 4098, 0);
    }

    MotionEvent run(MotionEvent e) {
        return guard.filter(e, null, 0, 40, 1280, 720, 1280, 800, 1280, 720, true);
    }

    @Test public void legacyDetectorStillReceivesAllValidContacts() {
        MotionEvent[] stream = {event(0, 50), event(261, 50, 740), event(517, 50, 740, 100),
                event(3, 50, 740, 100)};
        for (MotionEvent e : stream) {
            assertSame(e, guard.filter(e, null, 0, 40, 1280, 720, 1280, 800, 1280, 720, false));
            e.recycle();
        }
    }

    @Test public void pinch() {
        MotionEvent[] stream = {event(0, 50), event(261, 50, 740), event(2, 30, 790), event(262, 30, 790), event(1, 30)};
        for (MotionEvent e : stream) {
            assertSame(e, run(e));
            e.recycle();
        }
    }

    @Test public void blockedFirst() {
        assertNull(run(event(0,39)));
        assertNull(run(event(261,40,125)));
        assertNull(run(event(2,40,790)));
        assertNull(run(event(262,40,790)));
        assertNull(run(event(1,300)));
    }

    @Test public void blockedSecond() {
        assertNotNull(run(event(0,40)));
        assertNull(run(event(261,40,799)));
        MotionEvent original = event(2,850,720);
        MotionEvent moved = run(original);
        assertNotSame(original,moved);
        assertEquals(2,original.getPointerCount());
        assertEquals(1,moved.getPointerCount());
        assertEquals(7,moved.getPointerId(0));
        assertEquals(850f,moved.getY(),0f);
        assertEquals(719,TouchGuard.pixel(moved.getY(),40,720,800,720));
        MotionEvent end = run(event(6,851,700));
        assertEquals(1,end.getAction());
        assertEquals(1,end.getPointerCount());
        assertNull(run(event(1,709)));
    }

    @Test public void windowOffset() {
        View container = new View(RuntimeEnvironment.getApplication()) {
            @Override public void getLocationInWindow(int[] xy) {xy[0]=15;xy[1]=25;}
        };
        MotionEvent source = event(0,65);
        MotionEvent result = guard.filter(source,container,0,40,1280,720,1280,800,1280,720,true);
        assertEquals(40f,result.getY(),0f);
        assertEquals(315f,result.getX(),0f);
        assertEquals(65f,source.getY(),0f);
    }
}

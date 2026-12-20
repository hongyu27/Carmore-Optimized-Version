package com.carmore.carlife;

import android.app.Activity;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.view.Surface;
import android.content.Context;
import android.view.SurfaceView;
import org.robolectric.Robolectric;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class PictureLayoutTest implements PictureLayout.Target {
    private final List<String> events = new ArrayList<>();
    private Rect touch;
    private int windows, windowW, windowH;
    private final PictureLayout placement = new PictureLayout(this);

    @Override public void cmBounds(int w, int h, int x, int y, int cw, int ch) {
        touch = new Rect(x, y, x + cw, y + ch);
        windowW = w;
        windowH = h;
        windows++;
    }
    @Override public void cmPictureEvent(String event) { events.add(event); }

    private static void layout(FrameLayout group, int w, int h) {
        int ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY);
        int hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY);
        group.measure(ws, hs);
        group.layout(0, 0, w, h);
    }

    private static Rect displayed(View child) {
        return new Rect(child.getLeft(), child.getTop(), child.getRight(), child.getBottom());
    }

    @Test public void lowMemoryDefaultUsesTheUsableWindowAndNeverRaisesThePixelBudget() {
        FrameLayout window = new FrameLayout(RuntimeEnvironment.getApplication());
        assertEquals(3, PictureLayout.lowMemoryDefault(null));
        assertEquals(3, PictureLayout.lowMemoryDefault(window));
        int[][] cases = {{1024,600,3}, {800,480,3}, {1440,720,3}, {1583,720,3},
                {1584,720,5}, {1920,720,5}, {2560,720,5}, {1024,384,5}, {1920,1080,3}};
        for (int[] c : cases) {
            layout(window, c[0], c[1]);
            int selected = PictureLayout.lowMemoryDefault(window);
            assertEquals(c[0] + "x" + c[1], c[2], selected);
            int[] size = CarLifeProfilesTest.TABLE[selected - 1];
            assertTrue(size[0] * size[1] <= 832 * 480);
            if (selected == 5) assertArrayEquals(new int[]{1024,384}, size);
        }
        window.setPadding(320,0,320,0);
        layout(window,1920,720);
        assertEquals(3,PictureLayout.lowMemoryDefault(window));
        window.setPadding(0,360,0,360);
        assertEquals(3,PictureLayout.lowMemoryDefault(window));
    }

    @Test public void firstLayoutWindowChangesAndRendererChangesUseTheSameTouchArea() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout parent = new FrameLayout(context);
        View picture = new View(context);
        parent.addView(picture, -1, -1);
        assertTrue(placement.fit(parent, picture, 1280, 720));
        assertNull(touch);
        int[][] sizes = {{1920,720}, {800,480}, {1280,480}, {2560,720}, {1260,540},
                {1280,640}, {1025,385}, {1280,720}};
        for (int[] size : sizes) {
            int w = size[0], h = size[1];
            layout(parent, w, h);
            assertEquals("first pass",displayed(picture),touch);
            layout(parent, w, h);
            assertEquals(w, windowW);
            assertEquals(h, windowH);
            assertEquals(displayed(picture), touch);
            assertEquals(w, touch.left + touch.right, 1);
            assertEquals(h, touch.top + touch.bottom, 1);
            assertTrue(touch.height() == h || touch.width() == w);
            assertEquals(touch.width() * 9.0 / 16, touch.height(), 1);
            assertTrue(TouchGuard.inside(touch.left, touch.left, touch.width(), w));
            assertFalse(TouchGuard.inside(touch.right, touch.left, touch.width(), w));
            assertEquals(0, TouchGuard.pixel(touch.left-20, touch.left, touch.width(), w, 1280));
            assertEquals(719, TouchGuard.pixel(touch.bottom+20, touch.top, touch.height(), h, 720));
            assertEquals(640, TouchGuard.pixel(touch.exactCenterX(),touch.left,touch.width(),w,1280));
            assertEquals(360, TouchGuard.pixel(touch.exactCenterY(),touch.top,touch.height(),h,720));
            int before = windows;
            int logs = events.size();
            for (int i=0; i<15; i++) assertTrue(placement.fit(parent, picture, 1280,720));
            assertEquals(before, windows);
            assertEquals(logs, events.size());
            assertFalse(picture.isLayoutRequested());
        }
        View next = new TextureView(context);
        parent.addView(next, -1, -1);
        assertTrue(placement.fit(parent,next,1024,384));
        layout(parent,1280,720);
        assertEquals(new Rect(0,120,1280,600), displayed(next));
        assertEquals(touch,displayed(next));
        int before = windows;
        placement.detach();
        layout(parent,1920,720);
        assertEquals(before,windows);
    }

    @Test public void paddingIsAppliedExactlyOnceAndSelectionIgnoresTheOldRenderSize() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout parent = new FrameLayout(context);
        parent.setPadding(31,42,19,28);
        View child = new View(context);
        parent.addView(child, -1,-1);
        layout(parent,1970,790);
        assertTrue(placement.fit(parent,child,1280,720));
        layout(parent,1970,790);
        assertEquals(new Rect(351,42,1631,762), touch);
        assertEquals(displayed(child), touch);
        assertEquals(Gravity.TOP | Gravity.LEFT, ((FrameLayout.LayoutParams) child.getLayoutParams()).gravity);
        assertArrayEquals(new int[]{1920,720}, PictureLayout.choose(parent,2,CarLifeProfilesTest.TABLE));
        assertArrayEquals(new int[]{1024,384}, PictureLayout.choose(parent,0,CarLifeProfilesTest.TABLE));
        placement.fit(parent, child,1920,720);
        layout(parent,1970,790);
        assertEquals(new Rect(31,42,1951,762), touch);
        assertEquals(displayed(child), touch);
        assertFalse(placement.fit(null, null, 0,0));
    }

    @Test public void barsThatFitInExistingBlackSpaceDoNotCancelAnActiveMapGesture() {
        FrameLayout parent = new FrameLayout(RuntimeEnvironment.getApplication());
        SurfaceView panel = new SurfaceView(parent.getContext());
        parent.addView(panel, -1, -1);
        layout(parent,1920,720);
        placement.fit(parent,panel,1280,720);
        Rect original = new Rect(320,0,1600,720);
        assertEquals(original, touch);
        for (int side : new int[]{48,96,0,320,0}) {
            parent.setPadding(side,0,side,0);
            layout(parent,1920,720);
            assertEquals(original,displayed(panel));
            assertEquals(original,touch);
            // Every cmBounds() sends a cancel if a drag is in flight.
            assertEquals(1,windows);
            assertFalse(placement.consumeResize(1280,720));
        }
        parent.setPadding(64,0,0,0);
        layout(parent,1920,720);
        assertEquals(new Rect(352,0,1632,720),touch);
        assertEquals(touch,displayed(panel));
        assertEquals(2,windows);
        parent.setPadding(0,32,0,32);
        layout(parent,1920,720);
        assertEquals(3,windows);
        assertEquals(touch,displayed(panel));
        assertTrue(placement.consumeResize(touch.width(),touch.height()));
    }

    @Test public void nextConnectionWithTheSameSizeHasEvidenceWithoutForcingALayout() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout parent = new FrameLayout(context);
        View child = new View(context);
        parent.addView(child,-1,-1);
        layout(parent,1920,720);
        for (int round=1; round<=2; round++) {
            placement.request(1280,480);
            placement.reply(1280,720,true);
            placement.fit(parent,child,1280,720);
            placement.fit(parent,child,1280,720);
            assertEquals(round*3,events.size());
            assertEquals(1,windows);
        }
    }

    @Test public void requestAndRawReplyAreDistinctAndInvalidReplyKeepsTheSentPair() {
        assertNull(placement.lastRequest());
        placement.request(1280,480);
        placement.reply(0,0,false);
        assertArrayEquals(new int[]{1280,480},placement.lastRequest());
        assertTrue(events.get(0).contains("request=1280x480"));
        assertTrue(events.get(1).contains("reply=0x0"));
        assertTrue(events.get(1).contains("fallback"));
        placement.reply(1280,720,true);
        assertTrue(events.get(2).contains("reply=1280x720"));
        placement.reply(1280,720,true);
        assertEquals(3,events.size());
        placement.request(1920,720);
        assertArrayEquals(new int[]{1920,720}, placement.lastRequest());
    }

    @Test public void onlyTheMatchingResizeOnAnExistingSurfaceCanSkipRebinding() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout group = new FrameLayout(context);
        SurfaceView surface = new SurfaceView(context);
        group.addView(surface, -1,-1);
        layout(group,1280,720);
        placement.fit(group,surface,1280,720);
        assertFalse(placement.consumeResize(1280,720));
        layout(group,1024,384);
        assertFalse(placement.consumeResize(1024,384));
        layout(group,800,480);
        assertTrue(placement.consumeResize(800,450));
        assertFalse(placement.consumeResize(800,450));
        layout(group,1280,480);
        placement.surfaceLost();
        assertFalse(placement.consumeResize(853,480));
    }

    private boolean current = true;
    public boolean cmCurrent(MediaCodec codec, Surface surface, View renderer) {
        return current && renderer != null;
    }

    @Test public void decoderCropCorrectsWrongReplyWithoutNegotiatingOrInterruptingAnUnchangedArea() {
        FrameLayout group = new FrameLayout(RuntimeEnvironment.getApplication());
        SurfaceView surface = new SurfaceView(group.getContext());
        group.addView(surface, -1,-1);
        layout(group,1920,720);
        placement.request(1280,480);
        placement.reply(1280,720,true);
        placement.fit(group,surface,1280,720);
        assertEquals(new Rect(320,0,1600,720), touch);
        MediaFormat padded = MediaFormat.createVideoFormat("video/avc",1280,736);
        padded.setInteger("crop-left",0);
        padded.setInteger("crop-right",1279);
        padded.setInteger("crop-top",0);
        padded.setInteger("crop-bottom",719);
        DecodedOutput observer = new DecodedOutput(placement, null, null);
        observer.update(padded);
        assertEquals(1,windows);
        assertFalse(placement.consumeResize(1280,720));
        padded.setInteger("crop-bottom",479);
        observer.update(padded);
        assertEquals(new Rect(0,0,1920,720),touch);
        assertEquals(displayed(surface),touch);
        assertTrue(placement.consumeResize(1920,720));
        assertFalse(placement.consumeResize(1920,720));
        assertArrayEquals(new int[]{1280,480},placement.lastRequest());
        placement.fit(group,surface,1280,720);
        assertEquals(2,windows);
        assertEquals(new Rect(0,0,1920,720),touch);
        int recorded = events.size();
        observer.update(padded);
        assertEquals(recorded,events.size());
        layout(group,1024,600);
        assertEquals(new Rect(0,108,1024,492),touch);
        placement.request(832,480);
        placement.reply(1280,720,true);
        placement.fit(group,surface,1280,720);
        observer.update(padded);
        assertEquals(new Rect(0,12,1024,588),touch);
        assertArrayEquals(new int[]{832,480},placement.lastRequest());
    }

    @Test public void b9560UsesVisiblePixelsWithoutStretchingPaddedRowsOrLosingEdgeTaps() {
        FrameLayout group = new FrameLayout(RuntimeEnvironment.getApplication());
        View surface = new SurfaceView(group.getContext());
        group.addView(surface, -1,-1);
        layout(group,1024,600);
        placement.request(832,480);
        placement.reply(1280,720,true);
        placement.fit(group,surface,1280,720);
        MediaFormat format = MediaFormat.createVideoFormat("video/avc",1280,736);
        format.setInteger("crop-left",0);
        format.setInteger("crop-top",8);
        format.setInteger("crop-right",1279);
        format.setInteger("crop-bottom",727);
        new DecodedOutput(placement,null,null).update(format);
        assertEquals(new Rect(0,12,1024,588),touch);
        assertEquals(displayed(surface),touch);
        assertEquals(1,windows);
        assertFalse(TouchGuard.inside(11,touch.top,touch.height(),600));
        assertTrue(TouchGuard.inside(12,touch.top,touch.height(),600));
        assertFalse(TouchGuard.inside(588,touch.top,touch.height(),600));
        assertEquals(719,TouchGuard.pixel(600,touch.top,touch.height(),600,720));
        assertTrue(events.contains("video decoded=1280x720"));
    }

    @Test public void invalidFormatLostSurfaceAndOldOwnerCannotAlterCurrentArea() {
        FrameLayout group = new FrameLayout(RuntimeEnvironment.getApplication());
        View surface = new TextureView(group.getContext());
        group.addView(surface, -1,-1);
        layout(group,1024,600);
        placement.fit(group,surface,1280,720);
        DecodedOutput observer = new DecodedOutput(placement, null, null);
        MediaFormat f = MediaFormat.createVideoFormat("video/avc",1280,480);
        f.setInteger("crop-left",0);
        observer.update(f);
        f.setInteger("crop-right",1280);
        f.setInteger("crop-top",0);
        f.setInteger("crop-bottom",479);
        observer.update(f);
        observer.update(MediaFormat.createVideoFormat("video/avc",0,480));
        observer.update(MediaFormat.createVideoFormat("video/avc",Integer.MAX_VALUE,480));
        f.setInteger("crop-right",1279);
        f.setInteger("rotation-degrees",90);
        observer.update(f);
        assertEquals(1,windows);
        f.setInteger("rotation-degrees",0);
        current=false;
        observer.update(f);
        current=true;
        placement.surfaceLost();
        observer.update(f);
        assertEquals(new Rect(0,12,1024,588),touch);
        new DecodedOutput(placement,null,null).update(f);
        assertEquals(new Rect(0,108,1024,492),touch);
        placement.detach();
        observer.update(f);
        assertEquals(2,windows);
    }

    @Test public void inputUsesLocalOriginWithNoCopyOnTheFullScreenPath() {
        Activity context = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout outer = new FrameLayout(context);
        context.setContentView(outer);
        FrameLayout parent = new FrameLayout(context);
        View overlay = new View(context);
        outer.addView(parent, -1,-1);
        outer.addView(overlay, -1,-1);
        layout(outer,1280,720);
        PictureGesture gesture = new PictureGesture();
        MotionEvent down = MotionEvent.obtain(1,1,MotionEvent.ACTION_DOWN,500,250,0);
        assertSame(down,gesture.local(down,overlay,parent));
        ((FrameLayout.LayoutParams)parent.getLayoutParams()).setMargins(50,30,0,0);
        parent.requestLayout();
        layout(outer,1280,720);
        MotionEvent copy = gesture.local(down,overlay,parent);
        assertNotSame(down,copy);
        assertEquals(450,copy.getX(),0);
        assertEquals(220,copy.getY(),0);
        assertEquals(500,down.getX(),0);
        gesture.accept(copy,true);
        MotionEvent cancel = gesture.cancel();
        assertEquals(MotionEvent.ACTION_CANCEL,cancel.getActionMasked());
        assertEquals(450,cancel.getX(),0);
        assertNull(gesture.cancel());
        gesture.accept(copy,false);
        assertFalse(gesture.modern());
        gesture.clear();
        assertNull(gesture.cancel());
        copy.recycle();
        down.recycle();
        cancel.recycle();
    }

    private static MotionEvent event(int action, int... ids) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[ids.length];
        for(int i=0;i<ids.length;i++) {
            props[i]=new MotionEvent.PointerProperties();
            props[i].id=ids[i];
            points[i]=new MotionEvent.PointerCoords();
            points[i].x = ids[i]*25;
            points[i].y = 50;
        }
        return MotionEvent.obtain(1,2,action,ids.length,props,points,0,0,1f,1f,0,0,0,0);
    }

    private static void feed(TouchGuard guard, int expected, int count, int action, int... ids) {
        MotionEvent raw = event(action,ids);
        MotionEvent result = guard.filter(raw,null,10,0,600,300,620,300,600,300,true);
        try {
            if (count==0) {
                assertNull(result);
            } else {
                assertNotNull(result);
                assertEquals(expected,result.getAction());
                assertEquals(count,result.getPointerCount());
                for (int i=0; i<count; i++) assertNotEquals(9,result.getPointerId(i));
            }
        } finally {
            if (result!=null && result!=raw) result.recycle();
            raw.recycle();
        }
    }

    @Test public void twoPointWireCannotRepresentAThirdFingerOrPromoteItMidGesture() {
        TouchGuard guard = new TouchGuard();
        feed(guard,0,1,0,3);
        feed(guard,0x105,2,0x105,3,7);
        feed(guard,0,0,0x205,3,7,9);
        // A device can reorder pointer indices, including after a rejected contact.
        feed(guard,2,2,2,9,3,7);
        feed(guard,6,2,0x106,9,3,7);
        feed(guard,2,1,2,9,7);
        feed(guard,1,1,0x106,9,7);
        feed(guard,0,0,1,9);
        feed(guard,0,1,0,7);
        feed(guard,1,1,1,7);
    }

    @Test public void resizeImmediatelyAfterPinchCancelsAtTheRemainingFinger() {
        PictureGesture gesture = new PictureGesture();
        MotionEvent lifted = event(MotionEvent.ACTION_POINTER_UP,3,7);
        gesture.accept(lifted,true);
        lifted.recycle();
        MotionEvent cancel = gesture.cancel();
        assertEquals(175f,cancel.getX(),0);
        assertNull(gesture.cancel());
        cancel.recycle();
    }
}

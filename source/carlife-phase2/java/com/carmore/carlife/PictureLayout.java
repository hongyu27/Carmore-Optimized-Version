package com.carmore.carlife;

import android.graphics.Matrix;
import android.media.MediaCodec;
import android.view.Surface;
import android.view.Gravity;
import android.view.TextureView;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** One per activity. Layout callbacks never touch the decoder, network or audio. */
public final class PictureLayout implements View.OnLayoutChangeListener {
    public interface Target {
        void cmBounds(int w, int h, int left, int top, int width, int height);
        void cmPictureEvent(String event);
        boolean cmCurrent(MediaCodec codec, Surface surface, View view);
    }

    private final Target target;
    private ViewGroup parent;
    private View renderer;
    private int videoW, videoH, sentW, sentH, replyW, replyH;
    private boolean hasReply, replyValid;
    private int oldW, oldH, oldLeft, oldTop, oldRight, oldBottom;
    private int inputX, inputY, inputW, inputH;
    private boolean dirty, reportAfterReply;
    private String lastPlacement;
    private int resizeW, resizeH;
    private volatile Object interval = new Object();
    private int decodedW, decodedH;
    private boolean outputChanged;

    Object interval() { return interval; }

    private void resetOutput() {
        interval = new Object();
        outputChanged |= decodedW != 0;
        decodedW = decodedH = 0;
    }

    void decoded(MediaCodec codec, Surface surface, int w, int h) {
        if (renderer == null || parent == null || renderer.getParent() != parent ||
                videoW <= 0 || videoH <= 0 || !target.cmCurrent(codec, surface, renderer)) return;
        if (decodedW == w && decodedH == h) return;
        int oldWidth = decodedW == 0 ? videoW : decodedW;
        int oldHeight = decodedH == 0 ? videoH : decodedH;
        decodedW = w;
        decodedH = h;
        target.cmPictureEvent("video decoded=" + w + "x" + h);
        if ((long) oldWidth * h == (long) w * oldHeight) return;
        outputChanged = true;
        place();
    }

    public PictureLayout(Target target) { this.target = target; }

    // Only for the unset low-memory preference, before the original migration
    // path. The pinned table is 1-based here. Profile 5 (1024x384) uses fewer
    // pixels than 3 (832x480) and keeps more of a window at 2.2:1 and wider.
    public static int lowMemoryDefault(ViewGroup group) {
        if (group == null || android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return 3;
        int w = group.getWidth() - group.getPaddingLeft() - group.getPaddingRight();
        int h = group.getHeight() - group.getPaddingTop() - group.getPaddingBottom();
        return w > 0 && h > 0 && 5L * w >= 11L * h ? 5 : 3;
    }

    public static int[] choose(ViewGroup group, int tier, int[][] table) {
        if (group == null) return null;
        return CarLifeProfiles.choose(group.getWidth() - group.getPaddingLeft() - group.getPaddingRight(),
                group.getHeight() - group.getPaddingTop() - group.getPaddingBottom(), tier, table);
    }

    // Use the final protobuf pair. An invalid reply must not inherit the size of
    // the last phone or pick another profile after a screen rotation.
    public void request(int w, int h) {
        resetOutput();
        if (hasReply || w != sentW || h != sentH) {
            target.cmPictureEvent("video request=" + w + "x" + h);
            hasReply = false;
        }
        sentW = w;
        sentH = h;
    }

    public int[] lastRequest() {
        return sentW > 0 && sentH > 0 ? new int[]{sentW,sentH} : null;
    }

    public void reply(int w, int h, boolean valid) {
        if (hasReply && replyW == w && replyH == h && valid == replyValid) return;
        replyW = w;
        replyH = h;
        replyValid = valid;
        hasReply = true;
        reportAfterReply = true;
        target.cmPictureEvent("video reply=" + w + "x" + h + (valid ? "" : " invalid fallback"));
    }

    public boolean fit(ViewGroup group, View view, int w, int h) {
        if (!(group instanceof FrameLayout) || view == null || view.getParent() != group ||
                !(view.getLayoutParams() instanceof FrameLayout.LayoutParams)) return false;
        if (group != parent) {
            if (parent != null) detach();
            parent = group;
            parent.addOnLayoutChangeListener(this);
        }
        if (renderer != view || videoW != w || videoH != h) {
            if (renderer != null) resetOutput();
            if (renderer != view && view instanceof TextureView)
                ((TextureView)view).setTransform(new Matrix());
            renderer = view;
            videoW = w;
            videoH = h;
            dirty = true;
        }
        place();
        return true;
    }

    public void detach() {
        if (parent != null) parent.removeOnLayoutChangeListener(this);
        parent = null;
        renderer = null;
        lastPlacement = null;
        surfaceLost();
    }

    public void surfaceLost() {
        resizeW = resizeH = 0;
        resetOutput();
    }

    /** One-shot. A created, restored or unrelated surface always takes the original path. */
    public boolean consumeResize(int width, int height) {
        boolean matched = resizeW > 0 && resizeW == width && resizeH == height;
        resizeW = resizeH = 0;
        return matched;
    }

    @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                         int oldL, int oldT, int oldR, int oldB) {
        if (v == parent && renderer != null && renderer.getParent() == parent) place();
    }

    private void place() {
        int w = parent.getWidth(), h = parent.getHeight();
        int left = parent.getPaddingLeft(), top = parent.getPaddingTop();
        int right = parent.getPaddingRight(), bottom = parent.getPaddingBottom();
        int availableW = w - left - right, availableH = h - top - bottom;
        if (availableW <= 0 || availableH <= 0) return;
        boolean sameWindow = w == oldW && h == oldH && left == oldLeft && top == oldTop &&
                right == oldRight && bottom == oldBottom;
        if (!dirty && !outputChanged && sameWindow) {
            // A different phone or transport can negotiate the exact same pair.
            // Record it once without cancelling a gesture or laying out again.
            if (reportAfterReply && lastPlacement != null) {
                reportAfterReply = false;
                target.cmPictureEvent(lastPlacement);
            }
            return;
        }
        int width = availableW, height = availableH;
        int sourceW = decodedW > 0 ? decodedW : videoW, sourceH = decodedH > 0 ? decodedH : videoH;
        if (sourceW > 0 && sourceH > 0) {
            double scale = Math.min((double) availableW / sourceW, (double) availableH / sourceH);
            width = Math.max(1, (int)Math.round(sourceW * scale));
            height = Math.max(1, (int)Math.round(sourceH * scale));
        }
        int x = (availableW - width) / 2, y = (availableH - height) / 2;
        // FrameLayout adds its own padding to the margins. The input layer is in
        // parent coordinates, so only its rectangle includes that padding.
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) renderer.getLayoutParams();
        int gravity = Gravity.LEFT | Gravity.TOP;
        outputChanged = false;
        if (!dirty && sameWindow && renderer.getWidth() == width && renderer.getHeight() == height &&
                renderer.getLeft() == left + x && renderer.getTop() == top + y) {
            if (reportAfterReply && lastPlacement != null) target.cmPictureEvent(lastPlacement);
            reportAfterReply = false;
            return;
        }
        resizeW = resizeH = 0;
        if (!dirty && renderer instanceof SurfaceView && videoW > 0 && videoH > 0 &&
                (renderer.getWidth() != width || renderer.getHeight() != height)) {
            resizeW = width;
            resizeH = height;
        }
        if (p.width != width || p.height != height || p.gravity != gravity ||
                p.leftMargin != x || p.topMargin != y || p.rightMargin != 0 || p.bottomMargin != 0) {
            p.width = width;
            p.height = height;
            p.gravity = gravity;
            p.setMargins(x,y,0,0);
            renderer.setLayoutParams(p);
        }
        // The firmware may reserve space entirely inside existing black bars.
        // FrameLayout still needs new margins, but resending identical bounds
        // would cancel a map drag or pinch on the active touch channel.
        int l = left + x, t = top + y;
        boolean moveInput = dirty || oldW != w || oldH != h || inputX != l || inputY != t ||
                inputW != width || inputH != height;
        dirty = false;
        oldW = w;
        oldH = h;
        oldLeft = left;
        oldTop = top;
        oldRight = right;
        oldBottom = bottom;
        // The parent has already laid out its children when onLayoutChange runs.
        // A requestLayout from that callback may be deferred or coalesced. Finish
        // this one child now so hit testing never runs ahead of the picture.
        if (renderer.getVisibility() != View.GONE && (renderer.getLeft() != l ||
                renderer.getTop() != t || renderer.getWidth() != width || renderer.getHeight() != height)) {
            renderer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            renderer.layout(l,t,l+width,t+height);
        }
        if (moveInput) {
            inputX = l;
            inputY = t;
            inputW = width;
            inputH = height;
            target.cmBounds(w,h,l,t,width,height);
        }
        if (videoW > 0 && videoH > 0) {
            lastPlacement = "video window=" + w + "x" + h + " usable=" + availableW + "x" +
                    availableH + " encoded=" + videoW + "x" + videoH + " content=" + width + "x" +
                    height + " offset=" + l + "," + t;
            reportAfterReply = false;
            target.cmPictureEvent(lastPlacement);
        }
    }
}

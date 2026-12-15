package com.carmore.carlife;

import android.media.MediaCodec;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

/** Observes the single CarLife decoder. It never owns or releases a codec or a buffer. */
public final class FirstFrame {
    public interface Target {
        boolean carLifeCanPresent(MediaCodec codec, Surface surface);
        void carLifePresent();
    }

    private static final int COMPAT_OUTPUTS = 16;
    private static final long COMPAT_MS = 1500;
    private static volatile FirstFrame current;
    private final Target owner;
    private final MediaCodec codec;
    private final Surface surface;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Window pending = new Window();

    // A ticket belongs to exactly one decoder and one foreground interval. Delayed
    // tasks keep no reference to the decoder, activity, handler or surface.
    private static final class Window implements Runnable {
        long earliestNs;
        int submitted;
        boolean armed;
        boolean rendered;

        @Override public void run() {
            synchronized (FirstFrame.class) {
                if (current != null && current.pending == this && submitted > 0) {
                    current.present();
                }
            }
        }
    }

    private FirstFrame(Target owner, MediaCodec codec, Surface surface) {
        this.owner = owner;
        this.codec = codec;
        this.surface = surface;
    }

    public static void start(Target owner, MediaCodec codec, Surface surface) {
        FirstFrame next;
        synchronized (FirstFrame.class) {
            current = next = codec == null ? null : new FirstFrame(owner, codec, surface);
        }
        listen(next);
    }

    /** Mirrors 116's first-input reset. Do not resurrect a disconnected decoder. */
    public static void firstInput(Target owner) {
        FirstFrame next;
        synchronized (FirstFrame.class) {
            FirstFrame active = current;
            if (active == null || active.owner != owner) return;
            if (active.pending != null && !active.pending.armed) return;
            current = next = new FirstFrame(owner, active.codec, active.surface);
        }
        listen(next);
    }

    private static void listen(FirstFrame next) {
        if (next != null && next.surface != null && Build.VERSION.SDK_INT >= 23) {
            try {
                Api23.listen(next);
            } catch (RuntimeException | LinkageError unsupported) {
                // A vendor codec may decline the listener. Keep the compatibility path.
            }
        }
    }

    public static synchronized void stop(Target owner) {
        if (current != null && current.owner == owner) current = null;
    }

    public static synchronized void pause() {
        if (current != null && current.pending != null) current.pending = new Window();
    }

    // Caller holds the observer lock, never a lock needed by the original codec API.
    private boolean eligible() {
        try {
            // A null configured surface is 116's decoder blacklist fallback. It
            // can only use the 16-output UI rule, never a listener or timer.
            if (owner.carLifeCanPresent(codec, surface) &&
                    (surface == null || surface.isValid())) return true;
        } catch (RuntimeException | LinkageError invalidSurface) {
            // A vendor surface check must never prevent the original release.
        }
        if (pending.armed) pending = new Window();
        return false;
    }

    public static Object before(MediaCodec codec, boolean render, MediaCodec.BufferInfo info) {
        FirstFrame active = current;
        if (active == null || active.pending == null || !render || info == null ||
                (info.flags & (MediaCodec.BUFFER_FLAG_CODEC_CONFIG |
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM)) != 0) return null;
        synchronized (FirstFrame.class) {
            FirstFrame session = current;
            if (session != active || session.pending == null || session.codec != codec ||
                    !session.eligible()) return null;
            Window w = session.pending;
            if (w.submitted == 0) {
                // Forget any early callback from a release that did not return.
                w.rendered = false;
                // 116 reuses the same input PTS. Use the render clock, not the PTS.
                w.earliestNs = System.nanoTime();
                w.armed = true;
            }
            return w;
        }
    }

    /** Called only when the original releaseOutputBuffer(index, true) succeeded. */
    public static void after(Object ticket) {
        if (ticket == null) return;
        synchronized (FirstFrame.class) {
            FirstFrame session = current;
            if (session == null || ticket != session.pending || !session.eligible()) return;
            Window w = session.pending;
            w.submitted++;
            if (w.rendered || w.submitted >= COMPAT_OUTPUTS) {
                session.present();
            } else if (w.submitted == 1 && session.surface != null) {
                // Static phone screens may supply just one buffer and no callback.
                session.main.postDelayed(w, COMPAT_MS);
            }
        }
    }

    private static synchronized void rendered(FirstFrame session, MediaCodec codec, long ns) {
        if (current != session || session.codec != codec) return;
        Window w = session.pending;
        if (w == null || !w.armed || ns < w.earliestNs || !session.eligible()) return;
        w.rendered = true;
        // A callback can arrive before releaseOutputBuffer has returned.
        if (w.submitted > 0) session.present();
    }

    // The old 2004 message only opens the projection UI. Even a render callback
    // says nothing about subsequent GL composition or visibility on the panel.
    private void present() {
        if (!eligible()) return;
        pending = null;
        owner.carLifePresent();
    }

    // Keep all references to the listener interface away from pre-23 class loading.
    private static final class Api23 implements MediaCodec.OnFrameRenderedListener {
        private final FirstFrame session;
        private boolean detached;

        private Api23(FirstFrame session) { this.session = session; }

        static void listen(FirstFrame session) {
            session.codec.setOnFrameRenderedListener(new Api23(session), session.main);
        }

        @Override public void onFrameRendered(MediaCodec codec, long pts, long ns) {
            if (detached || codec != session.codec) return;
            rendered(session, codec, ns);
            FirstFrame active = current;
            if (active != null && active.codec == codec && active.pending != null) return;
            detached = true;
            try {
                codec.setOnFrameRenderedListener(null, null);
            } catch (RuntimeException | LinkageError stopped) {
                // stop/release may have already removed the listener.
            }
        }
    }
}

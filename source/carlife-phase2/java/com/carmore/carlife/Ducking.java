package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * Only the two CarLife dual-track music focus listeners call this class.
 * Gain is relative to the user's current system volume. There are no player controls.
 */
public final class Ducking {
    private static final int DOWN_MS = 160, HOLD_MS = 300, UP_MS = 360, STEP_MS = 20;
    private static final int MAX_RETRIES = 3;
    private static final WeakHashMap<Object, Ducking> OWNERS = new WeakHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final WeakReference<AudioTrack> track;
    private boolean interrupted;
    private boolean prompt;
    private float level = 1f;
    private Ramp ramp;

    private Ducking(AudioTrack track) {
        this.track = new WeakReference<>(track);
    }

    /** AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK. The same request must not restart a fade. */
    public static synchronized void duck(Object owner, AudioTrack music, int reduction) {
        Ducking state = OWNERS.get(owner);
        if (state != null && state.interrupted) return;
        if (state == null || state.track.get() != music) {
            if (state != null) state.cancel();
            state = new Ducking(music);
            OWNERS.put(owner, state);
        }
        state.prompt = true;
        int percent = reduction >= 0 && reduction <= 100 && reduction % 25 == 0 ? reduction : 0;
        state.fade(1f - percent / 100f, 0, DOWN_MS);
    }

    /**
     * True only for a volume-only return. Skip the stock phone resume notification
     * for that event, including 0%, an already paused track or duplicate gains
     * during the fade. After the fade, unrelated focus events belong to 116.
     */
    public static synchronized boolean gain(Object owner, AudioTrack music) {
        Ducking state = OWNERS.get(owner);
        if (state == null) return false;
        if (state.interrupted || (!state.prompt && state.ramp == null)) {
            release(owner);
            return false; // let the original call / focus-loss path run
        }
        if (state.track.get() != music) {
            release(owner);
            return true; // a delayed event must not change the replacement track
        }
        if (state.prompt) {
            state.prompt = false;
            state.fade(1f, HOLD_MS, UP_MS);
        }
        return true;
    }

    /** A real loss takes precedence, even if another prompt arrives before focus returns. */
    public static synchronized void loss(Object owner) {
        Ducking state = OWNERS.get(owner);
        if (state == null) {
            state = new Ducking(null);
            OWNERS.put(owner, state);
        }
        state.cancel();
        state.interrupted = true;
    }

    /** A successful explicit music focus request can replace an asynchronous gain. */
    public static synchronized void acquired(Object owner, AudioTrack music) {
        Ducking state = OWNERS.get(owner);
        if (state == null) return;
        if (state.track.get() != music) {
            release(owner);
        } else if (state.interrupted) {
            state.interrupted = state.prompt = false;
            state.restore();
        } else if (state.prompt) {
            state.prompt = false;
            state.fade(1f, 0, UP_MS);
        }
    }

    public static synchronized void release(Object owner) {
        Ducking state = OWNERS.remove(owner);
        if (state != null) state.cancel();
    }

    private void cancel() {
        if (ramp != null) MAIN.removeCallbacks(ramp);
        ramp = null;
    }

    private boolean playing() {
        AudioTrack music = track.get();
        try {
            return music != null && music.getState() == AudioTrack.STATE_INITIALIZED
                    && music.getPlayState() == AudioTrack.PLAYSTATE_PLAYING;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private boolean write(float next) {
        if (level == next) return true;
        AudioTrack music = track.get();
        try {
            if (music == null || music.getState() != AudioTrack.STATE_INITIALIZED) return false;
            int result = Build.VERSION.SDK_INT >= 21
                    ? music.setVolume(next) : music.setStereoVolume(next, next);
            if (result != AudioTrack.SUCCESS) return false;
            level = next;
            return true;
        } catch (RuntimeException released) {
            return false;
        }
    }

    private void fade(float target, int hold, int duration) {
        if (ramp != null && ramp.target == target) return;
        cancel();
        if (!playing()) {
            restore(); // remove only our prior attenuation, never start a paused track
            return;
        }
        if (level == target) return;
        ramp = new Ramp(target, hold, duration);
        ramp.schedule(hold + STEP_MS);
    }

    private void restore() {
        if (write(1f)) {
            ramp = null;
        } else {
            ramp = new Ramp(1f, 0, 0);
            ramp.retry();
        }
    }

    private final class Ramp implements Runnable {
        final float from = level;
        final float target;
        final long start;
        final int duration;
        int retries;

        Ramp(float target, int hold, int duration) {
            this.target = target;
            start = SystemClock.uptimeMillis() + hold;
            this.duration = duration;
        }

        void schedule(long delay) {
            if (!MAIN.postDelayed(this, delay)) {
                ramp = null;
                write(target);
            }
        }

        void retry() {
            if (target == 1f && retries++ < MAX_RETRIES) schedule(STEP_MS);
            else ramp = null;
        }

        @Override public void run() {
            synchronized (Ducking.class) {
                if (ramp != this) return;
                if (target != 1f && !playing()) {
                    restore();
                    return;
                }
                long elapsed = Math.max(0, SystemClock.uptimeMillis() - start);
                boolean done = elapsed >= duration || (target == 1f && !playing());
                float next = done ? target : from + (target - from) * elapsed / duration;
                if (!write(next)) {
                    retry();
                } else if (done) {
                    ramp = null;
                } else {
                    schedule(Math.min(STEP_MS, duration - elapsed));
                }
            }
        }
    }
}

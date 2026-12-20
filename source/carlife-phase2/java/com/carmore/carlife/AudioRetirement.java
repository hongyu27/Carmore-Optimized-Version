package com.carmore.carlife;

import android.media.AudioTrack;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.concurrent.Executor;

/**
 * CarLife creates a fresh PCM flow on each protocol match but shares the
 * AudioTrack holders across flows. The main handler serializes start and
 * detach. The recovery worker can only access detached track snapshots.
 */
public final class AudioRetirement implements Runnable {
    public interface Reporter {
        void audioResult(String line);
    }

    private static WeakReference<Object> current;
    // A late reader from an earlier connection can still call the same player.
    // Never retire a track while even one of these workers could be using it.
    private static final ArrayList<WeakReference<Thread>> workers = new ArrayList<>();

    private final AudioTrack media, prompt;
    private final Reporter reporter;

    private AudioRetirement(AudioTrack media, AudioTrack prompt, Reporter reporter) {
        this.media = media;
        this.prompt = prompt == media ? null : prompt;
        this.reporter = reporter;
    }

    private static void prune() {
        for (int i = workers.size() - 1; i >= 0; i--) {
            Thread thread = workers.get(i).get();
            if (thread == null || (!thread.isAlive() && thread.getState() == Thread.State.TERMINATED)) {
                workers.remove(i);
            }
        }
    }

    public static synchronized void watch(Object flow, Thread music, Thread navigation,
            Thread voice, Thread writer1, Thread writer2, Thread writer3) {
        current = null;
        prune();
        boolean complete = flow != null;
        for (Thread worker : new Thread[] {music, navigation, voice, writer1, writer2, writer3}) {
            if (worker == null) complete = false;
            else workers.add(new WeakReference<>(worker));
        }
        if (complete) current = new WeakReference<>(flow);
    }

    /** Called before touching any holder. Both this and watch run on the main handler. */
    public static synchronized String blocked(Object flow) {
        if (flow == null || current == null || current.get() != flow) return "audio cleanup skipped stale";
        prune();
        return workers.isEmpty() ? null : "audio cleanup skipped workers";
    }

    /** Ask the existing completion callback to run slightly later only if a
     * worker is still finishing. No thread waits, and blocked() rechecks all
     * identities before the callback may touch a track. */
    public static synchronized boolean needsGrace(Object flow) {
        if (flow == null || current == null || current.get() != flow) return false;
        for (int i = workers.size() - 1; i >= 0; i--) {
            Thread thread = workers.get(i).get();
            if (thread != null && thread.isAlive()) return true;
        }
        return false;
    }

    /** Caller restores the original slots when submission fails. No retry in a later session. */
    public static synchronized boolean submit(Object flow, Executor worker, Reporter reporter,
            AudioTrack media, AudioTrack prompt) {
        if (blocked(flow) != null) return false;
        if (media != null || prompt != null) {
            try {
                worker.execute(new AudioRetirement(media, prompt, reporter));
            } catch (RuntimeException rejected) {
                return false;
            }
        }
        current = null;
        return true;
    }

    @Override public void run() {
        int count = (media == null ? 0 : 1) + (prompt == null ? 0 : 1);
        int released = release(media) + release(prompt);
        try {
            reporter.audioResult("audio cleanup tracks=" + count + " released=" + released);
        } catch (RuntimeException ignored) {
            // Diagnostics cannot hold up the next connection.
        }
    }

    private static int release(AudioTrack old) {
        if (old == null) return 0;
        // Do not drain buffered speech into the next session. A vendor failure
        // in pause or flush must not prevent release, including the other track.
        try { old.pause(); } catch (RuntimeException ignored) {}
        try { old.flush(); } catch (RuntimeException ignored) {}
        try {
            old.release();
            return 1;
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }
}

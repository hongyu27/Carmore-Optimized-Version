package com.carmore.carlife;

import android.media.AudioTrack;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;

public final class AudioRetirementTest {
    private static int assertions;
    private static final ArrayList<Runnable> tasks = new ArrayList<>();
    private static final ArrayList<String> events = new ArrayList<>();
    private static final Thread dead = new Thread();

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("condition " + assertions);
        assertions++;
    }

    private static Object start(Thread reader, Thread writer) {
        Object owner = new Object();
        AudioRetirement.watch(owner, reader, dead, dead, dead, writer, dead);
        return owner;
    }

    private static boolean retire(Object owner, AudioTrack a, AudioTrack b) {
        return AudioRetirement.submit(owner, tasks::add, events::add, a, b);
    }

    public static void main(String[] args) throws Exception {
        dead.start();
        dead.join();
        AudioTrack music = new AudioTrack(), tts = new AudioTrack();
        check(!retire(null, music, tts));
        check(!AudioRetirement.needsGrace(null));
        check(!retire(start(null, dead), music, tts));
        Thread notStarted = new Thread();
        Object idle = start(notStarted, dead);
        check(!AudioRetirement.needsGrace(idle));
        check(!retire(idle, music, tts));
        notStarted.start();
        notStarted.join();
        for (int i = 0; i < 6; i++) {
            CountDownLatch stop = new CountDownLatch(1);
            Thread busy = new Thread(() -> {
                try { stop.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
            });
            busy.setDaemon(true);
            busy.start();
            Object previous = new Object();
            Thread[] w = {dead, dead, dead, dead, dead, dead};
            w[i] = busy;
            AudioRetirement.watch(previous, w[0], w[1], w[2], w[3], w[4], w[5]);
            check(AudioRetirement.needsGrace(previous));
            check(AudioRetirement.blocked(previous).endsWith("workers"));
            check(!retire(previous, music, tts));
            Object next = start(dead, dead);
            check(!AudioRetirement.needsGrace(previous));
            check(AudioRetirement.blocked(previous).endsWith("stale"));
            check(!retire(next, music, tts));
            stop.countDown();
            busy.join();
            check(!AudioRetirement.needsGrace(next));
            check(!retire(previous, music, tts));
            check(AudioRetirement.blocked(next) == null);
        }
        check(tasks.isEmpty() && music.calls.isEmpty() && tts.calls.isEmpty());
        CountDownLatch stop = new CountDownLatch(1);
        Thread finishing = new Thread(() -> {
            try { stop.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
        });
        finishing.setDaemon(true);
        finishing.start();
        Object closing = start(dead, finishing);
        check(AudioRetirement.needsGrace(closing));
        check(!retire(closing, music, tts));
        stop.countDown();
        finishing.join();
        AudioTrack ending = new AudioTrack();
        check(!AudioRetirement.needsGrace(closing));
        check(retire(closing, ending, null));
        tasks.remove(0).run();
        check("pfr".equals(ending.calls) && events.remove(0).equals("audio cleanup tracks=1 released=1"));
        Object flow = start(dead, dead);
        check(!AudioRetirement.submit(flow, r -> { throw new RejectedExecutionException(); },
                events::add, music, tts));
        check(music.calls.isEmpty() && tts.calls.isEmpty());
        check(retire(flow, music, tts));
        check(!retire(flow, music, tts));
        check(tasks.size() == 1 && music.calls.isEmpty());
        Object next = start(dead, dead);
        AudioTrack replacement = new AudioTrack();
        music.failPause = music.failFlush = music.failRelease = true;
        tasks.remove(0).run();
        check("pfr".equals(music.calls) && "pfr".equals(tts.calls));
        check(events.remove(0).equals("audio cleanup tracks=2 released=1"));
        check(replacement.calls.isEmpty() && AudioRetirement.blocked(next) == null);
        check(retire(next, replacement, replacement));
        tasks.remove(0).run();
        check(replacement.calls.equals("pfr"));
        check(events.remove(0).equals("audio cleanup tracks=1 released=1"));
        check(retire(start(dead, dead), null, null) && tasks.isEmpty());
        for (int i = 0; i < 30; i++) {
            AudioTrack single = new AudioTrack();
            check(retire(start(dead, dead), single, null));
            tasks.remove(0).run();
            check("pfr".equals(single.calls));
        }
        System.out.println("AudioRetirement " + assertions + " checks passed");
    }
}

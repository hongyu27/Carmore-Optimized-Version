package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;

public final class DuckingTest {
    private static int checked;
    private static void check(boolean ok) {
        ++checked;
        if (!ok) throw new AssertionError("Ducking check " + checked);
    }

    public static void main(String[] args) {
        for (int reduction : new int[] {0, 25, 50, 75, 100, -1, 101, 47}) {
            Object owner = new Object();
            AudioTrack t = new AudioTrack();
            int valid = reduction >= 0 && reduction <= 100 && reduction % 25 == 0 ? reduction : 0;
            float expected = 1f - valid / 100f;
            Ducking.duck(owner, t, reduction);
            Handler.advance(80);
            if (valid > 0) check(t.level > expected && t.level < 1);
            Ducking.duck(owner, t, reduction);
            Handler.advance(80);
            check(t.level == expected);
            check(Ducking.gain(owner, t));
            Handler.advance(200);
            check(t.level == expected);
            Handler.advance(260);
            if (valid > 0) check(t.level > expected && t.level < 1);
            Handler.advance(400);
            check(t.level == 1 && Handler.size() == 0);
            check(!Ducking.gain(owner, t));
            if (valid == 0) check(t.writes == 0);
            Ducking.release(owner);
        }
        Object owner = new Object();
        AudioTrack t = new AudioTrack();
        check(!Ducking.gain(owner, t));
        Ducking.duck(owner, t, 100);
        Handler.advance(200);
        check(Ducking.gain(owner, t));
        Runnable stale = Handler.first();
        check(Ducking.gain(owner, t) && Handler.first() == stale);
        Handler.advance(180);
        Ducking.duck(owner, t, 100);
        stale.run();
        Handler.advance(900);
        check(t.level == 0);
        check(Ducking.gain(owner, t));
        Handler.advance(480);
        float midway = t.level;
        check(midway > 0 && midway < 1);
        stale = Handler.first();
        Ducking.duck(owner, t, 100);
        stale.run();
        check(t.level == midway);
        Handler.advance(200);
        check(t.level == 0);
        check(Ducking.gain(owner, t));
        t.paused = true;
        Handler.advance(800);
        check(t.paused && t.level == 1 && Handler.size() == 0);
        int writes = t.writes;
        Ducking.duck(owner, t, 75);
        Handler.advance(200);
        check(Ducking.gain(owner, t));
        Handler.advance(800);
        check(t.paused && t.writes == writes);
        t.paused = false;
        Ducking.duck(owner, t, 50);
        Handler.advance(200);
        check(t.level == .5f);
        check(Ducking.gain(owner, t));
        stale = Handler.first();
        Ducking.loss(owner);
        Ducking.duck(owner, t, 25);
        Handler.advance(900);
        stale.run();
        check(t.level == .5f && !Ducking.gain(owner, t)); // original focus handler owns this gain
        t.level = 1f;
        Ducking.duck(owner, t, 100);
        Handler.advance(200);
        Ducking.loss(owner);
        Ducking.acquired(owner, t);
        check(t.level == 1f);
        // Both f() implementations can acquire music focus without a +1 callback.
        for (int elapsed : new int[] {80, 200}) {
            Ducking.duck(owner, t, 100);
            Handler.advance(elapsed);
            float before = t.level;
            check(before < 1);
            Ducking.acquired(owner, t);
            check(t.level == before);
            Handler.advance(100);
            check(t.level > before && t.level < 1);
            Handler.advance(300);
            check(t.level == 1 && Handler.size() == 0);
        }
        Ducking.duck(owner, t, 100);
        Handler.advance(80);
        int oldWrites = t.writes;
        AudioTrack fresh = new AudioTrack();
        Ducking.acquired(owner, fresh);
        Handler.advance(500);
        check(t.writes == oldWrites && fresh.writes == 0);
        t = fresh;
        // A rejected request notifies the phone to pause. Its +1 must go to 116.
        Ducking.duck(owner, t, 100);
        Handler.advance(80);
        Ducking.loss(owner);
        check(!Ducking.gain(owner, t) && Handler.size() == 0);
        t = new AudioTrack();
        Ducking.duck(owner, t, 100);
        Handler.advance(60);
        stale = Handler.first();
        AudioTrack replacement = new AudioTrack();
        Ducking.duck(owner, replacement, 25);
        t.released = true;
        stale.run();
        Handler.advance(200);
        check(replacement.level == .75f);
        check(Ducking.gain(owner, replacement));
        stale = Handler.first();
        Ducking.release(owner);
        replacement.released = true;
        stale.run();
        check(Handler.size() == 0 && replacement.level == .75f);
        t = new AudioTrack();
        Ducking.duck(owner, t, 50);
        t.released = true;
        Handler.advance(400);
        check(Handler.size() == 0 && t.writes == 0);
        // If gain arrives on a different media track, leave that track untouched.
        t = new AudioTrack();
        Ducking.duck(owner, t, 100);
        stale = Handler.first();
        replacement = new AudioTrack();
        check(Ducking.gain(owner, replacement));
        stale.run();
        check(Handler.size() == 0 && t.writes == 0 && replacement.writes == 0);
        // An incoming call that already owns focus must not be treated as a prompt.
        Ducking.loss(owner);
        Ducking.duck(owner, t, 100);
        Handler.advance(800);
        check(t.writes == 0 && !Ducking.gain(owner, t));
        t = new AudioTrack();
        Ducking.duck(owner, t, 75);
        t.fail = true;
        Handler.advance(500);
        check(Handler.size() == 0);
        Ducking.release(owner);
        Ducking.duck(owner, null, 100);
        check(Ducking.gain(owner, null));
        Ducking.release(owner);
        retryRecovery();
        Handler.accepting = false;
        Build.VERSION.SDK_INT = 19;
        t = new AudioTrack();
        Ducking.duck(owner, t, 75);
        check(t.level == .25f && t.stereo == 1);
        check(Ducking.gain(owner, t) && t.level == 1);
        check(Handler.size() == 0);
        System.out.println("Ducking checks passed: " + checked);
    }

    private static void retryRecovery() {
        Object owner = new Object();
        for (int failure : new int[] {320, 500, 660}) {
            AudioTrack t = new AudioTrack();
            Ducking.duck(owner, t, 100);
            Handler.advance(160);
            check(Ducking.gain(owner, t));
            Handler.advance(failure - 20);
            t.fail = true;
            Handler.advance(20);
            check(Handler.size() == 1);
            t.fail = false;
            Handler.advance(800);
            check(t.level == 1 && Handler.size() == 0);
        }
        for (int event = 0; event < 5; event++) {
            AudioTrack t = new AudioTrack();
            Ducking.duck(owner, t, 100);
            Handler.advance(160);
            check(Ducking.gain(owner, t));
            t.fail = true;
            Handler.advance(320);
            Runnable retry = Handler.first();
            if (event == 0) Ducking.loss(owner);
            if (event == 1) Ducking.release(owner);
            if (event == 2) Ducking.duck(owner, t, 100);
            if (event == 3) Ducking.duck(owner, new AudioTrack(), 0);
            if (event == 4) Handler.advance(100); // permanent error must be bounded
            t.fail = false;
            retry.run();
            Handler.advance(800);
            check(t.level == 0 && Handler.size() == 0);
            Ducking.release(owner);
        }
    }
}

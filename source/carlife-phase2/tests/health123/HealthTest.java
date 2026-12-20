package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.SystemClock;

public final class HealthTest {
    static int tests;
    static void require(boolean ok) {
        if (!ok) throw new AssertionError("check " + tests);
        tests++;
    }
    public static void main(String[] args) {
        SessionHealth.closed();
        require(SessionHealth.due() == null);
        SessionHealth.open(7);
        SessionHealth first = SessionHealth.due();
        require(first != null && SessionHealth.due() == null);
        AudioTrack a = new AudioTrack(1,3), b = new AudioTrack(1,1);
        first.tracks(a, a, b, new AudioTrack(0,0), new AudioTrack(-1,0));
        first.video(new Object(), Thread.currentThread(), new Thread());
        first.touch(Thread.currentThread(), new Object());
        first.channel(null);
        first.channel(new Object());
        String line = first.finish();
        require(line.contains("phase=live") && line.contains("mode=7") && line.contains("ageMs=0 "));
        require(line.contains("tracks=2 playing=1 unknown=1 codec=1 videoThreads=1 sender=1 page=1 channels=1"));
        require(line.contains("nativeKiB=-1") && line.contains("touchMerged=0"));
        require(first.finish() == null);
        for (int n=1; n<=180; n++) {
            SystemClock.now = n * 60000L - 1;
            require(SessionHealth.due()==null);
            ++SystemClock.now;
            require(SessionHealth.due().finish().contains("ageMs="+ SystemClock.now + " "));
        }
        SessionHealth.closed();
        SystemClock.now += 4999;
        SessionHealth.closed();
        require(SessionHealth.due()==null);
        ++SystemClock.now;
        SessionHealth after = SessionHealth.due();
        require(after!=null);
        SessionHealth.open(2);
        require(after.finish()==null);
        SessionHealth next=SessionHealth.due();
        SessionHealth.closed();
        require(next.finish()==null);
        SystemClock.now+=5000;
        line=SessionHealth.due().finish();
        require(line.contains("phase=idle") && line.contains("mode=2") && line.contains("codec=0"));
        SystemClock.now+=60000;
        require(SessionHealth.due()==null);
        // Only an unfinished close earns a second, bounded look.
        for (int residual=0; residual<6; residual++) {
            SessionHealth.open(5);
            SessionHealth.closed();
            SystemClock.now += 5300;
            SessionHealth idle = SessionHealth.due();
            if (residual == 0) idle.tracks(a, a, null, null, null);
            if (residual == 1) idle.touch(Thread.currentThread(), new Object());
            if (residual == 2) idle.video(new Object(), null, null);
            if (residual == 3) idle.channel(new Object());
            if (residual == 4) idle.tracks(b, null, null, null, null);
            if (residual == 5) idle.video(null, Thread.currentThread(), null);
            line = idle.finish();
            require(line.contains("idleMs=5300") && line.contains("check=1"));
            SystemClock.now += 9699;
            require(SessionHealth.due() == null);
            SystemClock.now++;
            SessionHealth review = SessionHealth.due();
            require(review != null);
            review.tracks(a, null, null, null, null);
            line = review.finish();
            require(line.contains("phase=idle") && line.contains("check=2") &&
                    line.contains("idleMs=15000") && line.contains("playing=1"));
            SystemClock.now += 60000;
            require(SessionHealth.due() == null);
        }
        // A later session must never consume the earlier session's pending check.
        SessionHealth.open(2);
        SessionHealth.closed();
        SystemClock.now += 5000;
        after = SessionHealth.due();
        after.tracks(a, b, null, null, null);
        require(after.finish() != null);
        SessionHealth.open(5);
        require(SessionHealth.due().finish().contains("phase=live"));
        SystemClock.now += 10000;
        require(SessionHealth.due() == null);
        SessionHealth.closed();
        SystemClock.now += 5000;
        after = SessionHealth.due();
        after.touch(null, new Object());
        require(after.finish() != null);
        SystemClock.now += 12000;
        require(SessionHealth.due()==null);
        for (int i=0; i<500; i++) {
            SessionHealth.open(i);
            require(SessionHealth.due().finish().contains("mode="+i+" "));
            SessionHealth.closed();
        }
        System.out.println("SessionHealth passed " + tests + " checks (simulated 180 min / 500 reconnects)");
    }
}

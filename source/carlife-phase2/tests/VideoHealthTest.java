package com.carmore.carlife;

import android.os.SystemClock;

/** Deterministic fake clock. No codec, video, USB device or Android context needed. */
public final class VideoHealthTest {
    private static int checks;
    private static final Object surface = new Object();

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("video health " + (checks+1));
        checks++;
    }

    private static String feed(Object codec, long delta) {
        SystemClock.now += delta;
        return VideoHealth.sample(codec, true);
    }

    public static void main(String[] args) {
        Object old = new Object();
        Object codec = new Object();
        VideoHealth.start(codec, null);
        for (int i=0; i<60; i++) check(feed(codec, 100)==null);
        VideoHealth.start(old, surface);
        for (int i=0; i<20; i++) check(feed(old, 100)==null);
        VideoHealth.start(codec, surface);
        VideoHealth.stop(old);
        for (int i=0; i<60; i++) {
            check(feed(old, 100)==null);
            check(feed(codec, 900)==null); // static content / an idle phone
        }
        for (int i=0; i<500; i++) {
            VideoHealth.released(codec, true, i==0 ? 1 : 0);
            check(feed(codec, 33)==null);
        }
        VideoHealth.pause();
        for (int i=0; i<20; i++) check(feed(codec, 100)==null);
        VideoHealth.pause();
        for (int i=0; i<20; i++) {
            VideoHealth.released(old, true, 0);
            VideoHealth.released(codec, false, 0);
            VideoHealth.released(codec, true, 2);
            VideoHealth.released(codec, true, 4);
            check(feed(codec, 100)==null);
        }
        String line = feed(codec, 100);
        check(line!=null && line.contains("no-output") && line.contains("gapMs=2000"));
        check(!line.contains(codec.toString()));
        for (int i=0; i<100; i++) check(feed(codec, 100)==null);
        VideoHealth.released(codec, true, 0);
        check(feed(codec, 40)==null);
        VideoHealth.stop(codec);
        check(feed(codec, 40)==null);
        VideoHealth.start(codec, surface);
        SystemClock.now+=30001;
        // One growing window followed by a catch-up must not trigger.
        for(int i=0;i<=10;i++) {
            if (i%2==1) VideoHealth.released(codec,true,0);
            check(feed(codec,100)==null);
        }
        for(int i=0;i<10;i++) {
            VideoHealth.released(codec,true,0);
            VideoHealth.released(codec,true,0);
            check(feed(codec,100)==null);
        }
        for(int i=1;i<=20;i++) {
            if(i%2==1) VideoHealth.released(codec,true,0);
            line=feed(codec,100);
            if (i<20) check(line==null);
            else check(line!=null && line.contains("growing-gap") && line.contains("queued=20")
                       && line.contains("released=10"));
        }
        for(int i=0;i<100;i++) {
            if(i%2==1) VideoHealth.released(codec,true,0);
            check(feed(codec,100)==null);
        }
        check(VideoHealth.sample(old,false)==null);
        line=VideoHealth.sample(codec,false);
        check(line!=null && line.contains("input-unavailable"));
        VideoHealth.start(old,surface);
        check(VideoHealth.sample(old,false)==null); // no log storm after a decoder restart
        SystemClock.now+=30000;
        check(VideoHealth.sample(old,false)!=null);
        VideoHealth.stop(old);
        check(VideoHealth.sample(old,false)==null);
        System.out.println("Video health checks passed: " + checks);
    }
}

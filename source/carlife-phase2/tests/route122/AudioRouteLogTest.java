package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;

public final class AudioRouteLogTest {
    private static int count;
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError("audio route test "+count);
        count++;
    }
    public static void main(String[] args) {
        AudioTrack t = new AudioTrack();
        String s = AudioRouteLog.player(false, 0, 1);
        expect(s.contains("tracks=single") && s.contains("setting=dedicated") &&
                s.contains("capability=bluetooth"));
        s = AudioRouteLog.player(true, 1, 0);
        expect(s.contains("tracks=dual") && s.contains("setting=bluetooth") &&
                s.contains("capability=dedicated"));
        s = AudioRouteLog.player(true, 88, -1);
        expect(s.contains("setting=unknown") && s.contains("capability=unknown"));
        expect(AudioRouteLog.route(t, -1) == null && AudioRouteLog.route(t, 6) == null);
        expect(AudioRouteLog.route(t, 1).contains("single-media stream=3 usage=unknown"));
        expect(t.reads == 0);
        Build.VERSION.SDK_INT = 28;
        expect(AudioRouteLog.route(t, 2).contains("single-speech stream=3 usage=unknown"));
        expect(t.reads == 0);
        Build.VERSION.SDK_INT = 29;
        expect(AudioRouteLog.route(t, 3).contains("dual-media stream=3 usage=12"));
        expect(AudioRouteLog.route(t, 4).contains("dual-tts stream=3 usage=12"));
        expect(AudioRouteLog.route(t, 5).contains("dual-vr stream=3 usage=12"));
        for (int i=0; i<100; i++) {
            SystemClock.now+=10;
            for (int role=3; role<=5; role++) expect(AudioRouteLog.route(t, role)==null);
        }
        SystemClock.now = 31000;
        expect(AudioRouteLog.route(t, 3)!=null);
        AudioRouteLog.player(true, 0, 0);
        expect(AudioRouteLog.route(t, 3)!=null);
        t.noUsage = true;
        expect(AudioRouteLog.route(t, 4).contains("stream=3 usage=unknown"));
        t.unavailable = true;
        expect(AudioRouteLog.route(t, 1).endsWith("track=unknown"));
        t.unavailable = false;
        t.change = true;
        expect(AudioRouteLog.route(t, 2).endsWith("track=unknown"));
        expect(AudioRouteLog.route(null, 5).endsWith("track=unknown"));
        AudioRouteLog.player(false, 1, 1);
        expect(AudioRouteLog.route(t, 1).endsWith("track=unknown"));
        System.out.println("F7 audio route checks passed: "+count);
    }
}

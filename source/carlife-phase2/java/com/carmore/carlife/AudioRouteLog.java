package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;
import java.util.Arrays;

/** Only settings and track configuration. Never infer a physical output or audible sound. */
public final class AudioRouteLog {
    // 116 fd.a uses 1 for music and 2 for a shared TTS/VR role.
    private static final String[] ROLES = {null, "single-media", "single-speech",
            "dual-media", "dual-tts", "dual-vr"};
    private static final String[] previous = new String[ROLES.length];
    private static final long[] last = new long[ROLES.length];
    private static final long REPEAT_MS = 30000;

    private AudioRouteLog() {}

    private static String mode(int value) {
        return value == 0 ? "dedicated" : value == 1 ? "bluetooth" : "unknown";
    }

    /** gn1.c after selecting the player. The capability was built earlier, on activity creation. */
    public static synchronized String player(boolean dual, int setting, int capability) {
        Arrays.fill(previous, null);
        return "audio122 tracks=" + (dual ? "dual" : "single")
                + " setting=" + mode(setting) + " capability=" + mode(capability);
    }

    private static final class Api29 {
        static int usage(AudioTrack track) {
            return track.getAudioAttributes().getUsage();
        }
    }

    private static String inspect(AudioTrack track) {
        if (track == null) return "track=unknown";
        try {
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return "track=unknown";
            int stream = track.getStreamType();
            int usage = -1;
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    usage = Api29.usage(track);
                } catch (RuntimeException | LinkageError unsupported) {
                    // Keep the stream number if a vendor implementation omits attributes.
                }
            }
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return "track=unknown";
            return "stream=" + (stream < 0 ? "unknown" : Integer.toString(stream))
                    + " usage=" + (usage < 0 ? "unknown" : Integer.toString(usage));
        } catch (RuntimeException | LinkageError unavailable) {
            return "track=unknown";
        }
    }

    /** Only at initialisation or resume. Deduplicate per role without retaining tracks. */
    public static String route(AudioTrack track, int role) {
        if (role <= 0 || role >= ROLES.length) return null;
        String values = inspect(track);
        synchronized (AudioRouteLog.class) {
            long now = SystemClock.elapsedRealtime();
            long age = now - last[role];
            if (values.equals(previous[role]) && age >= 0 && age < REPEAT_MS) return null;
            previous[role] = values;
            last[role] = now;
        }
        return "audio122 role=" + ROLES[role] + " " + values;
    }
}

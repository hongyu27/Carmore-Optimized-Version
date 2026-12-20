package com.carmore.carlife;

import android.media.AudioTrack;

/** Dual-track music only. Keep the original write and never retain PCM. */
public final class MusicWrite {
    private MusicWrite() {}

    public static int first(AudioTrack track, byte[] pcm, int size) {
        if (track == null || pcm == null || size <= 0 || size > pcm.length) return 0;
        try {
            int n = track.write(pcm, 0, size);
            return n > 0 && n <= size ? n : 0;
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    /** Called once after a positive short write and a second session/focus check. */
    public static int tail(AudioTrack track, byte[] pcm, int size, int written, int sdk) {
        if (sdk < 23 || track == null || pcm == null ||
                written <= 0 || written >= size || size > pcm.length) return written;
        try {
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return written;
            int channels = track.getChannelCount();
            if (channels != 1 && channels != 2) return written;
            int format = track.getAudioFormat();
            int frame = channels * (format == 2 ? 2 : format == 3 ? 1 : 0);
            if (frame == 0 || written % frame != 0 || size % frame != 0 ||
                    track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) return written;
            int n = Api23.tail(track, pcm, written, size - written);
            if (n > 0 && n <= size - written) return written + n;
        } catch (RuntimeException unavailable) {
            // Do not start a paused track or retry an old packet.
        }
        return written;
    }

    private static final class Api23 {
        static int tail(AudioTrack track, byte[] pcm, int offset, int remaining) {
            return track.write(pcm, offset, remaining, AudioTrack.WRITE_NON_BLOCKING);
        }
    }
}

package com.carmore.carlife;

import android.media.MediaCodec;

/** No saved references. A device may reject stop() but still require release(). */
public final class CodecCleanup {
    private CodecCleanup() {}

    /** Return a fixed diagnostic only on failure. Never log vendor exception data. */
    public static String close(MediaCodec codec, boolean started) {
        if (codec == null) return null;
        boolean stopFailed = false;
        if (started) {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
                stopFailed = true;
            }
        }
        try {
            codec.release();
        } catch (RuntimeException ignored) {
            if (!started) return "video123 init-aborted release=failed";
            return stopFailed ? "video123 stop=failed release=failed"
                              : "video123 stop=ok release=failed";
        }
        return stopFailed ? "video123 stop=failed release=ok" : null;
    }
}

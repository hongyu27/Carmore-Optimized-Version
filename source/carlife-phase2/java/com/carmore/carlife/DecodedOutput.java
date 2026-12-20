package com.carmore.carlife;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import java.lang.ref.WeakReference;

/** One subscription per configured decoder. Never touches a buffer or reconfigures the codec. */
public final class DecodedOutput {
    private final WeakReference<PictureLayout> page;
    private final Object interval;
    private final MediaCodec codec;
    private final Surface surface;
    private final Handler main = new Handler(Looper.getMainLooper());

    public DecodedOutput(PictureLayout picture, MediaCodec codec, Surface surface) {
        this.page = new WeakReference<>(picture);
        this.interval = picture.interval();
        this.codec = codec;
        this.surface = surface;
    }

    /** Called only for INFO_OUTPUT_FORMAT_CHANGED, on the existing decoder worker. */
    public void changed(MediaCodec source) {
        if (source == null || source != codec || surface == null) return;
        try {
            final MediaFormat format = source.getOutputFormat();
            main.post(new Runnable() {
                @Override public void run() { update(format); }
            });
        } catch (RuntimeException ignored) {
            // Vendor codec already stopped. The negotiated rectangle stays valid.
        }
    }

    void update(MediaFormat format) {
        PictureLayout picture = page.get();
        if (picture == null || picture.interval() != interval) return;
        int w, h;
        try {
            w = format.getInteger(MediaFormat.KEY_WIDTH);
            h = format.getInteger(MediaFormat.KEY_HEIGHT);
            if (w < 16 || h < 16 || w > 8192 || h > 8192) return;
            if (format.containsKey("rotation-degrees") && format.getInteger("rotation-degrees") != 0) return;
            if ((format.containsKey("sar-width") || format.containsKey("sar-height")) &&
                    format.getInteger("sar-width") != format.getInteger("sar-height")) return;
            if (format.containsKey("crop-left") || format.containsKey("crop-top") ||
                    format.containsKey("crop-right") || format.containsKey("crop-bottom")) {
                int x = format.getInteger("crop-left"), y = format.getInteger("crop-top");
                int right = format.getInteger("crop-right"), bottom = format.getInteger("crop-bottom");
                // MediaCodec crop coordinates are inclusive, unlike android.graphics.Rect.
                if (x < 0 || y < 0 || right >= w || bottom >= h || right < x || bottom < y) return;
                w = right - x + 1;
                h = bottom - y + 1;
                if (w < 16 || h < 16) return;
            }
        } catch (RuntimeException incomplete) {
            return;
        }
        picture.decoded(codec, surface, w, h);
    }
}

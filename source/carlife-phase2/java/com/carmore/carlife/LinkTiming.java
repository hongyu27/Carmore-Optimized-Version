package com.carmore.carlife;

import android.os.SystemClock;

/**
 * Evidence from one USB pipe, never from an unowned decoder callback. Only packet
 * types, arrival times and channel flags are retained. No payloads or identities.
 */
final class LinkTiming {
    private final long opened;
    // One transport reader, also sampled by the independent cleanup worker.
    private volatile long reply = -1, info = -1, size = -1, video = -1;
    private boolean finished;

    LinkTiming(long opened) { this.opened = opened; }

    void replied() { reply = SystemClock.elapsedRealtime() - opened; }

    private static int word(byte[] b, int i) {
        return (b[i]<<24) | ((b[i+1]&255)<<16) | ((b[i+2]&255)<<8) | (b[i+3]&255);
    }

    // The original USB reader calls this only after a validated version reply.
    // Inspect the inner CarLife header, never the protobuf or the video itself.
    // A video service packet is not evidence of decoding or on-screen rendering.
    boolean firstVideo(int channel, byte[] data, int n, long readStart) {
        if (finished) return false;
        if (readStart-opened > 60000) { finished=true; return false; }
        if (channel==1 && n>8 && ((data[0]&255)*256+(data[1]&255))==n-8) {
            int id = word(data,4);
            if (id==0x10004 && info<0) info = SystemClock.elapsedRealtime() - opened;
            if (id==0x10008 && size<0) size = SystemClock.elapsedRealtime() - opened;
        } else if (channel==2 && n>12 && word(data,0)==n-12 && word(data,8)==0x20001) {
            video = SystemClock.elapsedRealtime() - opened;
            finished=true;
            return true;
        }
        return false;
    }

    // sentAt is the completion of the USB write. A reply can arrive slightly earlier.
    String stages(long sentAt) {
        return " sentMs=" + (sentAt<opened ? -1 : sentAt-opened) + " replyMs=" + reply
                + " infoMs=" + info + " sizeMs=" + size + " videoMs=" + video;
    }

    static String outcome(String reason, boolean timedOut, boolean failed) {
        if ("exit".equals(reason)) return "manual-exit";
        if ("button".equals(reason)) return "manual-retry";
        if ("first-header".equals(reason)) return "first-header-timeout";
        if (timedOut) return "version-timeout";
        return failed ? "io-error" : "unknown";
    }

    // Channel presence includes control messages, and says nothing about audibility.
    static String channels(int rx, int tx) {
        return " mediaIn=" + ((rx & (1<<3))!=0) + " ttsIn=" + ((rx & (1<<4))!=0)
                + " vrIn=" + ((rx & (1<<5))!=0) + " vrOut=" + ((tx & (1<<5))!=0);
    }
}

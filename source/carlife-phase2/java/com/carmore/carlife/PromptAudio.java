package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;

/**
 * One dual-track TTS utterance. Called under the original player's dispatch lock.
 * No samples are saved and no buffer is allocated on the normal write path.
 * The original blocking write, focus decision and volume policy are retained.
 */
public final class PromptAudio {
    private final AudioTrack track;
    private final long started;
    private final int bytesPerFrame, sdk;
    private long first=-1, last=-1, start, gap, cost;
    private int baseline=-1, underruns=-1, shortWrites, zero, negative, recovered, blocked, writes;
    private boolean head, pending;

    private PromptAudio(AudioTrack track, int sdk) {
        this.track=track;
        this.sdk=sdk;
        started=SystemClock.elapsedRealtime();
        int bytes=0;
        try {
            int channels=track.getChannelCount(), format=track.getAudioFormat();
            if (channels==1 || channels==2)
                bytes=channels*(format==2 ? 2 : format==3 ? 1 : 0);
        } catch (RuntimeException ignored) { /* Unknown layout: never attempt a second write. */ }
        bytesPerFrame=bytes;
    }

    public static PromptAudio begin(int role, AudioTrack track) {
        return role==0 && track!=null ? new PromptAudio(track,Build.VERSION.SDK_INT) : null;
    }

    public void blocked() { blocked++; }

    private int count() {
        if (sdk<24) return -1;
        try { return Api24.count(track); }
        catch (RuntimeException ignored) { return -1; }
    }

    public void before(AudioTrack live) {
        pending=false;
        start=SystemClock.elapsedRealtime();
        head=live==track && (first<0 || start-first<=500);
        if (!head) return;
        if (first<0) {
            first=start;
            // A reused track can have prior underruns from the silence between prompts.
            baseline=count();
        } else if (last>=0) {
            gap=Math.max(gap,start-last);
        }
    }

    public boolean wrote(AudioTrack live, int size, int rc) {
        writes++;
        if (head) {
            last=SystemClock.elapsedRealtime();
            cost=Math.max(cost,last-start);
            if (baseline>=0) {
                int now=count();
                underruns=now>=baseline ? now-baseline : -1;
            }
        }
        if (rc==0) zero++;
        else if (rc<0) negative++;
        else if (rc<size) shortWrites++;
        pending=sdk>=23 && live==track && rc>0 && rc<size && bytesPerFrame>0
                && rc%bytesPerFrame==0 && size%bytesPerFrame==0;
        return pending;
    }

    // The caller has rechecked the original focus flag and current TTS role.
    // Never replay a prefix, block the shared lock a second time or retry an error.
    public void tail(AudioTrack live, byte[] pcm, int offset, int total) {
        if (!pending) return;
        pending=false;
        if (sdk<23 || live!=track || pcm==null || offset<=0 || offset>=total || total>pcm.length ||
                bytesPerFrame<=0 || offset%bytesPerFrame!=0 || total%bytesPerFrame!=0) return;
        try {
            if (track.getPlayState()!=AudioTrack.PLAYSTATE_PLAYING) return;
            int rc=Api23.tail(track,pcm,offset,total-offset);
            if (rc>0 && rc<=total-offset) recovered+=rc;
            if (head) last=SystemClock.elapsedRealtime();
        } catch (RuntimeException ignored) { /* Stopped or released by Android. */ }
    }

    public String summary() {
        return "audio122 tts dual firstMs="+(first<0?-1:first-started)
                +" headGapMs="+gap+" headWriteMs="+cost+" headUnderruns="+underruns
                +" writes="+writes+" blocked="+blocked+" short="+shortWrites
                +" recoveredB="+recovered+" zero="+zero+" negative="+negative;
    }

    private static final class Api23 {
        static int tail(AudioTrack track, byte[] pcm, int offset, int n) {
            return track.write(pcm,offset,n,AudioTrack.WRITE_NON_BLOCKING);
        }
    }
    private static final class Api24 {
        static int count(AudioTrack track) { return track.getUnderrunCount(); }
    }
}

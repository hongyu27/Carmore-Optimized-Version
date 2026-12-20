package com.carmore.carlife;

import android.media.AudioTrack;
import android.os.Build;

public final class MusicWriteTest {
    private static int checks;
    private static final byte[] pcm = new byte[16];

    static void check(boolean value) {
        if (!value) throw new AssertionError("MusicWrite " + checks);
        checks++;
    }

    private static void skip(AudioTrack t, int size, int n) {
        int calls = t.tailCalls;
        check(MusicWrite.tail(t, pcm, size, n, Build.VERSION.SDK_INT) == n);
        check(t.tailCalls == calls);
    }

    public static void main(String[] args) {
        Build.VERSION.SDK_INT = 23;
        AudioTrack t = new AudioTrack();
        check(MusicWrite.first(null, pcm, 12) == 0);
        check(MusicWrite.first(t, null, 12) == 0);
        check(MusicWrite.first(t, pcm, -1) == 0);
        check(MusicWrite.first(t, pcm, 17) == 0);
        check(t.firstCalls == 0);
        for (int n : new int[]{-6, -3, 0, 16, 4, 12}) {
            t.accepted = n;
            check(MusicWrite.first(t, pcm, 12) == (n == 4 || n == 12 ? n : 0));
        }
        t.failFirst = true;
        check(MusicWrite.first(t, pcm, 12) == 0);
        check(t.firstCalls == 7 && t.tailCalls == 0 && t.stateReads == 0);
        skip(t, 12, 0);
        skip(t, 12, 12);
        skip(t, 18, 4);
        skip(t, 12, 2);
        skip(t, 10, 4);
        t.state = 0;
        skip(t, 12, 4);
        t.state = 1;
        t.play = 2;
        skip(t, 12, 4);
        t.play = 3;
        t.failFormat = true;
        skip(t, 12, 4);
        t.failFormat = false;
        t.format = 4;
        skip(t, 12, 4);
        t.format = 2;
        t.channels = 6;
        skip(t, 12, 4);
        t.channels = 2;
        Build.VERSION.SDK_INT = 22;
        skip(t, 12, 4);
        Build.VERSION.SDK_INT = 23;
        for (int n : new int[]{-6, 0, 4, 8, 9}) {
            t.tail = n;
            int calls = t.tailCalls;
            check(MusicWrite.tail(t, pcm, 12, 4, 23) == (n == 4 || n == 8 ? n + 4 : 4));
            check(t.tailCalls == calls + 1 && t.offset == 4 && t.count == 8);
        }
        t.failTail = true;
        check(MusicWrite.tail(t, pcm, 12, 4, 23) == 4);
        t.failTail = false;
        t.channels = 1;
        t.tail = 10;
        check(MusicWrite.tail(t, pcm, 12, 2, 23) == 12 && t.offset == 2 && t.count == 10);
        t.format = 3;
        t.tail = 11;
        check(MusicWrite.tail(t, pcm, 12, 1, 23) == 12 && t.offset == 1 && t.count == 11);
        check(t.firstCalls == 7 && t.tailCalls == 8 && t.calls.isEmpty());
        System.out.println("MusicWrite " + checks + " checks passed");
    }
}

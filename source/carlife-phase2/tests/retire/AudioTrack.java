package android.media;

public final class AudioTrack {
    public static final int WRITE_NON_BLOCKING = 1, PLAYSTATE_PLAYING = 3, STATE_INITIALIZED = 1;
    public int state = 1, play = 3, channels = 2, format = 2;
    public int accepted = 4, tail = 8, offset, count, firstCalls, tailCalls, stateReads;
    public boolean failFirst, failTail, failFormat;
    public int getState() { stateReads++; return state; }
    public int getPlayState() { return play; }
    public int getChannelCount() { return channels; }
    public int getAudioFormat() {
        if (failFormat) throw new UnsupportedOperationException();
        return format;
    }
    public int write(byte[] data, int pos, int n) {
        if (pos != 0 || n <= 0 || n > data.length) throw new AssertionError();
        firstCalls++;
        if (failFirst) throw new IllegalStateException();
        return accepted;
    }
    public int write(byte[] data, int pos, int n, int mode) {
        if (mode != WRITE_NON_BLOCKING || pos <= 0 || n <= 0 || n > data.length - pos)
            throw new AssertionError();
        tailCalls++;
        offset = pos;
        count = n;
        if (failTail) throw new IllegalStateException();
        return tail;
    }
    public boolean failPause, failFlush, failRelease;
    public String calls = "";
    public void pause() { calls += "p"; if (failPause) throw new IllegalStateException(); }
    public void flush() { calls += "f"; if (failFlush) throw new IllegalStateException(); }
    public void release() { calls += "r"; if (failRelease) throw new IllegalStateException(); }
}

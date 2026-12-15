package android.media;

public final class AudioTrack {
    public static final int WRITE_NON_BLOCKING=1, PLAYSTATE_PLAYING=3;
    public int format=2, channels=2, play=3, reads, underruns, calls, offset, size, rc=8;
    public boolean unsupported, released;
    public int getAudioFormat(){return format;}
    public int getChannelCount(){return channels;}
    public int getPlayState(){return play;}
    public int getUnderrunCount(){
        reads++;
        if(unsupported) throw new UnsupportedOperationException("test");
        return underruns;
    }
    public int write(byte[] data, int o, int n, int mode) {
        if(mode!=1 || o+n>data.length || n<=0) throw new AssertionError();
        calls++; offset=o; size=n;
        if (released) throw new IllegalStateException("private");
        return rc;
    }
}

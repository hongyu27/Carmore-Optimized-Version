package android.media;

// Deliberately lacks any state-changing methods.
public final class AudioTrack {
    public static final int STATE_INITIALIZED = 1;
    public int state = 1, stream = 3, usage = 12, reads;
    public boolean unavailable, change, noUsage;

    public int getState() {
        if (unavailable) throw new SecurityException("private details");
        return state;
    }
    public int getStreamType() {
        if (change) state = 0;
        return stream;
    }
    public Attributes getAudioAttributes() {
        reads++;
        if (noUsage) throw new NoSuchMethodError("unsupported");
        return new Attributes();
    }
    public final class Attributes {
        public int getUsage() { return usage; }
    }
}

package android.media;

/** Intentionally has no API to press play, unpause or change the system volume. */
public final class AudioTrack {
    public static final int STATE_INITIALIZED = 1, PLAYSTATE_PLAYING = 3, SUCCESS = 0;
    public float level = 1f;
    public boolean paused, released, fail;
    public int writes, stereo;
    public int getState() { return released ? 0 : STATE_INITIALIZED; }
    public int getPlayState() { return paused ? 2 : PLAYSTATE_PLAYING; }
    public int setVolume(float gain) {
        if (released || !(gain >= 0 && gain <= 1)) throw new AssertionError();
        if (fail) throw new IllegalStateException("Audio server stopped");
        ++writes;
        level = gain;
        return SUCCESS;
    }
    public int setStereoVolume(float left, float right) {
        if (left != right) throw new AssertionError();
        ++stereo;
        return setVolume(left);
    }
}

package android.media;
public final class AudioTrack {
    public static final int STATE_INITIALIZED=1, PLAYSTATE_PLAYING=3;
    private final int state, play;
    public AudioTrack(int s, int p){state=s; play=p;}
    public int getState(){ if(state<0) throw new IllegalStateException();return state; }
    public int getPlayState(){if(state==0) throw new AssertionError();return play;}
}

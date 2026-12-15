// Separate emulator test only. Only this probe goes in the test jar.
// Ducking and FirstFrame are resolved from the APK being tested.
import android.graphics.ImageFormat;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;
import com.carmore.carlife.Ducking;
import com.carmore.carlife.FirstFrame;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;

public class ApkProbe {
    static Handler main;
    static int checks;
    static void check(boolean condition, String test) {
        if (!condition) throw new AssertionError(test);
        checks++;
    }
    static void done() {
        System.out.println("COMPLETE " + checks);
        System.exit(0);
    }

    // Records volume calls only. No audio is played. Never change the system volume.
    static class Meter extends AudioTrack {
        volatile float value = 1f;
        volatile boolean playing = true;
        int writes;
        Meter() {
            super(AudioManager.STREAM_MUSIC, 44100, AudioFormat.CHANNEL_OUT_STEREO,
                  AudioFormat.ENCODING_PCM_16BIT, 65536, MODE_STREAM);
        }
        @Override public int getState() { return STATE_INITIALIZED; }
        @Override public int getPlayState() { return playing ? PLAYSTATE_PLAYING : PLAYSTATE_PAUSED; }
        @Override public int setVolume(float v) { value = v; writes++; return SUCCESS; }
        @Override public void play() { throw new AssertionError("unexpected play"); }
        @Override public void pause() { throw new AssertionError("unexpected pause"); }
    }

    static void runAudio() {
        Object[] owners = new Object[5];
        Meter[] tracks = new Meter[5];
        for (int i=0;i<5;i++) {
            owners[i]=new Object();
            tracks[i]=new Meter();
            Ducking.duck(owners[i],tracks[i],25*i);
        }
        main.postDelayed(() -> {
            for (int i=0;i<5;i++) {
                float expected=1f-0.25f*i;
                System.out.println("duck "+(i*25)+"% got "+tracks[i].value+" writes "+tracks[i].writes);
                check(Math.abs(tracks[i].value-expected)<0.0001,"unexpected duck "+i);
                check(Ducking.gain(owners[i],tracks[i]),"missing gain guard");
            }
            tracks[1].playing=false;
            Ducking.duck(owners[2],tracks[2],50);
            main.postDelayed(() -> {
                check(tracks[2].value==0.5f,"jump between prompts");
                check(Ducking.gain(owners[2],tracks[2]),"second gain");
                main.postDelayed(() -> {
                    for (int i=0;i<5;i++) {
                        check(tracks[i].value==1f,"gain "+i);
                        Ducking.release(owners[i]);
                        tracks[i].release();
                    }
                    check(!tracks[1].playing,"pause changed");
                    done();
                },1400);
            },950);
        },700);
    }

    static void runVideo(String path) throws Exception {
        byte[] bytes=new byte[(int)new File(path).length()];
        try (FileInputStream f=new FileInputStream(path)) {
            new java.io.DataInputStream(f).readFully(bytes);
        }
        final ImageReader reader=ImageReader.newInstance(64,64,ImageFormat.PRIVATE,3);
        Surface surface=reader.getSurface();
        MediaCodec codec=MediaCodec.createDecoderByType("video/avc");
        System.out.println("codec "+codec.getName());
        codec.configure(MediaFormat.createVideoFormat("video/avc",64,64),surface,null,0);
        codec.start();
        int[] events={0,0};
        long[] before={0};
        reader.setOnImageAvailableListener(r -> {
            try(android.media.Image image=r.acquireLatestImage()) {
                if(image!=null) events[1]++;
            }
        },main);
        FirstFrame.Target target=new FirstFrame.Target(){
            @Override public boolean carLifeCanPresent(MediaCodec c,Surface s){return c==codec && s==surface;}
            @Override public void carLifePresent(){
                events[0]++;
                System.out.println("ready after "+(SystemClock.uptimeMillis()-before[0])+" ms");
            }
        };
        FirstFrame.start(target,codec,surface);
        int input=codec.dequeueInputBuffer(3000000);
        check(input>=0,"missing input buffer");
        codec.getInputBuffer(input).put(bytes);
        codec.queueInputBuffer(input,0,bytes.length,10000,0);
        // Flush decoders that buffer until a subsequent access unit or end of stream.
        int end=codec.dequeueInputBuffer(3000000);
        check(end>=0,"missing EOS buffer");
        codec.queueInputBuffer(end,0,0,20000,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        int output=-1;
        for(int i=0;i<12 && output<0;i++) output=codec.dequeueOutputBuffer(info,300000);
        check(output>=0,"missing decoder output");
        System.out.println("decoded buffer flags "+info.flags+" size "+info.size);
        before[0]=SystemClock.uptimeMillis();
        Object ticket=FirstFrame.before(codec,true,info);
        check(ticket!=null && events[0]==0,"early readiness");
        codec.releaseOutputBuffer(output,true);
        FirstFrame.after(ticket);
        main.postDelayed(() -> {
            System.out.println("decoded frame readyCount="+events[0]+" receivedImages="+events[1]);
            check(events[0]==1,"one ready event expected");
            check(events[1]>0,"image not delivered");
            FirstFrame.stop(target);
            codec.stop();codec.release();reader.close();done();
        },2400);
    }

    public static void main(String[] args) {
        try {
            if(Looper.getMainLooper()==null) Looper.prepareMainLooper();
            main=new Handler(Looper.getMainLooper());
            if(args.length==0) runAudio(); else runVideo(args[0]);
            Looper.loop();
        } catch(Throwable error){error.printStackTrace();System.exit(1);}
    }
}

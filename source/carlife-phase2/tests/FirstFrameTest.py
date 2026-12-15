"""Run with Python 3 and JDK 25. Fake only the Android API, exercise the real observer."""
from pathlib import Path
from tempfile import TemporaryDirectory
from subprocess import run

STUBS = {
    "android/os/Build.java": """package android.os;
public class Build { public static class VERSION { public static int SDK_INT=24; }}""",
    "android/os/Looper.java": """package android.os;
public class Looper { public static Looper getMainLooper(){return new Looper();} }""",
    "android/os/Handler.java": """package android.os;
import java.util.*;
public class Handler {
    static final List<Runnable> pending = new ArrayList<>();
    public Handler(Looper l) {}
    public boolean postDelayed(Runnable r,long ms) {
        if(ms!=1500)throw new AssertionError("compat timeout");
        pending.add(r);return true;
    }
    public void removeCallbacks(Runnable r){pending.remove(r);}
    public static void fire(){List<Runnable> q = new ArrayList<>(pending);pending.clear();for(Runnable r:q)r.run();}
}""",
    "android/view/Surface.java": """package android.view;
public class Surface { public boolean valid=true; public boolean broken;
    public boolean isValid(){if(broken)throw new IllegalStateException();return valid;} }""",
    "android/media/MediaCodec.java": """package android.media;
import android.os.Handler;
public class MediaCodec {
    public static final int BUFFER_FLAG_CODEC_CONFIG=2, BUFFER_FLAG_END_OF_STREAM=4;
    public static class BufferInfo { public int flags; }
    public interface OnFrameRenderedListener {void onFrameRendered(MediaCodec codec,long pts,long nanoTime);}
    public OnFrameRenderedListener callback; public boolean unsupported;
    public void setOnFrameRenderedListener(OnFrameRenderedListener cb, Handler h){
        if(unsupported)throw new IllegalStateException(); callback=cb;
    }
}""",
    "Test.java": """import com.carmore.carlife.FirstFrame;
import android.media.MediaCodec;
import android.view.Surface;
import android.os.*;
public class Test implements FirstFrame.Target {
    int calls;
    MediaCodec codec;
    Surface surface;
    boolean paused;
    public boolean carLifeCanPresent(MediaCodec c,Surface s) {
        return !paused && c==codec && s==surface;
    }
    public void carLifePresent(){calls++;}
    void init(boolean unsupported){
        codec=new MediaCodec();codec.unsupported=unsupported;surface=new Surface();
        FirstFrame.start(this,codec,surface);
    }
    void output(boolean render,int flags){
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo(); info.flags=flags;
        Object ticket=FirstFrame.before(codec, render, info);
        FirstFrame.after(ticket);
    }
    void check(int expected){if(calls!=expected)throw new AssertionError(calls+" != "+expected);}
    void race() throws Exception {
        for(int i=0;i<50;i++) {
            init(false);
            int previous=calls;
            Object ticket=FirstFrame.before(codec,true,new MediaCodec.BufferInfo());
            MediaCodec.OnFrameRenderedListener listener=codec.callback;
            Thread drain=new Thread(()->FirstFrame.after(ticket));
            Thread signal=new Thread(()->listener.onFrameRendered(codec,1,System.nanoTime()));
            drain.start();signal.start();drain.join();signal.join();
            check(previous+1);
            Handler.fire();check(previous+1);
        }
    }
    void run() throws Exception {
        init(false);
        MediaCodec.OnFrameRenderedListener first=codec.callback;
        first.onFrameRendered(codec,1,System.nanoTime());
        check(0);
        for(int i=0;i<20;i++){output(false,0);output(true,2);output(true,4);}
        Handler.fire();check(0);
        output(true,0); check(0);
        first.onFrameRendered(codec,1,System.nanoTime());check(1);
        first.onFrameRendered(codec,1,System.nanoTime());Handler.fire();check(1);
        init(false); output(true,0); long oldNs=System.nanoTime();
        FirstFrame.pause(); Handler.fire();check(1);
        output(true,0);codec.callback.onFrameRendered(codec,1,oldNs);check(1);
        MediaCodec old=codec; MediaCodec.OnFrameRenderedListener stale=old.callback;
        init(false);output(true,0);stale.onFrameRendered(old,1,System.nanoTime());check(1);
        surface.valid=false;
        codec.callback.onFrameRendered(codec,1,System.nanoTime());Handler.fire();check(1);
        init(false);output(true,0);surface=new Surface();
        codec.callback.onFrameRendered(codec,1,System.nanoTime());Handler.fire();check(1);
        init(false);output(true,0);paused=true;
        codec.callback.onFrameRendered(codec,1,System.nanoTime());Handler.fire();check(1);
        paused=false;init(false);output(true,0);FirstFrame.stop(this);Handler.fire();check(1);
        init(false);Object ticket=FirstFrame.before(codec,true,new MediaCodec.BufferInfo());
        FirstFrame.pause();FirstFrame.after(ticket);Handler.fire();check(1);
        init(true);for(int i=0;i<15;i++)output(true,0);check(1);
        output(true,0);check(2);Handler.fire();check(2);
        Build.VERSION.SDK_INT=22;init(false);
        if(codec.callback!=null) throw new AssertionError("legacy listener");
        output(true,0);Handler.fire();check(3);
        Build.VERSION.SDK_INT=24;init(false);output(true,0);
        Handler.fire();check(4);
        init(false);ticket=FirstFrame.before(codec,true,new MediaCodec.BufferInfo());
        codec.callback.onFrameRendered(codec,1,System.nanoTime());check(4);
        FirstFrame.after(ticket);check(5);
        init(false);
        old=codec; stale=old.callback;
        ticket=FirstFrame.before(codec,true,new MediaCodec.BufferInfo());
        init(false);FirstFrame.after(ticket);
        FirstFrame.after(FirstFrame.before(old,true,new MediaCodec.BufferInfo()));
        stale.onFrameRendered(old,1,System.nanoTime());Handler.fire();check(5);
        // Blacklisted decoder runs without a surface.
        FirstFrame.start(this,codec,null);output(true,0);Handler.fire();check(5);
        // releaseOutputBuffer threw, so no after() from that attempt.
        init(false);FirstFrame.before(codec,true,new MediaCodec.BufferInfo());
        codec.callback.onFrameRendered(codec,1,System.nanoTime());
        Handler.fire();check(5);
        output(true,0);check(5);
        codec.callback.onFrameRendered(codec,1,System.nanoTime());check(6);
        init(false);surface.broken=true;output(true,0);Handler.fire();check(6);
        surface.broken=false;output(true,0);
        surface.broken=true;codec.callback.onFrameRendered(codec,1,System.nanoTime());
        surface.broken=false;Handler.fire();check(6);
        output(true,0);Handler.fire();check(7);
        // A new first-input reset must not inherit completed state or old callbacks.
        FirstFrame.firstInput(this);
        output(true,0);check(7);
        codec.callback.onFrameRendered(codec,1,System.nanoTime());check(8);
        init(false);output(true,0);stale=codec.callback;
        FirstFrame.firstInput(this);output(true,0);
        stale.onFrameRendered(codec,1,System.nanoTime());check(8);
        codec.callback.onFrameRendered(codec,1,System.nanoTime());check(9);
        // 116 intentionally decodes without a surface on fully blacklisted devices.
        codec=new MediaCodec();surface=null;FirstFrame.start(this,codec,null);
        if(codec.callback!=null) throw new AssertionError("no-surface listener");
        for(int i=0;i<15;i++)output(true,0);
        Handler.fire();check(9);output(true,0);check(10);
        FirstFrame.pause();
        for(int i=0;i<16;i++)output(true,0);
        Handler.fire();check(10);
        race();
        System.out.println("FirstFrame lifecycle checks passed");
    }
    public static void main(String[] args) throws Exception {new Test().run();}
}""",
}
if __name__ == "__main__":
    src = Path(__file__).resolve().parents[1] / 'java/com/carmore/carlife/FirstFrame.java'
    with TemporaryDirectory() as tmp:
        root = Path(tmp)
        for path, code in STUBS.items():
            file = root / path
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(code, encoding='utf-8')
        run(['javac', '--release', '8', '-proc:none', '-d', tmp, str(src),
             *[str(root / p) for p in STUBS]],check=True)
        run(['java', '-cp', tmp, 'Test'],check=True)

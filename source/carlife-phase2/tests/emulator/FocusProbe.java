import android.os.Handler;
import android.os.Looper;
import android.content.SharedPreferences;
import android.media.AudioTrack;
import java.lang.reflect.*;
import com.baidu.carlifevehicle.BaseActivity;
public class FocusProbe {
    // No phone, microphone, speaker, file access or calls to the app's real preferences.
    static class TestScreen extends BaseActivity {
        @Override public Object getSystemService(String key){
            return "audio".equals(key) ? new TestManager() : null;
        }
    }
    static class TestManager extends android.media.AudioManager {
        @Override public void registerMediaButtonEventReceiver(android.content.ComponentName name){}
    }
    static class RecordingTrack extends AudioTrack {
        float last = 1f;
        int writes;
        RecordingTrack(){super(3,44100,12,2,32768,1);}
        @Override public int getState(){return STATE_INITIALIZED;}
        @Override public int getPlayState(){return PLAYSTATE_PLAYING;}
        @Override public int setVolume(float gain){last=gain; writes++; return SUCCESS;}
    }
    static int reduction;
    static boolean patched;
    static int step;
    static Handler handler;
    static RecordingTrack[] tracks;
    static Object[] owners = new Object[2], listeners = new Object[2];
    static void runStep() {
        try{
            if(step==5) {
                System.out.println("COMPLETE 10 onAudioFocusChange(-3) calls");
                System.exit(0);
            }
            reduction=step*25;
            for(int i=0;i<2;i++){
                listeners[i].getClass().getMethod("onAudioFocusChange",int.class).invoke(listeners[i],-3);
            }
            handler.postDelayed(FocusProbe::checkStep,550);
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
    static void checkStep() {
        try{
            for(int i=0;i<2;i++){
                float expected=(!patched && i==0)? 1f/3 : 1f-reduction/100f;
                String id=listeners[i].getClass().getName()+" reduction="+reduction+"% gain="+tracks[i].last+" writes="+tracks[i].writes+" expected="+expected;
                if(Math.abs(tracks[i].last-expected)>.0001f) throw new AssertionError(id);
                System.out.println("PASS "+id);
            }
            if (!patched) { step++; runStep(); return; }
            int[] prior={tracks[0].writes,tracks[1].writes};
            for (int i=0;i<2;i++){
                listeners[i].getClass().getMethod("onAudioFocusChange",int.class).invoke(listeners[i],1);
                if (tracks[i].writes!=prior[i]) throw new AssertionError("abrupt return "+i);
            }
            handler.postDelayed(() -> {
                for (int i=0;i<2;i++){
                    if (tracks[i].last!=1f || (step>0 && tracks[i].writes<=prior[i]))
                        throw new AssertionError("volume return "+i);
                }
                System.out.println("PASS both paired gains after "+reduction+"%");
                step++;
                runStep();
            },1150);
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
    public static void main(String[] args) {
        try{
            if(Looper.getMainLooper()==null) Looper.prepareMainLooper();
            handler=new Handler(Looper.getMainLooper());
            patched="patched".equals(args[0]);
            BaseActivity.class.getField("V0").set(null,new TestScreen());
            Class<?> prefs=Class.forName("iq1");
            Object settings=prefs.getMethod("r").invoke(null);
            SharedPreferences fixture=(SharedPreferences)Proxy.newProxyInstance(FocusProbe.class.getClassLoader(),new Class<?>[]{SharedPreferences.class},
                    (o,m,a)->{
                        if (m.getName().equals("getInt") && "MEDIA_TTS_SET".equals(a[0])) return reduction;
                        if(a!=null && a.length==2) return a[1];
                        if(m.getReturnType()==boolean.class)return false;
                        return null;
                    });
            prefs.getField("c").set(settings,fixture);
            tracks=new RecordingTrack[]{new RecordingTrack(), new RecordingTrack()};
            for(int i=0;i<2;i++){
                Class<?> target=Class.forName(i==0?"cd":"ed");
                owners[i]=target.getConstructor().newInstance();
                if(patched) Prompt122Probe.verify(owners[i]);
                target.getField("a").set(owners[i],tracks[i]);
                listeners[i]=target.getField(i==0?"y":"H").get(owners[i]);
            }
            handler.post(FocusProbe::runStep);
            Looper.loop();
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}

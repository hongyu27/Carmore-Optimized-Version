// API 24, real APK classes with in-memory preferences. Does not open USB or touch app data.
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.os.Looper;
import java.lang.reflect.*;
import java.util.*;

public final class UsbStop121Probe {
    static int count;
    static void check(boolean passed,String message) {
        if (!passed) throw new AssertionError(message);
        count++;
        System.out.println("PASS "+message);
    }

    public static final class View extends Activity implements InvocationHandler {
        final HashMap<String, Long> store = new HashMap<>();
        final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
                View.class.getClassLoader(),
                new Class<?>[]{ SharedPreferences.class, SharedPreferences.Editor.class },this);
        @Override public SharedPreferences getSharedPreferences(String name,int mode) {
            if (!"cm_usb_exit".equals(name) || mode!=0) throw new AssertionError("store");
            return prefs;
        }
        public Object invoke(Object instance,Method method,Object[] args) {
            switch (method.getName()) {
                case "getLong": return store.containsKey(args[0]) ? store.get(args[0]) : args[1];
                case "putLong": store.put((String)args[0],(Long)args[1]);return instance;
                case "edit": return instance;
                case "apply": return null;
                default: throw new AssertionError(method.getName());
            }
        }
    }

    public static void main(String[] args) {
        try {
            if (Looper.myLooper()==null) Looper.prepareMainLooper();
            View view=new View();
            Class<?> gate=Class.forName("com.carmore.carlife.UsbCycle");
            Class<?> exit=Class.forName("com.carmore.carlife.UsbExit");
            Class<?> ui=Class.forName("CarMoreProjectionRecovery");
            Class<?> startup=Class.forName("CarMoreAoaStartup");
            Class.forName("v00").getField("p").setInt(null,2);
            Method fresh=exit.getMethod("fresh",Activity.class);
            Method restore=ui.getMethod("cmRestoreAllowed");
            Method stop=gate.getMethod("stop",int.class);
            Method active=gate.getMethod("userStopped");
            Method choose=exit.getMethod("choose",Context.class);
            check((Boolean)restore.invoke(null),"clean startup allowed");
            stop.invoke(null,2);
            exit.getMethod("pause",Context.class,UsbDevice.class).invoke(null,view,null);
            check(view.store.get("paused")==1L,"stop stored before cleanup");
            view.store.put("until",0L);
            for (String name:new String[]{"paused","slot","until"}) {
                Field field=exit.getDeclaredField(name);
                field.setAccessible(true);
                if (field.getType()==boolean.class) field.setBoolean(null,false);
                else field.setLong(null,0);
            }
            gate.getMethod("user").invoke(null);
            fresh.invoke(null,view);
            check((Boolean)active.invoke(null) && !(Boolean)restore.invoke(null),"plain launch remains stopped");
            fresh.invoke(null,view);
            check(!(Boolean)restore.invoke(null),"settings and restored activity cannot clear stop");
            Method allow=startup.getDeclaredMethod("cmAllowUsbEvent",Context.class,UsbDevice.class);
            allow.setAccessible(true);
            check(!(Boolean)allow.invoke(null,view,null),"invalid broadcast rejected");
            choose.invoke(null,view);
            check((Boolean)restore.invoke(null) && view.store.get("paused")==0,"explicit retry releases stop");
            exit.getMethod("remember",Context.class,long.class).invoke(null,view,9000L);
            fresh.invoke(null,view);
            check((Boolean)restore.invoke(null),"late worker cannot override selection");
            System.out.println("COMPLETE "+count+" USB stop");
            System.exit(0);
        } catch(Throwable t) { t.printStackTrace();System.exit(1); }
    }
}

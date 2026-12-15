import android.os.Looper;
import android.view.GestureDetector;
import java.lang.reflect.Method;
import java.util.List;

/** Verify the actual page and singleton fields in a disposable app_process. */
public final class Health123Probe {
    private static int checks;
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
        checks++;
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) {
        try {
            if (Looper.getMainLooper()==null) Looper.prepareMainLooper();
            Class<?> cls = Class.forName("qb2");
            Class<?> screen = Class.forName("com.baidu.carlifevehicle.CarlifeActivity");
            Object old = screen.getConstructor().newInstance();
            Object live = screen.getConstructor().newInstance();
            Method detach = cls.getMethod("cmDetach",screen);
            detach.invoke(null,old);
            check(cls.getField("Q0").get(null)==null, "teardown does not create a touch manager");
            Object manager = cls.getMethod("c").invoke(null);
            Object listener = Class.forName("ob2").getConstructor(cls,int.class).newInstance(manager,1);
            Object legacy = Class.forName("sr0").getConstructor().newInstance();
            List<Object> list = (List<Object>)screen.getField("z1").get(live);
            list.add(listener);
            cls.getField("N0").set(manager,live);
            cls.getField("P0").set(manager,listener);
            cls.getField("cmLegacy").set(manager,legacy);
            cls.getField("M0").set(manager,new GestureDetector(new GestureDetector.SimpleOnGestureListener()));
            detach.invoke(null,old);
            check(cls.getField("N0").get(manager)==live && list.contains(listener),"stale teardown keeps new owner");
            check(cls.getField("cmLegacy").get(manager)==legacy,"stale teardown keeps detector");
            detach.invoke(null,live);
            check(!list.contains(listener),"listener unregistered from destroyed page");
            check(cls.getField("N0").get(manager)==null && cls.getField("P0").get(manager)==null,
                    "page and listener released");
            check(cls.getField("M0").get(manager)==null && cls.getField("cmLegacy").get(manager)==null,
                    "detector and gesture listener released");
            detach.invoke(null,live);
            check(cls.getField("Q0").get(null)==manager,"teardown idempotent, shared manager preserved");
            System.out.println("COMPLETE "+checks+" touch owner");
            System.exit(0);
        } catch(Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }
}

// Exercise the actual one-shot timer callback in an isolated app_process. No sockets,
// UI or transport are needed. Manual callback delivery makes the race deterministic.
import android.os.Looper;
import java.lang.reflect.*;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CountDownLatch;

public final class Deadline123Probe {
    private static int checks;
    private static Class<?> managerType;
    private static Object manager, client;
    private static Field active, connected, channels, timer;
    private static Constructor<?> callback;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS " + name);
        checks++;
    }

    private static TimerTask task() throws Exception {
        return (TimerTask) callback.newInstance(manager, 0);
    }

    private static boolean cancelled(Timer t) {
        try {
            t.schedule(new TimerTask(){ public void run() {} }, 60000L);
            return false;
        } catch (IllegalStateException cancelled) { return true; }
    }

    private static void invoke(String name, CountDownLatch token) throws Exception {
        Method m = managerType.getDeclaredMethod(name, CountDownLatch.class);
        m.setAccessible(true);
        m.invoke(manager, token);
    }

    private static boolean fire(int count, boolean ready, boolean reset) throws Exception {
        CountDownLatch token = new CountDownLatch(6);
        active.set(manager, token);
        connected.setBoolean(client, ready);
        channels.setInt(manager, count);
        Timer own = new Timer(true);
        try {
            timer.set(manager, own);
            task().run();
            return timer.get(manager) == null && cancelled(own)
                && active.get(manager) == (reset ? null : token)
                && channels.getInt(manager) == (reset ? 0 : count)
                && connected.getBoolean(client) == ready;
        } finally { own.cancel(); }
    }

    @SuppressWarnings("deprecation")
    private static void run() throws Exception {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        managerType = Class.forName("v00");
        manager = managerType.getMethod("a").invoke(null);
        client = Class.forName("r00").getMethod("a").invoke(null);
        connected = client.getClass().getField("i");
        active = managerType.getField("activeSocketAttempt");
        channels = managerType.getField("l");
        timer = managerType.getField("n");
        callback = Class.forName("u00").getConstructor(managerType, int.class);
        CountDownLatch first = new CountDownLatch(6), next = new CountDownLatch(6);
        Timer old = new Timer(true), current = new Timer(true);
        try {
            timer.set(manager, old);
            active.set(manager, first);
            TimerTask late = task();
            old.cancel();
            timer.set(manager, current);
            active.set(manager, next);
            channels.setInt(manager, 3);
            late.run();
            check(timer.get(manager) == current && !cancelled(current) && active.get(manager) == next
                    && channels.getInt(manager) == 3, "old timeout cannot close the next attempt");
            TimerTask wrongAttempt = task();
            active.set(manager, first);
            wrongAttempt.run();
            check(timer.get(manager) == current && active.get(manager) == first
                    && !cancelled(current), "matching timer alone cannot authorize reset");
            invoke("cmPublishAttempt", next);
            invoke("cmArmDeadline", first);
            check(cancelled(current) && timer.get(manager) == null && active.get(manager) == next,
                    "replaced timeout cancelled and late arm ignored");
            invoke("cmArmDeadline", next);
            Timer armed = (Timer) timer.get(manager);
            managerType.getMethod("h").invoke(manager);
            check(armed != null && cancelled(armed) && timer.get(manager) == null
                    && active.get(manager) == null, "disconnect clears pending timer");
        } finally { old.cancel(); current.cancel(); }
        check(fire(0,false,false), "zero channels still handled by original waiter");
        check(fire(6,false,false), "six channels preserved before ready notification");
        check(fire(5,true,false), "connected projection preserved during channel repair");
        boolean allReset = true;
        for (int count = 1; count <= 5; count++) allReset &= fire(count, false, true);
        check(allReset, "current incomplete attempt takes the original reset path for 1 to 5 channels");
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("COMPLETE " + checks + " allocation timer");
            System.exit(0);
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
    }
}

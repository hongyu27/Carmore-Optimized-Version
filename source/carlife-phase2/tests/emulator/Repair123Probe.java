// Test the installed DEX in its own app_process. No USB device or network access.
import android.os.Looper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CountDownLatch;

public final class Repair123Probe {
    private static int passed;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        ++passed;
        System.out.println("PASS " + label);
    }

    // Simulate another channel getting installed during a slow close, deterministically.
    private static final class Wire extends Socket {
        final Object manager, queueLock;
        final Field current;
        Object replacement;
        boolean closed;

        Wire(Object manager, Object queueLock, Field current) {
            this.manager = manager;
            this.queueLock = queueLock;
            this.current = current;
        }

        @Override public void close() {
            if (Thread.holdsLock(manager) || Thread.holdsLock(queueLock))
                throw new AssertionError("socket closed inside a monitor");
            closed = true;
            if (replacement != null) {
                try { current.set(manager, replacement); }
                catch (IllegalAccessException e) { throw new AssertionError(e); }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void run(Timer first, Timer second) throws Exception {
        Class<?> mgr = Class.forName("v00"), session = Class.forName("r00");
        Class<?> touch = Class.forName("qb2"), channel = Class.forName("wk2");
        Object host = mgr.getMethod("a").invoke(null), state = session.getMethod("a").invoke(null);
        Object sink = touch.getMethod("c").invoke(null), lock = touch.getField("c").get(sink);
        Field current = mgr.getField("k"), mode = mgr.getField("p"), connected = session.getField("i");
        Field owner = touch.getField("cmSocket"), timer = touch.getField("Y"), stamp = touch.getField("C0");
        Field generation = mgr.getField("activeSocketAttempt");
        CountDownLatch active = new CountDownLatch(0), prev = new CountDownLatch(0);
        generation.set(host, active);
        connected.setBoolean(state, true);
        mode.setInt(null, 2);
        Wire slow = new Wire(host, lock, current), live = new Wire(host, lock, current);
        Object past = channel.getConstructor(String.class, Socket.class).newInstance("Touch", null);
        Object usb = channel.getConstructor(String.class, Socket.class).newInstance("Touch", slow);
        Object wifi = channel.getConstructor(String.class, Socket.class).newInstance("Touch", live);
        Object video = channel.getConstructor(String.class, Socket.class).newInstance("Video", null);
        mgr.getField("g").set(host, video);
        timer.set(sink, first);
        Class<?> task = Class.forName("zb1");
        TimerTask old = (TimerTask)task.getConstructor(Object.class, int.class).newInstance(sink, 1);
        current.set(host, usb);
        owner.set(sink, past);
        touch.getField("Z").setBoolean(sink, true);
        long expired = System.nanoTime() - 2_000_000_000L;
        stamp.setLong(sink, expired);
        old.run();
        check(current.get(host) == usb && !slow.closed, "old channel timeout leaves replacement intact");
        owner.set(sink, usb);
        timer.set(sink, second);
        old.run();
        check(current.get(host) == usb && !slow.closed, "late cancelled timer cannot claim a new write");
        TimerTask watchdog = (TimerTask)task.getConstructor(Object.class, int.class).newInstance(sink, 1);
        stamp.setLong(sink, System.nanoTime());
        watchdog.run();
        check(current.get(host) == usb && !slow.closed, "fresh write survives");
        Method take = mgr.getDeclaredMethod("cmTakeBlockedTouch", touch, Timer.class, long.class);
        take.setAccessible(true);
        check(take.invoke(host, sink, second, expired) == null && current.get(host) == usb,
                "write completed and restarted before timeout claim");
        slow.replacement = wifi;
        stamp.setLong(sink, expired);
        watchdog.run();
        check(slow.closed && current.get(host) == wifi && !live.closed,
                "active USB timeout closes only its captured channel outside both locks");
        Method repair = mgr.getMethod("beginWifiTouchRepair", channel, CountDownLatch.class);
        check(repair.invoke(host, wifi, active) == null && !live.closed && current.get(host) == wifi,
                "USB cannot enter Wi-Fi repair");
        mode.setInt(null, 5);
        check(repair.invoke(host, past, active) == null && repair.invoke(host, wifi, prev) == null &&
                !live.closed && current.get(host) == wifi, "stale socket and stale attempt are rejected");
        check(repair.invoke(host, wifi, active) == active && current.get(host) == null &&
                live.closed && mgr.getField("g").get(host) == video, "active Wi-Fi repair keeps video");
        boolean missing = repair.invoke(host, null, active) == active &&
                repair.invoke(host, wifi, active) == active && repair.invoke(host, null, prev) == null;
        connected.setBoolean(state, false);
        check(missing && repair.invoke(host, null, active) == null,
                "missing channel recovers only in the same connected session");
        Method drop = touch.getDeclaredMethod("cmDropStaleTouches", mgr, CountDownLatch.class);
        drop.setAccessible(true);
        ArrayDeque<Object> queue = (ArrayDeque<Object>)touch.getField("d").get(sink);
        current.set(host, past);
        owner.set(sink, wifi);
        queue.addLast(wifi);
        drop.invoke(sink, host, active);
        boolean staleDropped = queue.isEmpty();
        owner.set(sink, past);
        queue.addLast(past);
        drop.invoke(sink, host, active);
        owner.set(sink, wifi);
        drop.invoke(sink, host, prev);
        check(staleDropped && queue.size() == 1 && queue.peek() == past,
                "first new down survives repair and old completion");
    }

    public static void main(String[] args) {
        try {
            if (Looper.myLooper() == null) Looper.prepareMainLooper();
            Timer first = new Timer(true), second = new Timer(true);
            try { run(first, second); }
            finally { first.cancel(); second.cancel(); }
            System.out.println("COMPLETE " + passed + " touch recovery");
            System.exit(0);
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
    }
}

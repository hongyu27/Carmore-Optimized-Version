package android.os;

import java.util.LinkedHashMap;
import java.util.Map;

/** Deterministic virtual main queue, for the host-side test only. */
public final class Handler {
    static long now;
    private static final Map<Runnable, Long> queue = new LinkedHashMap<>();
    public static boolean accepting = true;
    public Handler(Looper looper) {}
    public boolean postDelayed(Runnable task, long ms) {
        if (accepting) queue.put(task, now + ms);
        return accepting;
    }
    public void removeCallbacks(Runnable task) { queue.remove(task); }
    public static Runnable first() { return queue.keySet().iterator().next(); }
    public static int size() { return queue.size(); }
    public static void advance(long ms) {
        long end = now + ms;
        for (;;) {
            Runnable next = null;
            long at = end;
            for (Map.Entry<Runnable, Long> entry : queue.entrySet()) {
                if (entry.getValue() <= at) {
                    next = entry.getKey();
                    at = entry.getValue();
                }
            }
            if (next == null) break;
            now = at;
            queue.remove(next);
            next.run();
        }
        now = end;
    }
}

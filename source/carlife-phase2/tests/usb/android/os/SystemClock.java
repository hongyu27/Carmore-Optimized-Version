package android.os;
public class SystemClock {
    public static long now;
    public static long elapsedRealtime() { return now; }
    public static long uptimeMillis() { return now; }
    public static void sleep(long ms) { now += ms; }
}

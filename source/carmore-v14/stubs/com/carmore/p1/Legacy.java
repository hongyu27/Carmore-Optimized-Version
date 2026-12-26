package com.carmore.p1;

/** Compile-only signature of the release-124 bridge in bridge/Legacy.smali. */
public final class Legacy {
    public static native long request142();
    public static native boolean approve142(long id, Object listener);
    public static native android.app.Activity host();
    public static native void home();
    public static native boolean prepare();
    public static native boolean idle();
    public static native boolean hotspotBusy();
    public static native boolean dial(String ip);
    public static native boolean paused();
    public static native long offer(String ip);
    public static native boolean confirm(long id);
    public static native int resumeApproved();
    public static native boolean ready(java.util.concurrent.CountDownLatch id);
    public static native void restore(boolean dialing);
    public static native void log(String text);
    public static native void readLogs(Runnable work);
}

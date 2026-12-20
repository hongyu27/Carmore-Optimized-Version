package com.carmore.carlife;

/**
 * Process-local CarLife recovery policy. Times are elapsedRealtime, never wall clock.
 * The USB device path is only an in-memory comparison key. Never report or persist it.
 */
public final class UsbCycle {
    private static final int USB = 2;
    private static final long SHORT_LINK_MS = 8000;
    private static String accessory;
    private static long openedAt = -1;
    private static boolean received;
    private static long retryAt;
    private static int shortLinks;
    private static int manualMode;
    private static boolean unplugged;
    private static boolean autoRearmed;
    private static long ignoreAttachUntil;
    private static long nextClick;

    private UsbCycle() {}

    public static synchronized boolean held() {
        return manualMode != 0 || exhausted();
    }

    public static synchronized boolean userStopped() {
        return manualMode == USB;
    }

    public static synchronized boolean manualStop() {
        return manualMode != 0;
    }

    public static synchronized boolean exhausted() {
        return shortLinks >= 3;
    }

    public static synchronized boolean canScan(long now) {
        return !held() && now >= retryAt;
    }

    // A user selection or a confirmed manual Wi-Fi handshake clears the stop.
    public static synchronized void user() {
        manualMode = 0;
        unplugged = false;
        autoRearmed = false;
        ignoreAttachUntil = 0;
        clearFailures();
    }

    public static synchronized boolean retryClick(long now) {
        if (now < nextClick) return false;
        nextClick = now + 1500;
        return true;
    }

    // Reconfiguration can generate a DETACH / ATTACH pair with a new USB path.
    // Never start a second automatic reset just because the path changed.
    public static synchronized boolean allowAutoRearm() {
        if (autoRearmed || held() || unplugged) return false;
        autoRearmed = true;
        return true;
    }

    public static synchronized void reconfiguring(long now) {
        if (manualMode == USB && !unplugged) ignoreAttachUntil = now + 4000;
    }

    public static synchronized void cancelReconfiguration() {
        ignoreAttachUntil = 0;
    }

    public static synchronized long manualUntil() {
        return manualMode == USB ? ignoreAttachUntil : 0;
    }

    public static synchronized void restoreExit(long until) {
        stop(USB);
        unplugged = true;
        ignoreAttachUntil = until;
    }

    private static void clearFailures() {
        retryAt = 0;
        shortLinks = 0;
    }

    public static synchronized void stop(int mode) {
        clearFailures();
        manualMode = mode;
        unplugged = false;
    }

    public static synchronized void opened(String key, long now) {
        if (!key.equals(accessory)) clearFailures();
        accessory = key;
        openedAt = now;
        received = false;
        unplugged = false;
    }

    public static synchronized void receivedPacket() {
        if (openedAt >= 0) {
            received = true;
            autoRearmed = false;
            UsbEnumeration.reset();
        }
    }

    public static synchronized boolean detached(String key) {
        // Ignore other peripherals and the normal -> accessory re-enumeration.
        if (accessory == null || !accessory.equals(key)) return false;
        accessory = null;
        openedAt = -1;
        unplugged = true;
        clearFailures();
        return true;
    }

    // Only called for an eligible, non-ignored, currently enumerated phone.
    public static synchronized boolean attach(String key, java.util.Map<String, ?> devices, long now) {
        if (!devices.containsKey(key)) return false;
        // Device paths can change again after the short reconfiguration guard.
        // Even an attach racing the first receiver check cannot grant consent.
        if (manualMode != 0) return false;
        if (manualMode == 0 && accessory != null && !devices.containsKey(accessory)) {
            clearFailures();
        }
        return false;
    }

    public static synchronized long loss(int mode, long now, long original) {
        if (mode != USB) return original;
        long age = now - openedAt;
        // Even a 15 second connection can be just six local sockets with no phone reply.
        boolean rapid = openedAt >= 0 && age >= 0 && (age < SHORT_LINK_MS || !received);
        openedAt = -1;
        if (manualMode != 0 || exhausted()) return 0;
        if (!rapid) {
            clearFailures();
            return 0;
        }
        shortLinks++;
        long delay = shortLinks == 1 ? 750L : shortLinks == 2 ? 2000L : 0L;
        retryAt = now + delay;
        return delay;
    }
}

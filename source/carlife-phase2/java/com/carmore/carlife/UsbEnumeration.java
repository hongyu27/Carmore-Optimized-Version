package com.carmore.carlife;

import android.hardware.usb.UsbDevice;
import android.os.SystemClock;

/**
 * One normal-to-accessory wait, owned by the original USB scanning thread.
 * Observe the existing snapshots only. Never select, open, or configure a device.
 * Device paths are ephemeral, never logged or saved.
 */
public final class UsbEnumeration {
    private static final long STABLE_MS = 1500;
    // The original poll interval is 300 ms. Do not count a sleep as steady samples.
    private static final long MAX_GAP_MS = 900;
    private static long generation;
    private static boolean used;
    private final long owner;
    private final String source;
    private final int vendor, product;
    private boolean initial = true;
    private boolean ambiguous, present;
    private String candidate, previous;
    private long firstAt, lastAt;

    public UsbEnumeration(UsbDevice device) {
        source = device.getDeviceName();
        vendor = device.getVendorId();
        product = device.getProductId();
        synchronized (UsbEnumeration.class) {
            owner = generation;
        }
    }

    // Only for a confirmed handshake, explicit request or confirmed new cable.
    public static synchronized void reset() {
        generation++;
        used = false;
    }

    public void begin() {
        candidate = null;
        present = false;
    }

    public void observe(UsbDevice device, int priority, boolean ignored) {
        if (ambiguous) return;
        String path = device.getDeviceName();
        if (source == null || path == null || path.isEmpty()) {
            ambiguous = true;
        } else if (source.equals(path)) {
            present = true;
        } else if (priority > 0 && !ignored) {
            // A pre-existing phone could share the same vendor/product pair.
            // Leave the original 12-second path intact if in doubt.
            if (initial || candidate != null || priority != 2 ||
                    device.getVendorId() != vendor || device.getProductId() != product) {
                ambiguous = true;
            } else {
                candidate = path;
            }
        }
    }

    /** Called only after the entire list has been checked for a real accessory. */
    public boolean wake() {
        initial = false;
        if (present && candidate != null) ambiguous = true;
        if (ambiguous || present || candidate == null) {
            previous = null;
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (!candidate.equals(previous) || now < lastAt || now - lastAt > MAX_GAP_MS) {
            previous = candidate;
            firstAt = now;
        }
        lastAt = now;
        if (now - firstAt < STABLE_MS) return false;
        synchronized (UsbEnumeration.class) {
            if (generation != owner || used) return false;
            used = true;
            return true;
        }
    }
}

package com.carmore.carlife;

import android.app.Activity;
import android.content.Context;
import android.hardware.usb.UsbDevice;

/**
 * One user stop covers both CarLife transports. The stored value describes
 * the selected screen, never a device. USB attach/detach is not a user click.
 */
public final class UsbExit {
    private static final String STORE = "cm_usb_exit";
    // USB=1 reads the previous version's manual stop without an upgrade job.
    private static final int NONE = 0, USB = 1, WIRED_SELECTED = 2, WIFI = 5;
    private static int mode;
    private static boolean loaded;
    private UsbExit() {}

    private static void save(Context context, int stop) {
        mode = stop;
        loaded = true;
        if (context == null) return;
        try {
            context.getSharedPreferences(STORE, 0).edit()
                    .putLong("paused", stop == NONE && WirelessExit.managed() ? WIRED_SELECTED : stop)
                    .remove("slot").remove("until").apply();
        } catch (RuntimeException unavailable) { /* retain the in-process stop */ }
    }

    // Receivers, service and Activity may start in any order. Read both stop
    // flags before the first passive scan. A page redraw never resets a grant.
    public static synchronized void restore(Context context) {
        if (loaded || context == null) return;
        WirelessExit.restore(context);
        try {
            long saved = context.getSharedPreferences(STORE, 0).getLong("paused", -1);
            if (saved == USB) mode = USB;
            else if (saved == WIFI || (saved != WIRED_SELECTED && WirelessExit.held())) mode = WIFI;
            else mode = NONE;
            loaded = true;
        } catch (RuntimeException unavailable) {
            mode = USB;
        }
        if (mode != NONE && !WirelessExit.managed()) WirelessExit.stopAfterUsb(context);
        if (mode == USB) UsbCycle.restoreExit(0);
        else if (mode == WIFI) UsbCycle.stop(WIFI);
    }

    public static synchronized void pause(Context context, UsbDevice device) {
        UsbCycle.stop(2);
        save(context, USB);
        WirelessExit.stopAfterUsb(context);
    }

    public static synchronized void pauseWireless(Context context) {
        save(context, WIFI);
        UsbCycle.stop(WIFI);
    }

    // Existing cleanup and detach hooks retain their signatures. A later
    // re-enumeration cannot change consent or the stored transport.
    public static void remember(Context context, long deadline) {}
    public static void removed(Context context, UsbDevice device) { restore(context); }
    public static void fresh(Activity view) { restore(view); }

    public static synchronized boolean blocked() { return mode != NONE; }
    public static synchronized boolean selectedWireless() { return mode == WIFI; }

    public static synchronized int attach(Context context, UsbDevice device, int priority) {
        restore(context);
        return blocked() ? 0 : 1;
    }

    // Called only by the wired button or the explicit wired retry path.
    public static synchronized void choose(Context context) {
        WirelessExit.switchAway();
        save(context, NONE);
        UsbCycle.user();
        UsbEnumeration.reset();
    }

    // Selecting the waiting page must not also authorize a USB scan. Keep
    // the persistent stop until the selected phone returns video dimensions.
    public static synchronized void chooseWireless(Context context) {
        if (WirelessExit.managed()) {
            if (mode != WIFI) save(context, WIFI);
            if (WirelessExit.held()) {
                UsbCycle.stop(WIFI);
                return;
            }
        }
        UsbCycle.user();
        UsbEnumeration.reset();
    }

    public static synchronized void wirelessReady(Context context) {
        if (mode == WIFI && !WirelessExit.managed()) {
            save(context, NONE);
            UsbCycle.user();
        }
    }
}

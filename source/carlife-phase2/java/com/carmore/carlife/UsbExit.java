package com.carmore.carlife;

import android.app.Activity;
import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.SystemClock;

/**
 * A USB user stop outlives RETURN_HOME and a rebuilt settings page. The short
 * quiet interval covers re-enumeration only. Expiry never resumes a connection.
 * The Android slot number is per attachment, not a serial number. Never store
 * the USB path or log the slot, device identity or permission details.
 */
public final class UsbExit {
    private static final String STORE = "cm_usb_exit";
    private static final long QUIET_MS = 4000;
    private static final long NONE = -1;
    private static long slot = NONE, until;
    private static boolean paused;
    private UsbExit() {}

    private static void save(Context context) {
        if (context == null) return;
        try {
            context.getSharedPreferences(STORE,0).edit()
                    .putLong("paused",paused ? 1 : 0).putLong("slot",slot)
                    .putLong("until",until).apply();
        } catch (RuntimeException ignored) { /* Keep process-local stop. */ }
    }

    // May run in either broadcast receiver before the activity exists.
    private static boolean restore(Context context) {
        if (context != null) {
            try {
                if (context.getSharedPreferences(STORE,0).getLong("paused",0)==1) {
                    until = context.getSharedPreferences(STORE,0).getLong("until",0);
                    slot = context.getSharedPreferences(STORE,0).getLong("slot",NONE);
                    paused = true;
                }
            } catch (RuntimeException ignored) { /* memory fallback */ }
        }
        if (paused && !UsbCycle.userStopped()) UsbCycle.restoreExit(until);
        return paused;
    }

    // Called after stop(USB) and before any teardown is queued, even if SET_CONFIGURATION fails.
    public static synchronized void pause(Context context, UsbDevice device) {
        paused = true;
        until = SystemClock.elapsedRealtime()+QUIET_MS;
        slot = device == null ? NONE : device.getDeviceId();
        save(context);
    }

    private static UsbManager bus(Context context) {
        return (UsbManager)context.getSystemService(Context.USB_SERVICE);
    }

    // Cleanup worker, after the phone has had time to return to normal USB.
    // A late completion can update the short guard but cannot recreate a stop.
    public static synchronized void remember(Context context, long deadline) {
        if (!paused || !UsbCycle.userStopped() || deadline<=0 ||
                deadline!=UsbCycle.manualUntil()) return;
        until = deadline;
        try {
            java.util.Map<String,UsbDevice> list=bus(context).getDeviceList();
            if (list.size()==1) {
                UsbDevice device=list.values().iterator().next();
                if (device.getVendorId()!=0x05ac) slot=device.getDeviceId();
            }
        } catch (RuntimeException ignored) { /* attach and detach still checked */ }
        save(context);
    }

    // A page launch, saved state and entering Help are all passive operations.
    public static synchronized void fresh(Activity view) {
        restore(view);
    }

    public static synchronized void choose(Context context) {
        paused = false;
        until = 0;
        slot = NONE;
        save(context);
        UsbCycle.user();
        UsbEnumeration.reset();
    }

    private static boolean quiet() {
        long left = until-SystemClock.elapsedRealtime();
        return left>0 && left<=QUIET_MS;
    }

    public static synchronized void removed(Context context, UsbDevice device) {
        if (!restore(context) || device==null || device.getDeviceId()!=slot || quiet()) return;
        try {
            if (bus(context).getDeviceList().containsKey(device.getDeviceName())) return;
            slot = NONE; // allow reuse of the same slot after an observed physical removal
            save(context);
        } catch (RuntimeException ignored) { /* Never infer a removal from an error. */ }
    }

    // Called only by Android USB attach events, after existing priority and ignore filters.
    // 0 = keep stopped, 1 = original path, 2 = new attachment after a user stop.
    public static synchronized int attach(Context context, UsbDevice device, int priority) {
        if (!restore(context)) return 1;
        if (priority<2 || device==null || device.getVendorId()==0x05ac) return 0;
        try {
            java.util.Map<String,UsbDevice> devices=bus(context).getDeviceList();
            UsbDevice now=devices.get(device.getDeviceName());
            if (now==null || now.getDeviceId()!=device.getDeviceId() ||
                    now.getVendorId()!=device.getVendorId() ||
                    now.getProductId()!=device.getProductId()) return 0;
            if (slot==now.getDeviceId()) return 0;
            for (UsbDevice d:devices.values()) if (d.getDeviceId()==slot) return 0;
            if (quiet()) {
                slot=now.getDeviceId();
                save(context);
                return 0;
            }
        } catch (RuntimeException unavailable) { return 0; }
        choose(context);
        return 2;
    }
}

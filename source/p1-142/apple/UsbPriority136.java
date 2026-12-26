package com.carmore.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.net.VpnService;
import android.os.Handler;
import android.os.SystemClock;

/** One foreground wireless attempt, accessed only on the host's main handler.
 * Broadcasts are hints. No device, grant or identity is accepted from the intent. */
public final class UsbPriority136 implements Runnable {
    private static final long STABLE = 220, IDLE = 2500;
    private final Handler handler;
    private final EngineHostActivity host;
    private boolean stopped, usbAsked, vpnAsked;
    private long first, due;
    private int burst;
    private String node, report;
    private PendingIntent result;

    public UsbPriority136(Activity host, Handler handler) {
        this.host = (EngineHostActivity) host;
        this.handler = handler;
    }

    private void record(String event) {
        if (!event.equals(report)) {
            report = event;
            host.p136Log("usb priority136 " + event);
        }
    }

    private void schedule(long delay) {
        if (stopped) return;
        long at = SystemClock.uptimeMillis() + delay;
        if (due != 0 && due <= at) return;
        if (due != 0) handler.removeCallbacks(this);
        due = handler.postAtTime(this, at) ? at : 0;
    }

    public void hint() {
        if (stopped) return;
        burst = 3;
        schedule(40);
    }

    public void stop() {
        stopped = true;
        handler.removeCallbacks(this);
        due = 0;
        clear();
    }

    private void clear() {
        node = null;
        usbAsked = vpnAsked = false;
        if (result != null) {
            try { result.cancel(); } catch (RuntimeException ignored) {}
            result = null;
        }
    }

    @Override public void run() {
        if (stopped) return;
        due = 0;
        host.p136Tick(this);
        if (burst > 0) {
            --burst;
            schedule(burst == 2 ? 240 : burst == 1 ? 480 : 900);
        } else schedule(IDLE);
    }

    private static boolean iphone(UsbDevice d) {
        int pid = d.getProductId();
        if (pid == 0x12a8) return true;
        if ((pid & 0xff00) != 0x1200) return false;
        String product = d.getProductName();
        if (product != null && "iPhone".equalsIgnoreCase(product.trim())) return true;
        for (int i=0; i<d.getInterfaceCount(); ++i) {
            UsbInterface usb = d.getInterface(i);
            if (usb.getInterfaceClass()==255 && usb.getInterfaceSubclass()==254
                    && usb.getInterfaceProtocol()==2) return true;
        }
        return false;
    }

    private static String identity(UsbDevice d) {
        String path = d.getDeviceName();
        int id = d.getDeviceId();
        if (path == null || path.isEmpty() || id < 0) return null;
        return id + "/" + d.getProductId() + "/" + path;
    }

    private UsbDevice read(UsbManager manager) {
        UsbDevice single = null;
        for (UsbDevice d : manager.getDeviceList().values()) {
            if (d.getVendorId() != 0x05ac) continue;
            if (single != null) {
                record("multiple_apple");
                return null;
            }
            single = d;
        }
        if (single == null) {
            if (node != null) record("removed");
            else if (report == null) record("watch");
            return null;
        }
        if (!iphone(single) || identity(single) == null) {
            record("not_iphone");
            return null;
        }
        return single;
    }

    /** Read-only sampling. No openDevice, permission request or media call. */
    public boolean sample() {
        if (stopped) return false;
        try {
            UsbDevice d = read((UsbManager)host.getSystemService(Context.USB_SERVICE));
            if (d == null) {
                clear();
                return false;
            }
            String id = identity(d);
            long now = SystemClock.uptimeMillis();
            if (!id.equals(node)) {
                clear();
                node = id;
                first = now;
                record("candidate");
            }
            long left = first + STABLE - now;
            if (left <= 0) return true;
            schedule(left);
        } catch (RuntimeException unavailable) {
            first = SystemClock.uptimeMillis();
            record("list_unavailable");
        }
        return false;
    }

    /** Host must still own the foreground wireless session. On denial or
     * cancellation, leave it active. Only trust current Android grants. */
    public boolean ready() {
        if (stopped || node == null || SystemClock.uptimeMillis()-first < STABLE) return false;
        try {
            UsbManager manager = (UsbManager)host.getSystemService(Context.USB_SERVICE);
            UsbDevice d = read(manager);
            if (d == null || !node.equals(identity(d))) {
                clear();
                hint();
                return false;
            }
            if (!manager.hasPermission(d)) {
                if (!usbAsked) {
                    usbAsked = true;
                    Intent i = new Intent(host.getPackageName()+".USB_PRIORITY136")
                        .setPackage(host.getPackageName());
                    result = PendingIntent.getBroadcast(host, 136, i, PendingIntent.FLAG_IMMUTABLE
                        | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_CANCEL_CURRENT);
                    record("usb_request");
                    manager.requestPermission(d, result);
                }
                return false;
            }
            Intent consent = VpnService.prepare(host);
            if (consent != null) {
                if (!vpnAsked) {
                    vpnAsked = true;
                    record("vpn_request");
                    // Keep separate from the cold-start request (42), whose
                    // cancellation intentionally fails a wired-only startup.
                    host.startActivityForResult(consent, 136);
                }
                return false;
            }
            UsbDevice last = read(manager);
            if (last != null && node.equals(identity(last)) && manager.hasPermission(last)) return true;
            record("changed");
            clear();
            hint();
        } catch (RuntimeException unavailable) {
            first = SystemClock.uptimeMillis();
            record("permission_unavailable");
        }
        return false;
    }
}

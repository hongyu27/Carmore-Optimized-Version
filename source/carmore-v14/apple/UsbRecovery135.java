package com.carmore.app;

/**
 * Wired-only bookkeeping for a single foreground host. Main thread only.
 * node is an immutable UsbNode snapshot (path, transient id and product).
 * None of its fields are logged or persisted. No USB or radio operations here.
 */
public final class UsbRecovery135 {
    private Object node;
    private boolean missing, picture;
    private int earlyLosses;

    // A normal mode change also replaces the node. Observe it during STARTING,
    // but never treat that as a new physical connection or replenish a budget.
    public void bind(Object current) {
        if (current != null) node = current;
        missing = false;
    }

    // Called only in wired link-loss handling, never on a mode-switch callback.
    public void absent() { missing = true; }

    public static boolean confirmedEmpty(android.content.Context context) {
        try {
            android.hardware.usb.UsbManager manager =
                (android.hardware.usb.UsbManager) context.getSystemService("usb");
            if (manager == null) return false;
            for (android.hardware.usb.UsbDevice d : manager.getDeviceList().values())
                if (d == null || d.getVendorId() == 0x05ac) return false;
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }

    // Only called after the unmodified 134 policy matched an exact transient
    // error. Never return a substring of the message, device, IP or path.
    public static String category(String kind, String text) {
        if ("io".equals(kind)) return "usb retry135 fault=pairing_io";
        if (text == null || text.length() > 320) return "usb retry135 fault=other";
        String t = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (t.contains("eaddrnotavail") || t.endsWith("cannot assign requested address") || t.endsWith("无法分配请求的地址"))
            return "usb retry135 fault=address_unavailable";
        if (t.contains("eaddrinuse") || t.endsWith("address already in use") || t.endsWith("地址已在使用"))
            return "usb retry135 fault=address_in_use";
        if (t.contains("enetdown") || t.endsWith("network is down") || t.endsWith("网络已关闭"))
            return "usb retry135 fault=network_down";
        if (t.contains("enetunreach") || t.endsWith("network is unreachable") || t.endsWith("网络不可达"))
            return "usb retry135 fault=network_unreachable";
        return "usb retry135 fault=other";
    }

    public void starting() { picture = false; }
    public boolean displayed() { return picture; }

    // A duplicate intent, no device, or an ambiguous enumeration is insufficient.
    public boolean arrival(Object current) {
        if (current == null || (!missing && (node == null || node.equals(current)))) return false;
        bind(current);
        stable();
        return true;
    }

    public int frame() {
        picture = true;
        return 0; // The current consecutive no-picture failure streak ended.
    }

    public void stable() {
        picture = false;
        earlyLosses = 0;
    }

    // 0 default bounded automatic backoff, 1 user request, 2 no-picture cap,
    // 3 guard against endless cycles of briefly rendered then dropped sessions.
    public int action(String reason, int attempts) {
        if ("manual_retry".equals(reason)) return 1;
        if (attempts >= 3) return 2;
        if (picture) {
            picture = false;
            if (earlyLosses < 4) ++earlyLosses;
        }
        return earlyLosses > 3 ? 3 : 0;
    }
}

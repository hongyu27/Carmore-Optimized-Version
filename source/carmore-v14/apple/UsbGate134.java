package com.carmore.app;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.VpnService;
import java.util.Locale;

/** Short-lived, activity-local snapshot of an already authorized USB attachment.
 * Does not open the device, request permission or store a persistent identifier. */
public final class UsbGate134 {
    private final int id, product;
    private final String path;

    private UsbGate134(UsbDevice phone) {
        path = phone.getDeviceName();
        id = phone.getDeviceId();
        product = phone.getProductId();
    }

    public static UsbGate134 capture(Context context) {
        try {
            UsbManager manager = (UsbManager)context.getSystemService(Context.USB_SERVICE);
            UsbDevice phone = null;
            for (UsbDevice candidate : manager.getDeviceList().values()) {
                if (candidate.getVendorId() != 0x05ac) continue;
                if (phone != null) return null;
                phone = candidate;
            }
            if (phone == null || !manager.hasPermission(phone)) return null;
            UsbGate134 snapshot = new UsbGate134(phone);
            return snapshot.path == null || snapshot.path.isEmpty() || snapshot.id < 0 ? null : snapshot;
        } catch (RuntimeException unavailable) { return null; }
    }

    public boolean matches(Context context) {
        UsbGate134 now = capture(context);
        return now != null && now.id == id && now.product == product && path.equals(now.path);
    }

    public boolean ready(Context context) {
        if (!matches(context)) return false;
        try { return VpnService.prepare(context) == null; }
        catch (RuntimeException unavailable) { return false; }
    }

    // 0 delegates to the previous policy. -1 terminates with the original UI.
    // Only a positive identification of a transient error can schedule a retry.
    public static int decision(String phase, String kind, String message, boolean excluded, int previousAttempts) {
        boolean pairing = "pairing".equals(phase) && "io".equals(kind);
        boolean attach = "attaching_network".equals(phase) && "transport".equals(kind);
        if (!pairing && !attach) return 0;
        if (excluded || previousAttempts != 0 || message == null || message.length() > 320) return -1;
        if (pairing) {
            return "USBMUX reader failed".equals(message)
                || "USBMUX TCP connection was reset by the peer".equals(message)
                || "USBMUX TCP stream ended inside a Lockdown plist frame".equals(message)
                || "USBMUX TCP connection is not open".equals(message) ? 1 : -1;
        }
        // Accept only exact socket errors with known Android wrappers. Mixed
        // messages (including any permission prompt) stay on manual recovery.
        String text = message.trim().toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"bind failed: ","bind failed:","connect failed: ",
                "listen failed: ","bind: ","socket failed: "}) {
            if (text.startsWith(prefix)) { text = text.substring(prefix.length()).trim(); break; }
        }
        String[] codes = {"eaddrnotavail","eaddrinuse","enetdown","enetunreach"};
        String[] reason = {"cannot assign requested address","address already in use",
                "network is down","network is unreachable"};
        String[] localized = {"无法分配请求的地址","地址已在使用","网络已关闭","网络不可达"};
        for (int i=0; i<codes.length; i++) {
            if (text.equals(codes[i]) || text.equals(reason[i]) || text.equals(localized[i])
                    || text.equals(codes[i]+" ("+reason[i]+")")
                    || text.equals(codes[i]+" ("+localized[i]+")")) return 1;
        }
        return -1;
    }
}

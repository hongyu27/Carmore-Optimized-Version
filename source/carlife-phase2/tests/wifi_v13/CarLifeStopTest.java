package com.carmore.carlife;

import android.app.Activity;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collections;

/** No phone or real network. Drive the production state machines and main queue. */
public final class CarLifeStopTest {
    private static final String A = "192.168.43.5", B = "192.168.43.7";
    private static final int TITLE = 0x7f0a01a3, HINT = 0x7f0a01a9, LABEL = 0x7f0a00ea;
    private static final UsbDevice phone = new UsbDevice("usb", 7, 12, 34);
    private static final Activity app = new Activity();

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }

    private static void advance(long ms) {
        SystemClock.now += ms;
        Handler.advance(ms);
    }

    public static void cold(long usb, long wifi, boolean denied, boolean wiredAllowed) {
        app.usb = usb;
        app.saved = wifi;
        app.denied = denied;
        int result = UsbExit.attach(app, phone, 2); // receiver before Activity
        UsbExit.fresh(app);
        check((result == 1) == wiredAllowed && UsbCycle.held() != wiredAllowed, "cold USB gate");
        check(WirelessExit.held() && !WirelessExit.pending() && !WirelessExit.claim(A)
                && WirelessExit.retryRemainingMs() == 0, "cold Wi-Fi gate");
        check(!WirelessExit.connected(app, A), "late success cannot clear a cold stop");
    }

    private static void restart(long usb, long wifi, boolean denied, boolean wiredAllowed) throws Exception {
        URL output = CarLifeStopTest.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader fresh = new URLClassLoader(new URL[]{output}, null)) {
            fresh.loadClass(CarLifeStopTest.class.getName())
                    .getMethod("cold", long.class, long.class, boolean.class, boolean.class)
                    .invoke(null, usb, wifi, denied, wiredAllowed);
        }
    }

    private static void crossTransport() throws Exception {
        UsbExit.restore(app);
        check(UsbExit.attach(app, phone, 2) == 1 && !WirelessExit.held(), "normal launch");
        UsbExit.pause(app, phone);
        check(UsbCycle.userStopped() && WirelessExit.held(), "USB exit blocks Wi-Fi");
        UsbExit.removed(app, phone);
        advance(60000);
        UsbDevice replacement = new UsbDevice("other", 9, 12, 34);
        check(UsbExit.attach(app, replacement, 2) == 0 && !WirelessExit.claim(A), "changed slot");
        UsbCycle.restoreExit(0);
        check(!UsbCycle.attach("other", Collections.singletonMap("other", replacement), SystemClock.now)
                && UsbCycle.userStopped(), "secondary callback cannot rearm");
        restart(app.usb, app.saved, false, false);
        restart(1, 0, false, false); // upgrade a wired T2 stop
        restart(0, 1, false, false); // upgrade a wireless T2 stop
        restart(0, 0, true, false);
        UsbExit.chooseWireless(app);
        check(WirelessExit.held() && !UsbCycle.userStopped() && UsbCycle.held(), "passive Wi-Fi selection");
        check(UsbExit.attach(app, phone, 2) == 0, "Wi-Fi help does not release USB");
        check(WirelessExit.offer(A), "fresh phone may ask");
        long id = WirelessExit.requestId();
        check(WirelessExit.press(id) == WirelessExit.CONFIRM, "confirm on head unit");
        UsbExit.chooseWireless(app);
        restart(app.usb, app.saved, false, false);
        check(!UsbCycle.held() && UsbExit.blocked() && WirelessExit.claim(A), "manual dial only");
        UsbExit.wirelessReady(app);
        check(UsbExit.blocked() && !WirelessExit.connected(app, B), "wrong handshake");
        check(WirelessExit.connected(app, A), "current handshake");
        UsbExit.wirelessReady(app);
        check(!UsbExit.blocked() && !WirelessExit.held(), "normal recovery restored");
        WirelessExit.pause(app, A);
        UsbExit.pauseWireless(app);
        check(UsbExit.attach(app, phone, 2) == 0 && UsbCycle.held(), "Wi-Fi exit blocks USB");
        restart(app.usb, app.saved, false, false);
        check(WirelessExit.press(0) == WirelessExit.RETRY, "last phone retry");
        UsbExit.chooseWireless(app);
        UsbExit.choose(app);
        check(!UsbCycle.held() && UsbExit.attach(app, phone, 2) == 1, "explicit USB");
        check(!WirelessExit.claim(A) && !WirelessExit.connected(app, A), "late Wi-Fi after switch");
        restart(app.usb, app.saved, false, true);
    }

    private static void prompts() {
        View root = new View();
        for (int id : new int[]{0x7f0a00e9, 0x7f0a01a5, 0x7f0a01a6, 0x7f0a01a7})
            root.children.put(id, new View());
        for (int id : new int[]{LABEL, HINT, TITLE, 0x7f0a0256})
            root.children.put(id, new TextView());
        root.children.put(0x7f0a01a2, new ImageView());
        TextView title = root.findViewById(TITLE), hint = root.findViewById(HINT);
        WirelessExit.pause(app, A);
        UsbExit.pauseWireless(app);
        check(WirelessExit.offer(A) && WirelessPrompt.bind(root, 1), "new prompt");
        long first = WirelessPrompt.click();
        check(first > 0 && title.clickable && title.text.equals("暂不连接")
                && hint.text.contains("无网"), "pending guidance");
        View.OnClickListener old = title.listener;
        advance(30000);
        for (int i = 0; i < 6; i++) {
            check(!WirelessExit.offer(A) && !WirelessExit.pending() && !WirelessExit.claim(A), "quiet retry");
            advance(30500);
        }
        check(Handler.size() == 0 && WirelessExit.press(first) == 0, "no polling or replay");
        check(title.text.contains("恢复") && hint.text.contains("断开车机热点"), "quiet guidance");
        title.listener.onClick(title);
        check(!title.clickable && WirelessExit.held() && !WirelessExit.pending(), "resume is not approval");
        check(WirelessExit.offer(A) && WirelessPrompt.refresh(root), "fresh discovery");
        long second = WirelessExit.requestId();
        old.onClick(title);
        check(WirelessExit.requestId() == second, "old dismiss cannot affect new offer");
        title.listener.onClick(title);
        check(!WirelessExit.offer(A) && WirelessExit.press(second) == 0 && !WirelessExit.claim(A), "dismiss");
        check(WirelessExit.offer(B) && WirelessPrompt.refresh(root), "another phone may ask");
        check(WirelessExit.press(WirelessPrompt.click()) == WirelessExit.CONFIRM, "confirm B");
        advance(0);
        check(!title.clickable && !WirelessExit.claim(A) && WirelessExit.claim(B), "only approved B");
        check(WirelessExit.failed() && WirelessPrompt.refresh(root) && hint.text.contains("CarWith")
                && hint.text.contains("重新发起"), "cancelled phone guidance");
        WirelessPrompt.unbind(root);
        advance(60000);
        check(Handler.size() == 0 && !title.clickable && WirelessExit.held(), "unbind");
    }

    public static void main(String[] args) throws Exception {
        crossTransport();
        prompts();
        System.out.println("V1.3 USB/Wi-Fi stop, restart, expiry, dismissal and fresh confirmation passed");
    }
}

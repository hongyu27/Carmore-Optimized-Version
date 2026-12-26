// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import java.lang.reflect.InvocationTargetException;

/** OPT-005. One explicit Direct request, under Manual's existing wireless-radio.lock. */
final class Radio131 {
    interface Listener {
        boolean live();
        void note(String text);
        void confirm(Runnable yes, Runnable no);
        void ready();
        void error(String message);
    }

    private static final int DISABLING=10, OFF=11, ENABLING=12, ON=13, FAILED=14, UNKNOWN=-1;
    private static final String AP_TIMEOUT="热点切换超时，请稍后重试";
    private static final String WIFI_TIMEOUT="Wi-Fi 开启超时，请稍后重试";
    private static final String PERMISSION="请允许修改系统设置，或手动关闭热点后重试";
    private static final String STOP_AP="请手动关闭车机热点后重试";
    private static final String START_WIFI="请手动开启车机 Wi-Fi 后重试";
    private static final String UNREADABLE="热点状态未知，请关闭热点并开启 Wi-Fi 后重试";
    private static final String BUSY="无线资源正在使用，请稍后重试";
    private static final String CANCEL="已取消关闭热点";
    private static final String PREFIX="无线切换 · ";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final Hardware radio;
    private volatile boolean done;
    private Thread worker;
    private boolean asking, started;
    private final Runnable expired = () -> finish(AP_TIMEOUT);

    Radio131(Context context, Listener listener) {
        this(new Hardware(context.getApplicationContext()),listener);
    }

    Radio131(Hardware radio, Listener listener) {
        this.listener = listener;
        this.radio = radio;
    }

    // Owner callbacks, cancellation and dialog actions stay on the main thread.
    void start() {
        if (started || !live()) return;
        started=true;
        if (Build.VERSION.SDK_INT < 24) { finish("直连需要 Android 7.0 或更高版本"); return; }
        launch(false);
    }

    void cancel() {
        done=true;
        main.removeCallbacksAndMessages(null);
        if (worker != null) worker.interrupt();
    }

    private boolean live() {
        if (done) return false;
        if (listener.live()) return true;
        cancel();
        return false;
    }

    private void finish(String error) {
        if (!live()) return;
        cancel();
        if (error == null) {
            listener.note(PREFIX+"车机 Wi-Fi 已就绪");
            if (listener.live()) listener.ready();
        } else listener.error(error);
    }

    private void note(String message) {
        main.post(() -> { if (live()) listener.note(PREFIX+message); });
    }

    private void ask() {
        if (!live()) return;
        asking=true;
        main.removeCallbacks(expired);
        listener.note(PREFIX+"等待关闭热点确认");
        if (!live()) return;
        main.postDelayed(expired,30000);
        try { listener.confirm(() -> answer(true),() -> answer(false)); }
        catch (RuntimeException unavailable) { finish(STOP_AP); }
    }

    private void answer(boolean yes) {
        if (!asking || !live()) return;
        asking=false;
        if (!yes) { finish(CANCEL); return; }
        listener.note(PREFIX+"已允许关闭热点");
        if (live()) launch(true);
    }

    private void launch(boolean approved) {
        main.removeCallbacks(expired);
        main.postDelayed(expired,30000); // Covers a vendor service that never returns.
        worker=new Thread(() -> {
            try { prepare(approved); }
            catch (InterruptedException cancelled) { Thread.currentThread().interrupt(); }
            catch (SecurityException denied) { fail(PERMISSION); }
            catch (RuntimeException unavailable) { fail(UNREADABLE); }
        },"CarLife-wifi-prepare");
        worker.start();
    }

    private void fail(String message) { main.post(() -> finish(message)); }

    private boolean allowed() {
        if (done) return false;
        if (!radio.available()) { fail(BUSY); return false; }
        return !done;
    }

    // Mirrors WirelessModeSwitch.switch's settling windows. Never take its file
    // lock again or re-enter its CarPlay-only preferences from the CarLife process.
    private void prepare(boolean approved) throws InterruptedException {
        if (!allowed()) return;
        if (!radio.supported()) { fail("车机不支持本版 Wi-Fi 直连"); return; }
        long end=radio.now()+6000;
        boolean announced=false, changing=false;
        int ap;
        while (!done) {
            ap=radio.ap();
            int wifi=radio.wifi();
            changing |= wifi!=WifiManager.WIFI_STATE_ENABLED || ap==ON || ap==DISABLING || ap==ENABLING;
            if (ap==DISABLING || ap==ENABLING ||
                    wifi==WifiManager.WIFI_STATE_ENABLING || wifi==WifiManager.WIFI_STATE_DISABLING) {
                if (!announced) { note("等待热点稳定"); announced=true; }
                if (radio.now()>=end) { fail(AP_TIMEOUT); return; }
                radio.pause();
                continue;
            }
            if (ap==ON) {
                // A previous Apple launch or saved SSID cannot establish ownership.
                if (Build.VERSION.SDK_INT<26 || Build.VERSION.SDK_INT>29) { fail(STOP_AP); return; }
                if (!radio.permitted()) { fail(PERMISSION); return; }
                if (!approved) { main.post(this::ask); return; }
                if (!allowed()) return;
                if (radio.ap()!=ON) { fail(UNREADABLE); return; }
                if (done) return;
                if (!radio.stopAp()) { fail(STOP_AP); return; }
                note("正在关闭车机热点");
                end=radio.now()+5000;
                while (!done) {
                    ap=radio.ap();
                    if (ap==OFF || ap==FAILED) break;
                    if (radio.now()>=end) { fail(AP_TIMEOUT); return; }
                    radio.pause();
                }
                if (done) return;
                note("车机热点已关闭");
            }
            enableWifi(changing);
            return;
        }
    }

    private void enableWifi(boolean changing) throws InterruptedException {
        boolean requested=false;
        long end=radio.now()+6000;
        long enabledAt=-1;
        while (!done) {
            int ap=radio.ap();
            int wifi=radio.wifi();
            if (ap==ON || ap==ENABLING || ap==DISABLING) { fail(STOP_AP); return; }
            if (wifi==WifiManager.WIFI_STATE_ENABLED) {
                // Android 8.1 may still replay the previous P2P DISABLED broadcast
                // to DirectRadio.start(), which treats a disabled radio as fatal.
                if (enabledAt<0) enabledAt=radio.now();
                int p2p=radio.p2p();
                long elapsed=radio.now()-enabledAt;
                if (p2p==WifiP2pManager.WIFI_P2P_STATE_DISABLED) {
                    if (elapsed>=3000) { fail("车机 Wi-Fi 直连尚未就绪，请稍后重试"); return; }
                    radio.pause();
                    continue;
                }
                // Some ROMs expose no sticky state. Allow driver startup only
                // after a transition, then defer to DirectRadio's live receiver.
                if (p2p==UNKNOWN && changing && elapsed<600) { radio.pause(); continue; }
                if (allowed()) main.post(() -> finish(null));
                return;
            }
            changing=true;
            enabledAt=-1;
            // A hidden AP may still be active. Do not cycle it via setWifiEnabled.
            if (ap!=OFF && ap!=FAILED) { fail(UNREADABLE); return; }
            if (radio.now()>=end) { fail(WIFI_TIMEOUT); return; }
            if (!requested && wifi==WifiManager.WIFI_STATE_DISABLED) {
                if (!allowed()) return;
                ap=radio.ap();
                if (ap!=OFF && ap!=FAILED) { fail(UNREADABLE); return; }
                if (done) return;
                if (radio.wifi()!=WifiManager.WIFI_STATE_DISABLED) continue;
                if (done) return;
                if (!radio.enable()) { fail(START_WIFI); return; }
                requested=true;
                end=radio.now()+8000;
                note("正在开启车机 Wi-Fi");
            }
            radio.pause();
        }
    }

    /** Platform boundary kept separate so API 27 tests can simulate slow state broadcasts. */
    static class Hardware {
        private final Context app;
        private WifiManager manager;
        Hardware(Context context) { app=context; }
        long now() { return SystemClock.elapsedRealtime(); }
        void pause() throws InterruptedException { Thread.sleep(200); }
        boolean available() {
            if (Handoff.appleBusy(app)) return false;
            Uri uri=Uri.parse("content://"+app.getPackageName()+".mode");
            Bundle state=app.getContentResolver().call(uri,"read",null,null);
            return state!=null && "android".equals(state.getString("mode"));
        }
        boolean supported() {
            manager=(WifiManager)app.getSystemService(Context.WIFI_SERVICE);
            return manager!=null && app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
                    && app.getSystemService(Context.WIFI_P2P_SERVICE)!=null;
        }
        int wifi() { return manager.getWifiState(); }
        int p2p() {
            try {
                Intent state=app.registerReceiver(null,new IntentFilter(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION));
                if (state!=null) return state.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE,UNKNOWN);
            } catch (RuntimeException hidden) { /* No sticky state on this firmware. */ }
            return UNKNOWN;
        }
        boolean permitted() { return Settings.System.canWrite(app); }
        @SuppressWarnings("deprecation")
        boolean enable() {
            try { return manager.setWifiEnabled(true); }
            catch (RuntimeException denied) { return false; }
        }
        int ap() {
            // Android 8 already reports isWifiApEnabled=false during DISABLING.
            // Prefer the raw state and never accept that boolean as proof of release.
            try {
                int state=(Integer)WifiManager.class.getMethod("getWifiApState").invoke(manager);
                if (state>=DISABLING && state<=FAILED) return state;
            } catch (ReflectiveOperationException | RuntimeException hidden) { /* Try the sticky state. */ }
            try {
                Intent intent=app.registerReceiver(null,new IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"));
                if (intent!=null && intent.getIntExtra("wifi_ap_mode",1)==1)
                    return intent.getIntExtra("wifi_state",UNKNOWN);
            } catch (RuntimeException hidden) { /* No usable state. */ }
            return UNKNOWN;
        }
        boolean stopAp() {
            // Same API 26–29 path as WirelessModeSwitch.AndroidRadio. Wi-Fi only.
            Object cm=app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm==null) return false;
            try {
                ConnectivityManager.class.getMethod("stopTethering",int.class).invoke(cm,0);
                return true;
            } catch (InvocationTargetException rejected) {
                if (rejected.getCause() instanceof SecurityException) throw (SecurityException)rejected.getCause();
            } catch (ReflectiveOperationException unsupported) { return false; }
            return false;
        }
    }
}

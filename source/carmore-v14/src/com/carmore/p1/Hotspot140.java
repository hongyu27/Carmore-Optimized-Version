// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.net.wifi.WifiManager;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** CarLife hotspot actions. Never changes the auto-start setting or selects a peer. */
public final class Hotspot140 implements DialogInterface.OnClickListener, DialogInterface.OnCancelListener,
        WifiP2pManager.ConnectionInfoListener, WifiP2pManager.GroupInfoListener, Runnable {
    // Only populated during a synchronous dock callback on the UI thread.
    private static volatile Hotspot140 dispatch;
    // A conscious "use current network" selection survives background recovery,
    // but never changes the saved preference or leaks an activity.
    private static volatile WeakReference<Activity> currentNetwork;
    private static volatile WeakReference<Hotspot140> choosing;
    private static WeakReference<Manual.Panel> shown;
    private Activity owner;
    private View.OnClickListener dock;
    private View view;
    private long card;
    private boolean open,automatic,accepted;
    private String message;

    private Hotspot140() {}

    private static void note(String action) {
        Legacy.log("hotspot140 action="+action);
    }

    public static void autoNote(String action) {
        Legacy.log("hotspot141 action="+action);
    }

    // Called only from a new default-hotspot page or an explicit settings selection.
    // No callback from wireless cleanup, pending consent or recovery resets the choice.
    public static Context entry() {
        Activity a=Legacy.host();
        if (a==null || a.isDestroyed() || a.isFinishing() || dispatch!=null || asking()) return null;
        currentNetwork=null;
        HotspotPeer142.arm(a);
        return a.getApplicationContext();
    }

    private static boolean asking() {
        WeakReference<Hotspot140> ref=choosing;
        Hotspot140 choice=ref==null ? null : ref.get();
        return choice!=null && choice.owner==Legacy.host();
    }

    public static boolean automaticAllowed() {
        WeakReference<Activity> ref=currentNetwork;
        return dispatch==null && !asking() && (ref==null || ref.get()!=Legacy.host());
    }

    private static boolean visible(Activity a, View v) {
        return a!=null && a==Legacy.host() && !a.isFinishing() && !a.isDestroyed()
                && v.isShown() && v.isEnabled() && v.getWindowToken()!=null;
    }

    private static boolean free() {
        return !Manual.active() && Legacy.idle();
    }

    private static boolean alreadyOn(Context c) {
        try {
            Radio131.Hardware radio=new Radio131.Hardware(c.getApplicationContext());
            radio.supported();  // initialize WifiManager even without Wi-Fi Direct
            return radio.ap()==13; // WIFI_AP_STATE_ENABLED only, never ENABLING
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    // Called before Manual.dock() can change the saved transport. Retry (0) and
    // confirmation (>0) must always reach the original request-id validator.
    public static boolean choose(View.OnClickListener dock, View v, long card, boolean automatic) {
        Hotspot140 current=dispatch;
        if (current!=null) {
            if (current.dock==dock && current.view==v && current.card==card && current.automatic==automatic
                    && visible(current.owner,v) && free()) return false;
            busy();
            return true;
        }
        if (card>=0 || Build.VERSION.SDK_INT<24) return false;
        Activity a=Legacy.host();
        if (!visible(a,v)) return true;
        if (!free()) { busy(); return true; }
        if (alreadyOn(a)) { HotspotPeer142.arm(a); note("ready"); return false; }
        Manual.Panel old=shown==null ? null : shown.get();
        if (old!=null && old.isShowing()) return true;
        Hotspot140 choice=new Hotspot140();
        choice.owner=a;
        choice.view=v;
        choice.dock=dock;
        choice.card=card;
        choice.automatic=automatic;
        Manual.Panel dialog=new Manual.Panel(a).setTitle("热点连接")
                .setMessage("开启车机热点可能断开当前 Wi-Fi。手机和车机已在同一网络时，请选择「使用当前网络」。本次选择不更改自动开启设置。")
                .setNegativeButton("使用当前网络",choice)
                .setPositiveButton("开启车机热点",choice)
                .setOnCancelListener(choice).show();
        shown=new WeakReference<>(dialog);
        choosing=new WeakReference<>(choice);
        note("choice");
        return true;
    }

    @Override public void onCancel(DialogInterface dialog) {
        if (choosing!=null && choosing.get()==this) choosing=null;
        note("cancel");
    }

    @Override public void onClick(DialogInterface dialog,int which) {
        if (choosing==null || choosing.get()!=this) return;
        if (!visible(owner,view) || dispatch!=null || !free()) {
            choosing=null;
            busy();
            return;
        }
        open=which==DialogInterface.BUTTON_POSITIVE;
        note(open ? "open" : "current");
        dispatch=this;
        try {
            dock.onClick(view);
            if (open) busy(); // rejected by stock debounce, pending request or teardown
        } finally {
            choosing=null;
            dispatch=null;
        }
    }

    // Only called after stock press(), transport selection and listener setup.
    public static Context take() {
        Hotspot140 choice=dispatch;
        if (choice==null || Looper.myLooper()!=Looper.getMainLooper() || choice.accepted) return null;
        choice.accepted=true;
        currentNetwork=choice.open ? null : new WeakReference<>(choice.owner);
        if (!choice.open) { HotspotPeer142.stop(); return null; }
        HotspotPeer142.arm(choice.owner);
        choice.open=false;
        return choice.owner.getApplicationContext();
    }

    public static boolean available() {
        try {
            Activity a=Legacy.host();
            return free() && !Manual.preferred(a) && a!=null && !a.isFinishing() && !a.isDestroyed()
                    && new Radio131.Hardware(a.getApplicationContext()).available();
        } catch (RuntimeException unavailable) { return false; }
    }

    public static void busy() {
        tell("busy","连接状态已变化或正在使用，请稍后重试");
    }

    private static void tell(String action,String message) {
        note(action);
        Hotspot140 toast=new Hotspot140();
        toast.message=message;
        new Handler(Looper.getMainLooper()).post(toast);
    }

    @Override public void run() {
        Activity a=Legacy.host();
        if (a!=null && !a.isDestroyed() && !a.isFinishing())
            Toast.makeText(a,message,Toast.LENGTH_LONG).show();
    }

    // Never query, cancel or remove a group on the UI thread. No callback can
    // open an AP. Only the original worker proceeds after a bounded read.
    private CountDownLatch replies;
    private volatile boolean formed,hasGroup,known;
    @Override public void onConnectionInfoAvailable(WifiP2pInfo info) {
        formed=info!=null && info.groupFormed;
        known=info!=null;
        replies.countDown();
    }
    @Override public void onGroupInfoAvailable(WifiP2pGroup group) {
        hasGroup=group!=null;
        replies.countDown();
    }

    private static final int CLEAR=0, GROUP=1, UNKNOWN=2;
    private int inspect(Context app) throws InterruptedException {
        WifiManager wifi=(WifiManager)app.getSystemService(Context.WIFI_SERVICE);
        if (wifi==null || Looper.myLooper()==Looper.getMainLooper()) return UNKNOWN;
        int state=wifi.getWifiState();
        if (state==WifiManager.WIFI_STATE_DISABLED) return CLEAR;
        if (state!=WifiManager.WIFI_STATE_ENABLED) return UNKNOWN;
        WifiP2pManager p2p=(WifiP2pManager)app.getSystemService(Context.WIFI_P2P_SERVICE);
        if (p2p==null) return app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT) ? UNKNOWN : CLEAR;
        WifiP2pManager.Channel channel=p2p.initialize(app,Looper.getMainLooper(),null);
        if (channel==null) return UNKNOWN;
        try {
            replies=new CountDownLatch(2);
            p2p.requestConnectionInfo(channel,this);
            p2p.requestGroupInfo(channel,this);
            boolean ok=replies.await(1500,TimeUnit.MILLISECONDS);
            if (formed || hasGroup) return GROUP;
            return ok && known && wifi.getWifiState()==state ? CLEAR : UNKNOWN;
        } finally {
            if (Build.VERSION.SDK_INT>=27) channel.close();
        }
    }

    public static boolean preflight(Context app) {
        return preflight141(app,true);
    }

    // Both automatic and one-shot workers inspect ownership before the stock
    // legacy Wi-Fi switch. Failed automatic probes are observational only.
    public static boolean preflight141(Context app,boolean manual) {
        if (!manual && !automaticAllowed()) { autoNote("cancel"); return false; }
        if (!available()) {
            if (manual) busy(); else autoNote("busy");
            return false;
        }
        if (alreadyOn(app)) {
            if (manual) note("ready"); else autoNote("ready");
            return false;
        }
        int state=UNKNOWN;
        try { state=new Hotspot140().inspect(app); }
        catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        catch (RuntimeException denied) { /* Refuse to change the radio when its owner is unknown. */ }
        if (!manual) {
            if (!automaticAllowed()) autoNote("cancel");
            else if (state==GROUP) autoNote("p2p");
            else if (state==UNKNOWN) autoNote("unknown");
            else if (!available()) autoNote("busy");
            else { autoNote("waiting"); return true; }
            return false;
        }
        if (state==GROUP) tell("p2p","已有 Wi-Fi 直连组，请先断开直连再开启车机热点");
        else if (state==UNKNOWN) tell("unknown","无法确认 Wi-Fi 直连状态，请在系统设置中开启车机热点");
        else if (!available()) busy();
        else { note("waiting"); return true; }
        return false;
    }

    public static void started() { note("started"); }
    public static void failed() { note("failed"); }
}

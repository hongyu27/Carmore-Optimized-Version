// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.lang.ref.WeakReference;
import java.net.*;
import java.util.concurrent.CountDownLatch;

/** A new foreground hotspot entry can resume one previously confirmed phone.
 * An ordinary LAN, a stale listener or an ambiguous AP keeps the normal prompt.
 * Only a real confirmation followed by video AND presentation can create trust.
 * No polling, raw identity logging, packet capture or changes to system bonds. */
public final class HotspotPeer142 implements Runnable {
    private static volatile HotspotPeer142 current;
    private static WeakReference<Activity> window;
    private static long deadline;
    private static long revision;
    private final WeakReference<Activity> owner;
    private final WeakReference<Object> listener;
    private final Context app;
    private final long id, stamp, expiry;
    private final String peer;
    private volatile boolean manual,claimed,displayed;
    private volatile CountDownLatch channels;
    private volatile String station;
    private volatile boolean known;

    private HotspotPeer142(Activity a,Object source,String address,long request) {
        owner=new WeakReference<>(a);
        listener=new WeakReference<>(source);
        app=a.getApplicationContext();
        peer=address;
        id=request;
        stamp=revision;
        expiry=window!=null && window.get()==a ? deadline : 0;
        window=null;
        deadline=0;
    }

    private static void event(String action) { Legacy.log("peer142 action="+action); }
    private static File file(Context c) {
        File base=c.getNoBackupFilesDir();
        return base==null?null:new File(base,"life-hotspot-v1");
    }
    static boolean saved(Context c) {
        try {File f=file(c); return f!=null && f.isFile();}
        catch(RuntimeException error) {return false;}
    }
    static synchronized boolean clear(Context c) {
        stop();
        event("clear");
        try {File f=file(c); return f!=null && (!f.exists() || f.delete());}
        catch(RuntimeException error) {return false;}
    }
    public static synchronized void stop() {
        boolean active=current!=null || window!=null;
        current=null;
        window=null;
        deadline=0;
        revision++;
        if(active) event("stop");
    }
    static synchronized void arm(Activity a) {
        if(!review() || a==null) return;
        current=null;
        revision++;
        window=new WeakReference<>(a);
        deadline=SystemClock.elapsedRealtime()+120000L;
        event("armed");
    }
    public static boolean review() { return Build.VERSION.SDK_INT>=24; }

    // This is called only for a newly accepted discovery offer. All service
    // queries and file reads are outside the session manager's monitor.
    public static void offer(Object source,String address) {
        Activity a=Legacy.host();
        if(!review() || a==null || source==null || address==null) return;
        long ticket=Legacy.request142();
        if(ticket<=0) return;
        HotspotPeer142 item;
        synchronized(HotspotPeer142.class) {
            item=new HotspotPeer142(a,source,address,ticket);
            current=item;
        }
        event("request");
        item.worker();
    }
    private void worker() {
        try {new Thread(this,"CarLife-AP-choice").start();}
        catch(RuntimeException denied) { event("unavailable"); }
    }
    public static void click(long ticket,int action) {
        HotspotPeer142 item=current;
        if(item!=null && ticket>0 && action==4 && item.id==ticket) {
            item.manual=true;
            event("confirm");
        }
    }
    public static void claim(Object source,String address) {
        HotspotPeer142 item=current;
        if(item!=null && source!=null && item.manual && item.peer.equals(address)) {
            // The foreground confirmation can rearm the Wi-Fi listener.
            // The original request id and its confirmed address remain fixed.
            item.claimed=true;
        }
    }
    public static void video(CountDownLatch attempt) {
        HotspotPeer142 item=current;
        if(item!=null && item.claimed && !Manual.active()) item.channels=attempt;
    }
    public static void frame() {
        HotspotPeer142 item=current;
        if(item==null || item.displayed || Manual.active() || item.channels==null) return;
        item.displayed=true;
        item.worker();
    }

    private static String apName(Context app) {
        // Android 7-9 report the active AP interface in a sticky state update
        // or via the same tethering interface API already used by CarPlay.
        try {
            Intent i=app.registerReceiver(null,new IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED"));
            if(i!=null && i.getIntExtra("wifi_state",-1)==13 && i.getIntExtra("wifi_ap_mode",1)==1) {
                String name=i.getStringExtra("wifi_ap_interface_name");
                if(name!=null && name.matches("[a-zA-Z0-9._-]{1,32}") && !name.startsWith("p2p")) return name;
            }
        }catch(RuntimeException ignored) {}
        try {
            Object cm=app.getSystemService(Context.CONNECTIVITY_SERVICE);
            String[] all=(String[])ConnectivityManager.class.getMethod("getTetheredIfaces").invoke(cm);
            String[] wifi=(String[])ConnectivityManager.class.getMethod("getTetherableWifiRegexs").invoke(cm);
            String result=null;
            for(String network:all) for(String regex:wifi) {
                if(!network.startsWith("p2p") && network.matches(regex)) {
                    if(result!=null && !result.equals(network)) return null;
                    result=network;
                }
            }
            return result;
        }catch(ReflectiveOperationException|RuntimeException unavailable) {return null;}
    }
    static boolean subnet(int local,int remote,int prefix) {
        if(prefix<8 || prefix>30 || local==remote) return false;
        int mask=-1 << (32-prefix);
        return (local&mask)==(remote&mask) && (remote&~mask)!=0 && (remote&~mask)!=~mask;
    }
    private static int ipv4(byte[] b) {
        return (b[0]&255)<<24 | (b[1]&255)<<16 | (b[2]&255)<<8 | (b[3]&255);
    }
    private String identify() {
        if(Build.VERSION.SDK_INT<24 || Build.VERSION.SDK_INT>28) return null;
        try {
            Radio131.Hardware radio=new Radio131.Hardware(app);
            radio.supported();
            if(!radio.available() || radio.ap()!=13 || radio.wifi()!=WifiManager.WIFI_STATE_DISABLED) return null;
            String name=apName(app);
            if(name==null) return null;
            NetworkInterface nic=NetworkInterface.getByName(name);
            if(nic==null || !nic.isUp() || nic.isLoopback() || nic.isPointToPoint()) return null;
            // WirelessExit.offer already accepted a numeric private IPv4 address.
            if(!peer.matches("[0-9]{1,3}(?:[.][0-9]{1,3}){3}")) return null;
            InetAddress addr=InetAddress.getByName(peer);
            if(!(addr instanceof Inet4Address) || !addr.isSiteLocalAddress()) return null;
            for(InterfaceAddress local : nic.getInterfaceAddresses()) {
                if(!(local.getAddress() instanceof Inet4Address)) continue;
                if(!subnet(ipv4(local.getAddress().getAddress()),ipv4(addr.getAddress()),local.getNetworkPrefixLength())) continue;
                // Only the local OS cache on supported legacy releases. If
                // access is denied keep the UI prompt. Never query the network.
                try(BufferedReader in=new BufferedReader(new FileReader("/proc/net/arp"))) {
                    return PeerStore142.match(in,peer,name);
                }
            }
        } catch(IOException|RuntimeException unavailable) {return null;}
        return null;
    }

    private boolean fresh() {
        return current==this && !manual && !displayed && SystemClock.elapsedRealtime()<expiry;
    }
    private void resume() {
        Activity a=owner.get();
        Object source=listener.get();
        if(!known || !fresh() || source==null || a==null || a!=Legacy.host() ||
                !Manual.visible(a) || !a.hasWindowFocus() || Manual.active() || Manual.preferred(a) ||
                !Legacy.idle() || !Hotspot140.automaticAllowed() || Legacy.request142()!=id ||
                !Hotspot140.available() || !fresh()) {
            event("stale"); return;
        }
        event(Legacy.approve142(id,source)?"auto":"stale");
    }
    private void remember() {
        if(!manual || !claimed || channels==null || !Legacy.ready(channels) || station==null) return;
        if(!station.equals(identify()) || !Legacy.ready(channels) || Manual.active()) {event("stale");return;}
        synchronized(HotspotPeer142.class) {
            if(current!=this || revision!=stamp) return;
            event(PeerStore142.put(file(app),station)?"saved":"unavailable");
            current=null;
        }
    }
    @Override public void run() {
        if(current!=this) return;
        try {
            if(Looper.myLooper()==Looper.getMainLooper()) { resume(); return; }
            if(displayed) {remember();return;}
            String initial=identify();
            if(initial==null || current!=this) {event("unavailable");return;}
            station=initial;
            if(!PeerStore142.known(file(app),station)) {event("unknown");return;}
            event("known");
            if(!fresh() || !station.equals(identify())) return;
            known=true;
            new Handler(Looper.getMainLooper()).post(this);
        }catch(RuntimeException unavailable) {event("unavailable");}
    }
}

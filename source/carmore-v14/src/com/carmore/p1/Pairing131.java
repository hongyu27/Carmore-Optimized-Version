// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import com.carmore.app.StartupRouter;
import com.carmore.app.WirelessCarPlaySettings;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/** Android remains the only owner of bonds. No profile disconnect, discovery, or device-name routing. */
@SuppressWarnings("deprecation")
public final class Pairing131 {
    private Pairing131() {}
    private static final String FILE="life-selected-v1";
    // Only :carlife writes. The Apple process opens the current snapshot on every attempt.
    private static long revision;
    private static File file(Context c) throws IOException {
        File parent=c.getNoBackupFilesDir();
        if (parent==null) throw new IOException();
        return new File(parent,FILE);
    }
    static final class Recent {
        final byte[] salt=new byte[16], id=new byte[32];
        final boolean plus;
        Recent(boolean plus) { this.plus=plus; }
        byte[] digest(String address) {
            try {
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                md.update(salt);
                return md.digest(address.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
            } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        }
        boolean matches(String address) {
            return address!=null && MessageDigest.isEqual(id,digest(address));
        }
    }
    static Recent read(Context c) {
        try (DataInputStream in=new DataInputStream(new FileInputStream(file(c)))) {
            int header=in.readUnsignedByte();
            if (header!=1 && header!=2) return null;
            Recent r=new Recent(header==2);
            in.readFully(r.salt);
            in.readFully(r.id);
            return in.read()==-1 ? r : null;
        } catch (IOException|RuntimeException e) { return null; }
    }
    static synchronized boolean clear(Context c) {
        ++revision;
        try {
            File f=file(c);
            return !f.exists() || f.delete();
        } catch (IOException|RuntimeException e) { return false; }
    }
    static synchronized long version() { return revision; }

    // A stale completion may never overwrite a new choice or undo a user's clear.
    static boolean remember(Context c, BluetoothDevice d, boolean plus, long expected) {
        File tmp=null;
        try {
            if (d==null || d.getBondState()!=BluetoothDevice.BOND_BONDED) return false;
            String address=d.getAddress();
            if (address==null || !BluetoothAdapter.checkBluetoothAddress(address)) return false;
            File dest=file(c);
            Recent r=new Recent(plus);
            new SecureRandom().nextBytes(r.salt);
            tmp=File.createTempFile("life-pair-",".tmp",dest.getParentFile());
            try (FileOutputStream out=new FileOutputStream(tmp)) {
                out.write(plus ? 2:1);
                out.write(r.salt);
                out.write(r.digest(address));
            }
            synchronized(Pairing131.class) {
                if (revision!=expected || !tmp.renameTo(dest)) return false;
                ++revision;
                tmp=null;
                return true;
            }
        } catch (IOException|RuntimeException e) { return false; }
        finally { if (tmp!=null) try { tmp.delete(); } catch (RuntimeException ignore) {} }
    }

    static String preferred(Context c) {
        try { return WirelessCarPlaySettings.Companion.read(c).getPreferredPhone(); }
        catch (RuntimeException ignored) { return null; }
    }

    static final class Entry {
        final BluetoothDevice device;
        final String label,address;
        final boolean recent,plus,likelyApple;
        Entry(BluetoothDevice d, String a, String name, Recent stored) {
            device=d; address=a;
            recent=stored!=null && stored.matches(a);
            plus=recent && stored.plus;
            likelyApple=!recent && name.toLowerCase(Locale.ROOT).contains("iphone");
            label=(name.isEmpty()?"已配对手机":name)+" · "+a.substring(Math.max(0,a.length()-5))
                    +(recent?" · 上次成功":likelyApple?" · 疑似苹果":"");
        }
    }
    static List<Entry> choices(Context c, Set<BluetoothDevice> paired) {
        String apple=preferred(c);
        long start=version();
        Recent stored=read(c);
        List<Entry> result=new ArrayList<>();
        boolean found=false;
        if (paired==null) return result;
        for (BluetoothDevice d:paired) {
            if (d==null) continue;
            String a=d.getAddress();
            if (a==null || a.equalsIgnoreCase(apple)) continue;
            boolean recent=stored!=null && stored.matches(a);
            found|=recent;
            BluetoothClass type=null;
            try { type=d.getBluetoothClass(); } catch (RuntimeException optional) {}
            // Retain vendor devices with missing or nonstandard class data.
            if (!recent && type!=null) {
                int major=type.getMajorDeviceClass();
                if (major==BluetoothClass.Device.Major.AUDIO_VIDEO ||
                    major==BluetoothClass.Device.Major.PERIPHERAL ||
                    major==BluetoothClass.Device.Major.WEARABLE ||
                    major==BluetoothClass.Device.Major.IMAGING) continue;
            }
            String name=null;
            try { name=d.getName(); } catch (RuntimeException optional) {}
            result.add(new Entry(d,a,name==null?"":name.trim(),stored));
        }
        if (stored!=null && !found && !paired.isEmpty()) synchronized (Pairing131.class) {
            if (revision==start) clear(c);
        }
        Collections.sort(result,(a,b)->{
            if (a.recent!=b.recent) return a.recent?-1:1;
            if (a.likelyApple!=b.likelyApple) return a.likelyApple?1:-1;
            int label=a.label.compareToIgnoreCase(b.label);
            return label==0 ? a.address.compareTo(b.address):label;
        });
        return result;
    }
    static int initial(List<Entry> rows) {
        if (rows.isEmpty()) return -1;
        Entry first=rows.get(0);
        return first.recent || (rows.size()==1 && !first.likelyApple) ? 0 : -1;
    }
    // A paired singleton is only a UI suggestion. Skip the picker exclusively
    // for a still-bonded peer recorded after a rendered CarLife frame.
    // The caller also checks the live Android bond with state(), once at
    // dispatch and again when SPP supplies the usable Wi-Fi address.
    static boolean currentRecent(Context c,BluetoothDevice phone,long expected) {
        try {
            if (phone==null || version()!=expected) return false;
            String address=phone.getAddress();
            if (!BluetoothAdapter.checkBluetoothAddress(address)) return false;
            String apple=WirelessCarPlaySettings.Companion.read(c).getPreferredPhone();
            if (address.equalsIgnoreCase(apple)) return false;
            Recent saved=read(c);
            return saved!=null && saved.matches(address) && version()==expected;
        } catch (RuntimeException unavailable) { return false; }
    }
    static Entry recentChoice(List<Entry> list,long expected) {
        Entry picked=null;
        for(Entry row:list) if(row.recent) {
            if(picked!=null) return null;
            picked=row;
        }
        return version()==expected ? picked : null;
    }

    static final int OK=0, OFF=1, LOST=2, DENIED=3;
    static int state(Context c,BluetoothDevice phone) {
        try {
            BluetoothAdapter bt=BluetoothAdapter.getDefaultAdapter();
            if (bt==null || !bt.isEnabled()) return OFF;
            if (phone==null || phone.getBondState()!=BluetoothDevice.BOND_BONDED ||
                    phone.getAddress().equalsIgnoreCase(preferred(c))) return LOST;
            Set<BluetoothDevice> all=bt.getBondedDevices();
            return all==null || all.isEmpty()?DENIED:all.contains(phone)?OK:LOST;
        } catch (RuntimeException e) { return DENIED; }
    }

    // Called by the real wireless CarPlay controller. Preserve its exact configured
    // target, multi-iPhone ambiguity rule and native connection-state preference.
    public static Set<BluetoothDevice> appleChoices(Context c,Set<BluetoothDevice> all,String chosen) {
        if (chosen!=null) {
            for (BluetoothDevice d:all) if (chosen.equalsIgnoreCase(d.getAddress())) {
                SwitchLog.mark(c,"BT_APPLE_PREFERRED");
                return all;
            }
            SwitchLog.mark(c,"BT_APPLE_STALE");
            return all; // stock missing-preference handler
        }
        SwitchLog.mark(c,"BT_APPLE_AUTO");
        Recent seen=read(c);
        if (seen==null || all.isEmpty()) return all;
        Set<BluetoothDevice> filtered=new LinkedHashSet<>(all);
        for (BluetoothDevice d:all) if (seen.matches(d.getAddress())) filtered.remove(d);
        if (filtered.size()==all.size()) return all;
        SwitchLog.mark(c,"BT_APPLE_FILTER");
        // Filtering must not enable the stock singleton fallback for an unknown accessory.
        if (filtered.size()==1 && all.size()>1) {
            BluetoothDevice only=filtered.iterator().next();
            if (only.getBluetoothClass()==null && !String.valueOf(only.getName()).toLowerCase(Locale.ROOT).contains("iphone"))
                return Collections.emptySet();
        }
        return filtered;
    }

    // On the controller worker, outside the engine's wireless monitor.
    public static void beforeApple(Context c,BluetoothDevice phone) throws IOException {
        if (Thread.currentThread().isInterrupted() ||
                StartupRouter.INSTANCE.androidOwnsConnection$enginehost(c))
            throw new InterruptedIOException("Wireless selection changed");
        if (phone==null || phone.getBondState()!=BluetoothDevice.BOND_BONDED) {
            SwitchLog.mark(c,"BT_APPLE_STALE");
            throw new IOException("Selected phone is no longer paired");
        }
        SwitchLog.mark(c,"BT_APPLE_BONDED");
    }
    public static void appleClosed(Context c) { SwitchLog.mark(c,"BT_APPLE_RELEASE"); }
}

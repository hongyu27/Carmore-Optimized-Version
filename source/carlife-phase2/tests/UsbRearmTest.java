package com.carmore.carlife;

import android.hardware.usb.*;
import android.os.Build;
import java.util.HashMap;

public final class UsbRearmTest {
    private static int checks;
    private static final String PATH = "private-device-path";
    private static final UsbInterface AOA = new UsbInterface(255,255,0);
    private static final UsbInterface ADB = new UsbInterface(255,66,1);
    private static final UsbConfiguration CONFIG = new UsbConfiguration(1, AOA, ADB);
    private static final UsbConfiguration SINGLE = new UsbConfiguration(1, AOA);

    private static UsbDevice device(int product) {
        return new UsbDevice(PATH, 42, 0x18d1, product, product == 0x2d00 ? SINGLE : CONFIG);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("rearm check " + (checks + 1));
        checks++;
    }

    private static final class Connection extends UsbDeviceConnection {
        int sets, closes;
        boolean reject, failSet, failClose;
        byte[] raw = new byte[27];
        Connection(int product) {
            raw[0] = 18; raw[1] = 1;
            raw[8] = (byte) 0xd1; raw[9] = 0x18;
            raw[10] = (byte) product; raw[11] = 0x2d;
            raw[17] = 1; raw[18] = 9; raw[19] = 2; raw[23] = 1;
        }
        public byte[] getRawDescriptors() { return raw; }
        public int bulkTransfer(UsbEndpoint ep, byte[] data, int off, int n, int timeout) {
            throw new AssertionError("unexpected traffic");
        }
        public boolean setConfiguration(UsbConfiguration config) {
            check(config == (raw[10]==0 ? SINGLE : CONFIG) && ++sets == 1 && closes == 0);
            if (failSet) throw new IllegalStateException(PATH);
            return !reject;
        }
        public void close() {
            closes++;
            if (failClose) throw new IllegalStateException(PATH);
        }
    }

    private static final class Manager extends UsbManager {
        final Connection conn;
        final UsbDevice target;
        UsbDevice listed;
        int opens, lists;
        boolean allowed = true, revoke, detach, denyOpen, failOpen;
        Manager(int product) {
            target = device(product);
            listed = device(product); // New object each enumeration is normal.
            conn = new Connection(product);
        }
        public HashMap<String, UsbDevice> getDeviceList() {
            lists++;
            HashMap<String, UsbDevice> devices = new HashMap<>();
            if (listed != null) devices.put(PATH, listed);
            return devices;
        }
        public boolean hasPermission(UsbDevice d) { return allowed; }
        public UsbDeviceConnection openDevice(UsbDevice d) {
            check(allowed && d == listed && ++opens == 1);
            if (denyOpen) throw new SecurityException(PATH);
            if (detach) listed = null;
            if (revoke) allowed = false;
            return failOpen ? null : conn;
        }
        void expect(String status, int opens, int sets, int closes) {
            check(status.equals(UsbRearm.request(this, target)));
            check(this.opens == opens && conn.sets == sets && conn.closes == closes);
        }
    }

    public static void main(String[] args) {
        for (int sdk : new int[] {19, 20, 21, 24, 37}) {
            Build.VERSION.SDK_INT = sdk;
            for (int pid : new int[] {0x2d00, 0x2d01}) {
                Manager m = new Manager(pid);
                if (sdk < 21) {
                    m.expect("unsupported", 0, 0, 0);
                    check(m.lists == 0);
                } else {
                    m.expect("requested", 1, 1, 1);
                }
            }
        }
        Manager m = new Manager(0x2d01);
        check("invalid".equals(UsbRearm.request(null, m.target)));
        check("invalid".equals(UsbRearm.request(m, null)));
        for (UsbDevice other : new UsbDevice[] {
                new UsbDevice(PATH, 42, 0x05ac, 0x2d01, CONFIG),
                device(0x2d02), device(0x2d04), device(0x4ee1)}) {
            check("not_aoa".equals(UsbRearm.request(m, other)));
            check(m.opens == 0);
        }
        for (UsbDevice other : new UsbDevice[] {
                null, device(0x2d00), new UsbDevice(PATH, 99, 0x18d1, 0x2d01, CONFIG),
                new UsbDevice("other", 42, 0x18d1, 0x2d01, CONFIG),
                new UsbDevice(PATH, 42, 0x05ac, 0x2d01, CONFIG)}) {
            m.listed = other;
            m.expect("stale", 0, 0, 0);
        }
        for (UsbConfiguration[] configs : new UsbConfiguration[][] {
                {}, {null}, {new UsbConfiguration(0, AOA, ADB)}, {CONFIG, new UsbConfiguration(2)},
                {SINGLE}, {new UsbConfiguration(1,AOA,AOA)},
                {new UsbConfiguration(1,AOA,new UsbInterface(8,6,80))}}) {
            m.listed = new UsbDevice(PATH, 42, 0x18d1, 0x2d01, configs);
            m.expect("config", 0, 0, 0);
        }
        m = new Manager(0x2d01); m.allowed = false; m.expect("denied", 0, 0, 0);
        m = new Manager(0x2d01); m.denyOpen = true; m.expect("denied", 1, 0, 0);
        m = new Manager(0x2d01); m.failOpen = true; m.expect("open_failed", 1, 0, 0);
        m = new Manager(0x2d01); m.detach = true; m.expect("stale", 1, 0, 1);
        m = new Manager(0x2d01); m.revoke = true; m.expect("denied", 1, 0, 1);
        for (int index : new int[] {-2,-1,0,1,8,10,17,18,19,23}) {
            m = new Manager(0x2d01);
            if (index < 0) m.conn.raw = index == -2 ? null : new byte[18];
            else m.conn.raw[index]++;
            m.expect("mismatch", 1, 0, 1);
        }
        UsbCycle.user();
        UsbCycle.opened("accessory",100);
        UsbCycle.stop(2);
        android.os.SystemClock.now=500;
        m = new Manager(0x2d01); m.conn.reject = true; m.expect("rejected", 1, 1, 1);
        check(UsbCycle.manualUntil()==0);
        m = new Manager(0x2d01); m.conn.failSet = true; m.expect("error", 1, 1, 1);
        check(UsbCycle.manualUntil()==0);
        m = new Manager(0x2d01); m.conn.failClose = true; m.expect("requested", 1, 1, 1);
        check(UsbCycle.manualUntil()==4500);
        System.out.println("UsbRearm " + checks + " checks passed");
    }
}

package com.carmore.carlife;

import android.os.SystemClock;

public final class TouchTimingTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError(TouchTiming.summary());
    }
    public static void main(String[] args) {
        byte[] header = {0,0,0,6,0,0,0,8};
        check(TouchTiming.usb(header)==null);
        SessionHealth.open(2);
        for (int i=0;i<6;i++) {
            header[3]=(byte)i;
            check(TouchTiming.usb(header)==null);
        }
        header[3]=6;
        check(TouchTiming.usb(null)==null && TouchTiming.usb(new byte[3])==null);
        TouchTiming stats=TouchTiming.usb(header);
        check(stats!=null);
        SystemClock.now=2500;
        stats.acquired(0);
        SystemClock.now+=4;
        stats.complete(16);
        stats.down(2310,true);
        stats.down(2504,false);
        stats.acquired(2500);
        stats.complete(-1);
        String line=SessionHealth.due().finish();
        check(line.contains("downSeen=2 downBlocked=1 downMaxMs=194"));
        check(line.contains("usb6Count=2 usb6LockMs=2500 usb6WriteMs=4 usb6Errors=1"));
        SessionHealth.closed();
        SessionHealth.open(5);
        stats.complete(-1);
        check(TouchTiming.usb(header)==null && !TouchTiming.summary().contains("usb6Count="));
        SessionHealth.open(2);
        check(TouchTiming.usb(header)!=stats && TouchTiming.summary().contains("usb6Count=0"));
        System.out.println("Touch timing passed: 2500 ms lock vs 4 ms write, old session isolated");
    }
}

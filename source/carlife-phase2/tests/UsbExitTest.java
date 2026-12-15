package com.carmore.carlife;

import android.os.SystemClock;
import android.app.Activity;
import android.hardware.usb.*;
import java.util.HashMap;

public final class UsbExitTest {
    static int count;
    static void expect(boolean b) {
        if (!b) throw new AssertionError("exit "+(count+1));
        count++;
    }
    static final class Bus extends UsbManager {
        final HashMap<String,UsbDevice> inventory=new HashMap<>();
        public HashMap<String,UsbDevice> getDeviceList() {return new HashMap<>(inventory);}
        public boolean hasPermission(UsbDevice d) { throw new AssertionError("not an authorization"); }
        public UsbDeviceConnection openDevice(UsbDevice d) { throw new AssertionError("no I/O"); }
        UsbDevice device(int id,int vendor) {
            inventory.clear();
            UsbDevice dev=new UsbDevice("test"+id,id,vendor,0x4e11);
            inventory.put(dev.getDeviceName(),dev);
            return dev;
        }
    }
    public static void main(String[] args) {
        Activity view=new Activity();
        Bus bus=new Bus();
        view.service=bus;
        SystemClock.now=8000;
        UsbCycle.user();
        UsbDevice original=bus.device(42,0x18d1);
        UsbExit.fresh(view);
        expect(!UsbCycle.held() && UsbExit.attach(view,original,2)==1);
        UsbCycle.stop(2);
        UsbExit.pause(view,original);
        UsbCycle.user(); // simulate loss of in-memory state at RETURN_HOME
        SystemClock.now+=40;
        UsbDevice replacement=bus.device(43,0x18d1);
        expect(UsbExit.attach(view,replacement,2)==0 && UsbCycle.held());
        UsbExit.remember(view,12040);
        // Old bug: relaunch at +4041 ms cleared the stop even with the cable in.
        for(long ms:new long[]{4041,8264,9426,83780,600000}) {
            SystemClock.now=8000+ms;
            UsbCycle.user();
            UsbExit.fresh(view);
            expect(UsbCycle.held() && !UsbCycle.canScan(SystemClock.now));
            expect(UsbExit.attach(view,replacement,2)==0);
            expect(UsbExit.attach(view,original,3)==0);
            expect(UsbExit.attach(view,null,2)==0);
        }
        UsbDevice apple=bus.device(44,0x05ac);
        expect(UsbExit.attach(view,apple,2)==0);
        UsbDevice other=bus.device(45,0xffff);
        expect(UsbExit.attach(view,other,1)==0 && UsbCycle.held());
        UsbDevice phone=bus.device(46,0x18d1);
        expect(UsbExit.attach(view,phone,2)==2 && !UsbCycle.held());
        expect(UsbExit.attach(view,phone,2)==1); // duplicate dispatch isn't a second restart
        UsbExit.fresh(view);
        expect(!UsbCycle.held());
        UsbCycle.stop(2);
        UsbExit.pause(view,phone);
        UsbExit.choose(view);
        UsbExit.remember(view,SystemClock.now+4000); // late worker can't re-arm
        UsbExit.fresh(view);
        expect(!UsbCycle.held());
        UsbCycle.stop(2);
        UsbExit.pause(view,phone);
        SystemClock.now+=6000;
        UsbExit.removed(view,phone); // stale DETACHED while it is still present
        expect(UsbExit.attach(view,phone,2)==0);
        bus.inventory.clear();
        UsbExit.removed(view,phone);
        phone=bus.device(46,0x18d1);
        expect(UsbExit.attach(view,phone,2)==2);
        UsbCycle.stop(2);
        UsbExit.pause(view,phone);
        SystemClock.now+=4200;
        UsbExit.choose(view);
        expect(UsbCycle.canScan(SystemClock.now));
        UsbExit.fresh(view);
        expect(!UsbCycle.held());
        view.denied=true;
        UsbCycle.stop(2);
        UsbExit.pause(view,phone);
        UsbExit.fresh(view);
        expect(UsbCycle.held());
        UsbExit.choose(view);
        expect(!UsbCycle.held());
        System.out.println("USB exit checks passed: "+count);
    }
}

package com.carmore.carlife;

import android.hardware.usb.UsbDevice;
import android.os.SystemClock;

/** Replay scans, not USB requests. No physical device is accessed. */
public final class UsbEnumerationTest {
    private static int checks;
    private static final int VID = 0x18d1, PID = 0x4e11;
    private static final UsbDevice SOURCE = phone(1);
    private static final UsbDevice NEW = phone(2);
    private static final UsbDevice OTHER = phone(3);

    private static UsbDevice phone(int id) {
        return new UsbDevice("ephemeral-" + id, id, VID, PID);
    }

    private static void expect(boolean value) {
        if (!value) throw new AssertionError("USB enumeration check " + (checks+1));
        checks++;
    }

    private static boolean sample(UsbEnumeration wait, long at, UsbDevice... devices) {
        SystemClock.now = at;
        wait.begin();
        for (UsbDevice device : devices) wait.observe(device, 2, false);
        return wait.wake();
    }

    private static UsbEnumeration start() {
        UsbEnumeration.reset();
        UsbEnumeration wait = new UsbEnumeration(SOURCE);
        expect(!sample(wait, 0, SOURCE));
        expect(!sample(wait, 300));
        return wait;
    }

    private static void noWake(UsbDevice device, int priority, boolean ignored) {
        UsbEnumeration wait = start();
        for (int time = 600; time < 12000; time += 300) {
            SystemClock.now = time;
            wait.begin();
            wait.observe(device, priority, ignored);
            expect(!wait.wake());
        }
    }

    public static void main(String[] args) {
        UsbEnumeration wait = start();
        for (int time=600; time<2100; time+=300)
            expect(!sample(wait, time, phone(2))); // wrapper instance need not be stable
        expect(!sample(wait, 2099, NEW));
        expect(sample(wait, 2100, NEW));
        expect(!sample(wait, 2400, NEW));
        // More waits and changed USB paths are not new user requests.
        UsbEnumeration next = new UsbEnumeration(NEW);
        expect(!sample(next, 2600, NEW));
        for (int time=3000; time<15000; time+=300)
            expect(!sample(next, time, OTHER));

        // Explicit reset gives a new wait one chance. Old wait cannot consume it.
        UsbEnumeration.reset();
        expect(!sample(next, 15000, OTHER));
        wait = new UsbEnumeration(SOURCE);
        expect(!sample(wait, 16000));
        for (int time=16300; time<17800; time+=300)
            expect(!sample(wait, time, NEW));
        expect(sample(wait, 17800, NEW));

        noWake(SOURCE, 2, false);
        noWake(NEW, 2, true);
        noWake(NEW, 1, false);
        noWake(NEW, 0, false);
        noWake(new UsbDevice("another", 10, VID, PID+1), 2, false);
        noWake(new UsbDevice("another", 10, VID+1, PID), 2, false);

        // A second phone present from the first snapshot must not be mistaken
        // for a newly enumerated copy after the original disappears.
        UsbEnumeration.reset();
        wait = new UsbEnumeration(SOURCE);
        expect(!sample(wait, 0, SOURCE, NEW));
        for (int t=300; t<5000; t+=300) expect(!sample(wait, t, NEW));
        UsbEnumeration.reset();
        wait = new UsbEnumeration(SOURCE);
        for (int t=0; t<5000; t+=300) expect(!sample(wait, t, NEW));

        wait = start();
        for (int t=600; t<5000; t+=300) expect(!sample(wait, t, NEW, OTHER));
        wait = start();
        for (int t=600; t<5000; t+=300) expect(!sample(wait, t, NEW, SOURCE));
        wait = start();
        for (int t=600; t<5000; t+=300) expect(!sample(wait, t));
        wait = start();
        for (int t=600; t<5000; t+=300) expect(!sample(wait, t, t%600==0 ? NEW : OTHER));

        // Neither a large scheduler gap nor an empty/missing sample counts
        // toward stability.
        wait = start();
        expect(!sample(wait, 600, NEW));
        expect(!sample(wait, 2300, NEW));
        expect(!sample(wait, 2600, NEW));
        expect(!sample(wait, 2900));
        for (int t=3200; t<4700; t+=300) expect(!sample(wait, t, NEW));
        expect(sample(wait, 4700, NEW));

        // An unrelated non-candidate (e.g. Apple) does not count as the phone.
        wait = start();
        UsbDevice apple = new UsbDevice("other", 7, 0x05ac, 1);
        for (int t=600; t<=2100; t+=300) {
            SystemClock.now=t;
            wait.begin();
            wait.observe(apple, 0, false);
            wait.observe(NEW, 2, false);
            expect(wait.wake() == (t==2100));
        }
        System.out.println("USB enumeration checks passed: "+checks);
    }
}

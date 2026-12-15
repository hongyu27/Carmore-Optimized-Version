package com.carmore.carlife;

public final class UsbCycleTest {
    private static int checks;
    private static void check(boolean b) {
        if (!b) throw new AssertionError("USB cycle " + (checks+1));
        checks++;
    }
    public static void main(String[] args) {
        UsbCycle.user();
        check(!UsbCycle.held());
        // Synthetic replay, with durations from the short sessions in the log.
        long start = 1000;
        int[] ages = {2038, 2020, 2041};
        for (int i = 0; i < ages.length; i++) {
            UsbCycle.opened("current", start);
            check(!UsbCycle.detached("different"));
            long now = start + ages[i];
            long delay = UsbCycle.loss(2, now, 0);
            if (i < 2) {
                check(delay == (i == 0 ? 750 : 2000));
                check(!UsbCycle.canScan(now + delay - 1));
                check(!attach("current"));
                check(UsbCycle.canScan(now + delay));
            }
            start = now + delay + 250;
        }
        check(UsbCycle.held() && UsbCycle.exhausted());
        check(!UsbCycle.canScan(start + 100000));
        check(!attach("current"));
        java.util.Map<String, Object> both = new java.util.HashMap<>();
        both.put("current", new Object());
        both.put("other", new Object());
        check(!UsbCycle.attach("other", both, 0));
        check(UsbCycle.exhausted());
        check(UsbCycle.detached("current"));
        check(!UsbCycle.held());
        check(UsbCycle.canScan(start + 1));
        check(!attach("normal"));
        check(!UsbCycle.detached("normal")); // expected normal -> AOA change
        UsbCycle.opened("accessory", start);
        UsbCycle.receivedPacket();
        check(!UsbCycle.detached("normal"));
        check(UsbCycle.loss(2, start+48086, 0)==0);
        UsbCycle.opened("current", start+50000);
        check(UsbCycle.detached("current"));
        check(UsbCycle.loss(2, start+51000, 0)==0);
        check(UsbCycle.canScan(start+51000));
        UsbCycle.opened("current", start+53000);
        UsbCycle.stop(2);
        check(UsbCycle.held() && !UsbCycle.exhausted());
        check(!attach("current"));
        check(!UsbCycle.detached("old"));
        check(!attach("other"));
        check(UsbCycle.loss(2, start+55000, 0)==0);
        check(!UsbCycle.canScan(Long.MAX_VALUE));
        check(UsbCycle.detached("current"));
        check(UsbCycle.held()); // detach alone is not permission to connect
        check(attach("fresh"));
        check(!attach("fresh"));
        check(UsbCycle.canScan(start + 56000));
        UsbCycle.stop(5);
        check(!attach("other"));
        check(UsbCycle.held());
        check(UsbCycle.loss(5, start, 3456)==3456);
        UsbCycle.user();
        check(!UsbCycle.held());
        UsbCycle.opened("current", start);
        UsbCycle.stop(2);
        UsbCycle.user();
        check(UsbCycle.canScan(start+30));
        UsbCycle.opened("current", start+30);
        check(UsbCycle.loss(2, start+2500, 0)==750);
        check(UsbCycle.detached("current"));
        check(UsbCycle.canScan(start+2501));
        // A local connection without a single full inbound USB packet is not a
        // successful long session. Do not reset the failure counter at 15 s.
        for (long delay : new long[]{750, 2000, 0}) {
            start += 20000;
            UsbCycle.opened("silent", start);
            check(UsbCycle.loss(2, start + 15054, 0) == delay);
        }
        check(UsbCycle.exhausted());
        check(UsbCycle.detached("silent"));
        check(!UsbCycle.held());
        System.out.println("USB cycle checks passed: " + checks);
    }
    private static boolean attach(String key) {
        return UsbCycle.attach(key, java.util.Collections.singletonMap(key, new Object()), 0);
    }
}

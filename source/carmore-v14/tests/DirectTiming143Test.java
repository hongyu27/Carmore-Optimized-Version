// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Simulated monotonic clock. The frames flow through the production SPP reader. */
public final class DirectTiming143Test implements Exchange.Port {
    private static final long BASE=873467L;
    private final DirectTiming143 timing=new DirectTiming143();
    private final Exchange exchange=new Exchange(this,1,"CAR");
    private final List<Long> sent=new ArrayList<>();
    private long now=BASE;
    private int accepted;
    private int moved;

    public void onInfo() {}
    public void onTarget() {}
    public void onStatus(int code) {}
    public void onIp(String ip) {
        if (ip.isEmpty()) {
            if (timing.empty()) moved++;
        } else if (timing.canWrite(timing.count())) {
            timing.finish();
            accepted++;
        }
    }
    public void send(byte[] data)throws IOException {
        Wire.Frame frame=Wire.read(new ByteArrayInputStream(data));
        if (frame.id==0x108006) {
            assert frame.payload.length==0;
            sent.add(now-BASE);
        }
    }
    private void start()throws IOException {
        exchange.read(Wire.read(new ByteArrayInputStream(new byte[]{0,0,0,0,0,16,0,1})));
        exchange.read(Wire.read(new ByteArrayInputStream(new byte[]{0,0,0,0,0,16,0,4})));
    }
    private void phone(String ip)throws IOException {
        byte[] value=ip.getBytes(StandardCharsets.US_ASCII);
        byte[] frame=Arrays.copyOf(new byte[]{0,(byte)(2+value.length),0,0,0,16,0,7,10,(byte)value.length},10+value.length);
        System.arraycopy(value,0,frame,10,value.length);
        exchange.read(Wire.read(new ByteArrayInputStream(frame)));
    }
    private void probe()throws IOException {
        int prior=timing.count();
        int ticket=timing.probe(now);
        assert ticket>0 && !timing.canWrite(prior) && timing.canWrite(ticket);
        exchange.request();
    }
    private static void deadlines(boolean pending) throws IOException {
        DirectTiming143Test t=new DirectTiming143Test();
        t.start();
        t.phone("192.168.49.23"); // unsolicited address
        assert t.accepted==0 && !t.timing.empty();
        for(int i=0;i<5;i++) {
            t.probe();
            if (pending) {
                t.now+=70;
                t.phone("");
                t.phone(""); // repeated notifications must not move the timer twice
            }
            t.now+=t.timing.delay(t.now);
        }
        assert t.sent.equals(pending ? Arrays.asList(0L,1000L,2000L,3500L,5200L)
                                     : Arrays.asList(0L,1300L,2600L,3900L,5200L)) : t.sent;
        assert t.moved==(pending ? 1:0);
        assert t.now==BASE+8200 && t.timing.probe(t.now)==0;
        assert t.timing.count()==5;
    }
    private static void latePush(long delay) throws IOException {
        DirectTiming143Test t=new DirectTiming143Test();
        t.start();
        t.probe();
        t.phone("");
        t.now+=delay;
        t.phone("192.168.49.23");
        t.phone("192.168.49.23");
        t.phone("");
        assert t.accepted==1 && !t.timing.canWrite(1);
        assert t.timing.probe(t.now+2000)==0 && t.sent.size()==1;
    }
    public static void main(String[] args)throws Exception {
        deadlines(false);
        deadlines(true);
        latePush(1);
        latePush(999);
        DirectTiming143 c=new DirectTiming143();
        c.probe(BASE);
        assert c.empty() && c.delay(BASE+1200)==0;
        assert c.probe(BASE+1200)==2 && c.delay(BASE+1200)==1000;
        assert c.probe(BASE+5050)==3 && c.delay(BASE+5050)==1000;
        assert c.probe(BASE+8201)==0;
        c.finish();
        assert !c.canWrite(3) && !c.empty() && c.probe(BASE+8500)==0;
        DirectTiming143 cancelled=new DirectTiming143();
        cancelled.finish();
        assert cancelled.probe(BASE)==0 && !cancelled.canWrite(0);
        DirectTiming143 focus=new DirectTiming143();
        assert focus.focusDelay(BASE,true)==0;
        assert focus.focusDelay(BASE+20,false)==100;
        assert focus.focusDelay(BASE+130,true)==0;
        DirectTiming143 expired=new DirectTiming143();
        assert expired.focusDelay(BASE,false)==100;
        assert expired.focusDelay(BASE+1195,false)==5;
        assert expired.focusDelay(BASE+1200,true)<0;
        assert expired.focusDelay(BASE+1201,false)<0;
        System.out.println("PASS 143 SPP empty, silent, late and duplicate replies, cancel, queued writes, focus deadlines");
    }
}

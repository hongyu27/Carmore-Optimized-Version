package com.carmore.carlife;

import android.os.SystemClock;
import java.util.Collections;
import static com.carmore.carlife.UsbPipeTest.*;

public final class UsbSessionTest {
    static int count;
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError("session check " + (count+1));
        count++;
    }

    static final byte[] REQUEST = {0,4,0,0,0,1,(byte)128,1,8,1,16,0};
    static final byte[] ANSWER = {0,2,0,0,0,1,0,2,8,1};
    static final byte[] OTHER = {0,8,0,0,0,1,0,0x37,1,2,3,4,5,6,7,8};
    static void startVersion(Fake f) {
        expect(UsbPipe.write(f,OUT,new byte[]{0,0,0,1,0,0,0,12},REQUEST,12)==20);
    }
    static boolean forward(Fake f,int channel,byte[] payload) {
        byte[] src = new byte[8+payload.length];
        src[3]=(byte)channel;
        src[7]=(byte)payload.length;
        System.arraycopy(payload,0,src,8,payload.length);
        f.stream=src;
        f.total=0;
        expect(f.head()==8 && f.read(new byte[payload.length])==payload.length);
        return UsbPipe.forward(f);
    }
    public static void main(String[] args) {
        SystemClock.now=100000;
        Fake f=new Fake().start();
        expect(!forward(f,1,ANSWER)); // previous session, before our request
        f=new Fake().start();
        expect(!forward(f,2,new byte[20]));
        expect(!forward(f,3,new byte[12]));
        startVersion(f);
        expect(forward(f,1,OTHER));
        expect(forward(f,6,OTHER));
        for(int i=0;i<447;i++) expect(!forward(f,2+i%4,new byte[12]));
        SystemClock.now+=5999;
        expect(!UsbPipe.expired(f));
        expect(forward(f,1,ANSWER));
        expect(forward(f,2,new byte[12]));
        SystemClock.now+=120000;
        expect(!UsbPipe.expired(f) && UsbPipe.plan(f)==null);
        expect(UsbCycle.loss(2,SystemClock.now,0)==0);
        expect(f.has("earlyMedia=449") && f.has("id=10037"));
        UsbPipe.end(f);

        f=new Fake().start();
        startVersion(f);
        byte[] broken=ANSWER.clone();
        broken[1]=3;
        expect(forward(f,1,broken));
        broken=ANSWER.clone();
        broken[8]=0;
        expect(!forward(f,1,broken));
        expect(!forward(f,3,ANSWER)); // a non-command cannot acknowledge the handshake
        SystemClock.now+=6000;
        expect(UsbPipe.expired(f));
        expect(UsbCycle.loss(2,SystemClock.now,0)==750);
        UsbPipe stale=UsbPipe.plan(f);
        expect(stale!=null);
        UsbPipe.end(f);
        stale.rearm(null,null);
        stale.rearm(null,null);
        expect(f.has("reason=early-media"));
        expect(!f.has("private-"));
        // Same failed session after reopening: one automatic configuration request only.
        UsbCycle.opened("private-path",SystemClock.now+=2000);
        UsbPipe.begin(f,IN,OUT,f);
        startVersion(f);
        expect(!forward(f,2,OTHER));
        SystemClock.now+=9000;
        expect(UsbPipe.expired(f));
        expect(UsbCycle.loss(2,SystemClock.now,0)==2000);
        expect(UsbPipe.plan(f)==null);
        UsbPipe.end(f);

        f=new Fake().start();
        startVersion(f);
        SystemClock.now+=6000;
        expect(!UsbPipe.expired(f)); // slow startup, no evidence of old media
        SystemClock.now+=6000;
        expect(UsbPipe.expired(f) && UsbPipe.plan(f)==null);
        UsbPipe.end(f);
        f=new Fake().start();
        SystemClock.now+=15000;
        expect(UsbPipe.expired(f) && UsbPipe.plan(f)==null);
        UsbPipe.end(f);

        // The 120 log contained six full-budget version header timeouts, 0/0.
        Fake blocked=new Fake().start(-1);
        blocked.elapsed=4517;
        expect(UsbPipe.write(blocked,OUT,new byte[]{0,0,0,1,0,0,0,12},REQUEST,12)==-1);
        expect(UsbPipe.plan(blocked)!=null && UsbPipe.plan(blocked)==null);
        expect(blocked.has("first version header timed out"));
        UsbPipe.end(blocked);
        UsbCycle.opened("private-path",SystemClock.now+=2000);
        UsbPipe.begin(blocked,IN,OUT,blocked);
        expect(UsbPipe.write(blocked,OUT,new byte[]{0,0,0,1,0,0,0,12},REQUEST,12)==-1);
        expect(UsbPipe.plan(blocked)==null);
        UsbPipe.end(blocked);
        for(int mode=0;mode<5;mode++) {
            Fake fail=new Fake().start(-1);
            fail.elapsed=4500;
            if(mode==0) fail.elapsed=40; // unplug
            if(mode==1) {fail.elapsed=0; fail.results=new int[]{3,-1};}
            if(mode==2) {
                fail.elapsed=0; fail.results=new int[]{};
                expect(!forward(fail,2,new byte[12]));
                fail.elapsed=4600;
            }
            if(mode==3) UsbCycle.stop(2);
            if(mode==4) fail.fail=true;
            expect(UsbPipe.write(fail,OUT,new byte[]{0,0,0,1,0,0,0,12},REQUEST,12)==-1);
            expect(UsbPipe.plan(fail)==null);
            UsbPipe.end(fail);
        }

        Fake old=new Fake().start();
        UsbPipe.manual(old,false);
        UsbPipe exit=UsbPipe.plan(old);
        expect(exit!=null);
        UsbPipe.end(old);
        f=new Fake().start();
        exit.rearm(null,null);
        expect(!old.has("reason=exit"));
        UsbPipe.manual(old,false);
        expect(!UsbPipe.expired(old) && !UsbPipe.forward(old) && UsbPipe.plan(f)==null);
        UsbPipe.manual(f,true);
        expect(UsbPipe.plan(f)!=null);
        UsbPipe.end(f);

        UsbCycle.user();
        UsbCycle.opened("A",100);
        UsbCycle.stop(2);
        UsbCycle.reconfiguring(500);
        expect(UsbCycle.detached("A"));
        expect(!UsbCycle.attach("B",Collections.singletonMap("B",true),750));
        expect(UsbCycle.held());
        expect(UsbCycle.attach("C",Collections.singletonMap("C",true),6000));
        expect(UsbCycle.canScan(6000));
        expect(UsbCycle.retryClick(7000) && !UsbCycle.retryClick(7100));
        expect(UsbCycle.retryClick(10000));
        System.out.println("USB session checks passed: "+count);
    }
}

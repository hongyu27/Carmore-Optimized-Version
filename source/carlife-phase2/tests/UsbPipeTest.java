package com.carmore.carlife;

import android.hardware.usb.*;
import android.os.SystemClock;
import java.util.*;

public final class UsbPipeTest {
    static int checks;
    static void check(boolean b) {
        checks++;
        if (!b) throw new AssertionError("pipe check " + checks);
    }
    static final UsbEndpoint IN = new UsbEndpoint(), OUT = new UsbEndpoint();
    static final UsbPipe.Guard LIVE = () -> true;
    static final byte[] H = {0,0,0,2,0,0,0,8};
    static final class Fake extends UsbDeviceConnection implements UsbPipe.Events {
        StringBuilder log = new StringBuilder();
        List<Integer> offsets = new ArrayList<>(), timeouts = new ArrayList<>();
        int[] results = {};
        byte[] stream;
        int elapsed, total, largest;
        boolean stop, fail, detachOnCall;
        public void event(String s) { log.append(s).append('\n'); }
        public boolean active() { return !stop; }
        public boolean validReply(byte[] data, int n) { return n == 10 && data[8] == 8; }
        public void rememberExit(long until) { }
        public int bulkTransfer(UsbEndpoint ep, byte[] b, int off, int n, int timeout) {
            if (timeout<=0 || off<0 || off+n>b.length || n<=0)
                throw new AssertionError("unsafe transfer bounds");
            int i=offsets.size();
            offsets.add(off);
            timeouts.add(timeout);
            largest=Math.max(largest,n);
            if (fail) throw new IllegalStateException("private-serial");
            if (detachOnCall) stop=true;
            SystemClock.now+=Math.min(elapsed,timeout);
            if (elapsed>timeout) return -1;
            int count=i<results.length ? results[i] : n;
            if (ep==IN && count>0 && count<=n) {
                for(int j=0;j<count;j++) b[off+j]=stream==null ? (byte)((total+j)%251) : stream[total+j];
                total+=count;
            }
            return count;
        }
        Fake start(int... script) {
            UsbCycle.user();
            UsbCycle.opened("private-path", SystemClock.now);
            UsbPipe.begin(this, IN, OUT, this);
            results=script;
            return this;
        }
        int read(byte[] buf) { return UsbPipe.body(this,IN,buf,buf.length,LIVE); }
        int head() { return UsbPipe.header(this,IN,new byte[8],8,LIVE); }
        int send() { return UsbPipe.write(this,OUT,H,new byte[8],8); }
        boolean has(String s) {return log.indexOf(s)>=0;}
    }

    public static void main(String[] args) {
        for (int sdk : new int[]{19,24,27,28,37}) {
            android.os.Build.VERSION.SDK_INT=sdk;
            Fake f = new Fake().start(1200,0,123);
            byte[] frame = new byte[65539];
            check(f.read(frame)==frame.length);
            check(f.largest==16384);
            for (int j=0;j<frame.length;j++) {
                if(frame[j]!=(byte)(j%251)) throw new AssertionError("loss or duplication at "+j);
            }
            // Bytes without a command header are no evidence of a version reply.
            check(UsbCycle.loss(2,SystemClock.now+9000,0)==750);
            check(!f.has("private-path"));
        }
        // Two frames, both with an eight-byte payload. Boundaries must survive
        // short positive reads and a zero-length USB packet in the middle.
        Fake f = new Fake().start(2,6,4,0,4,8,8);
        f.stream=new byte[]{0,0,0,1,0,0,0,8, 1,2,3,4,5,6,7,8,
                            0,0,0,2,0,0,0,8, 8,7,6,5,4,3,2,1};
        byte[] data=new byte[8];
        check(f.head()==8 && f.read(data)==8 && data[0]==1 && data[7]==8);
        check(f.head()==8 && f.read(data)==8 && data[0]==8 && data[7]==1);
        check(f.has("first IN packet ch=1") && f.has("first IN packet ch=2"));
        check(f.total==32 && f.largest==8);
        f=new Fake().start();
        f.elapsed=2600;
        check(f.read(new byte[900])==900 && f.has("slow IN"));
        f = new Fake().start(128,-1);
        check(f.read(new byte[55555])==-1 && f.offsets.size()==2);
        check(f.has("IN body") && f.has("done=128") && f.has("rc=-1"));
        check(f.send()==-1 && f.offsets.size()==2);
        f = new Fake().start(4,-1);
        check(f.head()==-2 && f.offsets.size()==2);
        check(f.head()<0 && f.offsets.size()==2);
        f = new Fake().start(-1,-1,8);
        check(f.head()==-1 && f.head()==-1 && f.head()==8);
        check(!f.has("failed") && f.has("header wait"));
        f = new Fake().start(0,0,0,0,0,0,0,0);
        check(f.read(new byte[8])==-1 && f.offsets.size()<=6);
        f = new Fake().start(9);
        check(f.read(new byte[8])==-1);
        f = new Fake().start(3,5,2,6);
        check(f.send()==16);
        check(f.offsets.equals(Arrays.asList(0,3,0,2)));
        f = new Fake().start(8,-1);
        check(f.send()==-1 && f.offsets.size()==2);
        check(f.has("OUT body") && f.has("ch=2"));
        f = new Fake().start(-1);
        check(f.send()==-1 && f.offsets.size()==1 && f.has("OUT header"));
        f = new Fake().start();
        f.elapsed=2100;
        check(f.send()==16 && f.timeouts.get(1)==2400);
        f = new Fake().start();
        f.elapsed=2600;
        check(f.send()==-1 && f.timeouts.get(1)==1900);
        f = new Fake().start();
        SystemClock.now+=9000;
        check(f.send()==16 && f.timeouts.get(0)==2000);
        f = new Fake().start();
        f.detachOnCall=true;
        check(f.read(new byte[90000])==-1 && f.offsets.size()==1);
        f = new Fake().start();
        f.fail=true;
        check(f.read(new byte[10])==-1 && f.has("IllegalStateException") && !f.has("private-serial"));
        f = new Fake().start();
        check(UsbPipe.body(f,IN,new byte[8],8,()->false)==-1 && f.offsets.isEmpty());
        Fake next=new Fake().start();
        UsbPipe.end(f);
        check(f.send()==-1 && f.offsets.isEmpty() && next.send()==16);
        for(int j=0;j<250;j++) if(next.send()!=16) throw new AssertionError();
        check(next.log.length()<1200);
        UsbPipe.end(next);
        check(next.has("summary") && next.send()==-1);
        System.out.println("USB pipe checks passed: "+checks);
    }
}

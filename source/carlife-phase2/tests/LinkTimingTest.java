package com.carmore.carlife;

import android.os.SystemClock;
import static com.carmore.carlife.UsbPipeTest.*;
import static com.carmore.carlife.UsbSessionTest.*;

/** Run the deployed packet handlers against synthetic, device-free transfers. */
public final class LinkTimingTest {
    private static int checked;
    private static void verify(boolean ok) {
        if (!ok) throw new AssertionError("link timing " + (checked+1));
        checked++;
    }
    private static final byte[] INFO = {0,2,0,0,0,1,0,4,8,1};
    private static final byte[] SIZE = {0,2,0,0,0,1,0,8,8,1};
    private static final byte[] FRAME = {0,0,0,3,0,0,0,0,0,2,0,1,9,8,7};

    public static void main(String[] args) {
        long start = SystemClock.now = 5200000000L;
        Fake f=new Fake().start();
        // The old stream still has video and unsolicited packets queued.
        verify(!forward(f,2,FRAME));
        verify(!forward(f,1,ANSWER));
        verify(forward(f,1,INFO));
        SystemClock.now+=11;
        startVersion(f);
        SystemClock.now+=3;
        verify(forward(f,1,ANSWER));
        byte[] invalid=SIZE.clone();
        invalid[0]=1;
        verify(forward(f,1,invalid));
        verify(forward(f,4,INFO));
        SystemClock.now+=2;
        verify(forward(f,1,INFO));
        SystemClock.now+=4;
        verify(forward(f,1,INFO));
        verify(forward(f,1,SIZE));
        byte[] heartbeat=FRAME.clone();
        heartbeat[11]=2;
        verify(forward(f,2,heartbeat));
        byte[] broken=FRAME.clone();
        broken[3]=50;
        verify(forward(f,2,broken));
        verify(forward(f,2,new byte[1]));
        verify(!f.has("stages "));
        SystemClock.now+=99;
        verify(forward(f,2,FRAME));
        verify(f.has("stages at=first-video sentMs=11 replyMs=14 infoMs=16 sizeMs=20 videoMs=119"));
        SystemClock.now+=100;
        for(int k=0;k<100;k++) verify(forward(f,2,FRAME));
        verify(f.log.indexOf("at=first-video")==f.log.lastIndexOf("at=first-video"));
        verify(forward(f,3,INFO));
        verify(forward(f,5,INFO));
        verify(UsbPipe.write(f,OUT,new byte[]{0,0,0,5,0,0,0,10},INFO,10)==18);
        UsbPipe.manual(f,false);
        UsbPipe.end(f);
        verify(f.has("stages at=close end=manual-exit sentMs=11 replyMs=14 infoMs=16 sizeMs=20 videoMs=119"));
        verify(f.has("mediaIn=true ttsIn=true vrIn=true vrOut=true"));
        verify(!f.has("private-") && !f.has("rendered") && !f.has("decoded"));
        Fake old=f;
        f=new Fake().start();
        UsbPipe.end(old);
        UsbPipe.manual(old,false);
        verify(!f.has("stages "));
        UsbPipe.end(f);
        verify(f.has("end=unknown sentMs=-1 replyMs=-1 infoMs=-1 sizeMs=-1 videoMs=-1"));
        verify(f.has("mediaIn=false ttsIn=false vrIn=false vrOut=false"));
        for (int mask=0;mask<16;mask++) {
            f=new Fake().start();
            startVersion(f);
            verify(forward(f,1,ANSWER));
            // No device info is required. Encoder settings may arrive before it.
            verify(forward(f,1,SIZE));
            SystemClock.now+=4;
            verify(forward(f,2,FRAME));
            verify(f.has("infoMs=-1 sizeMs=0 videoMs=4"));
            for(int k=0;k<3;k++) if ((mask & (1<<k))!=0) verify(forward(f,k+3,INFO));
            if ((mask&8)!=0) verify(UsbPipe.write(f,OUT,new byte[]{0,0,0,5,0,0,0,10},INFO,10)==18);
            UsbPipe.manual(f,true);
            UsbPipe.end(f);
            verify(f.has("end=manual-retry"));
            verify(f.has("mediaIn="+((mask&1)!=0)+" ttsIn="+((mask&2)!=0)+
                    " vrIn="+((mask&4)!=0)+" vrOut="+((mask&8)!=0)));
        }
        f=new Fake().start();
        startVersion(f);
        SystemClock.now+=12000;
        verify(UsbPipe.expired(f));
        UsbPipe.end(f);
        verify(f.has("end=version-timeout"));
        f=new Fake().start(-1);
        f.elapsed=4500;
        verify(UsbPipe.write(f,OUT,new byte[]{0,0,0,1,0,0,0,12},REQUEST,12)==-1);
        UsbPipe.end(f);
        verify(f.has("end=first-header-timeout"));
        f=new Fake().start(-1);
        verify(f.send()==-1);
        UsbPipe.end(f);
        verify(f.has("end=io-error"));
        f=new Fake().start(-1);
        verify(f.send()==-1);
        UsbPipe.manual(f,false);
        UsbPipe.end(f);
        verify(f.has("end=manual-exit") && !f.has("end=io-error"));
        verify(SystemClock.now>start);
        System.out.println("USB stage timing checks passed: "+checked);
    }
}

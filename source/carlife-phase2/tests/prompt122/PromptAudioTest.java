package com.carmore.carlife;
import android.media.AudioTrack;
import android.os.Build;
import android.os.SystemClock;

public final class PromptAudioTest {
    static int checks;
    static void ok(boolean b) { checks++; if (!b) throw new AssertionError("check "+checks); }
    static final byte[] frame=new byte[16];
    static void checkWrite(int sdk,int received,int requested,boolean eligible) {
        Build.VERSION.SDK_INT=sdk;
        AudioTrack t=new AudioTrack();
        PromptAudio p=PromptAudio.begin(0,t);
        p.before(t);
        ok(p.wrote(t,requested,received)==eligible);
        if(eligible) {
            p.tail(t,frame,received,requested);
            ok(t.offset==received && t.size==requested-received);
        }
        ok(t.calls==(eligible?1:0));
        if(sdk<24) ok(t.reads==0);
    }
    public static void main(String[] args) {
        AudioTrack t=new AudioTrack();
        ok(PromptAudio.begin(1,t)==null && PromptAudio.begin(-1,t)==null);
        ok(PromptAudio.begin(0,null)==null);
        for(int api:new int[]{19,21,22,23,24,37}) {
            for(int rc=-7;rc<19;rc++)
                checkWrite(api,rc,16,api>=23 && rc>0 && rc<16 && rc%4==0);
            checkWrite(api,8,15,false);
        }
        SystemClock.now=200;
        t.underruns=9;
        PromptAudio p=PromptAudio.begin(0,t);
        p.blocked();
        SystemClock.now+=12;
        p.before(t);
        SystemClock.now+=11;
        ok(p.wrote(t,16,8));
        p.tail(t,frame,8,16);
        p.tail(t,frame,8,16);
        ok(t.calls==1);
        SystemClock.now+=80;
        p.before(t);
        SystemClock.now+=2;
        t.underruns++;
        ok(!p.wrote(t,16,16));
        SystemClock.now+=500;
        t.underruns+=3;
        p.before(t);
        ok(!p.wrote(t,16,0));
        String s=p.summary();
        for(String label:new String[]{"firstMs=12","headGapMs=80","headWriteMs=11",
                "headUnderruns=1","short=1","recoveredB=8","blocked=1","zero=1"})
            ok(s.contains(label));
        for(int state=0;state<8;state++) {
            t=new AudioTrack(); t.unsupported=true;
            p=PromptAudio.begin(0,t);
            p.before(t); ok(p.wrote(t,16,8));
            if(state==0)t.play=2;
            if(state==1)t.released=true;
            if(state==2)t.rc=0;
            if(state==3)t.rc=-1;
            if(state==4)t.rc=4;
            if(state==5)t.rc=9;
            p.tail(state==6?new AudioTrack():t, state==7?new byte[8]:frame,8,16);
            ok(t.calls==(state==0 || state>=6?0:1));
            s=p.summary();
            ok(s.contains("headUnderruns=-1") && !s.contains("private"));
            ok(s.contains("recoveredB="+(state==4?4:0)));
        }
        t=new AudioTrack(); t.format=3;t.channels=1;
        p=PromptAudio.begin(0,t);
        p.before(t);ok(p.wrote(t,16,1));
        t.format=0;
        p=PromptAudio.begin(0,t);
        p.before(t);ok(!p.wrote(t,16,8));
        ok(!p.wrote(t,16,-6));
        ok(p.summary().contains("negative=1"));
        System.out.println("Prompt audio checks passed: "+checks);
    }
}

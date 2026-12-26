package com.carmore.p1;

import java.util.*;
import java.io.*;

/** Repeatable control-channel tests using the actual port and wire code. */
public final class ExchangeTest implements Exchange.Port {
    private static final String INFO = "0000000000100001";
    private static final String TARGET = "0000000000100004";
    private static final String IP = "000f0000001000070a0d3139322e3136382e34392e3233";
    private static final String EMPTY = "00020000001000070a00";
    private final List<String> actions = new ArrayList<>();
    private Exchange state;
    private boolean closed;
    private int assertions;
    private void check(boolean test) {
        assertions++;
        if (!test) throw new AssertionError(actions);
    }
    private void accept(String hex) throws IOException {
        byte[] data = new byte[hex.length()/2];
        for (int i=0;i<data.length;i++) data[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        ByteArrayInputStream stream = new ByteArrayInputStream(data);
        while (stream.available()>0) state.read(Wire.read(stream));
    }
    public void send(byte[] data) throws IOException {
        if (closed) throw new EOFException();
        StringBuilder b = new StringBuilder();
        for (byte v:data) b.append(String.format(Locale.ROOT,"%02x",v & 255));
        actions.add(b.toString());
    }
    public void onInfo() { actions.add("info"); }
    public void onTarget() { actions.add("offer"); }
    public void onIp(String ip) { actions.add("peer="+ip); }
    public void onStatus(int value) { actions.add("status="+value); }
    private void scenario(int band) throws IOException {
        String info = "00040000001080020803100"+band;
        String name = "00070000001080050a034341521200";
        actions.clear();
        closed=false;
        state = new Exchange(this,band,"CAR");
        accept(IP+EMPTY);
        check(actions.isEmpty());
        try { state.request(); throw new AssertionError(); } catch (IOException expected) { check(true); }
        try { accept(TARGET); throw new AssertionError(); } catch (IOException expected) { check(true); }
        accept(INFO+INFO+"0000000000100011"+TARGET+TARGET);
        check(actions.equals(Arrays.asList(info,"info",info,name,"offer",name)));
        accept(IP);
        check(actions.size()==6);
        state.request();
        accept("00020000001000080803"+EMPTY);
        state.request();
        accept(IP);
        check(actions.subList(6,11).equals(Arrays.asList("0000000000108006","status=3","peer=",
                "0000000000108006","peer=192.168.49.23")));
        closed=true;
        try { state.request(); throw new AssertionError(); } catch (EOFException expected) { check(true); }
        try { accept(TARGET); throw new AssertionError(); } catch (EOFException expected) { check(true); }
        check(actions.size()==11);
    }
    public static void main(String[] args) throws Exception {
        ExchangeTest t = new ExchangeTest();
        t.scenario(0);
        t.scenario(1);
        System.out.println("OK, "+t.assertions+" checks on both bands");
    }
}

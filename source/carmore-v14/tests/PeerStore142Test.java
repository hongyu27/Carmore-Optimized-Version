// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public final class PeerStore142Test {
    static final String IP="192.168.43.21", A="02:00:00:00:00:01", B="0a:00:00:00:00:02";
    static String row(String ip,String mac,String device) {return ip+" 0x1 0x2 "+mac+" * "+device+"\n";}
    static String get(String rows) throws Exception {
        return PeerStore142.match(new BufferedReader(new StringReader(rows)),IP,"wlan0");
    }
    public static void main(String[] args) throws Exception {
        String ok=row(IP,A,"wlan0");
        assert A.equals(get(ok));
        assert B.equals(get(row(IP,B.toUpperCase(),"wlan0")));
        assert get(row(IP,A,"wlan1"))==null;
        assert get(ok.replace("0x2","0x0"))==null;
        assert get(ok.replace("0x1","0x3"))==null;
        assert get(row(IP+"1",A,"wlan0"))==null;
        assert get(ok+row(IP,B,"wlan0"))==null;
        assert get(ok+row("192.168.43.27",B,"wlan0"))==null;
        assert get(ok+row(IP,B,"p2p0"))==null;
        assert A.equals(get(ok+row("10.0.0.7",B,"wlan1")));
        for(String bad:new String[]{"00:00:00:00:00:00","02:00:00:00:00:00","ff:ff:ff:ff:ff:ff","11:12:13:14:15:16","wrong"}) assert get(row(IP,bad,"wlan0"))==null;
        Path base=Files.createTempDirectory("car-hotspot-test-");
        File f=base.resolve("store").toFile();
        try {
            assert !PeerStore142.known(f,A);
            assert PeerStore142.put(f,A);
            assert PeerStore142.known(f,A);
            assert !PeerStore142.known(f,B);
            byte[] after=Files.readAllBytes(f.toPath());
            assert !new String(after,StandardCharsets.ISO_8859_1).contains(A);
            assert PeerStore142.put(f,B)&&PeerStore142.known(f,A)&&PeerStore142.known(f,B);
            assert PeerStore142.put(f,B)&&PeerStore142.known(f,B);
            for(int i=3;i<=5;i++) assert PeerStore142.put(f,"02:00:00:00:00:0"+i);
            assert !PeerStore142.known(f,A)&&PeerStore142.known(f,B);
            Files.write(f.toPath(),new byte[21]);
            assert !PeerStore142.known(f,A);
            assert PeerStore142.put(f,A)&&PeerStore142.known(f,A);
        }finally{Files.deleteIfExists(f.toPath());Files.deleteIfExists(base);}
        System.out.println("PASS hotspot peer identity, ambiguity, salt, retention and damaged records");
    }
}

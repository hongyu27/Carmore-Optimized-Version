// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only the address of the phone that requested projection, on this car's AP.
 * No active probes. A link-layer address is a local convenience hint, never a
 * substitute for system permissions or approval of a different transport. */
final class PeerStore142 {
    private static final Pattern MAC=Pattern.compile("[0-9a-f][02468ace](?::[0-9a-f]{2}){5}");
    private static final int MAX=4;
    private PeerStore142() {}

    static String match(BufferedReader in,String peer,String ap) throws IOException {
        String found=null,line;
        for (int n=0;(line=in.readLine())!=null;n++) {
            if (n>=128 || line.length()>256) return null;
            String[] fields=line.trim().split("\\s+");
            if (fields.length!=6 || !fields[1].equals("0x1") || !fields[2].equals("0x2")) continue;
            if (!ap.equals(fields[5])) {
                if (peer.equals(fields[0])) return null;
                continue;
            }
            // Another complete client, a duplicate, or an incomplete identity
            // cannot be used for unattended selection.
            if (found!=null || !peer.equals(fields[0])) return null;
            String mac=fields[3].toLowerCase(Locale.ROOT);
            if (!valid(mac)) return null;
            found=mac;
        }
        return found;
    }
    private static boolean valid(String mac) {
        return mac!=null && MAC.matcher(mac).matches() &&
            !mac.equals("00:00:00:00:00:00") && !mac.equals("02:00:00:00:00:00");
    }
    private static byte[] digest(byte[] salt,String mac) {
        try {
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            md.update(salt);
            return md.digest(mac.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {throw new IllegalStateException(impossible);}
    }
    private static int read(File f,byte[] salt,byte[][] ids) {
        try (DataInputStream in=new DataInputStream(new FileInputStream(f))) {
            if (in.readUnsignedByte()!=1) return 0;
            int count=in.readUnsignedByte();
            if (count<1 || count>MAX) return 0;
            in.readFully(salt);
            for(int i=0;i<count;i++) in.readFully(ids[i]);
            return in.read()==-1?count:0;
        } catch (IOException|RuntimeException missing) {return 0;}
    }
    static boolean known(File f,String mac) {
        if (!valid(mac)) return false;
        byte[] salt=new byte[16];
        byte[][] ids=new byte[MAX][32];
        int count=read(f,salt,ids);
        if(count==0) return false;
        byte[] id=digest(salt,mac);
        for(int i=0;i<count;i++) if(MessageDigest.isEqual(ids[i],id)) return true;
        return false;
    }
    static boolean put(File f,String mac) {
        if(f==null || !valid(mac)) return false;
        File tmp=null;
        try {
            byte[] salt=new byte[16];
            byte[][] ids=new byte[MAX][32];
            int count=read(f,salt,ids);
            if(count==0) new SecureRandom().nextBytes(salt);
            byte[] id=digest(salt,mac);
            int keep=0;
            for(int i=0;i<count && keep<MAX-1;i++)
                if(!MessageDigest.isEqual(ids[i],id)) ids[keep++]=ids[i];
            tmp=File.createTempFile("life-hot-",".tmp",f.getParentFile());
            try(DataOutputStream out=new DataOutputStream(new FileOutputStream(tmp))) {
                out.writeByte(1); out.writeByte(keep+1);
                out.write(salt); out.write(id);
                for(int i=0;i<keep;i++) out.write(ids[i]);
            }
            if(!tmp.renameTo(f)) return false;
            tmp=null; return true;
        } catch(IOException|RuntimeException denied) {return false;}
        finally {if(tmp!=null) tmp.delete();}
    }
}

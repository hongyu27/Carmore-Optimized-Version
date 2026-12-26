package com.carmore.p1;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Offline Java 8 checks. No Android runtime, physical device or network required. */
public final class WireTest {
    private static final byte[] INFO = hex("00 00 00 00 00 10 00 01");
    private static final byte[] DUAL = hex("00 04 00 00 00 10 80 02 08 03 10 01");
    private static final byte[] TARGET = hex("00 00 00 00 00 10 00 04");
    private static final byte[] NAME = hex("00 07 00 00 00 10 80 05 0A 03 43 41 52 12 00");
    private static final byte[] REQUEST = hex("00 00 00 00 00 10 80 06");
    private static final byte[] IP = hex(
            "00 0F 00 00 00 10 00 07 0A 0D 31 39 32 2E 31 36 38 2E 34 39 2E 32 33");
    private static int splits;
    private static int rejected;

    private static byte[] hex(String s) {
        s = s.replace(" ", "");
        if ((s.length() & 1) != 0) throw new AssertionError("Odd hex digit count");
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void same(byte[] expected, byte[] actual) {
        if (!Arrays.equals(expected, actual)) throw new AssertionError(Arrays.toString(actual));
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void reject(Class<? extends Exception> expected, Action action) throws Exception {
        try {
            action.run();
        } catch (Exception ex) {
            if (!expected.isInstance(ex)) throw ex;
            rejected++;
            return;
        }
        throw new AssertionError("Expected " + expected.getSimpleName());
    }

    private static byte[] join(byte[]... parts) throws IOException {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        for (byte[] part : parts) stream.write(part);
        return stream.toByteArray();
    }

    private static void readThree(InputStream stream, boolean phone) throws Exception {
        Wire.Frame a = Wire.read(stream);
        Wire.Frame b = Wire.read(stream);
        Wire.Frame c = Wire.read(stream);
        if (phone) {
            check(a.id == Wire.INFO_REQ && a.payload.length == 0, "info request");
            check(b.id == Wire.TARGET_REQ && b.payload.length == 0, "target request");
            check(c.id == Wire.IP_RESP && "192.168.49.23".equals(Wire.ip(c.payload)), "IP response");
        } else {
            check(a.id == 0x108002 && b.id == 0x108005 && c.id == 0x108006, "reply IDs");
            same(hex("08 03 10 01"), a.payload);
            same(hex("0A 03 43 41 52 12 00"), b.payload);
            check(c.payload.length == 0, "IP request body");
        }
        check(stream.read() == -1, "unexpected tail");
    }

    private static void checkStream(byte[] stream, boolean phone) throws Exception {
        readThree(new ByteArrayInputStream(stream), phone);
        for (int i = 1; i < stream.length; i++) {
            readThree(new SequenceInputStream(new ByteArrayInputStream(stream, 0, i),
                    new ByteArrayInputStream(stream, i, stream.length - i)), phone);
            splits++;
        }
        readThree(new ByteArrayInputStream(stream) {
            @Override public int read(byte[] bytes, int off, int len) {
                return super.read(bytes, off, Math.min(len, 1));
            }
        }, phone);
    }

    private static void checkTarget() throws Exception {
        same(NAME, Wire.target("CAR"));
        same(hex("00 0C 00 00 00 10 80 05 0A 08 E8 BD A6 E6 9C BA 2D 41 12 00"),
                Wire.target("\u8f66\u673a-A"));
        char[] repeated = new char[260];
        Arrays.fill(repeated, 'X');
        byte[] frame = Wire.target(new String(repeated));
        same(hex("01 09 00 00 00 10 80 05 0A 84 02"), Arrays.copyOf(frame, 11));
        check(frame.length == 273 && frame[271] == 0x12 && frame[272] == 0, "two-byte length");
        repeated = new char[65529];
        Arrays.fill(repeated, 'X');
        String largest = new String(repeated);
        check(Wire.read(new ByteArrayInputStream(Wire.target(largest))).payload.length == 65535,
                "unsigned frame length");
        for (String bad : new String[] {null, "", "   ", "A\u0000B", "\uD800", largest + "X"}) {
            reject(IllegalArgumentException.class, () -> Wire.target(bad));
        }
    }

    private static void checkProto() throws Exception {
        check(Wire.ip(hex("0A 00")).isEmpty(), "phone IP pending");
        check(Wire.status(hex("08 03")) == 3, "status");
        check(Wire.status(hex("08 00")) == 0, "explicit zero");
        check(Wire.status(hex("08 AC 02")) == 300, "multi-byte status");
        check(Wire.status(hex("08 FF FF FF FF FF FF FF FF FF 01")) == -1, "signed int32");
        byte[] extras = hex("10 01 19 01 02 03 04 05 06 07 08 22 03 41 42 43 2D 01 02 03 04");
        check(Wire.status(join(extras, hex("08 07"))) == 7, "unknown fields before status");
        check(Wire.ip(join(Arrays.copyOfRange(IP, 8, IP.length), extras)).equals("192.168.49.23"),
                "unknown fields after IP");
        for (String bad : new String[] {"", "12 00", "0A 03 41", "0A FF FF FF FF 0F",
                "0A 00 19 20", "0A 00 00", "0A 00 10 80", "0A 00 16", "0A 00 27"}) {
            reject(IOException.class, () -> Wire.ip(hex(bad)));
        }
        for (String bad : new String[] {"", "10 00", "08", "08 80", "08 80 80 80 80 10",
                "08 FF FF FF FF FF FF FF FF FF 02", "08 01 12 07", "00 00"}) {
            reject(IOException.class, () -> Wire.status(hex(bad)));
        }
        for (String bad : new String[] {"localhost", "a.b.c.d", "::1", "192.168.49",
                "192.168.49.256", "192.168.49.+5", "1..2.3", "1.2.3.4.", "1.2.3.04",
                "1.2.3.4 ", "0.0.0.0", "127.0.0.1", "224.0.0.1", "255.255.255.255",
                "10.0.0.1\u0000", "1.2.3.4.example.org"}) {
            byte[] bytes = bad.getBytes(StandardCharsets.US_ASCII);
            reject(IOException.class, () -> Wire.ip(join(new byte[] {10, (byte) bytes.length}, bytes)));
        }
    }

    public static void main(String[] args) throws Exception {
        same(DUAL, Wire.info(3, 1));
        same(hex("00 04 00 00 00 10 80 02 08 02 10 01"), Wire.info(2, 1));
        same(hex("00 04 00 00 00 10 80 02 08 02 10 00"), Wire.info(2, 0));
        same(hex("00 04 00 00 00 10 80 02 08 03 10 00"), Wire.info(3, 0));
        same(REQUEST, Wire.requestIp());
        reject(IllegalArgumentException.class, () -> Wire.info(2, 5745));
        reject(IllegalArgumentException.class, () -> Wire.info(4, 1));
        checkTarget();
        checkProto();
        checkStream(join(INFO, TARGET, IP), true);
        checkStream(join(DUAL, NAME, REQUEST), false);
        check(splits == 72, "missing split position");
        for (byte[] data : new byte[][] {INFO, DUAL, TARGET, NAME, REQUEST, IP}) {
            for (int i = 0; i < data.length; i++) {
                ByteArrayInputStream cut = new ByteArrayInputStream(data, 0, i);
                reject(EOFException.class, () -> Wire.read(cut));
            }
        }
        Wire.Frame status = Wire.read(new ByteArrayInputStream(hex("00 02 33 22 00 10 00 08 08 03")));
        check(status.id == Wire.STATUS && Wire.status(status.payload) == 3, "reserved bits");
        System.out.println("WireTest OK, " + splits + " stream splits, " + rejected + " rejected cases");
    }
}

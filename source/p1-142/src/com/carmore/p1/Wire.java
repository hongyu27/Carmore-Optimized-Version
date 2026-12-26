package com.carmore.p1;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** CarLife SPP control channel. No dependency on the projection socket codec. */
public final class Wire {
    public static final int INFO_REQ = 0x100001;
    public static final int TARGET_REQ = 0x100004;
    public static final int IP_RESP = 0x100007;
    public static final int STATUS = 0x100008;

    private static final int INFO_RESP = 0x108002;
    private static final int TARGET_RESP = 0x108005;
    private static final int IP_REQ = 0x108006;
    private static final int MAX_PAYLOAD = 0xffff;

    private Wire() {}

    public static final class Frame {
        public final int id;
        public final byte[] payload;

        private Frame(int id, byte[] payload) {
            this.id = id;
            this.payload = payload;
        }
    }

    /**
     * Read exactly one frame, including short reads from RFCOMM. The session owns
     * the stream and closes its socket to interrupt a stalled blocking read.
     * A read failure, including EOF mid-frame, ends this stream.
     */
    public static Frame read(InputStream in) throws IOException {
        DataInputStream data = new DataInputStream(in);
        int length = data.readUnsignedShort();
        data.readUnsignedShort(); // Reserved, ignored by both ends.
        int id = data.readInt();
        byte[] body = new byte[length];
        data.readFully(body);
        return new Frame(id, body);
    }

    private static byte[] frame(int id, byte[] body) {
        if (body.length > MAX_PAYLOAD) throw new IllegalArgumentException("SPP length");
        byte[] result = new byte[8 + body.length];
        result[0] = (byte) (body.length >>> 8);
        result[1] = (byte) body.length;
        result[4] = (byte) (id >>> 24);
        result[5] = (byte) (id >>> 16);
        result[6] = (byte) (id >>> 8);
        result[7] = (byte) id;
        System.arraycopy(body, 0, result, 8, body.length);
        return result;
    }

    /** Frequency is a band code (0 for 2.4 GHz, 1 for 5 GHz). */
    public static byte[] info(int type, int freq) {
        if (type < 0 || type > 3 || (freq != 0 && freq != 1)) {
            throw new IllegalArgumentException("SPP type or band");
        }
        // Both int32 values are single-byte varints and required even when zero.
        return frame(INFO_RESP, new byte[] {8, (byte) type, 16, (byte) freq});
    }

    public static byte[] target(String name) {
        if (name == null || name.length() > MAX_PAYLOAD || name.trim().isEmpty()
                || name.indexOf(0) >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(name)) {
            throw new IllegalArgumentException("SPP device name");
        }
        byte[] utf8 = name.getBytes(StandardCharsets.UTF_8);
        int n = utf8.length;
        if (n > MAX_PAYLOAD - 6) throw new IllegalArgumentException("SPP name length");
        ByteArrayOutputStream body = new ByteArrayOutputStream(n + 6);
        body.write(0x0a);
        while (n >= 128) {
            body.write((n & 127) | 128);
            n >>>= 7;
        }
        body.write(n);
        body.write(utf8, 0, utf8.length);
        // Required targetInfo must be present even though it is the empty string.
        body.write(0x12);
        body.write(0);
        return frame(TARGET_RESP, body.toByteArray());
    }

    public static byte[] requestIp() {
        return frame(IP_REQ, new byte[0]);
    }

    /** Empty is a valid pending response. The caller also checks the P2P route and peer. */
    public static String ip(byte[] payload) throws IOException {
        Proto p = new Proto(payload);
        String value = null;
        while (p.more()) {
            int tag = p.tag();
            if (tag == 0x0a) {
                int n = p.length();
                if (n > 15) throw new IOException("SPP IPv4 length");
                value = new String(payload, p.pos, n, StandardCharsets.US_ASCII);
                p.pos += n;
            } else {
                p.skip(tag);
            }
        }
        if (value == null) throw new IOException("SPP IP missing");
        if (!value.isEmpty() && !isUnicastV4(value)) throw new IOException("SPP IPv4 invalid");
        return value;
    }

    // No hostname lookup, shorthand, signed octets or ambiguous leading zeros.
    private static boolean isUnicastV4(String text) {
        String[] octets = text.split("\\.", -1);
        if (octets.length != 4) return false;
        for (int i = 0; i < octets.length; i++) {
            String part = octets[i];
            int n = part.length();
            if (n < 1 || n > 3 || (n > 1 && part.charAt(0) == '0')) return false;
            int value = 0;
            for (int j = 0; j < n; j++) {
                int digit = part.charAt(j) - '0';
                if (digit < 0 || digit > 9) return false;
                value = 10 * value + digit;
            }
            if (value > 255 || (i == 0 && (value == 0 || value == 127 || value >= 224))) {
                return false;
            }
        }
        return true;
    }

    public static int status(byte[] payload) throws IOException {
        Proto p = new Proto(payload);
        int value = 0;
        boolean found = false;
        while (p.more()) {
            int tag = p.tag();
            if (tag == 8) {
                long v = p.varint();
                if (v < Integer.MIN_VALUE || v > 0xffffffffL) throw new IOException("SPP status range");
                value = (int) v;
                found = true;
            } else {
                p.skip(tag);
            }
        }
        if (!found) throw new IOException("SPP status missing");
        return value;
    }

    /** Bounded reader for proto2 scalars, including unknown extension fields. */
    private static final class Proto {
        final byte[] data;
        int pos;

        Proto(byte[] data) throws IOException {
            if (data == null || data.length > MAX_PAYLOAD) throw new IOException("SPP payload");
            this.data = data;
        }

        boolean more() {
            return pos < data.length;
        }

        long varint() throws IOException {
            long value = 0;
            for (int shift = 0; shift <= 63; shift += 7) {
                if (!more()) throw new IOException("SPP varint truncated");
                int b = data[pos++] & 255;
                if (shift == 63 && b > 1) break;
                value |= (long) (b & 127) << shift;
                if (b < 128) return value;
            }
            throw new IOException("SPP varint overflow");
        }

        int tag() throws IOException {
            long v = varint();
            if (v < 8 || v > 0xffffffffL) throw new IOException("SPP field tag");
            return (int) v;
        }

        int length() throws IOException {
            long n = varint();
            if (n < 0 || n > data.length - pos) throw new IOException("SPP field length");
            return (int) n;
        }

        void skip(int tag) throws IOException {
            int n;
            switch (tag & 7) {
                case 0: varint(); return;
                case 1: n = 8; break;
                case 2: n = length(); break;
                case 5: n = 4; break;
                default: throw new IOException("SPP field type");
            }
            if (n > data.length - pos) throw new IOException("SPP field truncated");
            pos += n;
        }
    }
}

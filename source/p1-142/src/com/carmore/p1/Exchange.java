package com.carmore.p1;

import java.io.IOException;

/** One SPP stream. Read on a worker, dispatch transitions on the main thread. */
final class Exchange {
    interface Port {
        void send(byte[] data) throws IOException;
        void onInfo();
        void onTarget();
        void onIp(String ip);
        void onStatus(int code);
    }
    private final Port port;
    private final int band;
    private final byte[] target;
    private boolean info, offered;
    private volatile boolean requested;

    Exchange(Port port, int band, String name) {
        this.port = port;
        this.band = band;
        this.target = Wire.target(name);
    }

    void read(Wire.Frame frame) throws IOException {
        switch (frame.id) {
            case Wire.INFO_REQ:
                port.send(Wire.info(3, band));
                if (!info) { info = true; port.onInfo(); }
                break;
            case Wire.TARGET_REQ:
                if (!info) throw new IOException("Unexpected SPP target request");
                port.send(target);
                if (!offered) { offered = true; port.onTarget(); }
                break;
            case Wire.IP_RESP:
                if (offered && requested) port.onIp(Wire.ip(frame.payload));
                break;
            case Wire.STATUS:
                port.onStatus(Wire.status(frame.payload));
                break;
            default: // Framed vendor extension, no inferred response.
                break;
        }
    }

    void request() throws IOException {
        if (!offered) throw new IOException("No target response");
        requested = true;
        port.send(Wire.requestIp());
    }
}

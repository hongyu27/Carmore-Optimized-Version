package android.hardware.usb;
public final class UsbInterface {
    private final int type, sub, protocol;
    public UsbInterface(int type, int sub, int protocol) {
        this.type=type; this.sub=sub; this.protocol=protocol;
    }
    public int getInterfaceClass() { return type; }
    public int getInterfaceSubclass() { return sub; }
    public int getInterfaceProtocol() { return protocol; }
}

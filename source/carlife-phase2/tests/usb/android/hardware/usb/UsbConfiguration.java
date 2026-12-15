package android.hardware.usb;

public class UsbConfiguration {
    private final int id;
    private final UsbInterface[] interfaces;
    public UsbConfiguration(int id, UsbInterface... interfaces) {
        this.id = id;
        this.interfaces = interfaces;
    }
    public int getInterfaceCount() { return interfaces.length; }
    public UsbInterface getInterface(int i) { return interfaces[i]; }
    public int getId() { return id; }
}

package android.hardware.usb;

import java.util.HashMap;

public abstract class UsbManager {
    public abstract HashMap<String, UsbDevice> getDeviceList();
    public abstract boolean hasPermission(UsbDevice device);
    public abstract UsbDeviceConnection openDevice(UsbDevice device);
}

package android.hardware.usb;
public abstract class UsbDeviceConnection {
    public abstract int bulkTransfer(UsbEndpoint ep, byte[] data, int offset, int length, int timeout);
    public byte[] getRawDescriptors() { throw new AssertionError(); }
    public boolean setConfiguration(UsbConfiguration config) { throw new AssertionError(); }
    public void close() { throw new AssertionError(); }
}

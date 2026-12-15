package android.hardware.usb;

public class UsbDevice {
    private final String name;
    private final int id, vendor, product;
    private final UsbConfiguration[] configs;

    public UsbDevice(String name, int id, int vendor, int product, UsbConfiguration... configs) {
        this.name = name;
        this.id = id;
        this.vendor = vendor;
        this.product = product;
        this.configs = configs;
    }
    public String getDeviceName() { return name; }
    public int getDeviceId() { return id; }
    public int getVendorId() { return vendor; }
    public int getProductId() { return product; }
    public int getConfigurationCount() { return configs.length; }
    public UsbConfiguration getConfiguration(int i) { return configs[i]; }
}

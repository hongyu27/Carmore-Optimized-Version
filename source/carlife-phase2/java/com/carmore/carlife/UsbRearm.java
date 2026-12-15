package com.carmore.carlife;

import android.hardware.usb.UsbConfiguration;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbInterface;
import android.os.Build;
import android.os.SystemClock;

/** One best-effort request on a worker after the old CarLife connection has closed.
 * "requested" means only that the host accepted SET_CONFIGURATION. The caller must
 * observe subsequent device enumeration separately. Never claim or force an interface.
 */
public final class UsbRearm {
    private UsbRearm() {}

    public static String request(UsbManager manager, UsbDevice device) {
        // The patch builder uses d8 --min-api 23, which folds direct SDK_INT checks.
        return requestForSdk(manager, device, Build.VERSION.SDK_INT);
    }

    private static String requestForSdk(UsbManager manager, UsbDevice device, int sdk) {
        if (sdk < 21) return "unsupported";
        if (manager == null || device == null) return "invalid";
        try {
            int pid = device.getProductId();
            if (device.getVendorId() != 0x18d1 || (pid != 0x2d00 && pid != 0x2d01))
                return "not_aoa";
            return Api21.request(manager, device);
        } catch (SecurityException denied) {
            return "denied";
        } catch (RuntimeException unavailable) {
            // USB service exceptions can contain paths and identifying device strings.
            return "error";
        }
    }

    // Keep UsbConfiguration out of the class loaded on Android 4.4.
    private static final class Api21 {
        private static UsbDevice current(UsbManager manager, UsbDevice target) {
            String path = target.getDeviceName();
            if (path == null || path.isEmpty()) return null;
            UsbDevice found = manager.getDeviceList().get(path);
            if (found == null || !path.equals(found.getDeviceName())
                    || found.getDeviceId() != target.getDeviceId()
                    || found.getVendorId() != target.getVendorId()
                    || found.getProductId() != target.getProductId()) return null;
            return found;
        }

        private static int configId(UsbDevice device) {
            if (device.getConfigurationCount() != 1) return 0;
            UsbConfiguration config = device.getConfiguration(0);
            if (config == null) return 0;
            int count = config.getInterfaceCount();
            if (count != (device.getProductId() == 0x2d00 ? 1 : 2)) return 0;
            int accessory = 0, adb = 0;
            for (int i=0; i<count; i++) {
                UsbInterface f = config.getInterface(i);
                if (f == null || f.getInterfaceClass() != 255) return 0;
                if (f.getInterfaceSubclass()==255 && f.getInterfaceProtocol()==0) accessory++;
                else if (f.getInterfaceSubclass()==66 && f.getInterfaceProtocol()==1) adb++;
                else return 0;
            }
            return accessory == 1 && adb == count-1 ? config.getId() : 0;
        }

        // openDevice uses a path. Verify the actual handle too, in case the path was
        // reused while opening. USB device descriptor followed by the sole configuration.
        private static boolean matches(byte[] raw, int product, int config) {
            return raw != null && raw.length >= 27 && raw[0] == 18 && raw[1] == 1
                    && (raw[8] & 255) == 0xd1 && raw[9] == 0x18
                    && ((raw[10] & 255) | ((raw[11] & 255) << 8)) == product
                    && raw[17] == 1 && raw[18] == 9 && raw[19] == 2
                    && (raw[23] & 255) == config;
        }

        static String request(UsbManager manager, UsbDevice target) {
            UsbDevice found = current(manager, target);
            if (found == null) return "stale";
            int id = configId(found);
            if (id <= 0 || id > 255 || id != configId(target)) return "config";
            if (!manager.hasPermission(found)) return "denied";
            UsbDeviceConnection connection = manager.openDevice(found);
            if (connection == null) return "open_failed";
            try {
                if (!matches(connection.getRawDescriptors(), found.getProductId(), id))
                    return "mismatch";
                UsbDevice latest = current(manager, target);
                if (latest == null || configId(latest) != id) return "stale";
                if (!manager.hasPermission(latest)) return "denied";
                // Linux usbfs refuses this if any interface is claimed, including ADB.
                UsbCycle.reconfiguring(SystemClock.elapsedRealtime());
                boolean requested = false;
                try {
                    requested = connection.setConfiguration(found.getConfiguration(0));
                    return requested ? "requested" : "rejected";
                } finally {
                    if (!requested) UsbCycle.cancelReconfiguration();
                }
            } finally {
                try { connection.close(); }
                catch (RuntimeException ignored) { /* Do not retry an ambiguous request. */ }
            }
        }
    }
}

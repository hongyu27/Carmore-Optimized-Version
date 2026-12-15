package android.content;
public class Context {
    public static final String USB_SERVICE = "usb";
    public final Data disk = new Data();
    public Object service;
    public boolean denied;
    public Object getSystemService(String name) { return service; }
    public Data getSharedPreferences(String name, int mode) {
        if (denied) throw new SecurityException();
        if (mode!=0 || !name.equals("cm_usb_exit")) throw new AssertionError();
        return disk;
    }
    public static final class Data {
        final java.util.Map<String, Long> values = new java.util.HashMap<>();
        public Data edit() { return this; }
        public Data putLong(String key,long value) { values.put(key,value); return this; }
        public long getLong(String key,long fallback) {
            return values.containsKey(key) ? values.get(key) : fallback;
        }
        public void apply() {}
        public boolean commit() { return true; }
    }
}

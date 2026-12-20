package android.content;

/** Two independent preference files. Reject all keys except the stop flags. */
public class Context {
    public long saved = -1, usb = -1;
    public boolean denied;
    public int writes;

    public Preferences getSharedPreferences(String name, int mode) {
        if (denied) throw new SecurityException();
        if (mode != 0 || (!"cm_wireless_exit".equals(name) && !"cm_usb_exit".equals(name)))
            throw new AssertionError(name);
        return new Preferences("cm_wireless_exit".equals(name));
    }

    public final class Preferences {
        private final boolean wifi;
        private long pending;
        Preferences(boolean wifi) { this.wifi = wifi; }
        private void check(String key) {
            if (!(wifi ? "held" : "paused").equals(key)) throw new AssertionError(key);
        }
        public long getLong(String key, long fallback) {
            check(key);
            long value = wifi ? saved : usb;
            return value == -1 ? fallback : value;
        }
        public Preferences edit() { return this; }
        public Preferences putLong(String key, long value) {
            check(key);
            pending = value;
            return this;
        }
        public Preferences remove(String key) {
            if (wifi || (!"slot".equals(key) && !"until".equals(key))) throw new AssertionError(key);
            return this;
        }
        public void apply() {
            if (wifi) saved = pending;
            else usb = pending;
            writes++;
        }
    }
}

package android.content;

/** Minimal in-memory preference file. Only one stop bit may be persisted. */
public final class Context {
    public long saved = -1;
    public boolean denied;
    public int writes;

    public Preferences getSharedPreferences(String name, int mode) {
        if (denied) throw new SecurityException("unavailable");
        if (!"cm_wireless_exit".equals(name) || mode != 0) throw new AssertionError(name);
        return new Preferences();
    }

    public final class Preferences {
        private long pending = -1;
        public long getLong(String key, long fallback) {
            if (!"held".equals(key)) throw new AssertionError(key);
            return saved == -1 ? fallback : saved;
        }
        public Preferences edit() { return this; }
        public Preferences putLong(String key, long value) {
            if (!"held".equals(key) || (value != 0 && value != 1)) throw new AssertionError(key);
            pending = value;
            return this;
        }
        public void apply() {
            if (pending == -1) throw new AssertionError("no value");
            saved = pending;
            writes++;
        }
    }
}

package com.carmore.app;
// ABI only. The live implementation resides in the release's classes3.dex.
public final class WirelessCarPlaySettings {
    public static final Companion Companion = null;
    public static final class Companion {
        public native WirelessCarPlaySettings read(android.content.Context context);
    }
    public native String getPreferredPhone();
}

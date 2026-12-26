package com.carmore.app;
import android.content.Context;
// Compile only. Existing engine owns the asynchronous, user-controlled sink.
public final class CarPlayDiagnostics {
    public static final CarPlayDiagnostics INSTANCE = new CarPlayDiagnostics();
    public void event(Context context, String text) { throw new UnsupportedOperationException(); }
}

// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.widget.Toast;
import com.carmore.app.StartupRouter;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;

/** Guards the P1 runtime boundary, without changing the Apple engine or its settings. */
public final class Handoff {
    private Handoff() {}
    private static final String SERVICE = "com.unifiedconnect.app.AndroidRuntimeService";
    private static final String LIMIT = "com.carmore.p1.start.until";
    private static final Object RETRY = new Object();

    static boolean appleBusy(Context c) {
        return StartupRouter.INSTANCE.appleBusy$enginehost(c);
    }

    // Do not probe in the same process as a live Manual lock. Closing another fd
    // for that inode can release the process's existing POSIX locks.
    private static boolean radioAvailable(Context c) {
        if (Manual.active()) return !Manual.closing(); // repeat bind of the current CarLife service
        try (RandomAccessFile file = new RandomAccessFile(new File(c.getFilesDir(),"wireless-radio.lock"),"rw");
                FileLock lock = file.getChannel().tryLock()) {
            return lock != null;
        } catch (IOException | RuntimeException ex) { return false; }
    }

    // Invoked after the shell has checked the selected mode, before the
    // protocol lock and before any legacy USB, hotspot or listener startup.
    public static boolean defer(Context service, Handler handler, Message request) {
        if (Build.VERSION.SDK_INT < 24 || !SERVICE.equals(service.getClass().getName())) return false;
        return check(service,handler,request);
    }

    static boolean check(Context c, Handler handler, Message request) {
        long now = SystemClock.uptimeMillis();
        boolean retry = request.obj == RETRY;
        long until = retry ? request.getData().getLong(LIMIT) : now + 3000;
        if (!retry) SwitchLog.mark(c,"ANDROID_START");
        boolean busy = appleBusy(c);
        if (!busy && radioAvailable(c)) {
            SwitchLog.mark(c,"APPLE_IDLE");
            SwitchLog.mark(c,"ANDROID_READY");
            return false;
        }
        if (!retry) {
            if (busy) SwitchLog.mark(c,"APPLE_BUSY");
            SwitchLog.mark(c,"ANDROID_WAIT");
        }
        if (now < until) {
            // Re-enter the normal handler, including its stopping and mode checks.
            // This is a local replay only. Never change the caller's Messenger or Bundle.
            Message next = Message.obtain(request);
            next.obj = RETRY;
            next.getData().putLong(LIMIT,until);
            if (handler.sendMessageDelayed(next,Math.min(120,until-now))) return true;
        }
        SwitchLog.mark(c,"ANDROID_TIMEOUT");
        throw new IllegalStateException("Previous wireless session still active");
    }

    public static void stopping(Context service) {
        Manual.stopping();
        SwitchLog.mark(service,"ANDROID_STOP");
    }

    public static void cancel(Handler handler) { handler.removeMessages(1,RETRY); }

    public static boolean allowMode(Context c, String mode) {
        return !"apple".equals(mode) || allowApple(c);
    }

    public static boolean allowApple(Context c) {
        SwitchLog.mark(c,"APPLE_START");
        if (Build.VERSION.SDK_INT >= 24 && StartupRouter.INSTANCE.androidOwnsConnection$enginehost(c)) {
            SwitchLog.mark(c,"ANDROID_BUSY");
            Toast.makeText(c,"CarLife 正在使用无线资源，请退出后重试",Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }
}

// SPDX-License-Identifier: GPL-3.0-only
// CarMore P1 Java adaptation of DiPlay shared/.../transport/BluetoothRfcommDuplexStream.kt
// and orchestration/CarPlayController.kt (connectBluetoothSocket). See upstream/NOTICE.md.
package com.carmore.p1;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** One selected bonded phone, one RFCOMM connection. All I/O runs off the UI thread. */
public final class BtPipe implements Closeable {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int CHUNK = 8192;
    private static final Pattern DENIED = Pattern.compile("\\bE(ACCES|PERM)\\b");

    interface Link extends Closeable {
        void connect() throws IOException;
        InputStream input() throws IOException;
        OutputStream output() throws IOException;
    }

    interface Factory {
        Link create() throws IOException;
    }

    private final Object lock = new Object();
    private final Object sendLock = new Object();
    private final CountDownLatch opened = new CountDownLatch(1);
    private final byte[] pending = new byte[65536];
    private int head, count;
    private Link owner;
    private OutputStream out;
    private boolean started, ready, ended, closed;
    private boolean flushAllowed = true;
    private IOException failure;

    public BtPipe() {}

    // The vendor component may also listen on Baidu's second, secure
    // RFCOMM service. Always return to standard SPP for standard-only phones.
    private static final UUID PLUS = UUID.fromString("a45bc7e5-bb50-4949-9de1-f78299cf6d78");
    private volatile String step = "创建串口";
    private volatile String services = "未知", scan = "未知";
    private volatile boolean paired;
    // Per socket only. A UUID cache hit can shorten a retry, never select a peer.
    private volatile UUID alternateOnFailure;

    static String profile(int attempt) {
        return attempt == 2 ? "百度 SPP+" : "标准 SPP";
    }

    String snapshot() {
        return (paired ? "已配对" : "配对未确认") + "，搜索" + scan + "，服务缓存 " + services;
    }

    private boolean cancelled() { synchronized (lock) { return closed; } }

    @SuppressWarnings("deprecation")
    private UUID prepare(BluetoothDevice device, int profile) {
        if (cancelled()) return null;
        UUID alternate = null;
        // Only read this bonded device's cache. Absence is not proof of no service.
        try {
            android.os.ParcelUuid[] ids = device.getUuids();
            if (ids != null && ids.length > 0) {
                boolean standard = false, plus = false;
                for (android.os.ParcelUuid entry : ids) {
                    if (entry == null) continue;
                    standard |= SPP.equals(entry.getUuid());
                    plus |= PLUS.equals(entry.getUuid());
                }
                services = standard ? (plus ? "标准及扩展" : "标准") : plus ? "扩展" : "未见串口";
                if (profile == 2 && standard) alternate = SPP;
                if (profile != 2 && plus) alternate = PLUS;
            }
        } catch (RuntimeException ignored) { /* optional vendor API */ }
        if (cancelled()) return null;
        // As in CarPlay, an unavailable scan permission cannot veto a bonded connection.
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null) {
                if (!adapter.isDiscovering()) scan = "未开启";
                else if (!cancelled()) scan = adapter.cancelDiscovery() ? "已请求停止" : "停止未确认";
            }
        } catch (RuntimeException ignored) { scan = "状态不可读"; }
        return alternate;
    }

    private static final int OTHER=0, PERMISSION=1, NO_SOCKET=2, UNPAIRED=3,
            TIMEOUT=4, SDP=5, REFUSED=6, CLOSED=7, OFF=8, INTERRUPTED=9;
    // Only allowlisted descriptions reach the screen and log. Vendor exception
    // messages commonly contain a MAC, name or other identifying information.
    private static int classify(Throwable error) {
        int provisional=OTHER;
        for (int i=0; error!=null && i<8; i++,error=error.getCause()) {
            String msg=error.getMessage();
            if (msg==null) msg="";
            if (error instanceof SecurityException || DENIED.matcher(msg).find()) return PERMISSION;
            if ((error instanceof NullPointerException && msg.contains("IBluetoothSocketManager"))
                    || (error instanceof IOException && msg.contains("get socket manager failed")))
                return NO_SOCKET;
            if ("SPP phone is not paired".equals(msg)) return UNPAIRED;
            if (error instanceof SocketTimeoutException) return TIMEOUT;
            if (error instanceof InterruptedIOException) return INTERRUPTED;
            if (error instanceof java.io.EOFException) return CLOSED;
            String lower=msg.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("bluetooth is off") || lower.contains("bluetooth disabled")) return OFF;
            if (lower.contains("socket closed") || lower.contains("read ret: -1")
                    || lower.contains("connection reset") || lower.contains("socket might closed")) return CLOSED;
            if (lower.contains("timed out") || lower.contains("etimedout") || lower.contains("timeout")) return TIMEOUT;
            // A vendor wrapper can say "service discovery failed" while its cause
            // is an interruption, a permission error or a timeout. Check the cause.
            if (lower.contains("service discovery fail") || lower.contains("sdp fail")) provisional=SDP;
            if (lower.contains("connection refused") || lower.contains("econnrefused")) provisional=REFUSED;
        }
        return provisional;
    }

    private static boolean terminalCode(int c) {
        return c==PERMISSION || c==NO_SOCKET || c==UNPAIRED || c==OFF || c==INTERRUPTED;
    }
    static boolean terminal(Throwable error) {
        return terminalCode(classify(error));
    }

    long retryDelayMs(Throwable failure, int currentProfile, int nextProfile, int attemptNumber) {
        return retryDelayMs(failure, currentProfile, nextProfile, attemptNumber, alternateOnFailure);
    }

    static long retryDelayMs(Throwable failure, int currentProfile, int nextProfile, int attemptNumber,
                             UUID alternate) {
        int kind=classify(failure);
        if (terminalCode(kind) || attemptNumber < 1 || attemptNumber >= 3 ||
                currentProfile < 1 || currentProfile > 3 || nextProfile < 1 || nextProfile > 3) return -1;
        // Profiles 1 and 3 both use standard SPP. Preserve their normal backoff.
        if ((kind==SDP || kind==REFUSED) && (currentProfile==2)!=(nextProfile==2)
                && (nextProfile==2 ? PLUS : SPP).equals(alternate)) return 500;
        return attemptNumber==1 ? 2000 : 5000;
    }

    String failureNote(Throwable error) {
        String reason;
        switch(classify(error)) {
            case PERMISSION: reason="蓝牙权限不足"; break;
            case NO_SOCKET: reason="车机蓝牙系统串口服务不可用"; break;
            case UNPAIRED: reason="手机已不在配对列表"; break;
            case TIMEOUT: reason="超时"; break;
            case SDP: reason="蓝牙服务发现失败"; break;
            case REFUSED: reason="连接被拒绝"; break;
            case CLOSED: reason="连接关闭或未应答"; break;
            case OFF: reason="蓝牙已关闭"; break;
            case INTERRUPTED: reason="连接被中止"; break;
            default: reason=error instanceof IOException ? "I/O 异常" : "系统异常";
        }
        String stage = error != null && "SPP write failed".equals(error.getMessage()) ? "串口写入" : step;
        return stage+" · "+reason;
    }

    public void connect(final BluetoothDevice device, int timeoutMs) throws IOException {
        connect(device,timeoutMs,1);
    }

    public void connect(final BluetoothDevice device, int timeoutMs, final int attempt) throws IOException {
        if (device == null) throw new IOException("No SPP device selected");
        if (attempt < 1 || attempt > 3) throw new IllegalArgumentException("SPP attempt");
        open(new Factory() {
            public Link create() throws IOException {
                step="配对检查";
                if (device.getBondState() != BluetoothDevice.BOND_BONDED)
                    throw new IOException("SPP phone is not paired");
                paired=true;
                step="检查蓝牙状态";
                final UUID alternate=prepare(device,attempt);
                synchronized (lock) {
                    if (closed) throw new IOException("SPP cancelled");
                }
                step="创建串口";
                final BluetoothSocket socket = device.createRfcommSocketToServiceRecord(attempt==2 ? PLUS : SPP);
                if (socket == null) throw new IOException("SPP socket unavailable");
                return new Link() {
                    public void connect() throws IOException {
                        try { socket.connect(); }
                        catch (IOException e) {
                            alternateOnFailure=alternate;
                            throw e;
                        }
                    }
                    public InputStream input() throws IOException { return socket.getInputStream(); }
                    public OutputStream output() throws IOException { return socket.getOutputStream(); }
                    public void close() throws IOException { socket.close(); }
                };
            }
        }, timeoutMs);
    }

    void open(final Factory factory, int timeoutMs) throws IOException {
        if (timeoutMs <= 0) throw new IllegalArgumentException("SPP timeout");
        synchronized (lock) {
            if (closed || started) throw new IOException("SPP pipe already used");
            started = true;
        }
        Thread worker = new Thread(new Runnable() {
            public void run() { receive(factory); }
        }, "carlife-spp-reader");
        worker.setDaemon(true);
        worker.start();
        try {
            if (!opened.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                close();
                throw new SocketTimeoutException("SPP connect timed out");
            }
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("SPP connect interrupted");
        }
        synchronized (lock) {
            if (closed) throw new IOException("SPP cancelled");
            if (!ready) throw failure != null ? failure : new IOException("SPP unavailable");
        }
    }

    private void receive(Factory factory) {
        IOException error = null;
        try {
            synchronized (lock) { if (closed) return; }
            Link link = factory.create();
            boolean cancelled;
            synchronized (lock) {
                cancelled = closed;
                if (!cancelled) owner = link;
            }
            if (cancelled) { release(link); return; }
            step="RFCOMM 连接";
            link.connect();
            step="取得输入流";
            InputStream in = link.input();
            if (in == null) throw new IOException("SPP input unavailable");
            step="取得输出流";
            OutputStream output = link.output();
            if (output == null) throw new IOException("SPP output unavailable");
            synchronized (lock) {
                if (closed) return;
                out = output;
                ready = true;
                opened.countDown();
            }
            step="读取串口";
            // A single producer can fill the free portion in place. Publish count only after read.
            for (;;) {
                int offset, length;
                synchronized (lock) {
                    while (!ended && count == pending.length) lock.wait();
                    if (ended) return;
                    offset = (head + count) % pending.length;
                    length = Math.min(CHUNK, Math.min(pending.length - count, pending.length - offset));
                }
                int n = in.read(pending, offset, length);
                if (n < 0) return;
                if (n == 0 || n > length) throw new IOException("Invalid SPP read count");
                synchronized (lock) {
                    if (ended) return;
                    count += n;
                    lock.notifyAll();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = new InterruptedIOException("SPP reader interrupted");
        } catch (Exception e) {
            error = new IOException(ready ? "SPP read failed" : "SPP connect failed", e);
        } finally {
            finish(error, false);
        }
    }

    public InputStream input() throws IOException {
        synchronized (lock) {
            if (closed || !ready) throw new IOException("SPP input not ready");
            return source;
        }
    }

    private final InputStream source = new InputStream() {
        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }

        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            if (offset < 0 || length < 0 || offset > bytes.length - length)
                throw new IndexOutOfBoundsException();
            if (length == 0) return 0;
            synchronized (lock) {
                while (!ended && count == 0) {
                    try { lock.wait(); }
                    catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedIOException("SPP read interrupted");
                    }
                }
                if (closed) return -1;
                if (count == 0) {
                    if (failure != null) throw failure;
                    return -1;
                }
                int n = Math.min(length, Math.min(count, pending.length - head));
                System.arraycopy(pending, head, bytes, offset, n);
                head = (head + n) % pending.length;
                count -= n;
                lock.notifyAll();
                return n;
            }
        }

        @Override public void close() { BtPipe.this.close(); }
    };

    public void send(byte[] data) throws IOException {
        synchronized (sendLock) {
            OutputStream output;
            synchronized (lock) {
                if (!ready || ended) throw new IOException("SPP output not ready");
                output = out;
            }
            try {
                output.write(data);
                if (flushAllowed) {
                    try { output.flush(); }
                    catch (IOException e) {
                        // Some head units reject the flush ioctl after accepting the write.
                        if (!refusedIoctl(e)) throw e;
                        flushAllowed = false;
                    }
                }
            } catch (Exception e) {
                IOException io = new IOException("SPP write failed", e);
                finish(io, false);
                throw io;
            }
        }
    }

    private static boolean refusedIoctl(Throwable e) {
        for (int i = 0; i < 8 && e != null; ++i, e = e.getCause()) {
            if (e.getMessage() != null && DENIED.matcher(e.getMessage()).find()) return true;
        }
        return false;
    }

    @Override public void close() { finish(null, true); }

    private void finish(IOException error, boolean cancel) {
        Link link;
        synchronized (lock) {
            if (cancel) closed = true;
            if (ended) return;
            ended = true;
            failure = error;
            link = owner;
            owner = null;
            out = null;
            opened.countDown();
            lock.notifyAll();
        }
        // Never wait for sendLock or the reader before closing a blocking Bluetooth socket.
        release(link);
    }

    private static void release(Link link) {
        if (link != null) {
            try { link.close(); } catch (Exception ignored) {}
        }
    }
}

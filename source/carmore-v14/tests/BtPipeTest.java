// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Standalone Java 8 tests. No Android runtime or radio required. */
public final class BtPipeTest {
    private static final int LIMIT = 3000;

    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static void await(CountDownLatch gate) throws IOException {
        try {
            if (!gate.await(LIMIT, TimeUnit.MILLISECONDS)) throw new AssertionError("timeout");
        } catch (InterruptedException e) { throw new IOException(e); }
    }

    private interface Step { void run() throws IOException; }
    private static IOException failed(Step step) {
        try { step.run(); throw new AssertionError("expected IOException"); }
        catch (IOException e) { return e; }
    }

    private static class Fake implements BtPipe.Link {
        final CountDownLatch connected = new CountDownLatch(1), closed = new CountDownLatch(1);
        final CountDownLatch reading = new CountDownLatch(1);
        final AtomicInteger closes = new AtomicInteger();
        InputStream in = new InputStream() {
            public int read() throws IOException {
                reading.countDown();
                await(closed);
                throw new IOException("closed");
            }
        };
        OutputStream out = new ByteArrayOutputStream();
        public void connect() throws IOException { connected.countDown(); }
        public InputStream input() { return in; }
        public OutputStream output() { return out; }
        public void close() { closes.incrementAndGet(); closed.countDown(); }
        void once() throws IOException { await(closed); check(closes.get() == 1); }
    }

    private static void boundedAndEof() throws Exception {
        final byte[] bytes = new byte[161337];
        for (int i = 0; i < bytes.length; ++i) bytes[i] = (byte) (i * 7);
        Fake f = new Fake();
        CountDownLatch full = new CountDownLatch(1);
        f.in = new ByteArrayInputStream(bytes) {
            public synchronized int read(byte[] b, int off, int len) {
                check(len <= 8192);
                int n = super.read(b, off, Math.min(len, 3173));
                if (pos == 65536) full.countDown();
                return n;
            }
        };
        BtPipe p = new BtPipe();
        p.open(() -> f, LIMIT);
        await(full);
        check(f.in.available() == bytes.length - 65536);
        InputStream in = p.input();
        byte[] result = new byte[bytes.length];
        check(in.read(result, 0, 0) == 0);
        result[0] = (byte) in.read();
        for (int i = 1; i < result.length;) {
            int n = in.read(result, i, Math.min(result.length - i, 1457));
            check(n > 0);
            i += n;
        }
        check(in.read() == -1 && Arrays.equals(bytes, result));
        failed(() -> p.send(new byte[1]));
        p.close();
        p.close();
        f.once();
    }

    private static Fake stalled() {
        return new Fake() {
            public void connect() throws IOException {
                super.connect();
                await(closed);
                throw new IOException("cancelled");
            }
        };
    }

    private static void deadlineAndCancel() throws Exception {
        BtPipe timed = new BtPipe();
        Fake blocked = stalled();
        check(failed(() -> timed.open(() -> blocked, 200)) instanceof SocketTimeoutException);
        blocked.once();
        BtPipe p = new BtPipe();
        Fake f = stalled();
        FutureTask<IOException> opening = new FutureTask<>(() -> failed(() -> p.open(() -> f, LIMIT)));
        new Thread(opening).start();
        await(f.connected);
        p.close();
        check(!(opening.get(LIMIT, TimeUnit.MILLISECONDS) instanceof SocketTimeoutException));
        f.once();
        failed(() -> p.open(Fake::new, LIMIT));
    }

    private static void lateSocket() throws Exception {
        BtPipe p = new BtPipe();
        Fake f = new Fake();
        CountDownLatch creating = new CountDownLatch(1), resume = new CountDownLatch(1);
        FutureTask<IOException> task = new FutureTask<>(() -> failed(() -> p.open(() -> {
            creating.countDown();
            await(resume);
            return f;
        }, LIMIT)));
        new Thread(task).start();
        await(creating);
        p.close();
        resume.countDown();
        task.get(LIMIT, TimeUnit.MILLISECONDS);
        f.once();
        check(f.connected.getCount() == 1);
    }

    private static void cancelReadAndWrite() throws Exception {
        BtPipe p = new BtPipe();
        Fake f = new Fake();
        CountDownLatch sending = new CountDownLatch(1);
        f.out = new OutputStream() {
            public void write(int b) throws IOException {
                sending.countDown();
                await(f.closed);
                throw new IOException("cancelled");
            }
        };
        p.open(() -> f, LIMIT);
        await(f.reading);
        InputStream stream = p.input();
        FutureTask<Integer> read = new FutureTask<>(() -> stream.read());
        FutureTask<IOException> write = new FutureTask<>(() -> failed(() -> p.send(new byte[1])));
        new Thread(read).start();
        new Thread(write).start();
        await(sending);
        p.close();
        check(read.get(LIMIT, TimeUnit.MILLISECONDS) == -1);
        write.get(LIMIT, TimeUnit.MILLISECONDS);
        f.once();
    }

    private static void streamFailures() throws Exception {
        for (int i = 0; i < 2; i++) {
            Fake f = new Fake();
            if (i == 0) f.in = null; else f.out = null;
            BtPipe p = new BtPipe();
            failed(() -> p.open(() -> f, LIMIT));
            check(f.reading.getCount() == 1);
            f.once();
        }
        Fake error = new Fake();
        error.in = new InputStream() {
            public int read() { throw new IllegalStateException("private vendor text"); }
        };
        BtPipe p = new BtPipe();
        p.open(() -> error, LIMIT);
        IOException e = failed(() -> p.input().read());
        check(!e.getMessage().contains("private") && e.getCause() instanceof IllegalStateException);
        error.once();
    }

    private static void flush() throws Exception {
        for (String errno : new String[]{"EACCES", "EPERM", "EPIPE"}) {
            BtPipe p = new BtPipe();
            Fake f = new Fake();
            AtomicInteger flushes = new AtomicInteger();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream() {
                public void flush() throws IOException {
                    flushes.incrementAndGet();
                    throw new IOException("ioctl failed " + errno);
                }
            };
            f.out = bytes;
            p.open(() -> f, LIMIT);
            if (errno.equals("EPIPE")) {
                failed(() -> p.send(new byte[]{1}));
            } else {
                p.send(new byte[]{1});
                p.send(new byte[]{2});
                check(Arrays.equals(bytes.toByteArray(), new byte[]{1, 2}));
                check(flushes.get() == 1);
            }
            p.close();
            f.once();
        }
    }

    private static void diagnosticFailures() throws Exception {
        String secret="Private 11:22:33:44:55:66";
        for(int mode=0;mode<6;mode++) {
            final int n=mode;
            final BtPipe p=new BtPipe();
            Fake f=new Fake() {
                @Override public void connect() throws IOException {
                    if(n==1)throw new IOException("Service discovery failed "+secret);
                    if(n==2)throw new IOException("bt get socket manager failed "+secret);
                    if(n==3)throw new NullPointerException("IBluetoothSocketManager "+secret);
                }
            };
            if(n==4)f.in=null;
            if(n==5)f.out=null;
            IOException io=failed(()->p.open(()->{if(n==0)throw new SecurityException(secret);return f;},LIMIT));
            String report=p.failureNote(io);
            boolean terminal=BtPipe.terminal(io);
            String want=new String[]{"权限","服务发现","系统串口","系统串口","输入流","输出流"}[mode];
            if(!report.contains(want))throw new AssertionError("missing "+want+" in "+report);
            check(!report.contains("Private") && !report.contains("11:22"));
            check(terminal==(n==0 || n==2 || n==3));
            p.close();
            if(n>0)f.once();
        }
    }

    private static void serviceFallback() throws Exception {
        UUID standard = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
        UUID plus = UUID.fromString("a45bc7e5-bb50-4949-9de1-f78299cf6d78");
        Throwable sdp = new IOException("SPP connect failed",new IOException("Service discovery failed"));
        Throwable refused = new IOException("SPP connect failed",new IOException("ECONNREFUSED"));
        check(BtPipe.retryDelayMs(sdp,1,2,1,plus)==500);
        check(BtPipe.retryDelayMs(refused,2,3,2,standard)==500);
        check(BtPipe.retryDelayMs(new IOException("SDP fail"),2,1,1,standard)==500);
        check(BtPipe.retryDelayMs(new IOException("Connection refused"),1,2,1,plus)==500);
        // The remembered Plus-first route ends with two standard attempts.
        check(BtPipe.retryDelayMs(refused,1,3,2,standard)==5000);
        check(BtPipe.retryDelayMs(refused,2,2,1,plus)==2000);
        check(BtPipe.retryDelayMs(sdp,1,2,1,null)==2000);
        check(BtPipe.retryDelayMs(sdp,2,3,2,null)==5000);
        check(BtPipe.retryDelayMs(sdp,1,2,1,standard)==2000);
        check(BtPipe.retryDelayMs(sdp,2,3,2,plus)==5000);
        check(BtPipe.retryDelayMs(sdp,2,3,3,standard)==-1);
        for (Throwable slow : new Throwable[]{
                new IOException("Unknown"), new java.io.EOFException(), new IOException("socket closed"),
                new IOException("service discovery in progress"),
                new IOException("service discovery timed out"), new IOException("SDP fail: ETIMEDOUT"),
                new IOException("Service discovery failed",new SocketTimeoutException())}) {
            check(!BtPipe.terminal(slow));
            check(BtPipe.retryDelayMs(slow,1,2,1,plus)==2000);
            check(BtPipe.retryDelayMs(slow,2,3,2,standard)==5000);
        }
        for (Throwable stop : new Throwable[]{
                new SecurityException(), new IOException("Bluetooth disabled"),
                new IOException("SPP phone is not paired"), new IOException("get socket manager failed"),
                new IOException("service discovery failed",new java.io.InterruptedIOException()),
                new IOException("connection refused",new SecurityException())}) {
            check(BtPipe.terminal(stop));
            check(BtPipe.retryDelayMs(stop,1,2,1,plus)==-1);
        }
        // A factory failure never reached the bonded Android socket's connect().
        BtPipe pipe = new BtPipe();
        IOException factoryError=failed(() -> pipe.open(() -> {
            throw new IOException("Connection refused");
        },LIMIT));
        check(pipe.retryDelayMs(factoryError,1,2,1)==2000);
        pipe.close();
    }

    public static void main(String[] args) throws Exception {
        boundedAndEof();
        deadlineAndCancel();
        lateSocket();
        cancelReadAndWrite();
        streamFailures();
        flush();
        diagnosticFailures();
        serviceFallback();
        System.out.println("BtPipeTest OK (buffer, EOF, deadlines, cancellation, races, stream failures, flush, service fallback)");
    }
}

// Run in app_process against the real m.run() and m.a(). The inert doubles never open
// a socket, a USB handle or a worker thread. Stop is injected at deterministic points.
import android.os.Looper;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;

public final class Bridge123Probe {
    private static int checks;
    private static Class<?> worker;

    private static <T> T inert(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        for (Field f : unsafe.getDeclaredFields()) {
            if (f.getType() == unsafe && Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type));
            }
        }
        throw new AssertionError("No inert allocation support");
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
        System.out.println("PASS " + name);
    }

    static final class Input extends InputStream {
        Case owner;
        boolean closed, read;
        public int read() { read = true; owner.stop(); return -1; }
        public void close() { closed = true; }
    }

    static final class Output extends OutputStream {
        boolean closed;
        public void write(int b) { throw new AssertionError("unexpected write"); }
        public void close() { closed = true; }
    }

    static final class Peer extends Socket {
        Case owner;
        boolean closed, configured;
        public void setTcpNoDelay(boolean value) { configured = true; }
        public void setSendBufferSize(int size) {}
        public void setReceiveBufferSize(int size) {}
        public InputStream getInputStream() {
            if (owner.point.equals("input")) owner.stop();
            return owner.input;
        }
        public OutputStream getOutputStream() {
            if (owner.point.equals("output")) owner.stop();
            return owner.output;
        }
        public void close() { closed = true; }
    }

    static final class Listener extends ServerSocket {
        Case owner;
        boolean closed;
        int attempts;
        Listener() throws IOException {}
        public Socket accept() {
            attempts++;
            if (owner.point.equals("accept")) owner.stop();
            return owner.peer;
        }
        public void close() throws IOException {
            closed = true;
            if (owner.point.equals("throw")) throw new IOException("test");
        }
    }

    static final class Case {
        final Object bridge;
        final String point;
        final Listener listener = inert(Listener.class);
        final Peer peer = inert(Peer.class);
        final Input input = new Input();
        final Output output = new Output();

        Case(String point) throws Exception {
            this.point = point;
            listener.owner = peer.owner = input.owner = this;
            bridge = inert(worker);
            set("Y", "Cmd");
            set("Z", "Test");
            set("I0", new byte[12]);
            set("c", listener);
            set("d", true);
        }
        void set(String name, Object value) throws Exception {
            Field f = worker.getField(name);
            f.setAccessible(true);
            f.set(bridge, value);
        }
        void stop() {
            try { worker.getMethod("a").invoke(bridge); }
            catch (Exception e) { throw new AssertionError(e); }
        }
        void run() { ((Runnable) bridge).run(); }
        boolean clean() throws Exception {
            for (String name : new String[]{"c","C0","D0","E0"}) {
                if (worker.getField(name).get(bridge) != null) return false;
            }
            return !worker.getField("d").getBoolean(bridge) && listener.closed && peer.closed;
        }
    }

    public static void main(String[] args) {
        try {
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
            worker = Class.forName("m");
            Case a = new Case("accept");
            a.run();
            check(a.clean() && !a.peer.configured, "late accept closes before setup");
            a.run();
            check(a.clean() && a.listener.attempts == 1, "stopped bridge stays stopped");
            Case b = new Case("input");
            b.run();
            check(b.clean() && b.input.closed && !b.input.read, "late input is dropped");
            Case c = new Case("output");
            c.run();
            check(c.clean() && c.input.closed && c.output.closed && !c.input.read, "late output is dropped");
            Case d = new Case("read");
            d.run();
            check(d.clean() && d.input.read && d.input.closed && d.output.closed, "normal setup reaches read before stop");
            Case e = new Case("throw");
            e.set("C0", e.peer);
            e.set("D0", new BufferedInputStream(e.input));
            e.set("E0", new BufferedOutputStream(e.output));
            e.stop();
            check(e.clean() && e.input.closed && e.output.closed, "listener close failure leaves other closes intact");
            System.out.println("COMPLETE " + checks + " USB bridge");
            System.exit(0);
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
    }
}

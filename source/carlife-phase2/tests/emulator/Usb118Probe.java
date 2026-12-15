// Isolated API 24 app_process test. All application classes come from the installed APK.
// No worker is started, no socket is created and there is no USB manager, device or endpoint.
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.os.Looper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

public final class Usb118Probe {
    private static int checks;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
        System.out.println("PASS " + name);
    }

    // The real m(String) constructor immediately binds a loopback server socket.
    // Allocate inert identities only, never run these threads or open a descriptor.
    private static Object inert(Class<?> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        for (Field f : unsafe.getDeclaredFields()) {
            if (f.getType() == unsafe && Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return unsafe.getMethod("allocateInstance", Class.class).invoke(f.get(null), type);
            }
        }
        throw new AssertionError("No inert allocation support on this emulator");
    }

    private static Field binding(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = owner.getField(name);
        check(field.getType() == type && Modifier.isFinal(field.getModifiers()) &&
                !Modifier.isStatic(field.getModifiers()), owner.getName() + "." + name);
        field.setAccessible(true);
        return field;
    }

    private static void run() throws Exception {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        Class<?> recovery = Class.forName("CarMoreProjectionRecovery");
        Method leave = recovery.getDeclaredMethod("cmLeave");
        Method restore = recovery.getDeclaredMethod("cmRestoreAllowed");
        check(Modifier.isStatic(leave.getModifiers()) && leave.getReturnType() == void.class,
                "manual leave entry resolved");
        check(Modifier.isStatic(restore.getModifiers()) && restore.getReturnType() == boolean.class,
                "restore guard resolved");

        Class<?> n = Class.forName("n"), k = Class.forName("k"), r = Class.forName("r00");
        Class<?> l = Class.forName("l"), m = Class.forName("m"), o = Class.forName("o");
        Field mode = Class.forName("v00").getField("p");
        mode.setInt(null, 2);
        Object manager = n.getMethod("a").invoke(null);
        Object host = o.getMethod("j").invoke(null);
        Object client = r.getMethod("a").invoke(null);
        Field connected = r.getField("i");
        Field usb = o.getField("f");
        Field inUsb = binding(l, "cmUsb", UsbDeviceConnection.class);
        Field outUsb = binding(m, "cmUsb", UsbDeviceConnection.class);
        Field endpoint = binding(l, "cmIn", UsbEndpoint.class);
        Method currentIn = l.getMethod("cmCurrent"), currentOut = m.getMethod("cmCurrent");
        Method read = l.getMethod("cmRead", int.class, byte[].class);
        Method write = o.getMethod("cmWrite", m, int.class, byte[].class, byte[].class);
        Method reset = r.getMethod("cmResetWriter", m, String.class);
        Method lost = n.getMethod("cmLost", k);
        Object reader = l.getConstructor(n).newInstance(manager);
        Object writer = inert(m);
        n.getField("c").set(manager, reader);
        n.getField("d").set(manager, writer);
        l.getField("c").setBoolean(reader, true);
        m.getField("d").setBoolean(writer, true);
        byte[] header = new byte[8], data = new byte[8];
        Arrays.fill(data, (byte) 61);
        byte[] before = data.clone();
        check(usb.get(host) == null && endpoint.get(reader) == null &&
                o.getField("h").get(host) == null, "no USB endpoints or connection");
        check(Boolean.FALSE.equals(currentIn.invoke(reader)), "unbound reader rejected");
        check(Boolean.FALSE.equals(currentOut.invoke(writer)), "unbound writer rejected");
        check(Integer.valueOf(-1).equals(read.invoke(reader, 8, data)), "unbound read rejected");
        check(Integer.valueOf(-1).equals(write.invoke(host, writer, 8, header, data)),
                "unbound write rejected");

        // Reproduce a reconnect while the old workers still look active. Both tokens
        // are only object identities. With null endpoints even a failed guard cannot do I/O.
        Object previous = inert(UsbDeviceConnection.class);
        Object replacement = inert(UsbDeviceConnection.class);
        inUsb.set(reader, previous);
        outUsb.set(writer, previous);
        usb.set(host, replacement);
        connected.setBoolean(client, true);
        check(Boolean.FALSE.equals(currentIn.invoke(reader)), "stale reader rejected");
        check(Boolean.FALSE.equals(currentOut.invoke(writer)), "stale writer rejected");
        check(Integer.valueOf(-1).equals(read.invoke(reader, 8, data)), "stale read rejected");
        check(Integer.valueOf(-1).equals(write.invoke(host, writer, 8, header, data)),
                "stale write rejected");
        check(Arrays.equals(before, data), "buffer unchanged");
        reset.invoke(client, writer, "stale writer");
        check(connected.getBoolean(client), "old writer cannot reset the replacement connection");

        Object newReader = l.getConstructor(n).newInstance(manager);
        Object newWriter = inert(m);
        outUsb.set(newWriter, replacement);
        n.getField("c").set(manager, newReader);
        n.getField("d").set(manager, newWriter);
        reset.invoke(client, writer, "retired writer");
        r.getMethod("resetIfActiveAoaReader", n, l).invoke(client, manager, reader);
        check(connected.getBoolean(client), "retired workers cannot reset a live session");

        Object oldScanner = k.getConstructor(n).newInstance(manager);
        Object newScanner = k.getConstructor(n).newInstance(manager);
        k.getField("d").setBoolean(oldScanner, true);
        k.getField("d").setBoolean(newScanner, true);
        n.getField("b").set(manager, newScanner);
        lost.invoke(manager, oldScanner);
        check(mode.getInt(null) == 2 && connected.getBoolean(client), "old scanner cannot reset session");
        check(n.getField("b").get(manager) == newScanner && k.getField("d").getBoolean(newScanner),
                "new scanner preserved");
        check(usb.get(host) == replacement && n.getField("c").get(manager) == newReader &&
                n.getField("d").get(manager) == newWriter, "new USB binding and workers preserved");

        // No Activity or hardware. Run the actual manual exit and late callback guards.
        usb.set(host, null);
        n.getField("c").set(manager, null);
        n.getField("d").set(manager, null);
        n.getField("b").set(manager, null);
        Class<?> gate = Class.forName("com.carmore.carlife.UsbCycle");
        Method opened = gate.getMethod("opened", String.class, long.class);
        Method loss = gate.getMethod("loss", int.class, long.class, long.class);
        Method held = gate.getMethod("held");
        Method user = gate.getMethod("user");
        long start = android.os.SystemClock.elapsedRealtime();
        opened.invoke(null, "one", start);
        check((Boolean)restore.invoke(null), "normal restore allowed");
        // Resolve both 119 bridge interfaces against the installed APK. Only
        // use inert endpoint identities and guards that reject I/O before JNI.
        Class<?> bridge = Class.forName("CarMoreAoaTransport");
        Class<?> pipe = Class.forName("com.carmore.carlife.UsbPipe");
        Class<?> events = Class.forName(pipe.getName()+"$Events");
        Class<?> guard = Class.forName(pipe.getName()+"$Guard");
        Object observer = bridge.getConstructor().newInstance();
        check(events.isInstance(observer) && guard.isInstance(reader), "119 callbacks bound");
        check((Boolean)bridge.getMethod("active").invoke(observer), "wired I/O active");
        Method parse = bridge.getMethod("validReply", byte[].class, int.class);
        byte[] reply = {0,2,0,0,0,1,0,2,8,1,0,0};
        if (!(Boolean)parse.invoke(observer, reply, 10) ||
            (Boolean)parse.invoke(observer, reply, 9) ||
            (Boolean)parse.invoke(observer, reply, 8))
            throw new AssertionError("version reply parser or buffer limit");
        reply[9]=0;
        if (!(Boolean)parse.invoke(observer, reply, 10))
            throw new AssertionError("let the original engine decide NOT_MATCH");
        Object input = inert(UsbEndpoint.class), output = inert(UsbEndpoint.class);
        pipe.getMethod("begin", UsbDeviceConnection.class, UsbEndpoint.class, UsbEndpoint.class, events)
                .invoke(null, replacement, input, output, observer);
        Method hdr = pipe.getMethod("header", UsbDeviceConnection.class, UsbEndpoint.class, byte[].class,
                int.class, guard);
        check((Integer)hdr.invoke(null, replacement, input, header, 8, reader) == -1, "old reader refused");
        bridge.getMethod("reportPresence", android.hardware.usb.UsbManager.class,
                android.hardware.usb.UsbDevice.class).invoke(null, null, null);
        leave.invoke(null);
        check(!(Boolean)bridge.getMethod("active").invoke(observer), "manual exit stops I/O");
        Field current = pipe.getDeclaredField("current");
        current.setAccessible(true);
        Method end = pipe.getMethod("end", UsbDeviceConnection.class);
        end.invoke(null, previous);
        check(current.get(null)!=null,"old close leaves new I/O alone");
        end.invoke(null, replacement);
        check(current.get(null)==null,"current I/O released");
        check(!connected.getBoolean(client) && !r.getField("h").getBoolean(client), "leave clears link");
        check((Boolean)held.invoke(null) && !(Boolean)restore.invoke(null), "no page restart after leave");
        n.getMethod("c").invoke(manager);
        check(n.getField("b").get(manager) == null, "automatic scanner stays stopped");
        user.invoke(null);
        recovery.getMethod("deferModeSwitch", int.class).invoke(null, 0);
        check((Boolean)restore.invoke(null), "manual selection allowed");
        for (long delay : new long[]{750, 2000, 0}) {
            long age = delay==2000 ? 15054 : 2020;
            opened.invoke(null, "one", start);
            check((Long)loss.invoke(null, 2, start+age, 0L) == delay, "delay " + delay);
            start += age + delay;
        }
        check((Boolean)held.invoke(null) && !(Boolean)restore.invoke(null), "short links stop looping");
        gate.getMethod("detached", String.class).invoke(null, "one");
        check((Boolean)restore.invoke(null), "unplug resets short link counter");

        // Incomplete six-channel startup may already have cleared both state flags.
        // A live USB binding still needs cleanup. No Activity methods or UI are run.
        Class<?> activity = Class.forName("com.baidu.carlifevehicle.CarlifeActivity");
        Field active = activity.getField("P1");
        active.set(null, inert(activity));
        n.getField("b").set(manager, newScanner);
        lost.invoke(manager, newScanner);
        check((Boolean)restore.invoke(null), "idle scanner without transport ignored");
        usb.set(host, replacement);
        lost.invoke(manager, newScanner);
        check(!(Boolean)restore.invoke(null), "partial connection queues cleanup");
        lost.invoke(manager, newScanner);
        check(!(Boolean)recovery.getMethod("canAcceptLink").invoke(null), "cleanup still pending");
        active.set(null, null);
        usb.set(host, null);
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("COMPLETE " + checks);
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
    }
}

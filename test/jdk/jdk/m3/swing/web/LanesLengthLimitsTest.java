/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A web widget model refuses lanes() whose length of nine ints per item has no int
 *          value, and a grow whose rectangle lane of four ints per item has none, with
 *          OutOfMemoryError before it allocates or replaces a lane; a full model doubles its
 *          lanes up to the most items whose rectangles fit an array; lanes() and the growth of
 *          small models give what they gave before
 * @modules java.desktop/jdk.m3.swing.web.model:+open jdk.management
 * @run main/othervm -Xmx256m -Djava.awt.headless=true LanesLengthLimitsTest
 */

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

import jdk.m3.swing.web.model.M3AccordionModel;
import jdk.m3.swing.web.model.M3WebLanes;
import jdk.m3.swing.web.model.M3WebModel;

/** Every check runs; the failures are reported together at the end. */
public class LanesLengthLimitsTest {
    private static final String REFUSAL = "OutOfMemoryError: Required array length too large";
    /** The most items whose rectangle lane, four ints per item, fits Integer.MAX_VALUE - 8. */
    private static final int MOST = 536_870_909;
    /** A refused call may allocate its exception, never a lane. */
    private static final long SMALL = 256 * 1024;
    private static final String[] LANES =
            {"flags", "value", "aux", "group", "rects", "text", "detail", "keys"};

    private static int checks;
    private static int failed;

    private static Method lanes;
    private static Method grow;
    private static Field count;
    private static com.sun.management.ThreadMXBean threads;

    public static void main(String[] args) throws ReflectiveOperationException {
        lanes = M3WebLanes.class.getDeclaredMethod("lanes", int[].class);
        lanes.setAccessible(true);
        grow = M3WebLanes.class.getDeclaredMethod("grow", int.class);
        grow.setAccessible(true);
        count = M3WebLanes.class.getDeclaredField("count");
        count.setAccessible(true);
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t
                && t.isThreadAllocatedMemorySupported() && t.isThreadAllocatedMemoryEnabled()) {
            threads = t;
        } else {
            System.out.println("thread allocation is not measured here");
        }

        sameLanesAsBefore();
        lanesRefusals();
        growRefusals();
        doubling();

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("LanesLengthLimitsTest PASS checks=" + checks);
    }

    /** lanes() of small models is the old result: the header, then nine ints per item. */
    private static void sameLanesAsBefore() throws ReflectiveOperationException {
        for (int items : new int[] {0, 1, 3, 8, 9, 20, 100}) {
            M3WebModel model = filled(items);
            for (int[] header : new int[][] {{}, {7}, sequence(25)}) {
                int[] actual = (int[]) lanes.invoke(model, (Object) header.clone());
                check(Arrays.equals(actual, oldLanes(model, header)),
                        "lanes() of " + items + " items, header of " + header.length);
            }
        }
        M3WebModel model = filled(20);
        int[] snapshot = model.snapshot();
        check(snapshot.length == 25 + 20 * 9
                && Arrays.equals(snapshot, oldLanes(model, Arrays.copyOf(snapshot, 25))),
                "snapshot() of 20 items: " + snapshot.length + " ints");
    }

    /**
     * header.length + count * 9 wrapped in int: to a negative length (NegativeArraySizeException),
     * to a short one (ArrayIndexOutOfBoundsException in the copy loop) or to a 2 GB one.
     */
    private static void lanesRefusals() throws ReflectiveOperationException {
        M3WebModel model = filled(3);
        int[] before = (int[]) lanes.invoke(model, (Object) new int[25]);
        Object[] identities = identities(model);
        // {header length, count}, with the int length the old code asked for
        int[][] cases = {
            {2, 238_609_294},       // 2,147,483,648 = Integer.MIN_VALUE
            {0, 238_609_295},       // 2,147,483,655: -2,147,483,641
            {25, 300_000_000},      // -1,594,967,271
            {25, 477_218_589},      // 4,294,967,326: 30
            {25, MOST},             // 4,831,838,206: 536,870,910
            {25, Integer.MAX_VALUE} // 19,327,352,848: -2,147,483,632
        };
        for (int[] c : cases) {
            count.setInt(model, c[1]);
            int[] header = new int[c[0]];
            long start = allocated();
            String outcome = outcome(() -> lanes.invoke(model, (Object) header));
            long used = allocated() - start;
            String what = "lanes() of " + c[1] + " items, header of " + c[0];
            check(outcome.equals(REFUSAL), what + ": " + outcome);
            if (threads != null) {
                check(used < SMALL, what + " allocated " + used + " bytes");
            }
        }
        count.setInt(model, 3);
        check(Arrays.equals((int[]) lanes.invoke(model, (Object) new int[25]), before)
                && same(identities(model), identities), "lanes() after the refusals");
    }

    /**
     * The rectangle lane needs cap * 4 ints: past MOST that is more than Integer.MAX_VALUE - 8,
     * from 2^29 it wrapped negative and from 2^30 to a short length.
     */
    private static void growRefusals() throws ReflectiveOperationException {
        M3WebModel model = filled(3);
        model.localize(s -> s); // the keys lane too
        Object[] identities = identities(model);
        int[] before = (int[]) lanes.invoke(model, (Object) new int[0]);
        for (int cap : new int[] {MOST + 1, 1 << 29, 600_000_000, 1 << 30, (1 << 30) + 1,
                Integer.MAX_VALUE}) {
            long start = allocated();
            String outcome = outcome(() -> grow.invoke(model, cap));
            long used = allocated() - start;
            check(outcome.equals(REFUSAL), "grow(" + cap + "): " + outcome);
            check(same(identities(model), identities) && model.count() == 3
                    && (threads == null || used < SMALL),
                    "lanes after grow(" + cap + ") are replaced or allocated: " + used + " bytes");
        }
        grow.invoke(model, 16);
        check(ints(model, "flags").length == 16 && ints(model, "rects").length == 64
                && strings(model, "keys").length == 16
                && Arrays.equals((int[]) lanes.invoke(model, (Object) new int[0]), before),
                "grow(16)");
    }

    /**
     * A full model doubled its capacity with count * 2; from 2^28 items that asked grow for more
     * than MOST and was refused, though MOST items fit.
     */
    private static void doubling() throws ReflectiveOperationException {
        Method twice = null;
        try {
            twice = M3WebLanes.class.getDeclaredMethod("twice", int.class);
            twice.setAccessible(true);
        } catch (NoSuchMethodException e) {
            check(false, "M3WebLanes has no twice(int): " + e);
        }
        if (twice != null) {
            Method doubled = twice;
            // {full capacity, new capacity}
            int[][] cases = {{8, 16}, {16, 32}, {1000, 2000}, {1 << 27, 1 << 28},
                    {268_435_454, 536_870_908}, {268_435_455, MOST}, {1 << 28, MOST},
                    {400_000_000, MOST}, {MOST - 1, MOST}};
            for (int[] c : cases) {
                Object actual = doubled.invoke(null, c[0]);
                check(Integer.valueOf(c[1]).equals(actual),
                        "twice(" + c[0] + "): expected " + c[1] + " but was " + actual);
            }
            for (int n : new int[] {MOST, 1 << 29, 1 << 30, Integer.MAX_VALUE}) {
                String outcome = outcome(() -> doubled.invoke(null, n));
                check(outcome.equals(REFUSAL), "twice(" + n + "): " + outcome);
            }
        }
        M3AccordionModel model = new M3AccordionModel();
        int capacity = ints(model, "flags").length;
        for (int i = 0; i < 100; i++) {
            model.add("item " + i);
        }
        while (capacity < 100) {
            capacity *= 2;
        }
        int actual = ints(model, "flags").length;
        check(actual == capacity && ints(model, "rects").length == capacity * 4
                && strings(model, "text").length == capacity && model.count() == 100
                && "item 99".equals(model.text(99)),
                "100 items added: capacity " + actual + ", expected " + capacity);
    }

    /** A laid-out model with items of different states, values, texts and details. */
    private static M3WebModel filled(int items) {
        M3AccordionModel model = new M3AccordionModel();
        for (int i = 0; i < items; i++) {
            int item = i % 3 == 0 ? model.add("item " + i)
                    : model.add(i % 3 == 1 ? null : "item " + i, "detail " + i);
            model.setValue(item, i * 7 - 20);
            model.setAux(item, -i);
            model.setGroup(item, i / 4);
            model.setState(item, 1 << (i % 6), true);
        }
        model.layout(640, 480);
        return model;
    }

    /** lanes() as it was: an int length of header.length + count * 9. */
    private static int[] oldLanes(M3WebLanes model, int[] header)
            throws ReflectiveOperationException {
        int n = count.getInt(model);
        int[] flags = ints(model, "flags"), value = ints(model, "value"), aux = ints(model, "aux");
        int[] group = ints(model, "group"), rects = ints(model, "rects");
        String[] text = strings(model, "text"), detail = strings(model, "detail");
        int[] out = Arrays.copyOf(header, header.length + n * 9);
        int o = header.length;
        for (int i = 0; i < n; i++, o += 9) {
            out[o] = flags[i]; out[o + 1] = value[i]; out[o + 2] = aux[i]; out[o + 3] = group[i];
            System.arraycopy(rects, i * 4, out, o + 4, 4);
            out[o + 8] = (text[i] == null ? 0 : text[i].hashCode())
                    ^ (detail[i] == null ? 0 : detail[i].hashCode() * 31);
        }
        return out;
    }

    private interface Call {
        Object run() throws ReflectiveOperationException;
    }

    private static String outcome(Call call) throws ReflectiveOperationException {
        try {
            Object result = call.run();
            return "returned " + (result instanceof int[] a ? "int[" + a.length + "]" : result);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause();
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    private static long allocated() {
        return threads == null ? 0 : threads.getCurrentThreadAllocatedBytes();
    }

    private static Object[] identities(M3WebLanes model) throws ReflectiveOperationException {
        Object[] out = new Object[LANES.length];
        for (int i = 0; i < LANES.length; i++) {
            out[i] = field(LANES[i]).get(model);
        }
        return out;
    }

    private static boolean same(Object[] a, Object[] b) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    private static int[] ints(M3WebLanes model, String name) throws ReflectiveOperationException {
        return (int[]) field(name).get(model);
    }

    private static String[] strings(M3WebLanes model, String name)
            throws ReflectiveOperationException {
        return (String[]) field(name).get(model);
    }

    private static Field field(String name) throws ReflectiveOperationException {
        Field f = M3WebLanes.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static int[] sequence(int n) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = i * 31 - 7;
        }
        return out;
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}

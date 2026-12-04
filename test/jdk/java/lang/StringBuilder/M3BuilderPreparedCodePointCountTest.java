// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Counting whole prepared String pieces respects descriptor ranges, seams and cold facts
 * @modules java.base/java.lang:+open
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      M3BuilderPreparedCodePointCountTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      -XX:-CompactStrings M3BuilderPreparedCodePointCountTest
 */

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class M3BuilderPreparedCodePointCountTest {
    private static final Method STORAGE;
    private static final Method FACTS;
    private static final Method PEEK;
    private static final Method SLICE;
    private static final Constructor<String> STRING;
    private static final Field LANE;

    static {
        try {
            Class<?> desc = Class.forName("java.lang.M3String");
            STORAGE = String.class.getDeclaredMethod("m3");
            FACTS = desc.getDeclaredMethod("facts");
            PEEK = desc.getDeclaredMethod("factsIfPrepared");
            SLICE = desc.getDeclaredMethod("slice", int.class, int.class);
            STRING = String.class.getDeclaredConstructor(desc);
            LANE = StringBuilder.class.getSuperclass().getDeclaredField("m3Lane");
            AccessibleObject[] entries = {STORAGE, FACTS, PEEK, SLICE, STRING, LANE};
            for (AccessibleObject entry : entries) {
                entry.setAccessible(true);
            }
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static int count(CharSequence builder, int from, int to) {
        return builder instanceof StringBuilder b ? b.codePointCount(from, to)
                : ((StringBuffer) builder).codePointCount(from, to);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void exercise(boolean buffer, boolean sliced)
            throws ReflectiveOperationException {
        char[] payload = new char[240];
        for (int i = 0; i < payload.length; i++) payload[i] = (char) (0x300 + i);
        for (int i = 4; i + 1 < payload.length; i += 5) {
            payload[i] = '\ud802';
            payload[i + 1] = '\udc03';
        }
        payload[2] = (char) (0x500 + (sliced ? 1 : 0) + (buffer ? 2 : 0));
        int start = sliced ? 32 : 0;
        int end = sliced ? 214 : payload.length;
        payload[start] = '\udfff';
        payload[end - 1] = '\udbff';
        String source = new String(payload);
        Object whole = STORAGE.invoke(source);
        check(whole != null, "source must be admitted");
        Object desc = sliced ? SLICE.invoke(whole, start, end) : whole;
        if (sliced) {
            FACTS.invoke(whole);
            source = STRING.newInstance(desc);
            check(STORAGE.invoke(source) == desc, "expected descriptor range");
        }
        check(PEEK.invoke(desc) == null, "new descriptor must be cold");
        char[] origin = java.util.Arrays.copyOfRange(payload, start, end);
        int[] starts = {0, 0, 7};
        int[] ends = {origin.length, origin.length, origin.length - 6};
        CharSequence builder = buffer ? new StringBuffer() : new StringBuilder();
        StringBuilder reference = new StringBuilder();
        for (int i = 0; i < starts.length; i++) {
            char before = '\udbff';
            char after = '\udfff';
            if (builder instanceof StringBuilder b) {
                b.append(before).append(source, starts[i], ends[i]).append(after);
            } else {
                ((StringBuffer) builder).append(before)
                        .append(source, starts[i], ends[i]).append(after);
            }
            reference.append(before).append(origin, starts[i], ends[i] - starts[i]).append(after);
        }
        char[] units = new char[reference.length()];
        reference.getChars(0, units.length, units, 0);
        Object lane = LANE.get(builder);
        check(lane != null, "public append must preserve eligible pieces");
        // Neither building the source nor counting may silently warm a descriptor.
        check(PEEK.invoke(desc) == null, "append forced facts");
        int n = origin.length;
        int[] points = {0, 1, 2, 7, n - 1, n, n + 1, n + 2, n + 3, n + 8,
                units.length - 1, units.length};
        for (int pass = 0; pass < 2; pass++) {
            Object expectedFacts = pass == 0 ? null : FACTS.invoke(desc);
            for (int from : points) {
                for (int to : points) {
                    if (from <= to) {
                        int expected = Character.codePointCount(units, from, to - from);
                        int actual = count(builder, from, to);
                        if (actual != expected) {
                            throw new AssertionError("range " + from + ".." + to
                                    + " expected " + expected + " got " + actual);
                        }
                    }
                }
            }
            check(PEEK.invoke(desc) == expectedFacts, "count changed facts");
            check(LANE.get(builder) == lane, "count changed lane");
        }
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        for (boolean buffer : new boolean[]{false, true}) {
            exercise(buffer, false);
            exercise(buffer, true);
        }
    }
}

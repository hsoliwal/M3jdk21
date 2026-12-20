/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The uid set and maps grow and shrink by their 5/8 load factor computed without int
 *          wrap: a table of 2^29 or more slots neither doubles early nor halves below its
 *          entries, and a table that would need more than 2^30 slots is refused with
 *          IllegalStateException("Capacity exhausted"); small tables keep their capacities
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @run main UidCapacityLimitTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import jdk.internal.m3.paradigm.context.UidIntMap;
import jdk.internal.m3.paradigm.context.UidMap;
import jdk.internal.m3.paradigm.context.UidSet;

public class UidCapacityLimitTest {
    private static final String[] OWNERS = {
        "jdk.internal.m3.paradigm.context.UidIntMap",
        "jdk.internal.m3.paradigm.context.UidMap",
        "jdk.internal.m3.paradigm.context.UidSet",
    };

    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        for (String owner : OWNERS) {
            run(owner + " capacities", () -> capacities(owner));
        }
        run("UidSet entries", UidCapacityLimitTest::setEntries);
        run("UidMap entries", UidCapacityLimitTest::mapEntries);
        run("UidIntMap entries", UidCapacityLimitTest::intMapEntries);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("UidCapacityLimitTest PASS checks=" + checks);
    }

    /** grownCapacity and shrunkCapacity against the load factor in long arithmetic. */
    private static void capacities(String owner) throws Exception {
        Class<?> c = Class.forName(owner);
        Method grown = c.getDeclaredMethod("grownCapacity", int.class, int.class);
        Method shrunk = c.getDeclaredMethod("shrunkCapacity", int.class, int.class);
        grown.setAccessible(true);
        shrunk.setAccessible(true);
        for (int capacity = 8; capacity <= 1 << 12; capacity <<= 1) {
            for (int size = 0; size <= capacity * 5 / 8; size++) {
                same(owner + ".grownCapacity(" + capacity + ", " + size + ")",
                        call(grown, capacity, size), (size + 1L) * 8 > capacity * 5L
                                ? capacity << 1 : capacity);
                if (size > 0) {
                    same(owner + ".shrunkCapacity(" + capacity + ", " + size + ")",
                            call(shrunk, capacity, size), capacity > 8
                                    && (size - 1L) * 8 < (capacity >>> 1) * 5L
                                    ? capacity >>> 1 : capacity);
                }
            }
        }
        // 2^29 slots: 5 * 2^29 has no int value; the table keeps its slots until 5/8 are used
        same(owner + ".grownCapacity(2^29, 2^28)", call(grown, 1 << 29, 1 << 28), 1 << 29);
        same(owner + ".grownCapacity(2^29, 335544319)", call(grown, 1 << 29, 335_544_319),
                1 << 29);
        same(owner + ".grownCapacity(2^29, 335544320)", call(grown, 1 << 29, 335_544_320),
                1 << 30);
        same(owner + ".grownCapacity(2^30, 2^28)", call(grown, 1 << 30, 1 << 28), 1 << 30);
        same(owner + ".grownCapacity(2^30, 671088639)", call(grown, 1 << 30, 671_088_639),
                1 << 30);
        same(owner + ".grownCapacity(2^30, 671088640)", call(grown, 1 << 30, 671_088_640),
                "IllegalStateException: Capacity exhausted");
        same(owner + ".grownCapacity(2^30, MAX)", call(grown, 1 << 30, Integer.MAX_VALUE),
                "IllegalStateException: Capacity exhausted");
        // halving 2^29 slots with more than 2^28 entries would leave more entries than slots
        same(owner + ".shrunkCapacity(2^29, 2^28 + 2)", call(shrunk, 1 << 29, (1 << 28) + 2),
                1 << 29);
        same(owner + ".shrunkCapacity(2^29, 167772161)", call(shrunk, 1 << 29, 167_772_161),
                1 << 29);
        same(owner + ".shrunkCapacity(2^29, 167772160)", call(shrunk, 1 << 29, 167_772_160),
                1 << 28);
        // 2^30 slots: 5 * 2^29 has no int value either
        same(owner + ".shrunkCapacity(2^30, 2^28)", call(shrunk, 1 << 30, 1 << 28), 1 << 29);
        same(owner + ".shrunkCapacity(2^30, 335544321)", call(shrunk, 1 << 30, 335_544_321),
                1 << 30);
    }

    private static void setEntries() throws Exception {
        UidSet set = UidSet.empty();
        for (int i = 0; i < 300; i++) {
            set = set.with(i, ~i);
        }
        same("UidSet size", set.size(), 300);
        same("UidSet slots", slots(set), 512);
        for (int i = 0; i < 300; i++) {
            same("UidSet contains " + i, set.contains(i, ~i), true);
        }
        for (int i = 0; i < 290; i++) {
            set = set.without(i, ~i);
        }
        same("UidSet size after removals", set.size(), 10);
        same("UidSet slots after removals", slots(set), 32);
        for (int i = 290; i < 300; i++) {
            same("UidSet keeps " + i, set.contains(i, ~i), true);
        }
    }

    private static void mapEntries() throws Exception {
        UidMap<String> map = UidMap.empty();
        for (int i = 0; i < 300; i++) {
            map = map.with(i, -i, "v" + i);
        }
        same("UidMap size", map.size(), 300);
        same("UidMap slots", slots(map), 512);
        for (int i = 0; i < 290; i++) {
            map = map.without(i, -i);
        }
        same("UidMap size after removals", map.size(), 10);
        same("UidMap slots after removals", slots(map), 32);
        for (int i = 290; i < 300; i++) {
            same("UidMap value " + i, map.get(i, -i).orElse(null), "v" + i);
        }
    }

    private static void intMapEntries() throws Exception {
        UidIntMap map = UidIntMap.empty();
        for (int i = 0; i < 300; i++) {
            map = map.with(i, 7 * i, i);
        }
        same("UidIntMap size", map.size(), 300);
        same("UidIntMap slots", slots(map), 512);
        for (int i = 0; i < 290; i++) {
            map = map.without(i, 7 * i);
        }
        same("UidIntMap size after removals", map.size(), 10);
        same("UidIntMap slots after removals", slots(map), 32);
        for (int i = 290; i < 300; i++) {
            same("UidIntMap value " + i, map.getOrDefault(i, 7 * i, -1), i);
        }
    }

    private static int slots(Object table) throws ReflectiveOperationException {
        Field high = table.getClass().getDeclaredField("high");
        high.setAccessible(true);
        return ((long[]) high.get(table)).length;
    }

    /** The result, or the simple name and message of what the helper threw. */
    private static Object call(Method m, int capacity, int size) throws IllegalAccessException {
        try {
            return m.invoke(null, capacity, size);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause();
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    private interface Group {
        void run() throws Exception;
    }

    private static void run(String group, Group action) {
        try {
            action.run();
        } catch (Throwable t) {
            checks++;
            failed++;
            System.out.println("failed: " + group + ": " + t);
        }
    }

    private static void same(String what, Object actual, Object expected) {
        checks++;
        if (!expected.equals(actual)) {
            failed++;
            System.out.println("failed: " + what + ": expected " + expected + " but was " + actual);
        }
    }
}

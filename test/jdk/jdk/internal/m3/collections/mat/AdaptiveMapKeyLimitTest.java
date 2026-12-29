// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The adaptive int and long maps refuse a key past 2^29, the most their hash layout
 *          holds, before storing it, where the int map's table size loop never ended and both
 *          builders stored the key and then failed to double their lookup
 * @modules jdk.m3.collections/jdk.internal.m3.collections.mat:+open
 * @run main/othervm AdaptiveMapKeyLimitTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import jdk.internal.m3.collections.mat.AdaptiveIntToIntMap;
import jdk.internal.m3.collections.mat.AdaptiveLongToLongMap;
import jdk.internal.m3.collections.mat.IntList;
import jdk.internal.m3.collections.mat.IntMultiMap;

public class AdaptiveMapKeyLimitTest {
    private static final int MOST_KEYS = 1 << 29;
    /** A call that has not returned after this many milliseconds is taken to loop forever. */
    private static final long PATIENCE = 5_000;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        Method cap = AdaptiveIntToIntMap.class.getDeclaredMethod("cap", int.class);
        Method capacity = AdaptiveLongToLongMap.class.getDeclaredMethod("capacity", int.class);
        for (Method tableSize : new Method[] {cap, capacity}) {
            tableSize.setAccessible(true);
            for (int n = 0; n <= 1 << 16; n++) {
                tableSize(tableSize, n, false);
            }
            int[] large = {1 << 28, (1 << 28) + 1, MOST_KEYS - 1, MOST_KEYS, MOST_KEYS + 1,
                    (1 << 30) - 1, 1 << 30, Integer.MAX_VALUE};
            for (int n : large) {
                tableSize(tableSize, n, true);
            }
        }
        intBuilder();
        longBuilder();
        multiMap();
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("AdaptiveMapKeyLimitTest PASS checks=" + checks);
    }

    /**
     * The least power of two of at least 2 and twice n, for n up to 2^29; past that
     * IllegalArgumentException("map too large"), as AdaptiveLongToLongMap.capacity refuses.
     */
    private static void tableSize(Method tableSize, int n, boolean watched)
            throws InterruptedException {
        String call = tableSize.getName() + "(" + n + ")";
        AtomicReference<Object> result = new AtomicReference<>();
        Runnable invoke = () -> {
            try {
                result.set(tableSize.invoke(null, n));
            } catch (InvocationTargetException e) {
                result.set(e.getCause());
            } catch (ReflectiveOperationException | RuntimeException e) {
                result.set(e);
            }
        };
        if (watched) {
            Thread worker = new Thread(invoke);
            worker.setDaemon(true);
            worker.start();
            worker.join(PATIENCE);
            if (worker.isAlive()) {
                check(false, call + ": did not return in " + PATIENCE + " ms");
                return;
            }
        } else {
            invoke.run();
        }
        Object actual = result.get();
        if (n > MOST_KEYS) {
            tooLarge(actual, call);
            return;
        }
        long expected = 2;
        while (expected < 2L * n) {
            expected <<= 1;
        }
        check(Integer.valueOf((int) expected).equals(actual),
                call + ": expected " + expected + " but was " + actual);
    }

    /** With 2^29 keys the int builder still replaces a value and refuses a new key unchanged. */
    private static void intBuilder() throws ReflectiveOperationException {
        AdaptiveIntToIntMap.Builder builder = AdaptiveIntToIntMap.builder();
        builder.put(7, 70);
        Field size = AdaptiveIntToIntMap.Builder.class.getDeclaredField("size");
        size.setAccessible(true);
        size.setInt(builder, MOST_KEYS);
        Object outcome;
        try {
            builder.put(7, 71);
            outcome = null;
        } catch (RuntimeException e) {
            outcome = e;
        }
        check(outcome == null, "int builder: replacing a value threw " + outcome);
        try {
            builder.put(8, 80);
            outcome = "no exception";
        } catch (RuntimeException e) {
            outcome = e;
        }
        tooLarge(outcome, "int builder: put of key 2^29 + 1");
        check(size.getInt(builder) == MOST_KEYS, "int builder: size " + size.getInt(builder));
        size.setInt(builder, 1);
        AdaptiveIntToIntMap map = builder.build();
        check(map.size() == 1 && map.get(7) == 71 && !map.containsKey(8),
                "int builder: built " + map.size() + " keys");
    }

    /** With 2^29 keys the long builder still replaces a value and refuses a new key unchanged. */
    private static void longBuilder() throws ReflectiveOperationException {
        AdaptiveLongToLongMap.Builder builder = AdaptiveLongToLongMap.builder();
        builder.put(7L, 70L);
        Field size = AdaptiveLongToLongMap.Builder.class.getDeclaredField("size");
        size.setAccessible(true);
        size.setInt(builder, MOST_KEYS);
        Object outcome;
        try {
            builder.put(7L, 71L);
            outcome = null;
        } catch (RuntimeException e) {
            outcome = e;
        }
        check(outcome == null, "long builder: replacing a value threw " + outcome);
        try {
            builder.put(8L, 80L);
            outcome = "no exception";
        } catch (RuntimeException e) {
            outcome = e;
        }
        tooLarge(outcome, "long builder: put of key 2^29 + 1");
        check(size.getInt(builder) == MOST_KEYS, "long builder: size " + size.getInt(builder));
        size.setInt(builder, 1);
        AdaptiveLongToLongMap map = builder.build();
        check(map.size() == 1 && map.get(7L) == 71L && !map.containsKey(8L),
                "long builder: built " + map.size() + " keys");
    }

    /** The multimap keeps every pair, in insertion order per key, across its lane growths. */
    private static void multiMap() {
        IntMultiMap.Builder builder = IntMultiMap.builder();
        int pairs = 100_000;
        int keys = 1_000;
        for (int i = 0; i < pairs; i++) {
            builder.put(i % keys, i);
        }
        IntMultiMap map = builder.build();
        boolean same = map.keyCount() == keys && map.pairCount() == pairs;
        for (int key = 0; key < keys && same; key++) {
            IntList values = map.values(key);
            same = values.size() == pairs / keys;
            for (int j = 0; j < values.size() && same; j++) {
                same = values.getInt(j) == key + j * keys;
            }
        }
        check(same, "the multimap lost or reordered pairs");
        check(map.primitivePayloadBytes() == 4L * (keys + keys + 1 + pairs),
                "multimap payload " + map.primitivePayloadBytes());
    }

    private static void tooLarge(Object actual, String call) {
        check(actual instanceof IllegalArgumentException
                && "map too large".equals(((Throwable) actual).getMessage()),
                call + ": expected IllegalArgumentException(map too large) but was " + actual);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}

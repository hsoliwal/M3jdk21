/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The hash lanes of DefaultedMapView and IndexedCollectionView stop doubling at 1 << 30,
 *          as the table of HashMap does, where the length wrapped to 0 and an insert never ended
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main/othervm HashLaneCapacityTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import jdk.internal.m3.collections.DefaultedMapView;
import jdk.internal.m3.collections.IndexedCollectionView;

public class HashLaneCapacityTest {
    private static final int LIMIT = 1 << 30;
    /** A call that has not returned after this many milliseconds is taken to loop forever. */
    private static final long PATIENCE = 5_000;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        for (Class<?> owner : new Class<?>[] {DefaultedMapView.class,
                IndexedCollectionView.class}) {
            Method hashCapacity = owner.getDeclaredMethod("hashCapacity", int.class, int.class);
            hashCapacity.setAccessible(true);
            String name = owner.getSimpleName();
            int current = 0;
            for (int needed = 1; needed <= 1 << 17; needed++) {
                current = lane(name, hashCapacity, needed, current, false);
            }
            int[][] large = {{1 << 28, 1 << 28}, {1 << 29, 1 << 29}, {1 << 29, 1 << 30},
                    {(1 << 29) + 1, 1 << 29}, {(1 << 29) + 1, 1 << 30}, {(1 << 30) - 1, 1 << 30},
                    {1 << 30, 1 << 30}, {(1 << 30) + 1, 1 << 30},
                    {Integer.MAX_VALUE, 1 << 30}, {Integer.MAX_VALUE, 16}};
            for (int[] pair : large) {
                lane(name, hashCapacity, pair[0], pair[1], true);
            }
        }
        owners();
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("HashLaneCapacityTest PASS checks=" + checks);
    }

    /**
     * current when it is at least twice needed; else current (16 if less) doubled while less
     * than twice needed and less than 1 << 30; OutOfMemoryError when needed fills that length.
     * A watched call runs in a daemon thread, so a call that loops forever fails the check.
     */
    private static int lane(String name, Method hashCapacity, int needed, int current,
            boolean watched) throws InterruptedException {
        long expected = current;
        if (2L * needed > current) {
            expected = Math.max(16, current);
            while (2L * needed > expected && expected < LIMIT) {
                expected <<= 1;
            }
        }
        String call = name + ".hashCapacity(" + needed + ", " + current + ")";
        AtomicReference<Object> result = new AtomicReference<>();
        Runnable invoke = () -> {
            try {
                result.set(hashCapacity.invoke(null, needed, current));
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
                return current;
            }
        } else {
            invoke.run();
        }
        Object actual = result.get();
        if (needed >= expected) {
            check(actual instanceof OutOfMemoryError
                    && "Required array length too large".equals(((Throwable) actual).getMessage()),
                    call + ": expected OutOfMemoryError but was " + actual);
            return current;
        }
        check(Integer.valueOf((int) expected).equals(actual),
                call + ": expected " + expected + " but was " + actual);
        return actual instanceof Integer length ? length : current;
    }

    /** Both owners keep every mapping and element across their growths. */
    private static void owners() {
        int count = 100_000;
        DefaultedMapView<Integer, Integer> map = new DefaultedMapView<>(-1);
        IndexedCollectionView<Integer, Integer> view =
                new IndexedCollectionView<>(value -> value / 2, false);
        for (int i = 0; i < count; i++) {
            map.put(i, i * 3);
            view.add(i);
        }
        boolean same = map.size() == count && view.size() == count && map.get(count) == -1;
        for (int i = 0; i < count && same; i++) {
            same = map.get(i) == i * 3 && view.get(i / 2) == (i & ~1);
        }
        check(same, "a map or view lost a mapping");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}

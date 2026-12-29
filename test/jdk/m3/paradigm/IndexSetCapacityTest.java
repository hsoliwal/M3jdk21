/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An index set refuses a table past 1 << 30 slots with IllegalStateException and keeps
 *          its values, where the doubled int length wrapped and the table shrank to 8 slots or
 *          the growth loop never ended; adding and removing values grows and shrinks it as before
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @run main/othervm -Xmx256m IndexSetCapacityTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;

import jdk.internal.m3.paradigm.context.IndexSet;

/** Every check runs; the failures are reported together at the end. */
public class IndexSetCapacityTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        Method rehash = IndexSet.class.getDeclaredMethod("rehash", int.class);
        rehash.setAccessible(true);
        // add() asks for twice the table: from 1 << 30 slots that was Integer.MIN_VALUE, and a
        // request above 1 << 30 doubled the capacity to 0 for ever
        for (int requested : new int[] {Integer.MIN_VALUE, -2, 0, (1 << 30) + 1,
                Integer.MAX_VALUE}) {
            IndexSet set = filled(100);
            int capacity = set.capacity();
            String outcome = outcome(rehash, set, requested);
            check(outcome.equals("IllegalStateException: Capacity exhausted"),
                    "rehash(" + requested + "): " + outcome);
            check(set.capacity() == capacity && Arrays.equals(set.toArray(), range(100)),
                    "rehash(" + requested + ") changed the set: capacity " + set.capacity());
        }

        // Ordinary growth and shrinking are unchanged
        IndexSet set = filled(100_000);
        check(set.size() == 100_000 && set.capacity() == 262_144, "capacity " + set.capacity());
        for (int value = 10; value < 100_000; value++) {
            set.remove(value);
        }
        check(set.size() == 10 && set.capacity() == 64 && Arrays.equals(set.toArray(), range(10)),
                "after removals: size " + set.size() + ", capacity " + set.capacity());
        check(!set.add(5) && set.add(1_000_000) && set.contains(1_000_000), "add after removals");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("IndexSetCapacityTest PASS checks=" + checks);
    }

    private static IndexSet filled(int count) {
        IndexSet set = new IndexSet();
        for (int value = 0; value < count; value++) {
            set.add(value);
        }
        return set;
    }

    private static int[] range(int count) {
        return IntStream.range(0, count).toArray();
    }

    /** The exception of rehash(requested), "returned", or "timeout" after 20 seconds. */
    private static String outcome(Method rehash, IndexSet set, int requested) throws Exception {
        CompletableFuture<String> call = CompletableFuture.supplyAsync(() -> {
            try {
                rehash.invoke(set, requested);
                return "returned";
            } catch (InvocationTargetException e) {
                return e.getCause().getClass().getSimpleName() + ": " + e.getCause().getMessage();
            } catch (ReflectiveOperationException e) {
                return e.toString();
            }
        });
        try {
            return call.get(20, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            return "timeout";
        } catch (ExecutionException e) {
            return e.getCause().toString();
        }
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}

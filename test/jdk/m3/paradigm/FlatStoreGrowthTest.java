/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A flat store grows by half its capacity plus one, up to Integer.MAX_VALUE - 8 elements,
 *          also from capacities where that growth passes Integer.MAX_VALUE
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context:+open
 * @run main FlatStoreGrowthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Every check runs; the failures are reported together at the end. */
public class FlatStoreGrowthTest {
    private static final int LARGEST = Integer.MAX_VALUE - 8;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method grow = Class.forName("jdk.internal.m3.paradigm.context.FlatStore")
                .getDeclaredMethod("grow", int.class, int.class);
        grow.setAccessible(true);
        // From 1,431,655,766 the int sum old + old / 2 wrapped, and the store grew to exactly the
        // capacity it needed, so every later add copied the whole store
        int[] capacities = {0, 1, 7, 8, 9, 100, 1 << 20, 1_000_000_000, 1_431_655_764,
                1_431_655_765, 1_431_655_766, 1_500_000_000, 2_000_000_000, LARGEST - 1};
        for (int old : capacities) {
            grows(grow, old, old + 1);
            grows(grow, old, (int) Math.min(LARGEST, old + 1000L));
        }
        grows(grow, 10, 100);
        grows(grow, 0, 0);
        for (int needed : new int[] {-1, LARGEST + 1, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            refused(grow, 1_500_000_000, needed);
        }
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("FlatStoreGrowthTest PASS checks=" + checks);
    }

    /** At least the needed capacity, else one and a half times the old one plus one, from 8. */
    private static void grows(Method grow, int old, int needed)
            throws ReflectiveOperationException {
        long expected = Math.max(needed, Math.min(LARGEST, Math.max(8L, old + old / 2L + 1)));
        Object actual = grow.invoke(null, old, needed);
        checks++;
        if (!Integer.valueOf((int) expected).equals(actual)) {
            failed++;
            System.out.println("failed: grow(" + old + ", " + needed + "): expected " + expected
                    + " but was " + actual);
        }
    }

    private static void refused(Method grow, int old, int needed)
            throws ReflectiveOperationException {
        checks++;
        try {
            Object actual = grow.invoke(null, old, needed);
            failed++;
            System.out.println("failed: grow(" + old + ", " + needed + "): expected"
                    + " IllegalStateException but was " + actual);
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof IllegalStateException)) {
                failed++;
                System.out.println("failed: grow(" + old + ", " + needed + "): expected"
                        + " IllegalStateException but was " + e.getCause());
            }
        }
    }
}

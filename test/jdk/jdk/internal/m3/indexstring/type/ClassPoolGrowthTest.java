/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary The class pool grows its lanes by half above 1,431,655,765 entries too, instead of to
 *          exactly the required length after an int wrap
 * @modules java.base/jdk.internal.m3.indexstring.type:+open
 * @run main ClassPoolGrowthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import jdk.internal.m3.indexstring.type.MIndexClassPool;

/** The private growth rule, called with large lengths; no lane is allocated. */
public final class ClassPoolGrowthTest {
    private static final int MAX_ARRAY = Integer.MAX_VALUE - 8;
    private static int checks;
    private static int failed;

    private ClassPoolGrowthTest() { }

    public static void main(String[] args) throws Exception {
        Method grown = MIndexClassPool.class.getDeclaredMethod("grown", int.class, int.class);
        grown.setAccessible(true);
        // current + (current >>> 1) has an int value up to 1,431,655,765
        expect(grown, 0, 1, 2);
        expect(grown, 16, 17, 25);
        expect(grown, 1_000_000_000, 1_000_000_001, 1_500_000_001);
        expect(grown, 1_431_655_764, 1_431_655_765, MAX_ARRAY);
        expect(grown, 1_431_655_765, 1_431_655_766, MAX_ARRAY);
        // From 1,431,655,766 it wrapped, and every growth was to the required length only
        expect(grown, 1_431_655_766, 1_431_655_767, MAX_ARRAY);
        expect(grown, 1_500_000_000, 1_500_000_001, MAX_ARRAY);
        expect(grown, 2_000_000_000, 2_000_000_001, MAX_ARRAY);
        expect(grown, MAX_ARRAY - 1, MAX_ARRAY, MAX_ARRAY);
        try {
            Object next = grown.invoke(null, MAX_ARRAY, MAX_ARRAY + 1);
            check(false, "past the largest lane: " + next);
        } catch (InvocationTargetException e) {
            check(e.getCause() instanceof IllegalStateException,
                    "past the largest lane: " + e.getCause());
        }

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ClassPoolGrowthTest PASS checks=" + checks);
    }

    private static void expect(Method grown, int current, int required, int expected)
            throws Exception {
        int next = (Integer) grown.invoke(null, current, required);
        check(next == expected, "grown(" + current + ", " + required + ") = " + next
                + ", expected " + expected);
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}

// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The interned-row and offset-arena builders grow their lanes by half again, clamped to
 *          Integer.MAX_VALUE - 8, also past 1,431,655,759 elements, where the int sum refused a
 *          length that fits or wrapped to exact-fit growth
 * @modules jdk.m3.collections/jdk.internal.m3.collections.mat:+open
 * @run main ArenaGrowthLengthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class ArenaGrowthLengthTest {
    private static final long LIMIT = Integer.MAX_VALUE - 8L;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        String[][] helpers = {
                {"jdk.internal.m3.collections.mat.InternedRows$Builder", "capacity",
                        "interned row capacity overflow"},
                {"jdk.internal.m3.collections.mat.OffsetIntArena$Builder", "grow",
                        "offset arena capacity"},
                {"jdk.internal.m3.collections.mat.OffsetLongArena$Builder", "grow",
                        "offset arena capacity"}};
        int[][] large = {{1_000_000_000, 1_000_000_001}, {1_431_655_758, 1_431_655_759},
                {1_431_655_759, 1_431_655_760}, {1_431_655_760, 1_431_655_761},
                {1_431_655_765, 1_431_655_766}, {1_431_655_766, 1_431_655_767},
                {1_500_000_000, 1_500_000_001}, {2_000_000_000, 2_000_000_001},
                {Integer.MAX_VALUE - 9, Integer.MAX_VALUE - 8}, {5, Integer.MAX_VALUE - 8},
                {5, Integer.MAX_VALUE - 7}, {5, Integer.MAX_VALUE}};
        for (String[] helper : helpers) {
            Method grow = Class.forName(helper[0])
                    .getDeclaredMethod(helper[1], int.class, int.class);
            grow.setAccessible(true);
            for (int current = 0; current <= 1 << 16; current++) {
                length(grow, helper[2], current, current + 1);
                length(grow, helper[2], current, 3);
            }
            for (int[] pair : large) {
                length(grow, helper[2], pair[0], pair[1]);
            }
        }
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ArenaGrowthLengthTest PASS checks=" + checks);
    }

    /**
     * The required length when it is larger, else current + current / 2 + 1 (at least 2, at
     * most Integer.MAX_VALUE - 8); IllegalStateException for a required length past that.
     */
    private static void length(Method grow, String refusal, int current, int required)
            throws ReflectiveOperationException {
        String call = grow.getDeclaringClass().getName() + "." + grow.getName() + "(" + current
                + ", " + required + ")";
        Object actual;
        try {
            actual = grow.invoke(null, current, required);
        } catch (InvocationTargetException e) {
            actual = e.getCause();
        }
        if (required > LIMIT) {
            check(actual instanceof IllegalStateException
                    && refusal.equals(((Throwable) actual).getMessage()),
                    call + ": expected IllegalStateException but was " + actual);
            return;
        }
        long expected = Math.max(required,
                Math.min(LIMIT, Math.max(2L, (long) current + (current >>> 1) + 1)));
        check(Integer.valueOf((int) expected).equals(actual),
                call + ": expected " + expected + " but was " + actual);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}

/* Copyright 2026 Hitesh Soliwal and contributors. SPDX-License-Identifier: Apache-2.0 */

/*
 * @test
 * @summary The lane length that seven packed collections grow to is half again the current one
 *          also past 1,431,655,765 elements, where the sum wrapped in int and the lane grew to
 *          exactly the required length, so every later append copied the whole lane
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main RowIndexGrownLengthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class RowIndexGrownLengthTest {
    private static final long LIMIT = Integer.MAX_VALUE - 8L;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method grownLength = Class.forName("jdk.internal.m3.collections.PackedLongRowIndex")
                .getDeclaredMethod("grownLength", int.class, int.class);
        grownLength.setAccessible(true);
        for (int current = 0; current <= 1 << 16; current++) {
            length(grownLength, current, current + 1);
            length(grownLength, current, 3);
        }
        int[][] large = {{1_000_000_000, 1_000_000_001}, {1_431_655_758, 1_431_655_759},
                {1_431_655_765, 1_431_655_766}, {1_431_655_766, 1_431_655_767},
                {1_431_655_767, 1_431_655_768}, {1_500_000_000, 1_500_000_001},
                {2_000_000_000, 2_000_000_001}, {Integer.MAX_VALUE - 9, Integer.MAX_VALUE - 8},
                {5, Integer.MAX_VALUE - 8}, {5, Integer.MAX_VALUE - 7}, {5, -1}};
        for (int[] pair : large) {
            length(grownLength, pair[0], pair[1]);
        }
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("RowIndexGrownLengthTest PASS checks=" + checks);
    }

    /**
     * The required length when it is larger, else current + current / 2 + 1 (at least 4, at
     * most Integer.MAX_VALUE - 8); IllegalArgumentException for a required length past that.
     */
    private static void length(Method grownLength, int current, int required)
            throws ReflectiveOperationException {
        String call = "grownLength(" + current + ", " + required + ")";
        Object actual;
        try {
            actual = grownLength.invoke(null, current, required);
        } catch (InvocationTargetException e) {
            actual = e.getCause();
        }
        if (required < 0 || required > LIMIT) {
            check(actual instanceof IllegalArgumentException,
                    call + ": expected IllegalArgumentException but was " + actual);
            return;
        }
        long expected = Math.max(required,
                Math.min(LIMIT, Math.max(4L, (long) current + (current >>> 1) + 1)));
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

/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The colour cache of a web component doubles as a Vector does; near the array limit it
 *          grows to what still fits, and past it refuses with an OutOfMemoryError instead of
 *          wrapping the doubled length
 * @modules java.desktop/jdk.m3.swing.web:+open
 * @run main/othervm -Djava.awt.headless=true ColorCacheGrowthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class ColorCacheGrowthTest {
    private static final int SOFT_MAX = Integer.MAX_VALUE - 8;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Exception {
        Method grown = Class.forName("jdk.m3.swing.web.M3WebComponent")
                .getDeclaredMethod("grown", int.class);
        grown.setAccessible(true);
        int[][] lengths = {
            {0, 1}, {1, 2}, {16, 32}, {1 << 29, 1 << 30}, {(1 << 30) - 5, SOFT_MAX - 1},
            {(1 << 30) - 4, SOFT_MAX}, {1 << 30, SOFT_MAX}, {SOFT_MAX - 1, SOFT_MAX},
            {SOFT_MAX, SOFT_MAX + 1},
            {Integer.MAX_VALUE - 1, Integer.MAX_VALUE},
        };
        for (int[] pair : lengths) {
            same("grown(" + pair[0] + ")", call(grown, pair[0]), pair[1]);
        }
        same("grown(Integer.MAX_VALUE)", call(grown, Integer.MAX_VALUE),
                "OutOfMemoryError: Required array length 2147483647 + 1 is too large");
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("ColorCacheGrowthTest PASS checks=" + checks);
    }

    /** The result, or the simple name and message of what the helper threw. */
    private static Object call(Method m, int length) throws IllegalAccessException {
        try {
            return m.invoke(null, length);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause();
            return t.getClass().getSimpleName() + ": " + t.getMessage();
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

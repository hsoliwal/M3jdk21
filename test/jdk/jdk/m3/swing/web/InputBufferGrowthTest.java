/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The text buffer of an input model grows to twice the text while that fits an array,
 *          then to the largest array length, where the doubled int length wrapped negative;
 *          typed and set texts read back as before
 * @modules java.desktop/jdk.m3.swing.web.model:+open
 * @run main/othervm -Djava.awt.headless=true InputBufferGrowthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import jdk.m3.swing.web.model.M3InputModel;
import jdk.m3.swing.web.model.M3SearchModel;

/** Every check runs; the failures are reported together at the end. */
public class InputBufferGrowthTest {
    private static final int LARGEST = Integer.MAX_VALUE - 8;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        // setValueText and insert(char) doubled the buffer with v.length() * 2 and len * 2, which
        // is negative from 2^30 chars (NegativeArraySizeException where an array still fits).
        // Both now take the length from one private helper; the texts that reach it need more
        // than a gigabyte, so the helper itself is checked here.
        Method twice = null;
        try {
            twice = M3InputModel.class.getDeclaredMethod("twice", int.class);
            twice.setAccessible(true);
        } catch (NoSuchMethodException e) {
            check(false, "M3InputModel has no twice(int): " + e);
        }
        if (twice != null) {
            // {length, new length}: as ArraysSupport.newLength(length, 1, length) grows an array
            int[][] cases = {{16, 32}, {17, 34}, {1000, 2000}, {1 << 29, 1 << 30},
                    {(1 << 30) - 5, 2_147_483_638}, {(1 << 30) - 4, LARGEST}, {1 << 30, LARGEST},
                    {(1 << 30) + 1, LARGEST}, {2_000_000_000, LARGEST}, {LARGEST - 1, LARGEST},
                    {LARGEST, LARGEST + 1}, {Integer.MAX_VALUE - 1, Integer.MAX_VALUE}};
            for (int[] c : cases) {
                Object actual = twice.invoke(null, c[0]);
                check(Integer.valueOf(c[1]).equals(actual),
                        "twice(" + c[0] + "): expected " + c[1] + " but was " + actual);
            }
            String refused;
            try {
                refused = "returned " + twice.invoke(null, Integer.MAX_VALUE);
            } catch (InvocationTargetException e) {
                refused = e.getCause().getClass().getSimpleName() + ": "
                        + e.getCause().getMessage();
            }
            check(refused.equals("OutOfMemoryError: Required array length too large"),
                    "twice(Integer.MAX_VALUE): " + refused);
        }

        // Typed and set texts past the first buffers read back as before
        M3SearchModel model = new M3SearchModel();
        String set = "a".repeat(100);
        model.setValueText(set);
        check(model.valueText().equals(set) && model.caret() == 100, "set text");
        StringBuilder typed = new StringBuilder(set);
        for (int i = 0; i < 1000; i++) {
            char c = (char) ('b' + i % 20);
            model.insert(c);
            typed.append(c);
        }
        check(model.valueText().equals(typed.toString()) && model.caret() == 1100, "typed text");
        model.setCaret(0);
        model.insert('z');
        check(model.valueText().equals("z" + typed), "text typed at the start");
        String longer = "q".repeat(5000);
        model.setValueText(longer);
        check(model.valueText().equals(longer), "longer text");

        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("InputBufferGrowthTest PASS checks=" + checks);
    }

    private static void check(boolean condition, String what) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + what);
        }
    }
}

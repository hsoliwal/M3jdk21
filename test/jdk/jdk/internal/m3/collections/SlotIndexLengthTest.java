/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The index lane of the slot index is the least power of two of at least eight and twice
 *          the slots; a slot count whose lane length has no int value is refused, not wrapped
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main SlotIndexLengthTest
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class SlotIndexLengthTest {
    private static final int FIRST_REFUSED = (1 << 29) + 1;

    private static int checks;
    private static int failed;

    public static void main(String[] args) throws ReflectiveOperationException {
        Method length = Class.forName("jdk.internal.m3.collections.SlotIndex")
                .getDeclaredMethod("length", int.class);
        length.setAccessible(true);
        for (int slots = 0; slots <= 1 << 16; slots++) {
            fits(length, slots);
        }
        int[] large = {(1 << 20) + 1, (1 << 28) - 1, 1 << 28, (1 << 28) + 1, (1 << 29) - 1,
                1 << 29};
        for (int slots : large) {
            fits(length, slots);
        }
        int[] refused = {FIRST_REFUSED, (1 << 30) - 1, 1 << 30, (1 << 30) + 1,
                Integer.MAX_VALUE - 1, Integer.MAX_VALUE};
        for (int slots : refused) {
            refused(length, slots);
        }
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("SlotIndexLengthTest PASS checks=" + checks);
    }

    /** The least power of two that is at least 8 and at least twice the slots. */
    private static void fits(Method length, int slots) throws ReflectiveOperationException {
        long expected = 8;
        while (expected < 2L * slots) {
            expected <<= 1;
        }
        Object actual = length.invoke(null, slots);
        checks++;
        if (!Integer.valueOf((int) expected).equals(actual)) {
            failed++;
            System.out.println("failed: length(" + slots + "): expected " + expected
                    + " but was " + actual);
        }
    }

    private static void refused(Method length, int slots) throws ReflectiveOperationException {
        checks++;
        try {
            Object actual = length.invoke(null, slots);
            failed++;
            System.out.println("failed: length(" + slots + "): expected ArithmeticException"
                    + " but was " + actual);
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof ArithmeticException)) {
                failed++;
                System.out.println("failed: length(" + slots + "): expected ArithmeticException"
                        + " but was " + e.getCause());
            }
        }
    }
}

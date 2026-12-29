// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
/*
 * @test
 * @bug 8387541
 * @summary A composite StringBuilder or StringBuffer (M3 String storage) applies the same length
 *          limits as a flat one: a request over the UTF-16 limit throws OutOfMemoryError and
 *          leaves the builder usable, instead of an overflowed, too small capacity
 * @run main CompositeBuilderLengthLimitTest
 * @run main/othervm -XX:+UnlockExperimentalVMOptions -XX:+UseM3StringStorage
 *      CompositeBuilderLengthLimitTest composite
 */

import java.util.Arrays;

public class CompositeBuilderLengthLimitTest {
    private static final int UTF16_LIMIT = Integer.MAX_VALUE >> 1;
    private static final int PIECE = 1 << 20;

    public static void main(String[] args) {
        String wide = text('ж', 100);
        for (int minimum : new int[] {UTF16_LIMIT + 1, UTF16_LIMIT + 5000, 1610612736,
                Integer.MAX_VALUE - 8, Integer.MAX_VALUE}) {
            capacityRequest(wide, minimum);
        }
        if (args.length != 0) {
            // Only a composite builder reaches this length without the memory for it.
            String latin = text('a', PIECE);
            wideAfterLatin("append(String)", latin, sb -> sb.append(wide));
            wideAfterLatin("append(char)", latin, sb -> sb.append('ж'));
            wideAfterLatin("insert", latin, sb -> sb.insert(7, wide));
            wideAfterLatin("replace", latin, sb -> sb.replace(7, 9, wide));
        }
    }

    private static void capacityRequest(String wide, int minimum) {
        StringBuilder sb = new StringBuilder().append(wide);
        expectOutOfMemory("ensureCapacity " + minimum, () -> sb.ensureCapacity(minimum));
        StringBuffer buffer = new StringBuffer().append(wide);
        expectOutOfMemory("buffer " + minimum, () -> buffer.ensureCapacity(minimum));
        sb.append('x').setLength(50);
        check(sb.toString().equals(wide.substring(0, 50)), "content after the refusal");
    }

    private static void wideAfterLatin(String name, String latin,
            java.util.function.Consumer<StringBuilder> edit) {
        StringBuilder sb = new StringBuilder();
        while (sb.length() <= UTF16_LIMIT) {
            sb.append(latin);
        }
        int length = sb.length();
        expectOutOfMemory(name, () -> edit.accept(sb));
        check(sb.length() == length, name + ": length " + sb.length());
        sb.append('b');
        check(sb.charAt(length) == 'b' && sb.charAt(length - 1) == 'a', name + ": content");
        sb.delete(8, length);
        check(sb.toString().equals("aaaaaaaab"), name + ": " + sb);
    }

    /** A text made at run time, so that it can enter the String pool of the composite mode. */
    private static String text(char unit, int length) {
        char[] units = new char[length];
        Arrays.fill(units, unit);
        return new String(units);
    }

    private static void expectOutOfMemory(String name, Runnable action) {
        try {
            action.run();
        } catch (OutOfMemoryError expected) {
            return;
        }
        throw new AssertionError(name + ": no OutOfMemoryError");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

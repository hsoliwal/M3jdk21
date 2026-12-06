/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary Bounded and full-range IndexMaskWindow scans preserve every unsigned two-mask case
 * @requires (os.family == "linux" | os.family == "mac" | os.family == "windows")
 * @modules jdk.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} IndexMaskWindowTwoMaskTest.java
 * @run main/othervm -Xcheck:jni --patch-module jdk.m3.collections=${test.classes}
 *      jdk.m3.collections.IndexMaskWindowTwoMaskTest
 * @run main/othervm -Xint -Xcheck:jni --patch-module jdk.m3.collections=${test.classes}
 *      jdk.m3.collections.IndexMaskWindowTwoMaskTest
 */
package jdk.m3.collections;

import java.util.Arrays;

public final class IndexMaskWindowTwoMaskTest {
    private static final int SENTINEL = 0x51e69de0;
    private static final int OFFSET = 3;
    private static final int SIZE = 261;

    private IndexMaskWindowTwoMaskTest() { }

    public static void main(String[] args) {
        if (!IndexMaskCompactor.nativeAvailable()) throw new AssertionError("JNI required");
        int[] rows = new int[SIZE];
        byte[] states = new byte[SIZE];
        for (int i = 0; i < SIZE; i++) {
            rows[i] = (i % 5 == 0) ? Integer.MIN_VALUE : (i - SIZE / 2);
            states[i] = (byte) (i - 3);
        }
        int[] originalRows = rows.clone();
        byte[] originalStates = states.clone();
        int[] expected = new int[SIZE + 2 * OFFSET];
        int[] actual = expected.clone();
        long comparisons = 0;
        for (int required = 0; required < 256; required++) {
            for (int excluded = 0; excluded < 256; excluded++) {
                // The first scenario sees all byte values in carrier order.
                comparisons += check(rows, states, 3, 259, required, excluded, 256,
                        true, expected, actual);
                // The second runs through native chunk boundaries and may stop early.
                comparisons += check(rows, states, 1, 259, required, excluded, 7,
                        true, expected, actual);
                // Compare the full-source entry point as well, with the same fixed cap.
                comparisons += check(rows, states, 1, SIZE, required, excluded, 7,
                        false, expected, actual);
            }
        }
        if (!Arrays.equals(originalRows, rows) || !Arrays.equals(originalStates, states)) {
            throw new AssertionError("source arrays changed");
        }
        comparisons += fullThenPartialFlush();
        System.out.println("INDEX_MASK_TWO_MASK_PASS comparisons=" + comparisons);
    }

    private static int fullThenPartialFlush() {
        int first = 3;
        int end = first + 257;
        int[] rows = new int[end + 1];
        byte[] states = new byte[rows.length];
        Arrays.fill(states, (byte) 1);
        for (int relative = 0; relative < 257; relative++) {
            int i = first + relative;
            rows[i] = (i % 7 == 0) ? Integer.MIN_VALUE : i;
            if (relative < 63 || (relative >= 128 && relative <= 192) || relative == 256) {
                states[i] = (byte) 0x80;
            }
        }
        int[] expected = new int[130 + 2 * OFFSET];
        int[] actual = expected.clone();
        // Each input chunk contributes 63, 65, then 1. At limit 130 the last
        // output must come from the final partial flush, not the output-cap flush.
        int comparisons = 0;
        for (int limit = 128; limit <= 130; limit++) {
            comparisons += check(rows, states, first, end, 0x80, 1, limit,
                    true, expected, actual);
        }
        return comparisons;
    }

    private static boolean admitted(byte state, int required, int excluded) {
        int unsigned = Byte.toUnsignedInt(state);
        // Independent per-bit oracle: forbidden and required bits can conflict.
        for (int bit = 0; bit < 8; bit++) {
            boolean on = (unsigned >>> bit) % 2 != 0;
            if (on ? (excluded >>> bit) % 2 != 0 : (required >>> bit) % 2 != 0) {
                return false;
            }
        }
        return true;
    }

    private static int check(int[] rows, byte[] states, int first, int end, int required,
            int excluded, int limit, boolean bounded, int[] expected, int[] actual) {
        Arrays.fill(expected, SENTINEL);
        int written = 0;
        int next = first;
        while (next < end && written < limit) {
            if (admitted(states[next], required, excluded)) {
                expected[OFFSET + written++] = rows[next];
            }
            next++;
        }
        long want = (((long) next) << 32) | written;
        for (var backend : BACKENDS) {
            Arrays.fill(actual, SENTINEL);
            long got = bounded
                    ? IndexMaskWindow.scanBounded(rows, states, first, end - first, required,
                            excluded, actual, OFFSET, limit, backend)
                    : IndexMaskWindow.scan(rows, states, first, required, excluded,
                            actual, OFFSET, limit, backend);
            if (want != got || !Arrays.equals(expected, actual)) {
                throw new AssertionError("required=" + required + ", excluded=" + excluded
                        + ", first=" + first + ", end=" + end + ", limit=" + limit
                        + ", bounded=" + bounded + ", backend=" + backend);
            }
        }
        return BACKENDS.length;
    }

    private static final IndexMaskCompactor.Backend[] BACKENDS =
            IndexMaskCompactor.Backend.values();
}

// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary countBits(Integer.MAX_VALUE) refuses the output of 2^31 counts with
 *          OutOfMemoryError, where n + 1 wrapped and the array size was negative
 * @run main CountBitsLengthTest
 */

import jdk.m3.algorithm.ArrayAlgorithms;

public class CountBitsLengthTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) {
        for (int n = 0; n <= 1 << 12; n++) {
            int[] counts = ArrayAlgorithms.countBits(n);
            boolean same = counts.length == n + 1;
            for (int i = 0; i <= n && same; i++) {
                same = counts[i] == Integer.bitCount(i);
            }
            check(same, "countBits(" + n + ")");
        }
        int[] refused = {-1, Integer.MIN_VALUE};
        for (int n : refused) {
            Throwable thrown = thrown(n);
            check(thrown instanceof IllegalArgumentException,
                    "countBits(" + n + "): expected IllegalArgumentException but was " + thrown);
        }
        Throwable thrown = thrown(Integer.MAX_VALUE);
        check(thrown instanceof OutOfMemoryError
                && "Required array length too large".equals(thrown.getMessage()),
                "countBits(Integer.MAX_VALUE): expected OutOfMemoryError but was " + thrown);
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("CountBitsLengthTest PASS checks=" + checks);
    }

    private static Throwable thrown(int n) {
        try {
            int[] counts = ArrayAlgorithms.countBits(n);
            return new AssertionError("returned " + counts.length + " counts");
        } catch (RuntimeException | OutOfMemoryError e) {
            return e;
        }
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            failed++;
            System.out.println("failed: " + message);
        }
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The test for a prime ends for the largest primes a long can hold
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main/timeout=600 LargestPrimeTest
 */

import java.util.stream.LongStream;

import jdk.internal.m3.paradigm.contract.MathematicsOperations;

public class LargestPrimeTest {
    public static void main(String[] args) {
        for (long n = -3; n < 3_000; n++) {
            long number = n;
            check(n, n > 1 && LongStream.range(2, n).noneMatch(i -> number % i == 0));
        }
        for (long root : new long[] {46_337, 46_349, 65_521, 94_906_249}) {
            check(root, true);
            check(root * root, false);
        }
        check(Long.MAX_VALUE, false);
        // The square of its last divisor is near Long.MAX_VALUE, and the next square is beyond it.
        check(9_223_372_036_854_775_783L, true);
    }

    private static void check(long n, boolean prime) {
        if (MathematicsOperations.isPrime(n) != prime) throw new AssertionError(n + " " + !prime);
    }
}

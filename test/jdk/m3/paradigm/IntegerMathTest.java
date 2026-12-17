/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Binomial coefficients and least common multiples that fit a long are exact, also when
 *          a product on the way to them does not fit
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.contract
 * @run main IntegerMathTest
 */

import java.math.BigInteger;

import jdk.internal.m3.paradigm.contract.MathematicsOperations;

public class IntegerMathTest {
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

    public static void main(String[] args) {
        for (int n = 0; n <= 120; n++) {
            BigInteger exact = BigInteger.ONE;
            for (int k = 0; k <= n; k++) {
                if (exact.compareTo(MAX) <= 0) {
                    equal(exact.longValue(), MathematicsOperations.binomial(n, k),
                            "binomial " + n + ", " + k);
                }
                exact = exact.multiply(BigInteger.valueOf(n - k))
                        .divide(BigInteger.valueOf(k + 1));
            }
            equal(0, MathematicsOperations.binomial(n, n + 1), "too many chosen");
        }
        equal(7219428434016265740L, MathematicsOperations.binomial(66, 33), "66, 33");
        equal(Integer.MAX_VALUE * (Integer.MAX_VALUE - 1L) / 2,
                MathematicsOperations.binomial(Integer.MAX_VALUE, 2), "pairs");

        long[] values = {1, 2, 3, 12, 1L << 32, 6_000_000_000L, 4_000_000_000L,
            3_037_000_499L, Long.MAX_VALUE / 2, Long.MAX_VALUE, -1, -12, -6_000_000_000L};
        for (long a : values) {
            for (long b : values) {
                BigInteger x = BigInteger.valueOf(a);
                BigInteger y = BigInteger.valueOf(b);
                BigInteger exact = x.multiply(y).abs().divide(x.gcd(y));
                if (exact.compareTo(MAX) <= 0) {
                    equal(exact.longValue(), MathematicsOperations.lcm(a, b),
                            "lcm " + a + ", " + b);
                }
            }
            equal(0, MathematicsOperations.lcm(a, 0), "lcm with zero");
        }
    }

    private static void equal(long wanted, long got, String what) {
        if (wanted != got) throw new AssertionError(what + ": " + got + ", not " + wanted);
    }
}

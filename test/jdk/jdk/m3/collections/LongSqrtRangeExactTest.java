// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
/*
 * @test
 * @summary Representable sqrt-decomposition interval sums must survive overflowing intermediate reductions
 * @modules jdk.m3.collections/jdk.internal.m3.collections.range
 * @run main LongSqrtRangeExactTest
 */

import java.math.BigInteger;
import java.util.Random;
import jdk.internal.m3.collections.range.LongSqrtDecomposition;

public final class LongSqrtRangeExactTest {
    private static final BigInteger MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static int checks;
    private static int accepted;
    private static int refused;
    private static int unconstructible;

    private static void equal(long expected, long actual, String message) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(message + ": expected=" + expected + ", actual=" + actual);
        }
    }

    private static void checkInterval(LongSqrtDecomposition index, long[] data, int from, int to) {
        BigInteger sum = BigInteger.ZERO;
        for (int i = from; i < to; i++) {
            sum = sum.add(BigInteger.valueOf(data[i]));
        }
        boolean fits = sum.compareTo(MIN) >= 0 && sum.compareTo(MAX) <= 0;
        try {
            long actual = index.rangeSum(from, to);
            if (!fits) {
                throw new AssertionError("missing refusal range " + from + ".." + to);
            }
            equal(sum.longValueExact(), actual, "range " + from + ".." + to);
            accepted++;
        } catch (ArithmeticException overflow) {
            if (fits) {
                throw new AssertionError("false intermediate overflow in " + from + ".." + to
                        + " mathematical=" + sum, overflow);
            }
            refused++;
            checks++;
        }
    }

    private static void exercise(long[] data) {
        LongSqrtDecomposition index;
        try {
            index = new LongSqrtDecomposition(data);
        } catch (ArithmeticException invalidBlock) {
            unconstructible++;
            return;
        }
        equal(data.length, index.length(), "length");
        for (int i = 0; i < data.length; i++) {
            equal(data[i], index.get(i), "point " + i);
        }
        for (int from = 0; from <= data.length; from++) {
            for (int to = from; to <= data.length; to++) {
                checkInterval(index, data, from, to);
            }
        }
        if (data.length > 0) {
            checkInterval(index, data, 0, data.length);
        }
        long[] snapshot = index.values();
        for (int i = 0; i < data.length; i++) {
            equal(data[i], snapshot[i], "values copy " + i);
        }
    }

    public static void main(String[] args) {
        long max = Long.MAX_VALUE, min = Long.MIN_VALUE;
        exercise(new long[]{max,0,0,1,0,0,-1,0,0});
        exercise(new long[]{min,0,0,-1,0,0,1,0,0});
        exercise(new long[]{max,0,0,1,0,0,-2,0,0});
        exercise(new long[]{min,0,0,-1,0,0,2,0,0});
        exercise(new long[]{});
        exercise(new long[]{0});
        exercise(new long[]{-1,0,1,0,0,0,0,0,0});
        Random random = new Random(20261231L);
        long[] values = {min, min+1, -max, -2, -1, 0, 1, 2, max-1, max};
        for (int length = 0; length <= 36; length++) {
            for (int sample = 0; sample < 90; sample++) {
                long[] data = new long[length];
                for (int i = 0; i < length; i++) data[i] = values[random.nextInt(values.length)];
                exercise(data);
            }
        }
        LongSqrtDecomposition bounds = new LongSqrtDecomposition(new long[]{0,1,2});
        try { bounds.rangeSum(-1, 2); throw new AssertionError("accepted negative boundary"); }
        catch (IndexOutOfBoundsException correct) { checks++; }
        try { bounds.rangeSum(1, 4); throw new AssertionError("accepted upper boundary"); }
        catch (IndexOutOfBoundsException correct) { checks++; }
        if (accepted == 0 || refused == 0 || unconstructible == 0) {
            throw new AssertionError("missing acceptance/refusal/constructor controls");
        }
        System.out.println("SQRT_RANGE_EXACT_PASS checks=" + checks + " accepted=" + accepted
                + " refused=" + refused + " invalidConstruction=" + unconstructible);
    }
}

// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors
/*
 * @test
 * @summary LongFenwickTree range sums accept representable intervals when prefixes overflow
 * @modules jdk.m3.collections/jdk.m3.collections.range
 * @run main LongFenwickRangeExactTest
 */
import java.math.BigInteger;
import java.util.Random;
import jdk.m3.collections.range.LongFenwickTree;

public final class LongFenwickRangeExactTest {
    private static final BigInteger MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static int checks;
    private static int accepted;
    private static int refused;

    private static void equal(long expected, long actual, String context) {
        checks++;
        if (expected != actual) throw new AssertionError(context + ": expected=" + expected + " actual=" + actual);
    }

    private static void checkRange(LongFenwickTree tree, long[] values, int from, int to) {
        BigInteger result = BigInteger.ZERO;
        for (int i = from; i < to; i++) result = result.add(BigInteger.valueOf(values[i]));
        final boolean fits = result.compareTo(MIN) >= 0 && result.compareTo(MAX) <= 0;
        try {
            long actual = tree.rangeSum(from, to);
            if (!fits) throw new AssertionError("missing overflow refusal " + from + ".." + to);
            equal(result.longValueExact(), actual, "interval " + from + ".." + to);
            accepted++;
        } catch (ArithmeticException ex) {
            if (fits) throw new AssertionError("false overflow refusal " + from + ".." + to
                    + " mathematical=" + result, ex);
            refused++;
            checks++;
        }
    }

    private static void exercise(long[] values) {
        LongFenwickTree tree;
        try { tree = new LongFenwickTree(values); }
        catch (ArithmeticException invalidIntermediateBlock) { return; }
        equal(values.length, tree.size(), "size");
        for (int i = 0; i < values.length; i++) equal(values[i], tree.point(i), "point " + i);
        for (int from = 0; from <= values.length; from++) {
            for (int to = from; to <= values.length; to++) checkRange(tree, values, from, to);
        }
    }

    public static void main(String[] args) {
        long max = Long.MAX_VALUE, min = Long.MIN_VALUE;
        exercise(new long[] {max, 0, 1, -1});
        exercise(new long[] {min, 0, -1, 1});
        exercise(new long[] {max, 0, -1, 1});
        exercise(new long[] {min, 0, 1, -1});
        exercise(new long[] {max, 0, min, 0, max, -max, 0, 0});
        exercise(new long[] {});
        Random r = new Random(20261230L);
        long[] pool = {min, min + 1, -max, -2, -1, 0, 1, 2, max - 1, max};
        for (int length = 0; length <= 32; length++) {
            for (int sample = 0; sample < 64; sample++) {
                long[] values = new long[length];
                for (int i = 0; i < length; i++) values[i] = pool[r.nextInt(pool.length)];
                exercise(values);
            }
        }
        LongFenwickTree single = new LongFenwickTree(new long[] {0, 1, 2});
        try { single.rangeSum(-1, 2); throw new AssertionError("accepted bad lower bound"); }
        catch (IndexOutOfBoundsException expected) { checks++; }
        try { single.rangeSum(1, 4); throw new AssertionError("accepted bad upper bound"); }
        catch (IndexOutOfBoundsException expected) { checks++; }
        System.out.println("FENWICK_RANGE_EXACT_PASS checks=" + checks
                + " representable=" + accepted + " refused=" + refused);
    }
}

// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Replacing a value is refused exactly when a stored sum has no long value, where an
 *          intermediate difference overflowed and refused results that fit
 * @modules jdk.m3.collections/jdk.m3.collections.range
 *          jdk.m3.collections/jdk.internal.m3.collections.range
 * @run main LongExactReplacementTest
 */

import java.math.BigInteger;
import java.util.Random;

import jdk.internal.m3.collections.range.LongSqrtDecomposition;
import jdk.m3.collections.range.LongFenwickTree;

public class LongExactReplacementTest {
    private static final long[] EDGES = {Long.MIN_VALUE, Long.MIN_VALUE + 1, -2, -1, 0, 1, 2,
        Long.MAX_VALUE - 1, Long.MAX_VALUE};
    private static int accepted;
    private static int refused;

    public static void main(String[] args) {
        LongFenwickTree tree = new LongFenwickTree(new long[] {-1L});
        tree.set(0, Long.MAX_VALUE);
        check(tree.point(0) == Long.MAX_VALUE, "Fenwick point MAX");
        check(tree.total() == Long.MAX_VALUE, "Fenwick -1 to MAX");
        tree.set(0, Long.MIN_VALUE);
        check(tree.total() == Long.MIN_VALUE, "Fenwick MAX to MIN");

        LongSqrtDecomposition blocks =
                new LongSqrtDecomposition(new long[] {-2L, Long.MAX_VALUE, 1L, 0L, 0L, 0L, 0L});
        blocks.set(0, -1L);
        check(blocks.rangeSum(0, 3) == Long.MAX_VALUE, "block sum MAX");

        Random random = new Random(20261226L);
        for (int round = 0; round < 30_000; round++) {
            int length = 1 + random.nextInt(9);
            LongFenwickTree sums = new LongFenwickTree(length);
            LongSqrtDecomposition index = new LongSqrtDecomposition(length);
            long[] treeModel = new long[length];
            long[] blockModel = new long[length];
            for (int step = 0; step < 6; step++) {
                int at = random.nextInt(length);
                long value = random.nextInt(4) == 0 ? random.nextLong()
                        : EDGES[random.nextInt(EDGES.length)];
                boolean fits = true;
                for (int cell = at + 1; cell <= length; cell += Integer.lowestOneBit(cell)) {
                    fits &= fits(treeModel, cell - Integer.lowestOneBit(cell), cell, at, value);
                }
                replace(() -> sums.set(at, value), fits, treeModel, at, value);
                check(sums.point(at) == treeModel[at], "Fenwick point");
                lowerBoundMatches(sums, treeModel);

                int from = at - at % index.blockSize();
                int to = Math.min(length, from + index.blockSize());
                replace(() -> index.set(at, value), fits(blockModel, from, to, at, value),
                        blockModel, at, value);
                check(index.get(at) == blockModel[at], "block value");
                check(BigInteger.valueOf(index.rangeSum(at, at + 1))
                        .equals(BigInteger.valueOf(blockModel[at])), "block range");
            }
        }
        check(accepted > 0 && refused > 0, "both outcomes are covered");
        System.out.println("accepted=" + accepted + " refused=" + refused);
    }

    /** lowerBound is refused exactly while a value is negative, also after a refused set. */
    private static void lowerBoundMatches(LongFenwickTree sums, long[] model) {
        boolean negative = false;
        for (long value : model) negative |= value < 0;
        try {
            int first = sums.lowerBound(1L);
            check(!negative, "lowerBound accepted a negative value");
            int expected = 0;
            while (expected < model.length && model[expected] == 0) expected++;
            check(first == expected, "lowerBound of the first positive value");
        } catch (IllegalStateException refusal) {
            check(negative, "lowerBound refused values that are not negative");
        } catch (ArithmeticException overflow) {
            check(!negative && !fits(model, 0, model.length, 0, model[0]), "lowerBound total");
        }
    }

    private static boolean fits(long[] model, int from, int to, int at, long value) {
        BigInteger sum = BigInteger.ZERO;
        for (int i = from; i < to; i++) {
            sum = sum.add(BigInteger.valueOf(i == at ? value : model[i]));
        }
        return sum.bitLength() < Long.SIZE;
    }

    private static void replace(Runnable update, boolean fits, long[] model, int at, long value) {
        boolean done = true;
        try {
            update.run();
        } catch (ArithmeticException overflow) {
            done = false;
        }
        check(done == fits, "replacing " + model[at] + " with " + value + ": fits=" + fits);
        if (done) {
            model[at] = value;
            accepted++;
        } else {
            refused++;
        }
    }

    private static void check(boolean holds, String what) {
        if (!holds) throw new AssertionError(what);
    }
}

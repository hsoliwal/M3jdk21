// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A range update or point replacement refused for overflow changes nothing, where
 *          the first cells were already written when the exception was thrown
 * @modules jdk.m3.collections/jdk.m3.algorithm
 * @run main RangeUpdateAtomicityTest
 */

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;

import jdk.m3.algorithm.RangeQueryStructures.RangeAdder;
import jdk.m3.algorithm.RangeQueryStructures.SegmentTreeSum;

public class RangeUpdateAtomicityTest {
    private static final long[] EDGES = {Long.MIN_VALUE, Long.MIN_VALUE + 1, -2, -1, 0, 1, 2,
        Long.MAX_VALUE - 1, Long.MAX_VALUE};
    private static int refusedAdds;
    private static int refusedSets;

    public static void main(String[] args) {
        RangeAdder adder = new RangeAdder(3);
        adder.add(1, 2, 1L);
        refuses(() -> adder.add(0, 1, Long.MIN_VALUE));
        same(new long[] {0, 1, 0}, adder.materialize(), "RangeAdder after a refused add");

        SegmentTreeSum tree = new SegmentTreeSum(new long[] {1, 2, Long.MAX_VALUE - 3});
        refuses(() -> tree.set(0, 2L));
        same(new long[] {1, 2, Long.MAX_VALUE - 3},
                new long[] {tree.get(0), tree.get(1), tree.get(2)},
                "SegmentTreeSum after a refused set");
        same(new long[] {3}, new long[] {tree.sum(0, 2)}, "SegmentTreeSum inner sum");

        Random random = new Random(20261226L);
        for (int round = 0; round < 20_000; round++) {
            int length = 1 + random.nextInt(9);
            addsMatchModel(random, length);
            setsMatchModel(random, length);
        }
        if (refusedAdds == 0 || refusedSets == 0) {
            throw new AssertionError("no refused update was covered");
        }
        System.out.println("refusedAdds=" + refusedAdds + " refusedSets=" + refusedSets);
    }

    private static void addsMatchModel(Random random, int length) {
        RangeAdder adder = new RangeAdder(length);
        BigInteger[] steps = new BigInteger[length + 1];
        Arrays.fill(steps, BigInteger.ZERO);
        for (int step = 0; step < 6; step++) {
            int from = random.nextInt(length + 1);
            int to = from + random.nextInt(length - from + 1);
            long delta = value(random);
            BigInteger first = steps[from].add(BigInteger.valueOf(delta));
            BigInteger last = steps[to].subtract(BigInteger.valueOf(delta));
            try {
                adder.add(from, to, delta);
                if (from < to) {
                    // The step after the last value is never read, so it may be left unchecked.
                    if (!fits(first) || to < length && !fits(last)) {
                        throw new AssertionError("RangeAdder accepted a step without a long");
                    }
                    steps[from] = first;
                    steps[to] = last;
                }
            } catch (ArithmeticException refused) {
                if (from == to || fits(first) && fits(last)) {
                    throw new AssertionError("RangeAdder refused steps that fit", refused);
                }
                refusedAdds++;
            }
            long[] expected = running(steps);
            if (expected == null) {
                refuses(adder::materialize);
            } else {
                same(expected, adder.materialize(), "RangeAdder of " + length);
            }
        }
    }

    /** The running sums, or null when one of them has no long value. */
    private static long[] running(BigInteger[] steps) {
        long[] sums = new long[steps.length - 1];
        BigInteger sum = BigInteger.ZERO;
        for (int i = 0; i < sums.length; i++) {
            sum = sum.add(steps[i]);
            if (!fits(sum)) return null;
            sums[i] = sum.longValueExact();
        }
        return sums;
    }

    private static void setsMatchModel(Random random, int length) {
        SegmentTreeSum tree = new SegmentTreeSum(new long[length]);
        long[] model = new long[length];
        for (int step = 0; step < 6; step++) {
            int index = random.nextInt(length);
            long value = value(random);
            long[] next = model.clone();
            next[index] = value;
            boolean fits = true;
            for (int width = 1; width < 2 * length; width *= 2) {
                fits &= fits(sum(next, index & -width, width));
            }
            try {
                tree.set(index, value);
                if (!fits) throw new AssertionError("SegmentTreeSum accepted an overflow");
                model = next;
            } catch (ArithmeticException refused) {
                if (fits) throw new AssertionError("SegmentTreeSum refused a fit", refused);
                refusedSets++;
            }
            // Every aligned block is one stored node, so a stale ancestor shows here.
            for (int width = 1; width <= length; width *= 2) {
                for (int from = 0; from + width <= length; from += width) {
                    same(new long[] {sum(model, from, width).longValueExact()},
                            new long[] {tree.sum(from, from + width)},
                            "SegmentTreeSum of " + length + " at " + from + ", " + width);
                }
            }
        }
    }

    private static BigInteger sum(long[] values, int from, int width) {
        BigInteger sum = BigInteger.ZERO;
        for (int i = from; i < Math.min(values.length, from + width); i++) {
            sum = sum.add(BigInteger.valueOf(values[i]));
        }
        return sum;
    }

    private static boolean fits(BigInteger value) {
        return value.bitLength() < Long.SIZE;
    }

    private static long value(Random random) {
        return random.nextInt(4) == 0 ? random.nextLong() : EDGES[random.nextInt(EDGES.length)];
    }

    private static void refuses(Runnable update) {
        try {
            update.run();
        } catch (ArithmeticException expected) {
            return;
        }
        throw new AssertionError("overflow was accepted");
    }

    private static void same(long[] expected, long[] actual, String what) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + Arrays.toString(expected)
                    + " but was " + Arrays.toString(actual));
        }
    }
}

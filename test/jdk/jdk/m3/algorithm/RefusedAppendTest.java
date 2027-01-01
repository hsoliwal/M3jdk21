// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A moving average value or a flow edge refused for overflow changes nothing, and
 *          a window sum that fits is accepted even when a step towards it does not
 * @modules jdk.m3.collections/jdk.m3.algorithm
 *          jdk.m3.collections/jdk.m3.collections.graph
 * @run main RefusedAppendTest
 */

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.Random;

import jdk.m3.algorithm.StreamingStructures.MovingAverage;
import jdk.m3.collections.graph.LongMinCostFlow;

public class RefusedAppendTest {
    private static final long[] EDGES = {Long.MIN_VALUE, Long.MIN_VALUE + 1, -2, -1, 0, 1, 2,
        Long.MAX_VALUE - 1, Long.MAX_VALUE};
    private static int accepted;
    private static int refused;

    public static void main(String[] args) {
        refusedEdgeIsNotLinked();
        Random random = new Random(20261226L);
        for (int round = 0; round < 20_000; round++) {
            averageMatchesModel(random, 1 + random.nextInt(6));
        }
        if (accepted == 0 || refused == 0) throw new AssertionError("a case was not covered");
        System.out.println("accepted=" + accepted + " refused=" + refused);
    }

    private static void averageMatchesModel(Random random, int window) {
        MovingAverage average = new MovingAverage(window);
        ArrayDeque<Long> model = new ArrayDeque<>();
        for (int step = 0; step < 12; step++) {
            long value = random.nextInt(4) == 0 ? random.nextLong()
                    : EDGES[random.nextInt(EDGES.length)];
            ArrayDeque<Long> next = new ArrayDeque<>(model);
            if (next.size() == window) next.removeFirst();
            next.addLast(value);
            BigInteger sum = BigInteger.ZERO;
            for (long item : next) sum = sum.add(BigInteger.valueOf(item));
            boolean fits = sum.bitLength() < Long.SIZE;
            try {
                double actual = average.add(value);
                same(true, fits, "accepted a sum that has no long value");
                same(sum.longValueExact() / (double) next.size(), actual, "average");
                model = next;
                accepted++;
            } catch (ArithmeticException overflow) {
                same(false, fits, "refused a sum that fits");
                refused++;
            }
            same(model.size(), average.size(), "size");
        }
    }

    private static void refusedEdgeIsNotLinked() {
        LongMinCostFlow flow = new LongMinCostFlow(2, 4);
        try {
            flow.addEdge(0, 1, 5L, Long.MIN_VALUE);
            throw new AssertionError("a cost without a negation was accepted");
        } catch (ArithmeticException expected) {
            same(0, flow.residualEdgeCount(), "edges after a refused edge");
        }
        flow.addEdge(0, 1, 3L, 7L);
        same(new LongMinCostFlow.Result(3L, 21L), flow.minCostFlow(0, 1, 10L), "flow");
    }

    private static void same(Object expected, Object actual, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}

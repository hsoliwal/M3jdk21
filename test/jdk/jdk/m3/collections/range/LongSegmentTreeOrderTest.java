/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Compact LongSegmentTree whole fold preserves encounter order for arbitrary sizes
 * @modules jdk.m3.collections/jdk.m3.collections.range
 * @run main LongSegmentTreeOrderTest
 */

import java.util.Random;
import java.util.function.LongBinaryOperator;
import jdk.m3.collections.range.LongSegmentTree;

public class LongSegmentTreeOrderTest {
    private static final int MOD = 257;
    private static final long ID = encode(1, 0);
    private static int checks;

    private static long encode(long a, long b) { return a * MOD + b; }

    // Ordered composition of affine transformations modulo 257 (associative, not commutative).
    private static long combine(long left, long right) {
        long a = left / MOD;
        long b = left % MOD;
        long c = right / MOD;
        long d = right % MOD;
        return encode(c * a % MOD, (c * b + d) % MOD);
    }

    // Independent oracle: apply the sequence to 0 and 1, then reconstruct the affine map.
    private static long oracle(long[] values, int from, int to) {
        long y0 = 0, y1 = 1;
        for (int i = from; i < to; i++) {
            long a = values[i] / MOD;
            long b = values[i] % MOD;
            y0 = (a * y0 + b) % MOD;
            y1 = (a * y1 + b) % MOD;
        }
        return encode((y1 - y0 + MOD) % MOD, y0);
    }

    private static void check(long expected, long actual, String context) {
        checks++;
        if (actual != expected) {
            throw new AssertionError(context + ": expected " + expected + ", actual " + actual);
        }
    }

    public static void main(String[] args) {
        long[] counterexample = {encode(2,0), encode(1,1), encode(1,2)};
        LongSegmentTree example = new LongSegmentTree(
                counterexample, ID, LongSegmentTreeOrderTest::combine);
        long expect = oracle(counterexample, 0, 3);
        check(expect, example.query(0, 3), "ordered query");
        check(expect, example.all(), "ordered all (three elements)");
        Random random = new Random(20261228L);
        for (int size = 0; size <= 64; size++) {
            long[] values = new long[size];
            for (int i = 0; i < size; i++) {
                values[i] = encode(random.nextInt(MOD), random.nextInt(MOD));
            }
            LongSegmentTree tree = new LongSegmentTree(
                    values, ID, LongSegmentTreeOrderTest::combine);
            check(size, tree.size(), "size");
            check(8L * Math.max(1, 2 * size), tree.payloadBytes(), "compact layout");
            check(oracle(values, 0, size), tree.all(), "initial fold size=" + size);
            for (int trial = 0; trial < 100; trial++) {
                if (size > 0) {
                    int at = random.nextInt(size);
                    values[at] = encode(random.nextInt(MOD), random.nextInt(MOD));
                    tree.set(at, values[at]);
                    check(values[at], tree.get(at), "set/get");
                }
                int a = random.nextInt(size + 1), b = random.nextInt(size + 1);
                int lo = Math.min(a, b), hi = Math.max(a, b);
                check(oracle(values, lo, hi), tree.query(lo, hi), "interval");
                check(oracle(values, 0, size), tree.all(), "updated whole fold size=" + size);
            }
        }
        // Identity-initialized constructor and the old callback-free all() fast path.
        int[] calls = {0};
        LongBinaryOperator counted = (a, b) -> { calls[0]++; return combine(a, b); };
        for (int size : new int[] {0, 1, 2, 4, 8, 16, 32, 64}) {
            LongSegmentTree tree = new LongSegmentTree(size, ID, counted);
            int before = calls[0];
            check(ID, tree.all(), "identity constructor");
            check(before, calls[0], "aligned fast path callback count");
        }
        // Commutative law still returns sum, and empty owner returns identity.
        for (int size = 0; size < 50; size++) {
            long[] values = new long[size];
            long sum = 0;
            for (int i = 0; i < size; i++) { values[i] = i * 31L; sum += values[i]; }
            LongSegmentTree tree = new LongSegmentTree(values, 0L, Long::sum);
            check(sum, tree.all(), "sum");
        }
        System.out.println("LONG_SEGMENT_ORDER_PASS checks=" + checks);
    }
}

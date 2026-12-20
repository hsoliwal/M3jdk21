/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Trusted ordinal selection of the bitmap filter plan agrees with the byte mask path
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongBitmapFilterPlanTrustedSelectionTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongBitmapFilterPlanTrustedSelectionTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.BitSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Merge-loss case 12 restore: privately owned ordinal selection must agree with the existing byte-mask selector.
 * Both plain and subclass inputs are now defensively captured into owned BitSets; an independently constructed
 * byte mask exercises the other selector. Differential over random projections and selections, including algebra.
 */
final class LongBitmapFilterPlanTrustedSelectionTest {
    private static final long SEED = 0x4d33545255535431L;
    private static final int ROUNDS = 400;

    /** A subclass input whose actual bits must be captured just like an ordinary caller's bits. */
    private static final class ForeignBits extends BitSet {
        private static final long serialVersionUID = 1L;

        ForeignBits(BitSet bits) {
            or(bits);
        }
    }

    private static long[] values(Random random, int n) {
        long[] raw = new long[n];
        for (int i = 0; i < n; i++) {
            raw[i] = random.nextInt(97) - 48L;
        }
        return raw;
    }

    private static BitSet bits(Random random, int n) {
        BitSet bits = new BitSet(n);
        int mode = random.nextInt(4);
        for (int i = 0; i < n; i++) {
            boolean on = switch (mode) {
                case 0 -> random.nextInt(8) == 0;
                case 1 -> random.nextBoolean();
                case 2 -> random.nextInt(8) != 0;
                default -> (i & 3) == 1;
            };
            if (on) {
                bits.set(i);
            }
        }
        return bits;
    }

    private static LongIndexProjection byteMaskSelection(LongIndexProjection source, BitSet expected) {
        byte[] mask = new byte[source.size()];
        for (int i = 0; i < mask.length; i++) {
            if (expected.get(i)) mask[i] = 1;
        }
        return source.filtered(mask, 1, IndexMaskCompactor.Backend.JAVA);
    }

    private static void same(LongIndexProjection source, BitSet expected,
            LongBitmapFilterPlan trusted, LongBitmapFilterPlan foreign, String what) {
        LongIndexProjection oracle = byteMaskSelection(source, expected);
        assertEquals(expected.cardinality(), trusted.size(), what + " independent size");
        assertEquals(expected, trusted.bitsCopy(), what + " independent bits");
        assertEquals(expected, foreign.bitsCopy(), what + " subclass bits");
        assertArrayEquals(oracle.toArray(), trusted.toArray(), what + " independent values");
        assertEquals(foreign.size(), trusted.size(), what + " size");
        assertArrayEquals(foreign.toArray(), trusted.toArray(), what + " toArray");
        LongIndexProjection a = trusted.projection();
        LongIndexProjection b = foreign.projection();
        assertArrayEquals(oracle.physicalIndices(), a.physicalIndices(), what + " byte-mask occurrences");
        assertArrayEquals(oracle.physicalIndices(), b.physicalIndices(), what + " subclass occurrences");
        assertEquals(b.size(), a.size(), what + " projection size");
        for (int i = 0; i < a.size(); i++) {
            assertEquals(b.get(i), a.get(i), what + " projection get " + i);
            assertEquals(b.physicalIndex(i), a.physicalIndex(i), what + " physical index " + i);
        }
        LongIndexProjection up = trusted.sortedAscending();
        LongIndexProjection upForeign = foreign.sortedAscending();
        assertArrayEquals(oracle.sortedAscending().physicalIndices(), up.physicalIndices(),
                what + " stable sorted occurrences");
        for (int i = 0; i < up.size(); i++) {
            assertEquals(upForeign.get(i), up.get(i), what + " sortedAscending " + i);
        }
    }

    private static void verifyPlans(LongIndexProjection root, BitSet left, BitSet right, String what) {
        int n = root.size();
        LongBitmapFilterPlan trusted = LongBitmapFilterPlan.fromBits(root, left);
        LongBitmapFilterPlan foreign = LongBitmapFilterPlan.fromBits(root, new ForeignBits(left));
        LongBitmapFilterPlan otherTrusted = LongBitmapFilterPlan.fromBits(root, right);
        LongBitmapFilterPlan otherForeign = LongBitmapFilterPlan.fromBits(root, new ForeignBits(right));
        BitSet and = (BitSet) left.clone(); and.and(right);
        BitSet or = (BitSet) left.clone(); or.or(right);
        BitSet xor = (BitSet) left.clone(); xor.xor(right);
        BitSet minus = (BitSet) left.clone(); minus.andNot(right);
        BitSet not = (BitSet) left.clone(); not.flip(0, n);
        BitSet refined = (BitSet) left.clone();
        for (int i = 0; i < n; i++) {
            if ((root.get(i) & 1L) != 0L) refined.clear(i);
        }
        same(root, left, trusted, foreign, what + " base");
        same(root, and, trusted.and(otherTrusted), foreign.and(otherForeign), what + " and");
        same(root, or, trusted.or(otherTrusted), foreign.or(otherForeign), what + " or");
        same(root, xor, trusted.xor(otherTrusted), foreign.xor(otherForeign), what + " xor");
        same(root, minus, trusted.minus(otherTrusted), foreign.minus(otherForeign), what + " minus");
        same(root, not, trusted.not(), foreign.not(), what + " not");
        same(root, refined, trusted.refine(v -> (v & 1L) == 0L), foreign.refine(v -> (v & 1L) == 0L),
                what + " refine");
        same(root, left, trusted, foreign, what + " left preserved");
        same(root, right, otherTrusted, otherForeign, what + " right preserved");
    }

    @Test
    void trustedFastPathEqualsTheByteMaskPath() {
        Random random = new Random(SEED);
        for (int round = 0; round < ROUNDS; round++) {
            int n = 1 + random.nextInt(round < 40 ? 70 : 1500);
            LongIndexProjection root = LongIndexProjection.snapshot(values(random, n));
            BitSet left = bits(random, n);
            BitSet right = bits(random, n);
            verifyPlans(root, left, right, "round " + round);

            // Preserve every original random draw, then add reordered/sliced domains.
            LongIndexProjection ordered = round % 2 == 0 ? root.sortedAscending() : root.sortedDescending();
            int from = (round * 17) % (n + 1);
            int count = (round * 31 + 7) % (n - from + 1);
            verifyPlans(ordered.slice(from, count), left.get(from, from + count),
                    right.get(from, from + count), "round " + round + " reordered slice");
        }
    }

    @Test
    void callerMutationAfterFromBitsDoesNotLeakIntoThePlan() {
        Random random = new Random(SEED ^ 1L);
        LongIndexProjection root = LongIndexProjection.snapshot(values(random, 300));
        BitSet accepted = bits(random, 300);
        LongBitmapFilterPlan plan = LongBitmapFilterPlan.fromBits(root, accepted);
        long[] before = byteMaskSelection(root, accepted).toArray();
        accepted.flip(0, 300);
        assertArrayEquals(before, plan.toArray(), "fromBits must own a private copy of the caller's bits");
    }
}

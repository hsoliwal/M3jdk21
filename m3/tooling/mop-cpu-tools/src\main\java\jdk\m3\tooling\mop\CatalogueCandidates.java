// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.List;
import java.util.stream.Stream;

/**
 * The catalogue's candidate pairs: each census idiom that has a canonical JDK replacement, evaluated over an
 * exhaustive unary domain or a structured binary domain (all values of one operand for each fixed value of the
 * other). Order and names match the 2026-12-06 prototype report, so its rows can be reproduced exactly.
 */
public final class CatalogueCandidates {
    /** The fixed divisors of the ceiling-division rows (I03). */
    public static final List<Integer> DIVISORS = List.of(1, 2, 3, 5, 7, 8, 10, 16, 63, 64, 100, 1000, 4096, 65536,
            1 << 20, 1 << 30, Integer.MAX_VALUE, -1, -2, -7, Integer.MIN_VALUE);

    /** The fixed low indices of the midpoint rows (A06). */
    public static final List<Integer> LOWS = List.of(0, 1, 2, 1 << 20, (1 << 30) - 1, 1 << 30, (1 << 30) + 1,
            Integer.MAX_VALUE - 1, Integer.MAX_VALUE);

    private CatalogueCandidates() {
    }

    /**
     * Every catalogue pair, in report order: bit idioms, growth (only when {@link JdkGrowthPolicy#available()}),
     * ceiling division per divisor, midpoint per low index.
     *
     * @return the pairs
     */
    public static List<CandidatePair> all() {
        return Stream.of(bitIdioms(), growth(), ceilingDivisions(), midpoints()).flatMap(List::stream).toList();
    }

    /**
     * B01, B02, B04 and B03 over all 2^32 {@code int} values.
     *
     * @return the four pairs
     */
    public static List<CandidatePair> bitIdioms() {
        Domain ints = Domain.allInts("all 2^32 int");
        return List.of(
                new CandidatePair("B01_IS_POW2_MANUAL_vs_bitCount==1", ints,
                        v -> Outcomes.bool((((int) v) & (((int) v) - 1)) == 0),
                        v -> Outcomes.bool(Integer.bitCount((int) v) == 1)),
                new CandidatePair("B02_KERNIGHAN_POPCOUNT_vs_bitCount", ints,
                        v -> kernighanPopCount((int) v), v -> Integer.bitCount((int) v)),
                new CandidatePair("B04_X_AND_NEG_X_vs_lowestOneBit", ints,
                        v -> ((int) v) & -((int) v), v -> Integer.lowestOneBit((int) v)),
                new CandidatePair("B03_TZ_LOOP_TERMINATES_vs_ntz", ints,
                        CatalogueCandidates::trailingZeroLoop, v -> Integer.numberOfTrailingZeros((int) v)));
    }

    /**
     * A05: doubling growth {@code old * 2} versus the JDK policy, over every length; empty when the policy is not
     * accessible.
     *
     * @return zero or one pair
     */
    public static List<CandidatePair> growth() {
        return JdkGrowthPolicy.available() ? List.of(new CandidatePair(
                "A05_DOUBLING_GROWTH_vs_ArraysSupport.newLength", Domain.allLengths("all 2^31 lengths [0,MAX]"),
                Outcomes.of(old -> old * 2), JdkGrowthPolicy::doublingOutcome)) : List.of();
    }

    /**
     * I03: {@code (a + b - 1) / b} versus {@code Math.ceilDiv(a, b)}, all 2^32 {@code a} per fixed {@code b}.
     *
     * @return one pair per divisor
     */
    public static List<CandidatePair> ceilingDivisions() {
        return DIVISORS.stream().map(b -> new CandidatePair("I03_(a+b-1)/b_vs_Math.ceilDiv b=" + b,
                Domain.allInts("all 2^32 a"), Outcomes.of(a -> (a + b - 1) / b),
                Outcomes.of(a -> Math.ceilDiv(a, b)))).toList();
    }

    /**
     * A06: {@code (lo + hi) / 2} versus {@code (lo + hi) >>> 1}, every {@code hi} in {@code [lo, MAX]} per fixed
     * {@code lo}.
     *
     * @return one pair per low index
     */
    public static List<CandidatePair> midpoints() {
        return LOWS.stream().map(lo -> new CandidatePair("A06_(lo+hi)/2_vs_>>>1 lo=" + lo,
                Domain.upToMaxInt("hi in [lo,MAX]", lo), Outcomes.of(hi -> (lo + hi) / 2),
                Outcomes.of(hi -> (lo + hi) >>> 1))).toList();
    }

    /**
     * Selects pairs whose names start with any of the prefixes.
     *
     * @param pairs    the pairs
     * @param prefixes the prefixes; none selects every pair
     * @return the selected pairs in order
     */
    public static List<CandidatePair> select(List<CandidatePair> pairs, List<String> prefixes) {
        return pairs.stream().filter(p -> prefixes.isEmpty() || prefixes.stream().anyMatch(p.name()::startsWith))
                .toList();
    }

    /** The idiom under test is itself a loop: Kernighan's clear-lowest-set-bit population count. */
    private static long kernighanPopCount(int x) {
        int bits = 0;
        int rest = x;
        while (rest != 0) {
            rest &= rest - 1;
            bits++;
        }
        return bits;
    }

    /** The idiom under test is itself a loop: shift right while the low bit is clear; it never ends at zero. */
    private static long trailingZeroLoop(long v) {
        int x = (int) v;
        if (x == 0) {
            return Outcomes.NON_TERMINATING;
        }
        int zeros = 0;
        while ((x & 1) == 0) {
            x >>>= 1;
            zeros++;
        }
        return zeros;
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/** Exactness and determinism of the differential engine and the catalogue pairs. */
class CandidateEvaluationTest {
    private static final DifferentialEngine ENGINE = new DifferentialEngine(5, DifferentialEngine.DEFAULT_CHUNK);

    @Test
    void manualPowerOfTwoTestDivergesOnlyAtZeroOverAllInts() {
        Divergence d = ENGINE.evaluate(pair("B01"));
        assertEquals(1, d.count());
        assertArrayEquals(new long[] {0}, d.first());
        assertEquals("B01_IS_POW2_MANUAL_vs_bitCount==1\tall 2^32 int\t4294967296\t1\t0", d.row(1_000_000));
    }

    @Test
    void resultIsIndependentOfChunkSize() {
        CandidatePair multiplesOfSeven = new CandidatePair("m7", new Domain("t", -1000, 2001), v -> v % 7 == 0 ? 1 : 0,
                v -> 0);
        Divergence reference = new DifferentialEngine(5, 1).evaluate(multiplesOfSeven);
        LongStream.of(3, 64, 1 << 20).forEach(chunk -> {
            Divergence d = new DifferentialEngine(5, chunk).evaluate(multiplesOfSeven);
            assertEquals(reference.count(), d.count());
            assertArrayEquals(reference.first(), d.first());
        });
        assertEquals(285, reference.count());
        assertArrayEquals(new long[] {-994, -987, -980, -973, -966}, reference.first());
    }

    @Test
    void signedMidpointDivergesExactlyWhenTheSumOverflows() {
        Divergence d = ENGINE.evaluate(pair("A06_(lo+hi)/2_vs_>>>1 lo=2"));
        assertEquals(2, d.count());
        assertArrayEquals(new long[] {2147483646L, 2147483647L}, d.first());
    }

    @Test
    void cappedRowsMatchThePrototypeFormat() {
        Divergence d = new Divergence("r", "dom", 10, 1_000_000, new long[] {1, 2});
        assertEquals("r\tdom\t10\t>=1000000\t1,2", d.row(1_000_000));
        assertEquals("r\tdom\t10\t1000000\t1,2", d.exactRow());
    }

    @Test
    void growthPolicyPairDivergesAtZeroAndFromTheSoftMaximumHalf() {
        assertTrue(JdkGrowthPolicy.available(), "surefire runs with --add-exports java.base/jdk.internal.util");
        CandidatePair growth = CatalogueCandidates.growth().get(0);
        CandidatePair window = new CandidatePair(growth.name(), new Domain("w", 1_073_741_810L, 20), growth.manual(),
                growth.canonical());
        Divergence d = ENGINE.evaluate(window);
        assertEquals(10, d.count());
        assertArrayEquals(new long[] {1073741820L, 1073741821L, 1073741822L, 1073741823L, 1073741824L}, d.first());
        assertTrue(growth.diverges(0));
        assertTrue(growth.diverges(Integer.MAX_VALUE));
    }

    @Test
    void outcomesDistinguishValuesExceptionsAndNonTermination() {
        long divideByZero = Outcomes.of(x -> 1 / x).applyAsLong(0);
        assertEquals(divideByZero, Outcomes.of(x -> x / (x - 5)).applyAsLong(5));
        assertNotEquals(divideByZero, Outcomes.of(x -> (new int[0])[x]).applyAsLong(0));
        assertNotEquals(Outcomes.NON_TERMINATING, Outcomes.of(x -> Integer.MIN_VALUE).applyAsLong(0));
    }

    @Test
    void catalogueOrderMatchesThePrototypeReport() {
        List<String> names = CatalogueCandidates.all().stream().map(CandidatePair::name).toList();
        assertEquals(35, names.size());
        assertEquals("B03_TZ_LOOP_TERMINATES_vs_ntz", names.get(3));
        assertEquals("A05_DOUBLING_GROWTH_vs_ArraysSupport.newLength", names.get(4));
        assertEquals("I03_(a+b-1)/b_vs_Math.ceilDiv b=-2147483648", names.get(25));
        assertEquals("A06_(lo+hi)/2_vs_>>>1 lo=2147483647", names.get(34));
    }

    private static CandidatePair pair(String prefix) {
        return CatalogueCandidates.select(CatalogueCandidates.all(), List.of(prefix)).get(0);
    }
}

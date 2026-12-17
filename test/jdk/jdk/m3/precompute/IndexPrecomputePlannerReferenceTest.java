// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The precompute planner agrees with a reference model
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          IndexPrecomputePlannerDump.java IndexPrecomputePlannerReferenceTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.IndexPrecomputePlannerReferenceTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Reference-model gate of recipe/planner-family-20261107 in the test phase: the seeded corpus of
 * {@link M3IndexPrecomputePlannerDump} runs through {@link M3IndexPrecomputePlanner}, {@link M3FrozenLongTupleIndex},
 * {@link M3NativePrecomputeOps} (Java path), {@link M3JavaIndexPrecomputeAccelerator} and {@link M3PrecomputeHashes};
 * every recommendation, refusal, lookup and hash must equal the brute-force / HashMap / MessageDigest model of the
 * dump (it aborts on the first drift).
 */
//FLLDCIM: TFG - JUnit wrapper from the module template M3IndexPrecomputeConsumerProfilesReferenceTest; recipe m3/ports/precompute/recipe/planner-family-20261107
final class IndexPrecomputePlannerReferenceTest {
    private static final int CASES = 600;
    private static final String TUPLE_DOMAIN = "M3_FROZEN_LONG_TUPLE_V1:";

    @Test
    void everyRecommendationLookupAndHashEqualsReferenceModel() throws Exception {
        long[] counts = IndexPrecomputePlannerDump.run(IndexPrecomputePlannerDump.class.getPackageName(), "",
                TUPLE_DOMAIN, CASES, IndexPrecomputePlannerDump.discard());
        assertEquals(CASES, counts[0]);
        assertTrue(counts[1] > CASES, "reference comparisons");
        assertTrue(counts[2] > 0, "refusals");
    }
}

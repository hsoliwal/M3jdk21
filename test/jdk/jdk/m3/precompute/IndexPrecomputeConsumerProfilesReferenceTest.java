// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Consumer profiles agree with a reference model
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          IndexPrecomputeConsumerProfilesDump.java
 *          IndexPrecomputeConsumerProfilesReferenceTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.IndexPrecomputeConsumerProfilesReferenceTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Reference-model gate of recipe/consumer-profiles-20261107 in the test phase: the seeded corpus of
 * {@link M3IndexPrecomputeConsumerProfilesDump} runs through {@link M3IndexPrecomputeConsumerProfiles},
 * {@link M3IndexPrecomputeCapability} and {@link M3IndexPrecomputeWorkload}; every profile, refusal and blended weight
 * must equal the independent long-arithmetic model of the dump (it aborts on the first drift).
 */
//FLLDCIM: TFG - JUnit wrapper from the module template M3IntRingBufferReferenceTest (m3/arrays); recipe m3/ports/precompute/recipe/consumer-profiles-20261107
final class IndexPrecomputeConsumerProfilesReferenceTest {
    private static final int CASES = 1_000;

    @Test
    void everyProfileRefusalAndBlendEqualsReferenceModel() throws Exception {
        long[] counts = IndexPrecomputeConsumerProfilesDump.run(IndexPrecomputeConsumerProfiles.class,
                IndexPrecomputeCapability.class, IndexPrecomputeWorkload.class, CASES,
                IndexPrecomputeConsumerProfilesDump.discard());
        assertEquals(CASES, counts[0]);
        assertTrue(counts[1] > CASES, "reference comparisons");
        assertTrue(counts[2] >= 8, "refusals");
    }
}

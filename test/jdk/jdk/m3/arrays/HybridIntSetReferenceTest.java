// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Every result of the hybrid int set equals that of a TreeSet
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          HybridIntSetDump.java HybridIntSetReferenceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.HybridIntSetReferenceTest
 */

package jdk.m3.arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Reference-model gate of recipe/hybrid-int-set-20261106 in the test phase: the seeded corpus of
 * {@link M3HybridIntSetDump} runs through {@link M3HybridIntSet}, and every toArray, size, contains probe and
 * union/intersect/xor/minus result must equal java.util.TreeSet (the dump aborts on the first drift).
 */
//FLLDCIM: TFG - JUnit wrapper from the module template M3CsrIndexContractTest; recipe m3/arrays/recipe/hybrid-int-set-20261106
final class HybridIntSetReferenceTest {
    private static final int CASES = 400;

    @Test
    void everyResultEqualsTreeSetReference() throws Exception {
        long[] counts = HybridIntSetDump.run(HybridIntSet.class, CASES, HybridIntSetDump.discard());
        assertEquals(CASES, counts[0]);
        assertTrue(counts[1] > 0, "reference comparisons");
        assertTrue(counts[2] > 0, "refusals");
    }
}

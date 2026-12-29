// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The literal scanners agree with a search char by char
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules java.base/jdk.m3.precompute:+open
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED
 *          SparseUtf16StitchedDump.java SparseUtf16StitchedReferenceTest.java
 * @run junit/othervm --patch-module java.base=${test.classes} --add-reads java.base=ALL-UNNAMED
 *          jdk.m3.precompute.SparseUtf16StitchedReferenceTest
 */

package jdk.m3.precompute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Reference-model gate of recipe/utf16-stitch-20261106 in the test phase: the seeded corpus of
 * {@link SparseUtf16StitchedDump} runs through the relocated
 * Shift-And batch, the sparse UTF-16 plan (single and
 * batched regions) and the stitched scanner, and every first position must equal an independent brute-force UTF-16
 * scan (the dump aborts on the first drift). The oracle
 * report is left to {@link SparseUtf16StitchedTest}.
 */
//FLLDCIM: TFG - JUnit wrapper from the module template M3LcsPlanProofTest (recipe utf16-atoms-20261106)
final class SparseUtf16StitchedReferenceTest {
    private static final int CASES = 3_000;

    @Test
    void everyFirstPositionEqualsBruteForceUtf16Scan() throws Exception {
        long[] counts = SparseUtf16StitchedDump.run(getClass().getPackageName(), null, CASES,
                SparseUtf16StitchedDump.discard());
        assertEquals(CASES, counts[0]);
        assertTrue(counts[1] > 0, "reference comparisons");
        assertTrue(counts[2] > 0, "refusals");
    }
}

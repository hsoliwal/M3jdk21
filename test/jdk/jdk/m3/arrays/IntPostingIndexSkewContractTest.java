// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Skewed postings of the int posting index intersect through the merge and lower-bound
 *          lanes
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexSkewContract.java IntPostingNativePath.java
 *          IntPostingIndexSkewContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.IntPostingIndexSkewContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated skew suite main
 * {@link IntPostingIndexSkewContract} (1,034 scenarios: the
 * 65,536-row dense/sparse/odd/even fixtures with 16:1 skew and 1,024 seeded rounds), run in the module's test phase.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest (M3*Test -> oracle main); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexSkewContractTest {
    @Test
    void skewedPostingsIntersectThroughMergeAndLowerBoundLanes() {
        IntPostingNativePath.bridge();
        IntPostingIndexSkewContract.runAll();
    }
}

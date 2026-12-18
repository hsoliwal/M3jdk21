// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Union and intersection counts of the int posting index match materialized selections
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexCardinalityContract.java IntPostingNativePath.java
 *          IntPostingIndexCardinalityContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.arrays.IntPostingIndexCardinalityContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated count oracle main
 * {@link IntPostingIndexCardinalityContract} in its normal
 * mode (exhaustive, random, guards, huge and concurrent countAny/countAll checks; the raw count kernels when a
 * library is loaded), run in the module's test phase.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest (M3*Test -> oracle main); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexCardinalityContractTest {
    @Test
    void unionAndIntersectionCountsMatchMaterializedSelections() throws Exception {
        IntPostingNativePath.bridge();
        IntPostingIndexCardinalityContract.main(new String[0]);
    }
}

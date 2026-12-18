// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Bounded counts of the int posting index stop at the distinct match limit
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexBoundedCountContract.java IntPostingNativePath.java
 *          IntPostingIndexBoundedCountContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.arrays.IntPostingIndexBoundedCountContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated bounded count oracle
 * main {@link IntPostingIndexBoundedCountContract} in its
 * normal mode (exhaustive, random, guards and concurrent countAnyUpTo/countAllUpTo checks; raw kernel validation
 * when a library is loaded), run in the module's test phase.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest (M3*Test -> oracle main); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexBoundedCountContractTest {
    @Test
    void limitBoundedCountsStopAtTheDistinctMatchLimit() throws Exception {
        IntPostingNativePath.bridge();
        IntPostingIndexBoundedCountContract.main(new String[0]);
    }
}

// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary any and all of the int posting index agree with the selection algebra over equal
 *          selections
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexConvergenceContract.java IntPostingNativePath.java
 *          IntPostingIndexConvergenceContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.arrays.IntPostingIndexConvergenceContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated semantics oracle main {@link M3IntPostingIndexConvergenceContract}
 * (equalSelection and the selection algebra against any/all over zero, sparse and 16,384-row dense fixtures and
 * 1,024 seeded rounds), run in the module's test phase.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest (M3*Test -> oracle main); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexConvergenceContractTest {
    @Test
    void anyAndAllAgreeWithTheSelectionAlgebraOverEqualSelections() {
        IntPostingNativePath.bridge();
        IntPostingIndexConvergenceContract.runAll();
    }
}

// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The galloping lower bound and the public queries of the int posting index match
 *          independent oracles
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexContract.java IntPostingNativePath.java IntPostingIndexContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.IntPostingIndexContractTest
 */

package jdk.m3.arrays;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated galloping oracle main
 * {@link IntPostingIndexContract} (38,360 scenarios:
 * lower-bound windows, 1,024 public rounds against BitSet oracles, 16 concurrent immutable queries, and the native
 * cases when a library is loaded), so the module's test phase runs it and prints MAT_GALLOP_DIGEST.
 * Direct run: {@code java -cp target/classes;target/test-classes jdk.m3.arrays.IntPostingIndexContract}.
 */
//FLLDCIM: TFG - wrapper from the module template M3CsrIndexContractTest (M3*Test -> oracle main); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexContractTest {
    @Test
    void gallopingLowerBoundAndPublicQueriesMatchIndependentOracles() throws Exception {
        IntPostingNativePath.bridge();
        IntPostingIndexContract.runAll();
    }
}

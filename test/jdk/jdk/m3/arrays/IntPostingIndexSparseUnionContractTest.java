// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The native sparse union of the int posting index matches the Java union
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IntPostingIndexSparseUnionContract.java IntPostingNativePath.java
 *          IntPostingIndexSparseUnionContractTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.arrays.IntPostingIndexSparseUnionContractTest
 */

package jdk.m3.arrays;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

/**
 * JUnit 5 wrapper of the relocated native-required sparse union oracle main
 * {@link IntPostingIndexSparseUnionContract} (structured,
 * randomized and raw sparse unions through the JNI
 * primitive-heap lane). It needs the posting kernel inside {@code libm3_arrays} ({@code m3.arrays.native.path},
 * native-linux profile) and is skipped without a library, as the module's other native-required tests are.
 */
//FLLDCIM: TFG - wrapper from the module template (native-required tests skip without m3.arrays.native.path); recipe m3/arrays/recipe/posting-index-20261106
final class IntPostingIndexSparseUnionContractTest {
    @Test
    void nativeSparseUnionMatchesTheJavaUnion() throws Exception {
        assumeTrue(IntPostingNativePath.bridge(), "posting JNI kernel not configured (m3.arrays.native.path)");
        IntPostingIndexSparseUnionContract.runAll();
    }
}

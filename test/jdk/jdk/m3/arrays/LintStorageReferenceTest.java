// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Every width fact and lint result equals that of a BigInteger model
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LintStorageDump.java LintStorageReference.java LintStorageReferenceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.LintStorageReferenceTest
 */

package jdk.m3.arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Reference-model gate of recipe/lint-storage-20261107 in the test phase: the seeded corpus of
 * {@link M3LintStorageDump} (383 edge values x 4 partners plus seeded values) runs through {@link M3IntWidth} and
 * {@link M3Lint}, and every width fact and lint result must equal the BigInteger model of
 * {@link M3LintStorageReference} (the dump aborts on the first drift).
 */
//FLLDCIM: TFG - JUnit wrapper from the module template M3IntRingBufferReferenceTest; recipe m3/arrays/recipe/lint-storage-20261107
final class LintStorageReferenceTest {
    private static final int CASES = 4_000;
    private static final int EDGES = 383 * 4;

    @Test
    void everyWidthFactAndLintResultEqualsBigIntegerModel() throws Exception {
        long[] counts = LintStorageDump.run(IntWidth.class, Lint.class, CASES, LintStorageDump.discard());
        assertEquals(CASES + EDGES, counts[0]);
        assertTrue(counts[1] > counts[0], "reference comparisons");
        assertTrue(counts[2] > 0, "ArithmeticException outcomes");
    }
}

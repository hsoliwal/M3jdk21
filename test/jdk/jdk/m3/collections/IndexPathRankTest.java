/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Index path ranks agree with the original Java mask selector
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          IndexPathRankSelfTest.java IndexPathRankTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.IndexPathRankTest
 */

package jdk.m3.collections;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** JUnit entry point for the standalone Java21 and existing selector oracles. */
class IndexPathRankTest {
    @Test void boundedDeterministicDifferential() {
        IndexPathRankSelfTest.main(new String[0]);
    }

    @Test void agreesWithOriginalJavaMaskSelector() {
        int[] rows = {3, 3, -5, 8, 0, 8};
        int[] slots = {0, 1, 2, 3, 4, 2};
        int[][] stages = {{0, 1, -1, 3, 1}, {1, 0, -1, 1, 3}};
        int[] needs = {1, 1};
        int[] excludes = {2, 2};
        int[] expected = IndexPathMasks.select(rows, slots, stages, needs, excludes,
                0, rows.length, 1, IndexPathMasks.Backend.JAVA);
        IndexPathRank result = IndexPathRank.snapshot(rows, slots, stages, needs,
                excludes, 0, rows.length, 1);
        assertArrayEquals(expected, result.toArray());
    }
}

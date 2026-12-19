// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Two-sum over a sorted index is exact in Java and natively, without overflow
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SortedTwoSumBatchContract.java SortedTwoSumBatchTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.SortedTwoSumBatchTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

/** JUnit owner for LeetCode #167 Java / optional existing JNI ABI. */
final class SortedTwoSumBatchTest {
    @Test void exactJavaNativeAndOverflowOracle() {
        SortedTwoSumBatchContract.contracts();
    }

    @Test void originalImmutableIndexReceivesFlatPhysicalPairs() {
        LongRankIndex index = LongRankIndex.copyOf(new long[]{7, -5, 0, 7, 9});
        assertArrayEquals(new int[]{0, 4, 1, 3, -1, -1},
                index.pairSumIndices(new long[]{4, 7, 100}));
        int[] output = new int[9];
        java.util.Arrays.fill(output, 777);
        index.pairSumIndicesInto(new long[]{4, 7, 100}, 0, 3, output, 2);
        assertArrayEquals(new int[]{777, 777, 0, 4, 1, 3, -1, -1, 777}, output);
        assertEquals(5, index.size());
        assertArrayEquals(new long[]{-5, 0, 7, 7, 9}, index.toArray());
    }
}

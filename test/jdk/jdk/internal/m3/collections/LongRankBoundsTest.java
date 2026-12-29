// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Lower and upper bounds of the long rank index agree with references, with detached pair
 *          lanes
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankBoundsContract.java LongRankBoundsTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongRankBoundsTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** JUnit admission for the original M3 rank index and its fused JNI batch owner. */
final class LongRankBoundsTest {
    @Test
    void signedLeetCode34And35Differential() {
        LongRankBoundsContract.contracts();
    }

    @Test
    void originalIndexExposesDetachedPairLaneAndCallerReuse() {
        LongRankIndex snapshot = LongRankIndex.copyOf(
                new long[]{Long.MAX_VALUE, 2, 2, 2, -4, Long.MIN_VALUE});
        long[] queries = {Long.MIN_VALUE, -4, -3, 2, 3, Long.MAX_VALUE};
        int[] expected = {0, 1, 1, 2, 2, 2, 2, 5, 5, 5, 5, 6};
        assertArrayEquals(expected, snapshot.lowerUpperBounds(queries));
        int[] reusable = new int[expected.length];
        snapshot.fillLowerUpperBounds(queries, reusable);
        assertArrayEquals(expected, reusable);
        assertThrows(IllegalArgumentException.class, () ->
                snapshot.fillLowerUpperBounds(queries, new int[1]));
        assertThrows(NullPointerException.class, () -> snapshot.lowerUpperBounds(null));
        assertThrows(NullPointerException.class, () -> snapshot.fillLowerUpperBounds(queries, null));
        assertArrayEquals(new long[]{Long.MIN_VALUE, -4, 2, 2, 2, Long.MAX_VALUE},
                snapshot.toArray());
    }
}

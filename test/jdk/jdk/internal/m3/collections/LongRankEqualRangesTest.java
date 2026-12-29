// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Equal ranges of the long rank index agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankEqualRangesContract.java LongRankEqualRangesTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongRankEqualRangesTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import org.junit.jupiter.api.Test;

/** Original rank-index API plus native/Java boundary oracle. */
final class LongRankEqualRangesTest {
    @Test void nativeOrJavaBatchEqualRange() {
        LongRankEqualRangesContract.contracts(false);
    }

    @Test void snapshotPublicEqualRanges() {
        LongRankIndex index = LongRankIndex.copyOf(new long[] {
                Long.MAX_VALUE, 2L, 2L, Long.MIN_VALUE, 1L, 2L});
        assertArrayEquals(new int[] {1, 1, 2, 5, 0, 1, 5, 6},
                index.equalRanges(new long[] {0L, 2L, Long.MIN_VALUE, Long.MAX_VALUE}));
    }
}

// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Distinct pairs with a given difference in a long rank index are exact and leave the
 *          owner unchanged
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankKDiffContract.java LongRankKDiffTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.internal.m3.collections.LongRankKDiffTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Product owner public-snapshot contract, separately JNI-qualified by the standalone oracle. */
final class LongRankKDiffTest {
    @Test
    void distinctSignedDifferencePairsWithNoOwnerMutation() {
        long[] source = {3, 1, 4, 1, 5};
        LongRankIndex rank = LongRankIndex.copyOf(source);
        source[0] = Long.MIN_VALUE;
        assertEquals(2L, rank.distinctDifferencePairCount(2));
        assertEquals(1L, rank.distinctDifferencePairCount(0));
        assertEquals(0L, rank.distinctDifferencePairCount(9));
        assertEquals(0L, LongRankIndex.copyOf(new long[0])
                .distinctDifferencePairCount(Long.MAX_VALUE));
        assertEquals(1L, LongRankIndex.copyOf(new long[] {
                Long.MIN_VALUE, -1, Long.MAX_VALUE})
                .distinctDifferencePairCount(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class,
                () -> rank.distinctDifferencePairCount(-1));
    }

    @Test
    void independentJavaAndNativeKDiffOracle() {
        LongRankKDiffContract.contracts(false);
    }
}

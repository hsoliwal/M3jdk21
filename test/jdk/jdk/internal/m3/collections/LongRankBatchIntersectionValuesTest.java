// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Batch intersection values of long rank indexes agree in Java and natively
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankBatchIntersectionValuesContract.java LongRankBatchIntersectionValuesTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.internal.m3.collections.LongRankBatchIntersectionValuesTest
 */

package jdk.internal.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Original collection owner, direct native/Java exact-result differential. */
final class LongRankBatchIntersectionValuesTest {
    @Test
    void sortedSetAndMultisetNativeDifferential() {
        LongRankBatchIntersectionValuesContract.main(new String[0]);
    }

    @Test
    void rankSnapshotsProduceDetachedPrimitiveIntersection() {
        LongRankIndex left = LongRankIndex.copyOf(
                new long[]{Long.MAX_VALUE, 2, 2, Long.MIN_VALUE, 2, 3, 3});
        LongRankIndex right = LongRankIndex.copyOf(
                new long[]{2, 3, 2, Long.MIN_VALUE, Long.MIN_VALUE, 8});
        long[] multiset = left.intersectionValues(right, false);
        assertArrayEquals(new long[]{Long.MIN_VALUE, 2, 2, 3}, multiset);
        assertArrayEquals(new long[]{Long.MIN_VALUE, 2, 3},
                left.intersectionValues(right, true));
        assertEquals(4L, left.intersectionCount(right));
        multiset[0] = 999;
        assertArrayEquals(new long[]{
                Long.MIN_VALUE, 2, 2, 2, 3, 3, Long.MAX_VALUE}, left.toArray());
        assertArrayEquals(new long[]{
                Long.MIN_VALUE, Long.MIN_VALUE, 2, 2, 3, 8}, right.toArray());
        assertThrows(NullPointerException.class, () -> left.intersectionValues(null, false));
    }
}

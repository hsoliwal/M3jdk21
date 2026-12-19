// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Bounds of the long rank index agree with an oracle, and its input is frozen without
 *          change
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongRankIndexSelfTest.java LongRankIndexTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.LongRankIndexTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import jdk.internal.m3.collections.LongRankIndex;

/** Maven/Surefire entry point for the source-sealed rank/select differential oracle. */
class LongRankIndexTest {
    @Test
    void randomizedBoundsAndOptionalBatchParity() {
        LongRankIndexSelfTest.main(new String[0]);
    }

    @Test
    void freezesLiveFilteredInputWithoutMutatingSource() {
        LongArrayList source = LongArrayList.copyOf(new long[]{5, 2, 2, 3, 4});
        LongFilteredView view = new LongFilteredView(source, value -> value % 2 == 0);
        LongRankIndex snapshot = LongRankIndex.snapshot(view);
        assertArrayEquals(new long[]{2, 2, 4}, snapshot.toArray());
        assertEquals(2, snapshot.count(2));
        assertFalse(snapshot.isDistinct());
        source.add(6);
        assertArrayEquals(new long[]{2, 2, 4}, snapshot.toArray());
        assertArrayEquals(new long[]{2, 2, 4, 6}, view.toArray());
        assertEquals(3, LongRankIndex.snapshotDistinct(view).size());
    }

    @Test
    void rejectsInvalidRangesAndDoesNotExposeRetainedArray() {
        LongRankIndex snapshot = LongRankIndex.copyOf(
                new long[]{Long.MAX_VALUE, 0, Long.MIN_VALUE, 0});
        assertThrows(IllegalArgumentException.class, () -> snapshot.rangeCount(5, 4));
        assertThrows(IllegalArgumentException.class, () -> snapshot.rangeCountInclusive(5, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> snapshot.select(4));
        assertThrows(IllegalStateException.class, () -> snapshot.denseRankDescending(3));
        long[] copy = snapshot.toArray();
        copy[0] = 100;
        assertEquals(Long.MIN_VALUE, snapshot.select(0));
        assertArrayEquals(snapshot.toArray(), snapshot.longStream().toArray());
        assertTrue(snapshot.contains(Long.MAX_VALUE));
        assertEquals(2, snapshot.count(0));
    }
}

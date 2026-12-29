/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary filterInPlace of LongLongSortedMap keeps accepted entries and counts removed ones
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          LongLongSortedMapFilterInPlaceTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.LongLongSortedMapFilterInPlaceTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/** API_UNION U1: the default {@link LongLongSortedMap#filterInPlace(LongLongPredicate)} keeps accepted entries. */
class LongLongSortedMapFilterInPlaceTest {

    private static LongLongSortedMap squares(int n) {
        LongLongSortedMap map = new LongLongTreeMap();
        LongStream.range(0, n).forEach(k -> map.put(k, k * k));
        return map;
    }

    @Test
    void keepsAcceptedEntriesAndReportsRemovedCount() {
        LongLongSortedMap map = squares(10);
        assertEquals(5, map.filterInPlace((key, value) -> key % 2 == 0));
        assertArrayEquals(new long[] {0, 2, 4, 6, 8}, map.keysToArray());
        assertArrayEquals(new long[] {0, 4, 16, 36, 64}, map.valuesToArray());
    }

    @Test
    void acceptingEverythingRemovesNothingAndRejectingEverythingEmpties() {
        LongLongSortedMap map = squares(4);
        assertEquals(0, map.filterInPlace((key, value) -> true));
        assertEquals(4, map.size());
        assertEquals(4, map.filterInPlace((key, value) -> false));
        assertEquals(0, map.size());
    }

    @Test
    void rejectsNullPredicate() {
        assertThrows(NullPointerException.class, () -> squares(1).filterInPlace(null));
    }
}

// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Value views of the sorted primitive multimap are live in both directions and keep append
 *          order
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveSortedMultiMapValuesViewTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.PrimitiveSortedMultiMapValuesViewTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class PrimitiveSortedMultiMapValuesViewTest {
    @Test
    void missingKeyReturnsEmptyLiveViewAndAppendOrderIsPreserved() {
        PrimitiveSortedMultiMap map =
                new PrimitiveSortedMultiMap(PrimitiveKind.INT, PrimitiveKind.INT);
        PrimitiveSortedMultiMap.ValuesView view = map.valuesViewBits(7);
        assertTrue(view.isEmpty());
        assertFalse(map.containsKeyBits(7));
        assertTrue(view.addBits(10));
        assertTrue(view.addBits(20));
        assertTrue(view.addBits(20));
        assertEquals(3, view.size());
        assertEquals(3, map.countKeyBits(7));
        assertEquals(10L, view.getBits(0));
        assertEquals(20L, view.getBits(1));
        assertEquals(20L, view.getBits(2));
        assertArrayEquals(new int[] {10, 20, 20}, (int[]) view.toArrayBits());
        map.addBits(7, 30);
        assertEquals(4, view.size());
        assertEquals(30L, view.getBits(3));
    }

    @Test
    void viewMutationIsVisibleToOwnerAndOwnerMutationIsVisibleToView() {
        PrimitiveSortedMultiMap map =
                new PrimitiveSortedMultiMap(PrimitiveKind.INT, PrimitiveKind.LONG);
        PrimitiveSortedMultiMap.ValuesView first = map.valuesViewBits(5);
        PrimitiveSortedMultiMap.ValuesView second = map.valuesViewBits(5);
        first.addBits(100L);
        map.addBits(5, 200L);
        assertEquals(2, second.size());
        assertEquals(100L, second.getBits(0));
        assertEquals(200L, second.getBits(1));
        assertTrue(second.removeBits(100L));
        assertEquals(1, map.countKeyBits(5));
        assertEquals(200L, first.getBits(0));
        first.clear();
        assertFalse(map.containsKeyBits(5));
        assertTrue(second.isEmpty());
        second.addBits(300L);
        assertEquals(300L, first.getBits(0));
        assertTrue(map.containsKeyBits(5));
    }

    @Test
    void uniquePairModeKeepsSetLikeDuplicateSuppressionThroughView() {
        PrimitiveSortedMultiMap map =
                new PrimitiveSortedMultiMap(PrimitiveKind.INT, PrimitiveKind.INT, 2, true);
        PrimitiveSortedMultiMap.ValuesView view = map.valuesViewBits(1);
        assertTrue(view.addBits(9));
        assertFalse(view.addBits(9));
        assertEquals(1, view.size());
        assertEquals(9L, view.getBits(0));
    }

    @Test
    void differentKeysRemainIsolatedAndBoundsAreCheckedLive() {
        PrimitiveSortedMultiMap map =
                new PrimitiveSortedMultiMap(PrimitiveKind.INT, PrimitiveKind.INT);
        PrimitiveSortedMultiMap.ValuesView left = map.valuesViewBits(1);
        PrimitiveSortedMultiMap.ValuesView right = map.valuesViewBits(2);
        left.addBits(10);
        right.addBits(20);
        assertEquals(10L, left.getBits(0));
        assertEquals(20L, right.getBits(0));
        assertThrows(IndexOutOfBoundsException.class, () -> left.getBits(1));
        right.clear();
        assertEquals(1, map.size());
        assertEquals(10L, left.getBits(0));
    }
}

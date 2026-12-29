// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Frozen primitive map snapshots are detached and navigable and throw on empty ends
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveFrozenMapNavigationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.PrimitiveFrozenMapNavigationTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

final class PrimitiveFrozenMapNavigationTest {
    @Test
    void snapshotIsDetachedNavigableAndValueSearchable() {
        PrimitivePrimitiveHashMap source =
                new PrimitivePrimitiveHashMap(PrimitiveKind.INT, PrimitiveKind.LONG);
        source.putBits(10, 100L, -1L);
        source.putBits(30, 300L, -1L);
        source.putBits(20, 200L, -1L);
        PrimitiveFrozenMap frozen = PrimitiveFrozenMap.copyOf(source);

        assertEquals(10L, frozen.firstKeyBits());
        assertEquals(30L, frozen.lastKeyBits());
        assertEquals(10L, frozen.lowerKeyOrDefaultBits(20, -1L));
        assertEquals(20L, frozen.floorKeyOrDefaultBits(20, -1L));
        assertEquals(20L, frozen.ceilingKeyOrDefaultBits(20, -1L));
        assertEquals(30L, frozen.higherKeyOrDefaultBits(20, -1L));
        assertTrue(frozen.containsValueBits(200L));
        assertFalse(frozen.containsValueBits(999L));

        source.clear();
        source.putBits(99, 999L, -1L);
        assertEquals(200L, frozen.getOrDefaultBits(20, -1L));
        assertFalse(frozen.containsKeyBits(99));
        assertFalse(frozen.containsValueBits(999L));
    }

    @Test
    void emptyFirstAndLastThrow() {
        PrimitiveFrozenMap empty =
                PrimitiveFrozenMap.copyOf(
                        new PrimitivePrimitiveHashMap(
                                PrimitiveKind.INT, PrimitiveKind.INT));
        assertThrows(NoSuchElementException.class, empty::firstKeyBits);
        assertThrows(NoSuchElementException.class, empty::lastKeyBits);
        assertEquals(7L, empty.floorKeyOrDefaultBits(1L, 7L));
        assertEquals(8L, empty.ceilingKeyOrDefaultBits(1L, 8L));
    }
}

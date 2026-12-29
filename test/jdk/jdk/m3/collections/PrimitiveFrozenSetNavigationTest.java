// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary Frozen primitive set snapshots are detached and navigable and throw on empty ends
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveFrozenSetNavigationTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED
 *          jdk.m3.collections.PrimitiveFrozenSetNavigationTest
 */

package jdk.m3.collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

final class PrimitiveFrozenSetNavigationTest {
    @Test
    void snapshotIsDetachedAndNavigable() {
        PrimitiveHashSet source = new PrimitiveHashSet(PrimitiveKind.INT);
        source.addBits(10);
        source.addBits(30);
        source.addBits(20);
        PrimitiveFrozenSet frozen = PrimitiveFrozenSet.copyOf(source);

        assertEquals(10L, frozen.firstBits());
        assertEquals(30L, frozen.lastBits());
        assertEquals(10L, frozen.lowerOrDefaultBits(20, -1L));
        assertEquals(20L, frozen.floorOrDefaultBits(20, -1L));
        assertEquals(20L, frozen.ceilingOrDefaultBits(20, -1L));
        assertEquals(30L, frozen.higherOrDefaultBits(20, -1L));
        assertEquals(-1L, frozen.lowerOrDefaultBits(10, -1L));
        assertEquals(-1L, frozen.higherOrDefaultBits(30, -1L));

        source.clear();
        source.addBits(99);
        assertTrue(frozen.containsBits(20));
        assertFalse(frozen.containsBits(99));

        int[] exported = (int[]) frozen.toPrimitiveArray();
        assertArrayEquals(new int[] {10, 20, 30}, exported);
        exported[0] = 999;
        assertEquals(10L, frozen.firstBits());
    }

    @Test
    void emptyFirstAndLastThrow() {
        PrimitiveFrozenSet empty =
                PrimitiveFrozenSet.copyOf(new PrimitiveHashSet(PrimitiveKind.LONG));
        assertThrows(NoSuchElementException.class, empty::firstBits);
        assertThrows(NoSuchElementException.class, empty::lastBits);
        assertEquals(7L, empty.floorOrDefaultBits(1L, 7L));
        assertEquals(8L, empty.ceilingOrDefaultBits(1L, 8L));
    }
}

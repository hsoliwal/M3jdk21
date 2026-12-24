/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An invalid MPMC drain destination must not consume a value or strand a slot.
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.collections:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          PrimitiveMpmcDrainTypeTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.collections.PrimitiveMpmcDrainTypeTest
 */

package jdk.m3.collections;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PrimitiveMpmcDrainTypeTest {
    private static final long FIRST = 0x89abcdef12345678L;

    @ParameterizedTest
    @EnumSource(PrimitiveKind.class)
    void rejectedDestinationPreservesFifoAndSlotReuse(PrimitiveKind kind) {
        var ring = new PrimitiveMpmcRingBuffer(kind, 2);
        assertTrue(ring.offerBits(FIRST));
        assertTrue(ring.offerBits(0L));
        for (Object invalid : new Object[] { wrongStorage(kind), new Object[2] }) {
            assertThrows(IllegalArgumentException.class, () -> ring.drainToBits(invalid, 0, 2));
            assertEquals(2, ring.size());
            assertTrue(ring.isFull());
            assertEquals(kind.storageBits(FIRST), ring.peekOrDefaultBits(-1L));
        }

        Object target = kind.newArray(4);
        kind.fillBits(target, 0, 4, 1L);
        assertEquals(2, ring.drainToBits(target, 1, 2));
        assertEquals(1L, kind.readBits(target, 0));
        assertEquals(kind.storageBits(FIRST), kind.readBits(target, 1));
        assertEquals(0L, kind.readBits(target, 2));
        assertEquals(1L, kind.readBits(target, 3));
        assertTrue(ring.isEmpty());

        // Force reuse of both original slots without risking a spin on a stranded slot.
        assertTrue(ring.relaxedOfferBits(0L));
        assertTrue(ring.relaxedOfferBits(FIRST));
        assertEquals(0L, ring.relaxedPollOrDefaultBits(-1L));
        assertEquals(kind.storageBits(FIRST), ring.relaxedPollOrDefaultBits(-1L));
        assertTrue(ring.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(PrimitiveKind.class)
    void noTransferAndExceptionPrecedenceAreUnchanged(PrimitiveKind kind) {
        var ring = new PrimitiveMpmcRingBuffer(kind, 2);
        Object wrong = wrongStorage(kind);
        assertEquals(0, ring.drainToBits(wrong, 0, 1));
        assertTrue(ring.offerBits(FIRST));
        assertEquals(0, ring.drainToBits(wrong, 2, 0));
        assertThrows(NullPointerException.class, () -> ring.drainToBits(null, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> ring.drainToBits("non-array", 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> ring.drainToBits(wrong, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> ring.drainToBits(wrong, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> ring.drainToBits(wrong, 2, 1));
        assertEquals(kind.storageBits(FIRST), ring.relaxedPollOrDefaultBits(-1L));
        assertTrue(ring.isEmpty());
    }

    private static Object wrongStorage(PrimitiveKind kind) {
        return kind == PrimitiveKind.LONG ? new int[2] : new long[2];
    }
}

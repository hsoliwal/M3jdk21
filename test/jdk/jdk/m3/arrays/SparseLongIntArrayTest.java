// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary The sparse long-indexed int array keeps every key and value across segments, snapshots
 *          and growth
 * @comment The library makes jtreg put JUnit on the boot class path, where the classes of a
 *          JDK module can use it
 * @library /lib/testlibrary/bootlib
 * @modules jdk.m3.collections/jdk.m3.arrays:+open
 * @compile --patch-module jdk.m3.collections=${test.src} --add-reads jdk.m3.collections=ALL-UNNAMED
 *          SparseLongIntArraySelfTest.java SparseLongIntArrayTest.java
 * @run junit/othervm --patch-module jdk.m3.collections=${test.classes}
 *          --add-reads jdk.m3.collections=ALL-UNNAMED jdk.m3.arrays.SparseLongIntArrayTest
 */

package jdk.m3.arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import org.junit.jupiter.api.Test;

/** Independently test each long-index/primitive-storage atom plus seeded oracle. */
final class SparseLongIntArrayTest {
    @Test
    void longIndexAndLengthDoNotAllocateDenseArray() {
        SparseLongIntArray values = new SparseLongIntArray(Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, values.length());
        assertEquals(0, values.get(Long.MAX_VALUE - 1));
        assertEquals(0, values.allocatedBlockCount());
        assertEquals(0, values.set(Long.MAX_VALUE - 1, 41));
        assertEquals(41, values.get(Long.MAX_VALUE - 1));
        assertEquals(1, values.allocatedBlockCount());
        assertEquals(41, values.set(Long.MAX_VALUE - 1, 0));
        assertEquals(0, values.allocatedBlockCount());
        assertThrows(IndexOutOfBoundsException.class, () -> values.get(Long.MAX_VALUE));
    }

    @Test
    void zeroValuesReclaimTheParentOwnedPrimitiveBlock() {
        SparseLongIntArray values = new SparseLongIntArray(1L << 40);
        long index = 17L << SparseLongIntArray.BLOCK_SHIFT;
        assertEquals(0, values.set(index, 0));
        assertEquals(0, values.allocatedBlockCount());
        values.set(index, -8);
        values.set(index + 1, 9);
        assertEquals(1, values.allocatedBlockCount());
        assertEquals(2, values.nonZeroCount());
        values.set(index, 0);
        assertEquals(1, values.allocatedBlockCount());
        values.set(index + 1, 0);
        assertEquals(0, values.allocatedBlockCount());
        assertEquals(0, values.nonZeroCount());
    }

    @Test
    void tombstonesAndGrowthPreserveEveryPrimitiveKeyValue() {
        SparseLongIntArray values = new SparseLongIntArray(1L << 40);
        for (int i = 0; i < 512; i++) {
            values.set((long) i * SparseLongIntArray.BLOCK_SIZE, i + 1);
        }
        assertEquals(512, values.nonZeroCount());
        for (int i = 0; i < 512; i += 2) {
            values.set((long) i * SparseLongIntArray.BLOCK_SIZE, 0);
        }
        assertEquals(256, values.allocatedBlockCount());
        for (int i = 512; i < 768; i++) {
            values.set((long) i * SparseLongIntArray.BLOCK_SIZE, i + 1);
        }
        for (int i = 0; i < 768; i++) {
            long index = (long) i * SparseLongIntArray.BLOCK_SIZE;
            assertEquals(i < 512 && i % 2 == 0 ? 0 : i + 1, values.get(index));
        }
        assertEquals(512, values.nonZeroCount());
    }

    @Test
    void bulkCopyAndGrowingLengthRespectSegmentBoundaries() {
        SparseLongIntArray values = new SparseLongIntArray(4096);
        assertThrows(IndexOutOfBoundsException.class, () -> values.set(4096, 1));
        values.growTo((long) Integer.MAX_VALUE + 4096);
        int[] input = {-7, 0, 2, 3, 0, 5, 0, Integer.MIN_VALUE};
        values.copyFrom(4092, input, 0, input.length);
        int[] actual = new int[10];
        Arrays.fill(actual, 99);
        values.copyTo(4090, actual, 0, actual.length);
        assertArrayEquals(new int[] {0, 0, -7, 0, 2, 3, 0, 5, 0, Integer.MIN_VALUE}, actual);
        assertEquals(2, values.allocatedBlockCount());
        assertThrows(IndexOutOfBoundsException.class, () -> values.copyTo(values.length(), actual, 0, 1));
    }

    @Test
    void detachedSnapshotsAndCallbackMutationGuards() {
        SparseLongIntArray values = new SparseLongIntArray(Long.MAX_VALUE);
        long base = (1L << 44) + 10;
        values.set(base, 2);
        SparseLongIntArray snapshot = values.snapshot();
        values.set(base, 5);
        assertEquals(2, snapshot.get(base));
        assertEquals(5, values.get(base));
        assertThrows(ConcurrentModificationException.class,
                () -> values.forEachNonZero((index, value) -> values.set(index, value + 1)));
        assertEquals(6, values.get(base));
        values.clear();
        assertEquals(0, values.allocatedBlockCount());
        assertEquals(0, values.get(base));
        assertEquals(2, snapshot.get(base));
        assertTrue(values.length() > Integer.MAX_VALUE);
    }

    @Test
    void nativeOccupancyAuditIsRequiredAndNeverAnImplicitFallback() {
        SparseLongIntArray values = new SparseLongIntArray(8192);
        values.set(0, 13);
        values.set(4096, -7);
        String path = System.getProperty("m3.arrays.native.path");
        if ((path == null || path.isBlank()) && !ArrayNative.isLoaded() && !imageLibraryLoads()) {
            assertThrows(UnsatisfiedLinkError.class, values::verifyNonZeroCountRequiredNative);
        } else {
            assertEquals(2, values.verifyNonZeroCountRequiredNative());
            values.set(0, 0);
            assertEquals(1, values.verifyNonZeroCountRequiredNative());
        }
    }

    @Test
    void deterministicReferenceMapMatchesSparseLanesAcrossLongBoundaries() {
        SparseLongIntArraySelfTest.run();
    }

    /**
     * Whether the library loads without a configured path: a JDK image that ships
     * lib/libm3_arrays.so has it. Elsewhere the load fails and the test expects the refusal.
     */
    private static boolean imageLibraryLoads() {
        try {
            ArrayNative.loadRequired();
            return true;
        } catch (UnsatisfiedLinkError absent) {
            return false;
        }
    }
}

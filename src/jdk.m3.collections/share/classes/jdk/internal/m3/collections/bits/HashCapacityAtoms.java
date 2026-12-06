/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.internal.m3.collections.bits;

/**
 * Module-internal table-capacity atoms shared by the primitive hash collections. Each method is the
 * single owner of a helper that was previously repeated byte-for-byte as a private method of several
 * collection classes; those classes now delegate here. The package is not exported, so this class is
 * not API. Constants carry the values every former copy used.
 */
public final class HashCapacityAtoms {
    private static final int MIN_CAPACITY = 8;
    private static final float LOAD_FACTOR = 0.65f;
    private static final int LOAD_NUMERATOR = 2;
    private static final int LOAD_DENOMINATOR = 3;

    private HashCapacityAtoms() {
    }

    /**
     * Power-of-two table length for {@code expectedSize} entries at load factor 0.65, at least 8.
     *
     * @throws IllegalArgumentException if the table would exceed 2^30 slots
     */
    public static int capacityForLoad065(int expectedSize) {
        long needed = Math.max(MIN_CAPACITY, (long) Math.ceil(expectedSize / (double) LOAD_FACTOR));
        if (needed > (1L << 30)) {
            throw new IllegalArgumentException("expectedSize too large");
        }
        int capacity = 1;
        if (capacity < needed) {
            capacity = (int) (Long.highestOneBit(needed - 1) << 1);
        }
        return capacity;
    }

    /**
     * Power-of-two table length for {@code expectedSize} entries at load factor 2/3, at least 8.
     *
     * @throws IllegalArgumentException if the table would exceed 2^30 slots
     */
    public static int capacityForLoadTwoThirds(int expectedSize) {
        if (expectedSize == 0) {
            return MIN_CAPACITY;
        }
        long needed = ((long) expectedSize * LOAD_DENOMINATOR + LOAD_NUMERATOR - 1)
                / LOAD_NUMERATOR;
        if (needed > (1L << 30)) {
            throw new IllegalArgumentException("expectedSize too large");
        }
        return tableSizeForMin8((int) Math.max(MIN_CAPACITY, needed));
    }

    /** Smallest power of two {@code >= max(8, requested)}, saturating at 2^30. */
    public static int tableSizeForMin8(int requested) {
        if (requested >= (1 << 30)) {
            return 1 << 30;
        }
        int normalized = Math.max(MIN_CAPACITY, requested);
        if ((normalized & (normalized - 1)) == 0) {
            return normalized;
        }
        return Integer.highestOneBit(normalized) << 1;
    }

    /**
     * Slot count for {@code elementCount} elements at {@code loadFactor}, at least 2 (not rounded).
     *
     * @throws IllegalArgumentException if the count exceeds {@code Integer.MAX_VALUE}
     */
    public static int capacityForLoadFactor(int elementCount, float loadFactor) {
        long required = Math.max(2L, (long) Math.ceil(elementCount / (double) loadFactor));
        if (required > Integer.MAX_VALUE) throw new IllegalArgumentException("collection too large");
        return (int) required;
    }
}

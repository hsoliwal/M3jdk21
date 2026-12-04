/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Packed bit ranges respect their bounds across word boundaries
 * @modules jdk.m3.collections/jdk.m3.collections.bifurcan.utils
 * @run main BitVectorRanges
 */

import java.util.Arrays;

import jdk.m3.collections.bifurcan.utils.BitIntSet;
import jdk.m3.collections.bifurcan.utils.Bits;
import jdk.m3.collections.bifurcan.utils.BitVector;

public class BitVectorRanges {
    private static final long PATTERN = 0x76543210FEDCBA98L;
    private static final int[] OFFSETS = {0, 1, 31, 63, 64, 95, 127};

    public static void main(String[] args) {
        testOverwriteAndRead();
        testCopy();
        testBranches();
        testFullWidthSet();
    }

    private static void testOverwriteAndRead() {
        long mask = 0;
        for (int width = 0; width <= Long.SIZE; width++) {
            check(Bits.maskBelow(width), mask, "maskBelow", width, 0);
            for (int offset : OFFSETS) {
                for (long value : new long[] {0, -1L, PATTERN}) {
                    long[] actual = {PATTERN, ~PATTERN, PATTERN};
                    long[] expected = actual.clone();
                    for (int bit = 0; bit < width; bit++) {
                        int index = offset + bit;
                        long bitMask = 1L << (index % Long.SIZE);
                        if (((value >>> bit) & 1L) == 0) {
                            expected[index / Long.SIZE] &= ~bitMask;
                        } else {
                            expected[index / Long.SIZE] |= bitMask;
                        }
                    }
                    BitVector.overwrite(actual, value, offset, width);
                    checkWords(actual, expected, "overwrite", offset, width);
                    check(BitVector.get(actual, offset, width), value & mask, "get", offset, width);
                }
            }
            mask = (mask << 1) | 1L;
        }
    }

    private static void testCopy() {
        long[] source = {~PATTERN, PATTERN, -1L, PATTERN};
        for (int from : OFFSETS) {
            for (int to : OFFSETS) {
                for (int width : new int[] {0, 1, 2, 33, 63, 64, 65, 95, 128}) {
                    long[] actual = {PATTERN, 0L, ~PATTERN, 0L};
                    long[] expected = actual.clone();
                    for (int bit = 0; bit < width; bit++) {
                        int sourceBit = from + bit;
                        long word = source[sourceBit / Long.SIZE];
                        if (((word >>> (sourceBit % Long.SIZE)) & 1) != 0) {
                            int targetBit = to + bit;
                            expected[targetBit / Long.SIZE] |= 1L << (targetBit % Long.SIZE);
                        }
                    }
                    BitVector.copy(source, from, actual, to, width);
                    checkWords(actual, expected, "copy from " + from, to, width);
                }
            }
        }
    }

    private static void testBranches() {
        long[] left = {42, 0, 0, 0};
        long[] right = {0, 0, 0};
        // Start at bit 60 of corresponding words. Later words use range-relative positions.
        right[0] = (1L << 59) | (1L << 62) | (1L << 63);
        check(BitVector.branchingBit(left, right, 1, 0, 60, 3), 62, "first word", 60, 3);
        right[0] = 1L << 59;
        right[1] = (1L << 3) | (1L << 8);
        check(BitVector.branchingBit(left, right, 1, 0, 60, 8), 7, "second word", 60, 8);
        right[1] = 0;
        right[2] = (1L << 1) | (1L << 2);
        check(BitVector.branchingBit(left, right, 1, 0, 60, 70), 69, "third word", 60, 70);
        check(BitVector.branchingBit(left, right, 1, 0, 60, 69), -1, "past end", 60, 69);
        check(BitVector.branchingBit(right, right, 0, 0, 0, 192), -1, "equal", 0, 192);
        check(BitVector.branchingBit(left, right, 1, 0, 63, 0), -1, "empty", 63, 0);
    }

    private static void testFullWidthSet() {
        long[] values = BitIntSet.create();
        values = BitIntSet.add(values, 64, 0, 42L);
        values = BitIntSet.add(values, 64, 1, Long.MIN_VALUE);
        values = BitIntSet.add(values, 64, 2, Long.MAX_VALUE);
        check(BitIntSet.get(values, 64, 0), Long.MIN_VALUE, "set minimum", 0, 64);
        check(BitIntSet.get(values, 64, 1), 42L, "set middle", 1, 64);
        check(BitIntSet.get(values, 64, 2), Long.MAX_VALUE, "set maximum", 2, 64);
        values = BitIntSet.remove(values, 64, 3, 42L);
        check(BitIntSet.get(values, 64, 1), Long.MAX_VALUE, "set after removal", 1, 64);
    }

    private static void checkWords(long[] actual, long[] expected,
                                   String operation, int offset, int width) {
        if (!Arrays.equals(actual, expected)) {
            throw new AssertionError(operation + " offset=" + offset + " width=" + width
                    + " expected=" + Arrays.toString(expected)
                    + " actual=" + Arrays.toString(actual));
        }
    }

    private static void check(long actual, long expected, String operation, int offset, int width) {
        if (actual != expected) {
            throw new AssertionError(operation + " offset=" + offset + " width=" + width
                    + " expected=" + expected + " actual=" + actual);
        }
    }
}

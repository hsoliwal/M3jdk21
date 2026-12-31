/* *****************************************************************************
 * Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Apache License, Version 2.0, or (at your option) the Eclipse
 * Public License 2.0, which are available at
 * https://www.apache.org/licenses/LICENSE-2.0 and
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
 *
 * Contributors:
 *     Hitesh Soliwal (Synexia) - initial API and implementation
 *******************************************************************************/
package jdk.internal.m3.collections.range;

import java.util.Arrays;
import java.util.Objects;

/**
 * Exact checked range-sum sqrt decomposition with point set/add updates.
 *
 * <p>Useful when the caller wants a simpler mutable block index than a Fenwick/segment tree.
 *
 * <p>Lineage: absorbed from Synexia {@code m3-algo/src/main/java/jdk/internal/m3/algorithms/collections/LongSqrtDecomposition.java}
 * blob {@code 774e7920a58275298b6b12801a91ad4be7acb37c} at com.synexia develop {@code 5ab05fd0565303f8884b7deea8e309cea9cfef5f} by
 * RELOCATE_M3_OWNER v4 (algorithms collections batch: identifiers and package only; bytecode equal to the source modulo names).
 */
public final class LongSqrtDecomposition {
    private final long[] values;
    private final long[] blockSums;
    private final int blockSize;

    public LongSqrtDecomposition(int length) {
        this(new long[checkedLength(length)]);
    }

    public LongSqrtDecomposition(long[] source) {
        Objects.requireNonNull(source, "source");
        values = source.clone();
        blockSize = Math.max(1, integerSqrtCeiling(Math.max(1, values.length)));
        blockSums = new long[divideCeiling(values.length, blockSize)];
        for (int i = 0; i < values.length; i++) {
            int block = i / blockSize;
            blockSums[block] = Math.addExact(blockSums[block], values[i]);
        }
    }

    public int length() {
        return values.length;
    }

    public int blockSize() {
        return blockSize;
    }

    public int blockCount() {
        return blockSums.length;
    }

    public long get(int index) {
        return values[Objects.checkIndex(index, values.length)];
    }

    public long set(int index, long value) {
        Objects.checkIndex(index, values.length);
        long previous = values[index];
        if (previous == value) {
            return previous;
        }
        int block = index / blockSize;
        long nextBlock = replaceExact(blockSums[block], previous, value);
        values[index] = value;
        blockSums[block] = nextBlock;
        return previous;
    }

    /** The exact {@code sum - previous + value}; it overflows only when that result has no long. */
    public static long replaceExact(long sum, long previous, long value) {
        long rest = sum - previous;
        // When the rest alone overflows, only a value of the opposite sign brings the result back.
        return ((sum ^ previous) & (sum ^ rest)) < 0L
                ? Math.subtractExact(Math.addExact(sum, value), previous)
                : Math.addExact(rest, value);
    }

    public long add(int index, long delta) {
        Objects.checkIndex(index, values.length);
        long nextValue = Math.addExact(values[index], delta);
        set(index, nextValue);
        return nextValue;
    }

    /**
     * Returns the exact half-open interval sum if it fits in a signed long.
     * An overflowing intermediate block reduction need not imply that the
     * requested interval is unrepresentable.
     */
    public long rangeSum(int fromInclusive, int toExclusive) {
        Objects.checkFromToIndex(fromInclusive, toExclusive, values.length);
        try {
            // Preserve the original checked, allocation-free common path.
            long result = 0L;
            int at = fromInclusive;
            while (at < toExclusive && at % blockSize != 0) {
                result = Math.addExact(result, values[at++]);
            }
            while (at + blockSize <= toExclusive) {
                result = Math.addExact(result, blockSums[at / blockSize]);
                at += blockSize;
            }
            while (at < toExclusive) {
                result = Math.addExact(result, values[at++]);
            }
            return result;
        } catch (ArithmeticException originalOverflow) {
            // Rare second pass over the same decomposition. The mathematical
            // sum of <= Integer.MAX_VALUE long cells fits into signed 128 bits.
            // No BigInteger, point scan of whole blocks or heap allocation.
            long low = 0L;
            long high = 0L;
            int at = fromInclusive;
            while (at < toExclusive) {
                long value;
                if (at % blockSize == 0 && at <= toExclusive - blockSize) {
                    value = blockSums[at / blockSize];
                    at += blockSize;
                } else {
                    value = values[at++];
                }
                long next = low + value;
                high += value < 0L ? -1L : 0L;
                if (Long.compareUnsigned(next, low) < 0) {
                    high++;
                }
                low = next;
            }
            if (high != (low >> 63)) {
                throw originalOverflow;
            }
            return low;
        }
    }

    public long prefixSum(int toExclusive) {
        Objects.checkFromToIndex(0, toExclusive, values.length);
        return rangeSum(0, toExclusive);
    }

    public long[] values() {
        return values.clone();
    }

    public long payloadBytes() {
        return 8L * ((long) values.length + blockSums.length);
    }

    private static int checkedLength(int length) {
        if (length < 0) {
            throw new IllegalArgumentException("length");
        }
        return length;
    }

    private static int divideCeiling(int value, int divisor) {
        return value == 0 ? 0 : 1 + (value - 1) / divisor;
    }

    private static int integerSqrtCeiling(int value) {
        int root = (int) Math.sqrt(value);
        if ((long) root * root < value) {
            root++;
        }
        return root;
    }
}

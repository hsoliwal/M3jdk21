// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

/**
 * A finite, ordered input domain of a differential evaluation: the contiguous {@code long} range
 * {@code [origin, origin + size)}, enumerated in ascending order. Every input is evaluated; nothing is sampled.
 * Structured multi-operand domains are expressed as one domain per fixed value of the other operands (see
 * {@link CatalogueCandidates}).
 *
 * @param label  the label written to reports, for example {@code all 2^32 int}
 * @param origin the first input
 * @param size   the number of inputs, at least 1
 */
public record Domain(String label, long origin, long size) {
    /** The number of {@code int} values. */
    public static final long INT_SPAN = 1L << 32;

    /** The number of non-negative {@code int} values. */
    public static final long LENGTH_SPAN = 1L << 31;

    /**
     * Validates the components.
     *
     * @param label  the label
     * @param origin the first input
     * @param size   the number of inputs
     */
    public Domain {
        if (size < 1) {
            throw new IllegalArgumentException("empty domain: " + label);
        }
    }

    /**
     * Every {@code int}, from {@link Integer#MIN_VALUE} to {@link Integer#MAX_VALUE}.
     *
     * @param label the report label
     * @return the domain of 2^32 inputs
     */
    public static Domain allInts(String label) {
        return new Domain(label, Integer.MIN_VALUE, INT_SPAN);
    }

    /**
     * Every array length, 0 to {@link Integer#MAX_VALUE}.
     *
     * @param label the report label
     * @return the domain of 2^31 inputs
     */
    public static Domain allLengths(String label) {
        return new Domain(label, 0, LENGTH_SPAN);
    }

    /**
     * The closed range {@code [from, Integer.MAX_VALUE]}.
     *
     * @param label the report label
     * @param from  the first input
     * @return the domain
     */
    public static Domain upToMaxInt(String label, int from) {
        return new Domain(label, from, (long) Integer.MAX_VALUE - from + 1);
    }

    /**
     * The input at an index.
     *
     * @param index 0-based, below {@link #size()}
     * @return {@code origin + index}
     */
    public long input(long index) {
        return origin + index;
    }
}

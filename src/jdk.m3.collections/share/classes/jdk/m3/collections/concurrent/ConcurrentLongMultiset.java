/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.Arrays;
import jdk.m3.collections.LongIntHashMap;

/**
 * Thread-safe multiset of {@code long} elements: it keeps how often each element was added.
 *
 * <p>The counts live in the primitive arrays of 32 {@link LongIntHashMap} stripes. The element
 * picks its stripe and each stripe is its own monitor, so threads that touch different stripes do
 * not wait for each other. Every operation on one element is atomic. {@link #size()} and
 * {@link #clear()} visit one stripe after the other, so they are weakly consistent while other
 * threads write.
 *
 * <p>Provider comparison: Guava {@code ConcurrentHashMultiset} (Apache-2.0): the same results and
 * the same refusals for the operations declared here.
 */
public final class ConcurrentLongMultiset {
    private static final int STRIPE_BITS = 5;
    private static final long GOLDEN_RATIO_64 = 0x9E3779B97F4A7C15L;

    private final LongIntHashMap[] stripes = new LongIntHashMap[1 << STRIPE_BITS];
    /** Per stripe: the sum of its counts. */
    private final long[] totals = new long[1 << STRIPE_BITS];

    /** Creates an empty multiset. */
    public ConcurrentLongMultiset() {
        Arrays.setAll(stripes, stripe -> new LongIntHashMap());
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "ConcurrentLongMultiset|CONCURRENT_LONG_MULTISET|LONG|NONE|long[] keys;int[] values";
    }

    /** The count of an element; 0 when it is absent. */
    public int count(long element) {
        LongIntHashMap stripe = stripes[stripeOf(element)];
        synchronized (stripe) {
            return stripe.get(element);
        }
    }

    /**
     * Adds occurrences of an element and returns its count before the call. A negative number, or
     * a sum above {@code Integer.MAX_VALUE}, is refused with {@code IllegalArgumentException}.
     */
    public int add(long element, int occurrences) {
        requireNonNegative(occurrences, "occurrences");
        int stripe = stripeOf(element);
        synchronized (stripes[stripe]) {
            int old = stripes[stripe].get(element);
            if (occurrences > Integer.MAX_VALUE - old) {
                throw new IllegalArgumentException(
                        "Overflow adding " + occurrences + " occurrences to a count of " + old);
            }
            return store(stripe, element, old, old + occurrences);
        }
    }

    /**
     * Removes occurrences of an element, all of them when it has fewer, and returns its count
     * before the call. A negative number is refused with {@code IllegalArgumentException}.
     */
    public int remove(long element, int occurrences) {
        requireNonNegative(occurrences, "occurrences");
        int stripe = stripeOf(element);
        synchronized (stripes[stripe]) {
            int old = stripes[stripe].get(element);
            return store(stripe, element, old, Math.max(0, old - occurrences));
        }
    }

    /** Sets the count of an element, 0 removes it, and returns its count before the call. */
    public int setCount(long element, int count) {
        requireNonNegative(count, "count");
        int stripe = stripeOf(element);
        synchronized (stripes[stripe]) {
            return store(stripe, element, stripes[stripe].get(element), count);
        }
    }

    /** Sets the count of an element only if it is the expected one; tells whether it was. */
    public boolean setCount(long element, int expectedOldCount, int newCount) {
        requireNonNegative(expectedOldCount, "oldCount");
        requireNonNegative(newCount, "newCount");
        int stripe = stripeOf(element);
        synchronized (stripes[stripe]) {
            int old = stripes[stripe].get(element);
            return old == expectedOldCount && store(stripe, element, old, newCount) == old;
        }
    }

    /** The sum of all counts, at most {@code Integer.MAX_VALUE}. */
    public int size() {
        long sum = 0;
        for (int stripe = 0; stripe < stripes.length; stripe++) {
            synchronized (stripes[stripe]) {
                sum += totals[stripe];
            }
        }
        return (int) Math.min(sum, Integer.MAX_VALUE);
    }

    /** Removes every element, one stripe after the other. */
    public void clear() {
        for (int stripe = 0; stripe < stripes.length; stripe++) {
            synchronized (stripes[stripe]) {
                stripes[stripe].clear();
                totals[stripe] = 0;
            }
        }
    }

    /** Stores a changed count under the stripe's monitor and returns the old one. */
    private int store(int stripe, long element, int old, int next) {
        if (next == 0) {
            stripes[stripe].remove(element);
        } else if (next != old) {
            stripes[stripe].put(element, next);
        }
        totals[stripe] += next - old;
        return old;
    }

    private static int stripeOf(long element) {
        return (int) (element * GOLDEN_RATIO_64 >>> Long.SIZE - STRIPE_BITS);
    }

    private static void requireNonNegative(int value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " cannot be negative but was: " + value);
        }
    }
}

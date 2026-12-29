/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.function.LongConsumer;
import jdk.m3.collections.PrimitiveKind;
import jdk.m3.collections.PrimitiveMpmcRingBuffer;

/**
 * Bounded first-in-first-out queue of {@code long} values for any number of producer and consumer
 * threads, stored in the value and sequence arrays of {@link PrimitiveMpmcRingBuffer}.
 *
 * <p>An empty queue answers with the caller's default value, so every {@code long} can be stored.
 * {@code size} is exact only while the queue is at rest.
 *
 * <p>Provider comparison: JCTools {@code MpmcArrayQueue} (Apache-2.0), for primitive values.
 */
public final class MpmcLongQueue {
    private final PrimitiveMpmcRingBuffer queue;

    /** Creates an empty queue that holds up to 1024 values. */
    public MpmcLongQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /**
     * Creates an empty queue.
     *
     * @param capacity the smallest acceptable capacity, rounded up to a power of two
     */
    public MpmcLongQueue(int capacity) {
        queue = new PrimitiveMpmcRingBuffer(PrimitiveKind.LONG, ReferenceRing.slotCount(capacity));
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "MpmcLongQueue|MPMC_LONG_QUEUE|LONG|NONE|long[] elements;long[] sequences";
    }

    /** Adds a value; returns false when the queue is full. */
    public boolean offer(long value) {
        return queue.offerBits(value);
    }

    /** Removes the oldest value; returns the default when the queue is empty. */
    public long pollOrDefault(long defaultValue) {
        return queue.pollOrDefaultBits(defaultValue);
    }

    /** Returns the oldest value without removing it; the default when the queue is empty. */
    public long peekOrDefault(long defaultValue) {
        return queue.peekOrDefaultBits(defaultValue);
    }

    /** Removes up to {@code limit} values, hands each to the consumer and returns how many. */
    public int drain(LongConsumer consumer, int limit) {
        return queue.drainBits(consumer, limit);
    }

    /** The number of values the queue can hold. */
    public int capacity() {
        return queue.capacity();
    }

    /** The number of values; an estimate while other threads use the queue. */
    public int size() {
        return queue.size();
    }
}

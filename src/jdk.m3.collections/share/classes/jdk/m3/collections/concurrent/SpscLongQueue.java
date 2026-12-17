/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.Objects;
import java.util.function.LongConsumer;
import jdk.internal.m3.collections.concurrent.PackedLongSpscQueue;

/**
 * Bounded first-in-first-out queue of {@code long} values for one producer thread and one consumer
 * thread, stored in the single {@code long[]} of {@link PackedLongSpscQueue}.
 *
 * <p>{@code offer} belongs to the producer thread; {@code pollOrDefault}, {@code peekOrDefault} and
 * {@code drain} belong to the consumer thread. {@code size} may be called from any thread and is
 * exact only while the queue is at rest. An empty queue answers with the caller's default value,
 * so every {@code long} can be stored.
 *
 * <p>Provider comparison: JCTools {@code SpscArrayQueue} (Apache-2.0), for primitive values.
 */
public final class SpscLongQueue {
    private final PackedLongSpscQueue queue;

    /** Creates an empty queue that holds up to 1024 values. */
    public SpscLongQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /**
     * Creates an empty queue.
     *
     * @param capacity the smallest acceptable capacity, rounded up to a power of two
     */
    public SpscLongQueue(int capacity) {
        queue = new PackedLongSpscQueue(ReferenceRing.slotCount(capacity));
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "SpscLongQueue|SPSC_LONG_QUEUE|LONG|NONE|long[] values";
    }

    /** Adds a value; returns false when the queue is full. */
    public boolean offer(long value) {
        return queue.offer(value);
    }

    /** Removes the oldest value; returns the default when the queue is empty. */
    public long pollOrDefault(long defaultValue) {
        return queue.isEmpty() ? defaultValue : queue.poll();
    }

    /** Returns the oldest value without removing it; the default when the queue is empty. */
    public long peekOrDefault(long defaultValue) {
        return queue.isEmpty() ? defaultValue : queue.peek();
    }

    /** Removes up to {@code limit} values, hands each to the consumer and returns how many. */
    public int drain(LongConsumer consumer, int limit) {
        Objects.requireNonNull(consumer);
        ReferenceRing.requireLimit(limit);
        int drained = 0;
        for (; drained < limit && !queue.isEmpty(); drained++) {
            consumer.accept(queue.poll());
        }
        return drained;
    }

    /** The number of values the queue can hold. */
    public int capacity() {
        return queue.capacity();
    }

    /** The number of values; an estimate while the other thread uses the queue. */
    public int size() {
        return queue.size();
    }
}

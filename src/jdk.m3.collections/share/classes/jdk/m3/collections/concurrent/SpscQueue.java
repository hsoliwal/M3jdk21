/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Bounded first-in-first-out queue for one producer thread and one consumer thread.
 *
 * <p>The elements live in one reference array; nothing is allocated per element and no thread
 * ever waits for a lock. {@code offer} and {@code fill} belong to the producer thread;
 * {@code poll}, {@code peek} and {@code drain} belong to the consumer thread. {@code size} may be
 * called from any thread and is exact only while the queue is at rest. Null elements are refused.
 *
 * <p>Provider comparison: JCTools {@code SpscArrayQueue} (Apache-2.0) has the same operations.
 */
public final class SpscQueue<E> {
    private final ReferenceRing<E> ring;

    /** Creates an empty queue that holds up to 1024 elements. */
    public SpscQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /**
     * Creates an empty queue.
     *
     * @param capacity the smallest acceptable capacity, rounded up to a power of two
     */
    public SpscQueue(int capacity) {
        ring = new ReferenceRing<>(capacity);
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "SpscQueue|SPSC_QUEUE|OBJECT|NONE|Object[] slots";
    }

    /** Adds an element; returns false when the queue is full. */
    public boolean offer(E element) {
        return ring.offerAlone(element);
    }

    /** The same as {@link #offer}: a lone producer always knows whether the queue is full. */
    public boolean relaxedOffer(E element) {
        return ring.offerAlone(element);
    }

    /** Removes the oldest element; returns null when the queue is empty. */
    public E poll() {
        return ring.poll();
    }

    /** Like {@link #poll}, but may also return null while the producer is adding an element. */
    public E relaxedPoll() {
        return ring.relaxedPoll();
    }

    /** Returns the oldest element without removing it; null when the queue is empty. */
    public E peek() {
        return ring.peek();
    }

    /**
     * Adds up to {@code limit} supplied elements and returns how many were added. The supplier is
     * not called once the queue is full.
     */
    public int fill(Supplier<E> supplier, int limit) {
        return ring.fill(supplier, limit);
    }

    /** Removes up to {@code limit} elements, hands each to the consumer and returns how many. */
    public int drain(Consumer<? super E> consumer, int limit) {
        return ring.drain(consumer, limit);
    }

    /** The number of elements the queue can hold. */
    public int capacity() {
        return ring.capacity();
    }

    /** The number of elements; an estimate while other threads use the queue. */
    public int size() {
        return ring.size();
    }
}

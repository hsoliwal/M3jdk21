/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.function.Consumer;

/**
 * Bounded first-in-first-out queue for any number of producer threads and one consumer thread.
 *
 * <p>The elements live in one reference array; nothing is allocated per element and no lock is
 * taken. {@code poll}, {@code peek} and {@code drain} belong to the consumer thread. A producer
 * first claims a slot and then writes it, so {@code poll} and {@code peek} may wait briefly for a
 * producer between these two steps; {@code relaxedPoll} never waits. {@code size} and
 * {@code isEmpty} are exact only while the queue is at rest. Null elements are refused.
 *
 * <p>Provider comparison: JCTools {@code MpscArrayQueue} (Apache-2.0) has the same operations.
 */
public final class MpscQueue<E> {
    private final ReferenceRing<E> ring;

    /** Creates an empty queue that holds up to 1024 elements. */
    public MpscQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /**
     * Creates an empty queue.
     *
     * @param capacity the smallest acceptable capacity, rounded up to a power of two
     */
    public MpscQueue(int capacity) {
        ring = new ReferenceRing<>(capacity);
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "MpscQueue|MPSC_QUEUE|OBJECT|NONE|Object[] slots";
    }

    /** Adds an element; returns false when the queue is full. */
    public boolean offer(E element) {
        return ring.offerShared(element);
    }

    /** The same as {@link #offer}: the full check is already exact and cheap. */
    public boolean relaxedOffer(E element) {
        return ring.offerShared(element);
    }

    /** Removes the oldest element; returns null when the queue is empty. */
    public E poll() {
        return ring.poll();
    }

    /** Like {@link #poll}, but also returns null while the oldest element is being written. */
    public E relaxedPoll() {
        return ring.relaxedPoll();
    }

    /** Returns the oldest element without removing it; null when the queue is empty. */
    public E peek() {
        return ring.peek();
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

    /** Tells whether the queue has no element; an estimate while other threads use it. */
    public boolean isEmpty() {
        return ring.size() == 0;
    }
}

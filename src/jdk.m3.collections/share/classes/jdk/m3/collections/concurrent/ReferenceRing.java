/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Bounded ring of references with one consumer, shared by {@link SpscQueue} and {@link MpscQueue}.
 *
 * <p>A slot is free exactly when it holds {@code null}, so the ring needs no second lane. The
 * consumer empties a slot before it advances {@code head}; a producer that sees the new head
 * therefore also sees the free slot.
 */
final class ReferenceRing<E> {
    static final int DEFAULT_CAPACITY = 1024;
    private static final int MAX_CAPACITY = 1 << 30;
    private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Object[].class);
    private static final VarHandle HEAD;
    private static final VarHandle TAIL;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            HEAD = lookup.findVarHandle(ReferenceRing.class, "head", long.class);
            TAIL = lookup.findVarHandle(ReferenceRing.class, "tail", long.class);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private final Object[] slots;
    private final int mask;
    /** Next position to read; only the consumer writes it. */
    private volatile long head;
    /** Next position to claim. */
    private volatile long tail;

    ReferenceRing(int requestedCapacity) {
        slots = new Object[slotCount(requestedCapacity)];
        mask = slots.length - 1;
    }

    /** The smallest power of two that holds the requested capacity, at least 2. */
    static int slotCount(int requestedCapacity) {
        if (requestedCapacity < 1 || requestedCapacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("capacity out of range: " + requestedCapacity);
        }
        return Math.max(2, Integer.highestOneBit(requestedCapacity * 2 - 1));
    }

    static void requireLimit(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("negative limit: " + limit);
        }
    }

    /** Adds an element when only one thread produces; refuses exactly when the ring is full. */
    boolean offerAlone(E element) {
        Objects.requireNonNull(element);
        if (!hasRoom()) {
            return false;
        }
        long position = (long) TAIL.getOpaque(this);
        SLOT.setRelease(slots, (int) position & mask, element);
        TAIL.setRelease(this, position + 1);
        return true;
    }

    /** For a lone producer: tells whether its next slot is free. */
    private boolean hasRoom() {
        return SLOT.getAcquire(slots, (int) (long) TAIL.getOpaque(this) & mask) == null;
    }

    /** Adds an element while other threads may produce; refuses exactly when the ring is full. */
    boolean offerShared(E element) {
        Objects.requireNonNull(element);
        for (;;) {
            long position = (long) TAIL.getAcquire(this);
            if (position - (long) HEAD.getAcquire(this) >= slots.length) {
                return false;
            }
            if (TAIL.compareAndSet(this, position, position + 1)) {
                SLOT.setRelease(slots, (int) position & mask, element);
                return true;
            }
            Thread.onSpinWait();
        }
    }

    /** Adds supplied elements for a lone producer; never calls the supplier for a full ring. */
    int fill(Supplier<? extends E> supplier, int limit) {
        Objects.requireNonNull(supplier);
        requireLimit(limit);
        int filled = 0;
        while (filled < limit && hasRoom() && offerAlone(supplier.get())) {
            filled++;
        }
        return filled;
    }

    /** The oldest element, or null when the ring is empty; waits for a producer mid-write. */
    E peek() {
        long position = (long) HEAD.getOpaque(this);
        E element = at(position);
        while (element == null && position < (long) TAIL.getAcquire(this)) {
            Thread.onSpinWait();
            element = at(position);
        }
        return element;
    }

    E poll() {
        return take(peek());
    }

    /** Like {@link #poll()}, but null as well when the oldest element is still being written. */
    E relaxedPoll() {
        return take(at((long) HEAD.getOpaque(this)));
    }

    int drain(Consumer<? super E> consumer, int limit) {
        Objects.requireNonNull(consumer);
        requireLimit(limit);
        int drained = 0;
        for (E element; drained < limit && (element = poll()) != null; drained++) {
            consumer.accept(element);
        }
        return drained;
    }

    int capacity() {
        return slots.length;
    }

    int size() {
        long observedHead = (long) HEAD.getAcquire(this);
        long observedTail = (long) TAIL.getAcquire(this);
        return (int) Math.max(0, Math.min(slots.length, observedTail - observedHead));
    }

    @SuppressWarnings("unchecked")
    private E at(long position) {
        return (E) SLOT.getAcquire(slots, (int) position & mask);
    }

    /** Frees the head slot that held the element; does nothing for null. */
    private E take(E element) {
        if (element != null) {
            long position = (long) HEAD.getOpaque(this);
            SLOT.setRelease(slots, (int) position & mask, (Object) null);
            HEAD.setRelease(this, position + 1);
        }
        return element;
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Bounded first-in-first-out queue for any number of producer and consumer threads.
 *
 * <p>The elements live in one reference array beside a lane of sequence numbers that tells, per
 * slot, whose turn it is; this is the layout {@link jdk.m3.collections.PrimitiveMpmcRingBuffer}
 * uses for primitive values. Nothing is allocated per element and no lock is taken. A thread
 * first claims a slot and then reads or writes it, so the plain operations may wait briefly for a
 * thread between these two steps; the {@code relaxed} operations never wait. {@code size} is exact
 * only while the queue is at rest. Null elements are refused.
 *
 * <p>Provider comparison: JCTools {@code MpmcArrayQueue} (Apache-2.0) has the same operations.
 */
public final class MpmcQueue<E> {
    private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(Object[].class);
    private static final VarHandle SEQUENCE = MethodHandles.arrayElementVarHandle(long[].class);
    private static final VarHandle HEAD;
    private static final VarHandle TAIL;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            HEAD = lookup.findVarHandle(MpmcQueue.class, "head", long.class);
            TAIL = lookup.findVarHandle(MpmcQueue.class, "tail", long.class);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private final Object[] slots;
    /** Per slot: the position that may write it, or that position + 1 once it is written. */
    private final long[] sequences;
    private final int mask;
    /** Next position to read. */
    private volatile long head;
    /** Next position to write. */
    private volatile long tail;

    /** Creates an empty queue that holds up to 1024 elements. */
    public MpmcQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /**
     * Creates an empty queue.
     *
     * @param capacity the smallest acceptable capacity, rounded up to a power of two
     */
    public MpmcQueue(int capacity) {
        slots = new Object[ReferenceRing.slotCount(capacity)];
        sequences = new long[slots.length];
        mask = slots.length - 1;
        Arrays.setAll(sequences, slot -> slot);
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "MpmcQueue|MPMC_QUEUE|OBJECT|NONE|Object[] slots;long[] sequences";
    }

    /** Adds an element; returns false when the queue is full. */
    public boolean offer(E element) {
        return put(element, true);
    }

    /** Like {@link #offer}, but also returns false while a consumer still empties the slot. */
    public boolean relaxedOffer(E element) {
        return put(element, false);
    }

    private boolean put(E element, boolean exact) {
        Objects.requireNonNull(element);
        for (;;) {
            long position = (long) TAIL.getAcquire(this);
            long turn = turn(position) - position;
            if (turn == 0 && TAIL.compareAndSet(this, position, position + 1)) {
                publish(position, element, position + 1);
                return true;
            }
            if (turn < 0 && !(exact && position - (long) HEAD.getAcquire(this) < slots.length)) {
                return false;
            }
            Thread.onSpinWait();
        }
    }

    /** Removes the oldest element; returns null when the queue is empty. */
    public E poll() {
        return remove(true);
    }

    /** Like {@link #poll}, but also returns null while a producer still writes the slot. */
    public E relaxedPoll() {
        return remove(false);
    }

    private E remove(boolean exact) {
        for (;;) {
            long position = (long) HEAD.getAcquire(this);
            long turn = turn(position) - (position + 1);
            if (turn == 0 && HEAD.compareAndSet(this, position, position + 1)) {
                E element = at(position);
                publish(position, null, position + slots.length);
                return element;
            }
            if (turn < 0 && !(exact && position < (long) TAIL.getAcquire(this))) {
                return null;
            }
            Thread.onSpinWait();
        }
    }

    /** Returns the oldest element without removing it; null when the queue is empty. */
    public E peek() {
        for (;;) {
            long position = (long) HEAD.getAcquire(this);
            if (turn(position) == position + 1) {
                E element = at(position);
                if ((long) HEAD.getAcquire(this) == position) {
                    return element;
                }
            } else if (position >= (long) TAIL.getAcquire(this)) {
                return null;
            }
            Thread.onSpinWait();
        }
    }

    /** Removes up to {@code limit} elements, hands each to the consumer and returns how many. */
    public int drain(Consumer<? super E> consumer, int limit) {
        Objects.requireNonNull(consumer);
        ReferenceRing.requireLimit(limit);
        int drained = 0;
        for (E element; drained < limit && (element = poll()) != null; drained++) {
            consumer.accept(element);
        }
        return drained;
    }

    /** The number of elements the queue can hold. */
    public int capacity() {
        return slots.length;
    }

    /** The number of elements; an estimate while other threads use the queue. */
    public int size() {
        long observedHead = (long) HEAD.getAcquire(this);
        long observedTail = (long) TAIL.getAcquire(this);
        return (int) Math.max(0, Math.min(slots.length, observedTail - observedHead));
    }

    private long turn(long position) {
        return (long) SEQUENCE.getAcquire(sequences, (int) position & mask);
    }

    @SuppressWarnings("unchecked")
    private E at(long position) {
        return (E) SLOT.getAcquire(slots, (int) position & mask);
    }

    /** Writes a claimed slot, then hands it to the thread that waits for the given turn. */
    private void publish(long position, Object element, long nextTurn) {
        int slot = (int) position & mask;
        SLOT.setRelease(slots, slot, element);
        SEQUENCE.setRelease(sequences, slot, nextTurn);
    }
}

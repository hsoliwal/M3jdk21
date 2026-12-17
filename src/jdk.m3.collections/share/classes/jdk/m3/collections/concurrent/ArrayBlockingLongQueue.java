/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import jdk.m3.collections.LongArrayDeque;

/**
 * Blocking first-in-first-out queue of {@code long} values with a fixed capacity: the primitive
 * counterpart of {@link java.util.concurrent.ArrayBlockingQueue}.
 *
 * <p>The values live in the array of one {@link LongArrayDeque}, guarded by one lock with a
 * condition for "not empty" and one for "not full". {@code put} waits for room and {@code take}
 * waits for a value; an interrupted wait leaves the queue unchanged. An empty queue answers the
 * {@code OrDefault} methods with the caller's default value, so every {@code long} can be stored.
 */
public final class ArrayBlockingLongQueue {
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private final Condition notFull = lock.newCondition();
    private final LongArrayDeque values;
    private final int capacity;

    /** Creates an empty queue that holds up to 1024 values. */
    public ArrayBlockingLongQueue() {
        this(ReferenceRing.DEFAULT_CAPACITY);
    }

    /** Creates an empty queue that holds up to the given number of values, not rounded. */
    public ArrayBlockingLongQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive: " + capacity);
        }
        this.capacity = capacity;
        values = new LongArrayDeque();
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "ArrayBlockingLongQueue|ARRAY_BLOCKING_LONG_QUEUE|LONG|NONE|long[] elements";
    }

    /** Adds a value and waits while the queue is full. */
    public void put(long value) throws InterruptedException {
        lock.lockInterruptibly();
        try {
            while (values.size() == capacity) {
                notFull.await();
            }
            append(value);
        } finally {
            lock.unlock();
        }
    }

    /** Adds a value; returns false when the queue is full. */
    public boolean offer(long value) {
        lock.lock();
        try {
            return values.size() < capacity && append(value);
        } finally {
            lock.unlock();
        }
    }

    /** Adds a value and waits at most the given time for room; returns whether it was added. */
    public boolean offer(long value, long timeout, TimeUnit unit) throws InterruptedException {
        long nanos = unit.toNanos(timeout);
        lock.lockInterruptibly();
        try {
            while (values.size() == capacity) {
                if (nanos <= 0) {
                    return false;
                }
                nanos = notFull.awaitNanos(nanos);
            }
            return append(value);
        } finally {
            lock.unlock();
        }
    }

    /** Removes the oldest value and waits while the queue is empty. */
    public long take() throws InterruptedException {
        lock.lockInterruptibly();
        try {
            while (values.isEmpty()) {
                notEmpty.await();
            }
            return removeOldest();
        } finally {
            lock.unlock();
        }
    }

    /** Removes the oldest value; returns the default when the queue is empty. */
    public long pollOrDefault(long defaultValue) {
        lock.lock();
        try {
            return values.isEmpty() ? defaultValue : removeOldest();
        } finally {
            lock.unlock();
        }
    }

    /** Returns the oldest value without removing it; the default when the queue is empty. */
    public long peekOrDefault(long defaultValue) {
        lock.lock();
        try {
            return values.isEmpty() ? defaultValue : values.getFirst();
        } finally {
            lock.unlock();
        }
    }

    /** The number of values that can still be added without waiting. */
    public int remainingCapacity() {
        return capacity - size();
    }

    /** The number of values. */
    public int size() {
        lock.lock();
        try {
            return values.size();
        } finally {
            lock.unlock();
        }
    }

    /** Removes every value. */
    public void clear() {
        lock.lock();
        try {
            values.clear();
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private boolean append(long value) {
        values.addLast(value);
        notEmpty.signal();
        return true;
    }

    private long removeOldest() {
        long value = values.removeFirstLong();
        notFull.signal();
        return value;
    }
}

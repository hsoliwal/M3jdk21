/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import jdk.m3.collections.LongPriorityQueue;

/**
 * Blocking queue of {@code long} values that hands out the smallest value first: the primitive
 * counterpart of {@link java.util.concurrent.PriorityBlockingQueue} in natural order.
 *
 * <p>The values live in the array heap of one {@link LongPriorityQueue}, guarded by one lock. The
 * queue grows as needed, so adding never waits; {@code take} and the timed {@code poll} wait for a
 * value. An empty queue answers the other methods with the caller's default value, so every
 * {@code long} can be stored.
 */
public final class PriorityBlockingLongQueue {
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private final LongPriorityQueue heap = LongPriorityQueue.of();

    /** Creates an empty queue. */
    public PriorityBlockingLongQueue() {
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "PriorityBlockingLongQueue|PRIORITY_BLOCKING_LONG_QUEUE|LONG|NONE|long[] heap";
    }

    /** Adds a value. */
    public void put(long value) {
        offer(value);
    }

    /** Adds a value; always returns true. */
    public boolean offer(long value) {
        lock.lock();
        try {
            heap.offer(value);
            notEmpty.signal();
            return true;
        } finally {
            lock.unlock();
        }
    }

    /** Removes the smallest value and waits while the queue is empty. */
    public long take() throws InterruptedException {
        lock.lockInterruptibly();
        try {
            while (heap.isEmpty()) {
                notEmpty.await();
            }
            return heap.poll();
        } finally {
            lock.unlock();
        }
    }

    /** Removes the smallest value; returns the default when the queue is empty. */
    public long pollOrDefault(long defaultValue) {
        lock.lock();
        try {
            return heap.isEmpty() ? defaultValue : heap.poll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Removes the smallest value and waits at most the given time for one; returns the default
     * when the queue stayed empty.
     */
    public long poll(long timeout, TimeUnit unit, long defaultValue) throws InterruptedException {
        long nanos = unit.toNanos(timeout);
        lock.lockInterruptibly();
        try {
            while (heap.isEmpty()) {
                if (nanos <= 0) {
                    return defaultValue;
                }
                nanos = notEmpty.awaitNanos(nanos);
            }
            return heap.poll();
        } finally {
            lock.unlock();
        }
    }

    /** Returns the smallest value without removing it; the default when the queue is empty. */
    public long peekOrDefault(long defaultValue) {
        lock.lock();
        try {
            return heap.isEmpty() ? defaultValue : heap.peek();
        } finally {
            lock.unlock();
        }
    }

    /** The number of values. */
    public int size() {
        lock.lock();
        try {
            return heap.size();
        } finally {
            lock.unlock();
        }
    }

    /** Removes every value. */
    public void clear() {
        lock.lock();
        try {
            heap.clear();
        } finally {
            lock.unlock();
        }
    }
}

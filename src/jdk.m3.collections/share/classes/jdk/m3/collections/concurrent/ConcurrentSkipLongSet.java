/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.LongConsumer;
import jdk.m3.collections.LongTreeSet;

/**
 * Thread-safe ascending set of {@code long} values: the primitive counterpart of
 * {@link java.util.concurrent.ConcurrentSkipListSet}.
 *
 * <p>Unlike its boxed counterpart it links no nodes: the values live in the sorted array pages of
 * one {@link LongTreeSet}. Readers share its lock and writers take it alone, so every operation is
 * atomic and {@link #size()} is exact. {@link #forEach} walks a copy and holds no lock while the
 * action runs. A method that finds no value throws {@link NoSuchElementException}.
 */
public final class ConcurrentSkipLongSet {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final LongTreeSet values = new LongTreeSet();

    /** Creates an empty set. */
    public ConcurrentSkipLongSet() {
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "ConcurrentSkipLongSet|SKIP_LONG_SET|LONG|NONE|long[] values;long[] pageMaxima";
    }

    /** Adds a value; returns whether it was absent. */
    public boolean add(long value) {
        lock.writeLock().lock();
        try {
            return values.add(value);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Removes a value; returns whether it was present. */
    public boolean remove(long value) {
        lock.writeLock().lock();
        try {
            return values.remove(value);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Tells whether a value is present. */
    public boolean contains(long value) {
        lock.readLock().lock();
        try {
            return values.contains(value);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The smallest value. */
    public long first() {
        lock.readLock().lock();
        try {
            return values.first();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The largest value. */
    public long last() {
        lock.readLock().lock();
        try {
            return values.last();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The smallest value that is at least the given one. */
    public long ceiling(long value) {
        lock.readLock().lock();
        try {
            return found(value, values.ceiling(value, value));
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The largest value that is at most the given one. */
    public long floor(long value) {
        lock.readLock().lock();
        try {
            return found(value, values.floor(value, value));
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Tells a match from the fallback: both equal the argument, only the match is present. */
    private long found(long argument, long result) {
        if (result == argument && !values.contains(argument)) {
            throw new NoSuchElementException();
        }
        return result;
    }

    /** Removes and returns the smallest value. */
    public long pollFirst() {
        lock.writeLock().lock();
        try {
            long first = values.first();
            values.remove(first);
            return first;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Hands a copy of the values to the action in ascending order. */
    public void forEach(LongConsumer action) {
        Objects.requireNonNull(action);
        for (long value : snapshot()) {
            action.accept(value);
        }
    }

    private long[] snapshot() {
        lock.readLock().lock();
        try {
            return values.toArray();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The number of values. */
    public int size() {
        lock.readLock().lock();
        try {
            return values.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Removes every value. */
    public void clear() {
        lock.writeLock().lock();
        try {
            values.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }
}

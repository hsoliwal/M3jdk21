/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import jdk.m3.collections.LongLongConsumer;
import jdk.m3.collections.LongLongTreeMap;

/**
 * Thread-safe map from {@code long} keys in ascending order to {@code long} values: the primitive
 * counterpart of {@link java.util.concurrent.ConcurrentSkipListMap}.
 *
 * <p>Unlike its boxed counterpart it links no nodes: the keys and values live in the two sorted
 * arrays of one {@link LongLongTreeMap}. Readers share its lock and writers take it alone, so every
 * operation is atomic and {@link #size()} is exact. A lookup is a binary search; adding or removing
 * a key in the middle moves the entries behind it. {@link #forEach} walks a copy and holds no lock
 * while the action runs.
 *
 * <p>{@code put}, {@code putIfAbsent} and {@code remove} return the previous value, or 0 for an
 * absent key as {@link jdk.m3.collections.LongIntHashMap} does. A key method that finds no key
 * throws {@link NoSuchElementException}.
 */
public final class ConcurrentSkipLongLongMap {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final LongLongTreeMap entries = new LongLongTreeMap();

    /** Creates an empty map. */
    public ConcurrentSkipLongLongMap() {
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "ConcurrentSkipLongLongMap|SKIP_LONG_MAP|LONG|NONE|long[] keys;long[] values";
    }

    /** The value of a key; the default when the key is absent. */
    public long getOrDefault(long key, long defaultValue) {
        lock.readLock().lock();
        try {
            return entries.getOrDefault(key, defaultValue);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Stores a value; returns the previous one, or 0 when the key was absent. */
    public long put(long key, long value) {
        lock.writeLock().lock();
        try {
            long previous = entries.getOrDefault(key, 0);
            entries.put(key, value);
            return previous;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Stores a value only if the key is absent; returns the present value, or 0 if it stored. */
    public long putIfAbsent(long key, long value) {
        lock.writeLock().lock();
        try {
            int index = entries.indexOfKey(key);
            if (index >= 0) {
                return entries.valueAt(index);
            }
            entries.put(key, value);
            return 0;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Removes a key; returns its value, or 0 when it was absent. */
    public long remove(long key) {
        lock.writeLock().lock();
        try {
            long previous = entries.getOrDefault(key, 0);
            entries.remove(key);
            return previous;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Tells whether a key is present. */
    public boolean containsKey(long key) {
        lock.readLock().lock();
        try {
            return entries.containsKey(key);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The smallest key. */
    public long firstKey() {
        lock.readLock().lock();
        try {
            return keyAt(0);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The largest key. */
    public long lastKey() {
        lock.readLock().lock();
        try {
            return keyAt(entries.size() - 1);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The smallest key that is at least the given one. */
    public long ceilingKey(long key) {
        lock.readLock().lock();
        try {
            int index = entries.indexOfKey(key);
            return keyAt(index >= 0 ? index : -index - 1);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The largest key that is at most the given one. */
    public long floorKey(long key) {
        lock.readLock().lock();
        try {
            int index = entries.indexOfKey(key);
            return keyAt(index >= 0 ? index : -index - 2);
        } finally {
            lock.readLock().unlock();
        }
    }

    private long keyAt(int index) {
        if (index < 0 || index >= entries.size()) {
            throw new NoSuchElementException();
        }
        return entries.keyAt(index);
    }

    /** Hands a copy of the entries to the action in ascending key order. */
    public void forEach(LongLongConsumer action) {
        Objects.requireNonNull(action);
        long[] keys;
        long[] values;
        lock.readLock().lock();
        try {
            keys = entries.keysToArray();
            values = entries.valuesToArray();
        } finally {
            lock.readLock().unlock();
        }
        for (int index = 0; index < keys.length; index++) {
            action.accept(keys[index], values[index]);
        }
    }

    /** The number of keys. */
    public int size() {
        lock.readLock().lock();
        try {
            return entries.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Removes every entry. */
    public void clear() {
        lock.writeLock().lock();
        try {
            entries.clear();
        } finally {
            lock.writeLock().unlock();
        }
    }
}

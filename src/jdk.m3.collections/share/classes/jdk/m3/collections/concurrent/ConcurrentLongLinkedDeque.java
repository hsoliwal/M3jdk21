/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.collections.concurrent;

import jdk.m3.collections.LongArrayDeque;

/**
 * Thread-safe double-ended queue of {@code long} values: the primitive counterpart of
 * {@link java.util.concurrent.ConcurrentLinkedDeque}.
 *
 * <p>Unlike its boxed counterpart it links no nodes: the values live in the array of one
 * {@link LongArrayDeque}, and every operation is one short step under that deque's monitor, so each
 * is atomic and {@link #size()} is exact. Both ends are constant time; {@link #remove} searches
 * from the first value on. An empty deque answers with the caller's default value, so every
 * {@code long} can be stored.
 */
public final class ConcurrentLongLinkedDeque {
    private final LongArrayDeque values = new LongArrayDeque();

    /** Creates an empty deque. */
    public ConcurrentLongLinkedDeque() {
    }

    /** Reports the storage lanes for ledgers. */
    public static String scaffoldDescriptor() {
        return "ConcurrentLongLinkedDeque|CONCURRENT_LONG_DEQUE|LONG|NONE|long[] elements";
    }

    /** Adds a value before the first one. */
    public void addFirst(long value) {
        synchronized (values) {
            values.addFirst(value);
        }
    }

    /** Adds a value after the last one. */
    public void addLast(long value) {
        synchronized (values) {
            values.addLast(value);
        }
    }

    /** Adds a value after the last one; always returns true. */
    public boolean offer(long value) {
        addLast(value);
        return true;
    }

    /** Removes the first value; returns the default when the deque is empty. */
    public long pollFirstOrDefault(long defaultValue) {
        synchronized (values) {
            return values.isEmpty() ? defaultValue : values.removeFirstLong();
        }
    }

    /** Removes the last value; returns the default when the deque is empty. */
    public long pollLastOrDefault(long defaultValue) {
        synchronized (values) {
            return values.isEmpty() ? defaultValue : values.removeLastLong();
        }
    }

    /** Returns the first value without removing it; the default when the deque is empty. */
    public long peekFirstOrDefault(long defaultValue) {
        synchronized (values) {
            return values.isEmpty() ? defaultValue : values.getFirst();
        }
    }

    /** Removes the first occurrence of a value; returns whether there was one. */
    public boolean remove(long value) {
        synchronized (values) {
            return values.removeFirstOccurrence(value);
        }
    }

    /** Tells whether the deque has no value. */
    public boolean isEmpty() {
        return size() == 0;
    }

    /** The number of values. */
    public int size() {
        synchronized (values) {
            return values.size();
        }
    }

    /** Removes every value. */
    public void clear() {
        synchronized (values) {
            values.clear();
        }
    }
}

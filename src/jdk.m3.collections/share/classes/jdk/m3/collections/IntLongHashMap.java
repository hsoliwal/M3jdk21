/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 * Modified 2026-11-12: reuse the matched slot for conditional removal, preserving back-shift policy.
 */
package jdk.m3.collections;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Primitive int-to-long linear-probing map with parallel key/value lanes and no entry objects.
 *
 * <p>Adapted from the first-party Synexia donor {@code jdk.internal.m3.primitives.IntLongHashMap}:
 * zero marks an empty key slot and a present zero key is tracked separately with its own value,
 * so every {@code int} is a legal key; removal back-shifts the probe run instead of leaving
 * tombstones. The API stays primitive and target-internal, shaped like {@link IntIntHashMap}
 * and {@link LongLongHashMap}; {@link java.util.HashMap} remains the public JDK contract
 * owner. {@link #payloadBytesFor(int)} publishes the sizing rule so an owner choosing between
 * this table and a dense lane (see {@code M3AdaptiveEnumLongMap}) compares the bytes the table
 * would actually retain.</p>
 */
public final class IntLongHashMap {
    private static final int MIN_CAPACITY = 8;
    private static final float LOAD_FACTOR = 0.65f;
    private static final int BYTES_PER_SLOT = Integer.BYTES + Long.BYTES;

    private int[] keys;
    private long[] values;
    private int mask;
    private int threshold;
    private int size;
    private boolean hasZero;
    private long zeroValue;
    private int modCount;

    public IntLongHashMap() {
        this(0);
    }

    public IntLongHashMap(int expectedSize) {
        if (expectedSize < 0) {
            throw new IllegalArgumentException("negative expectedSize");
        }
        int capacity = capacityFor(expectedSize);
        keys = new int[capacity];
        values = new long[capacity];
        mask = capacity - 1;
        threshold = thresholdFor(capacity);
    }

    /** Primitive payload a table created for {@code expectedSize} mappings retains before it grows. */
    public static long payloadBytesFor(int expectedSize) {
        if (expectedSize < 0) {
            throw new IllegalArgumentException("negative expectedSize");
        }
        return (long) capacityFor(expectedSize) * BYTES_PER_SLOT;
    }

    /** Puts a value and returns true only when a new key was inserted. */
    public boolean put(int key, long value) {
        if (key == 0) {
            boolean inserted = !hasZero;
            hasZero = true;
            zeroValue = value;
            if (inserted) {
                size++;
                modCount++;
                // The off-lane zero key consumes no probe slot.
            }
            return inserted;
        }
        int pos = mix(key) & mask;
        int current;
        while ((current = keys[pos]) != 0) {
            if (current == key) {
                values[pos] = value;
                return false;
            }
            pos = (pos + 1) & mask;
        }
        insertAbsent(pos, key, value);
        return true;
    }

    public long getOrDefault(int key, long defaultValue) {
        if (key == 0) {
            return hasZero ? zeroValue : defaultValue;
        }
        int pos = find(key);
        return pos < 0 ? defaultValue : values[pos];
    }

    public boolean containsKey(int key) {
        return key == 0 ? hasZero : find(key) >= 0;
    }

    public boolean containsValue(long value) {
        if (hasZero && zeroValue == value) {
            return true;
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != 0 && values[i] == value) {
                return true;
            }
        }
        return false;
    }

    /** Replaces only when the key maps to {@code expectedValue}. */
    public boolean replace(int key, long expectedValue, long newValue) {
        if (key == 0) {
            if (!hasZero || zeroValue != expectedValue) {
                return false;
            }
            zeroValue = newValue;
            return true;
        }
        int pos = find(key);
        if (pos < 0 || values[pos] != expectedValue) {
            return false;
        }
        values[pos] = newValue;
        return true;
    }

    /** Adds {@code delta} to the mapping (absent counts as zero) and returns the new value. */
    public long addTo(int key, long delta) {
        if (key == 0) {
            long next = (hasZero ? zeroValue : 0L) + delta;
            put(0, next);
            return next;
        }
        int pos = mix(key) & mask;
        int current;
        while ((current = keys[pos]) != 0) {
            if (current == key) return values[pos] += delta;
            pos = (pos + 1) & mask;
        }
        insertAbsent(pos, key, delta);
        return delta;
    }

    public boolean remove(int key) {
        if (key == 0) {
            if (!hasZero) {
                return false;
            }
            hasZero = false;
            zeroValue = 0L;
            size--;
            modCount++;
            return true;
        }
        int pos = find(key);
        if (pos < 0) {
            return false;
        }
        shiftKeys(pos);
        size--;
        modCount++;
        return true;
    }

    /** Removes only when the key maps to {@code expectedValue}. */
    public boolean remove(int key, long expectedValue) {
        if (key == 0) {
            return hasZero && zeroValue == expectedValue && remove(0);
        }
        int pos = find(key);
        if (pos < 0 || values[pos] != expectedValue) {
            return false;
        }
        // The successful match already owns the deletion coordinate.
        shiftKeys(pos);
        size--;
        modCount++;
        return true;
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int capacity() {
        return keys.length;
    }

    /** Retained primitive payload: key and value lanes. */
    public long payloadBytes() {
        return (long) keys.length * Integer.BYTES + (long) values.length * Long.BYTES;
    }

    public void clear() {
        if (size == 0) {
            return;
        }
        Arrays.fill(keys, 0);
        Arrays.fill(values, 0L);
        size = 0;
        hasZero = false;
        zeroValue = 0L;
        modCount++;
    }

    //FLLDCIM: MRL - primitive-method-gaps G3 trimToSize (donor IntLongHashMap.trimToSize, blob 3d7d6f89bf72)
    /**
     * Rebuilds the probe lane at the smallest capacity whose load threshold holds the live keys
     * (the off-lane zero key needs no slot); a no-op when that is the current capacity. A rebuild
     * re-inserts keys in slot order, so iteration follows the trimmed table, and it invalidates
     * live iterators. Allocation precedes publication: a failure leaves the map unchanged.
     */
    public void trimToSize() {
        int target = capacityFor(size - (hasZero ? 1 : 0));
        if (target < keys.length) {
            rebuildProbeLane(target);
            modCount++;
        }
    }

    /** Visits mappings: the zero key first (if present), then slot order. */
    public void forEach(IntLongConsumer consumer) {
        Objects.requireNonNull(consumer, "consumer");
        if (hasZero) {
            consumer.accept(0, zeroValue);
        }
        int remaining = size - (hasZero ? 1 : 0);
        for (int i = 0; remaining > 0 && i < keys.length; i++) {
            int key = keys[i];
            if (key != 0) {
                consumer.accept(key, values[i]);
                remaining--;
            }
        }
    }

    public IntIterator keyIterator() {
        int expectedModCount = modCount;
        return new IntIterator() {
            private int cursor = hasZero ? -1 : 0;
            private int emitted;

            @Override
            public boolean hasNext() {
                checkForComodification(expectedModCount);
                return emitted < size;
            }

            @Override
            public int nextInt() {
                checkForComodification(expectedModCount);
                if (cursor < 0) {
                    cursor = 0;
                    emitted++;
                    return 0;
                }
                while (cursor < keys.length && keys[cursor] == 0) {
                    cursor++;
                }
                if (cursor >= keys.length) {
                    throw new NoSuchElementException();
                }
                emitted++;
                return keys[cursor++];
            }
        };
    }

    public int[] keysToArray() {
        int[] result = new int[size];
        int cursor = 0;
        if (hasZero) {
            result[cursor++] = 0;
        }
        for (int key : keys) {
            if (key != 0) {
                result[cursor++] = key;
            }
        }
        return result;
    }

    /** Reuses the discovered empty slot and restores it if staged growth fails. */
    private void insertAbsent(int pos, int key, long value) {
        keys[pos] = key;
        values[pos] = value;
        size++;
        modCount++;
        if (size - (hasZero ? 1 : 0) > threshold) {
            try {
                rehash(keys.length << 1);
            } catch (OutOfMemoryError | IllegalStateException failure) {
                keys[pos] = 0;
                values[pos] = 0L;
                size--;
                modCount--;
                throw failure;
            }
        }
    }

    private int find(int key) {
        int pos = mix(key) & mask;
        int current;
        while ((current = keys[pos]) != 0) {
            if (current == key) {
                return pos;
            }
            pos = (pos + 1) & mask;
        }
        return -1;
    }

    private void shiftKeys(int pos) {
        for (;;) {
            int last = pos;
            pos = (pos + 1) & mask;
            int current;
            while ((current = keys[pos]) != 0) {
                int slot = mix(current) & mask;
                if (last <= pos ? last >= slot || slot > pos : last >= slot && slot > pos) {
                    break;
                }
                pos = (pos + 1) & mask;
            }
            if (current == 0) {
                keys[last] = 0;
                values[last] = 0L;
                return;
            }
            keys[last] = current;
            values[last] = values[pos];
        }
    }

    private void rehash(int newCapacity) {
        if (keys.length >= (1 << 30)) {
            throw new IllegalStateException("maximum hash-table capacity reached");
        }
        int[] oldKeys = keys;
        long[] oldValues = values;
        int[] nextKeys = new int[newCapacity];
        long[] nextValues = new long[newCapacity];
        int nextMask = newCapacity - 1;
        for (int i = 0; i < oldKeys.length; i++) {
            int key = oldKeys[i];
            if (key != 0) {
                int pos = mix(key) & nextMask;
                while (nextKeys[pos] != 0) {
                    pos = (pos + 1) & nextMask;
                }
                nextKeys[pos] = key;
                nextValues[pos] = oldValues[i];
            }
        }
        keys = nextKeys;
        values = nextValues;
        mask = nextMask;
        threshold = thresholdFor(newCapacity);
    }

    //FLLDCIM: MRL - primitive-method-gaps G3: rehash(int) without its growth guard, for a smaller capacity
    /** Re-inserts the live probe keys in slot order into fresh lanes of {@code capacity} slots. */
    private void rebuildProbeLane(int capacity) {
        int[] nextKeys = new int[capacity];
        long[] nextValues = new long[capacity];
        int nextMask = capacity - 1;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != 0) {
                int pos = emptySlot(nextKeys, keys[i], nextMask);
                nextKeys[pos] = keys[i];
                nextValues[pos] = values[i];
            }
        }
        keys = nextKeys;
        values = nextValues;
        mask = nextMask;
        threshold = thresholdFor(capacity);
    }

    /** First empty slot of the probe run of {@code key} in a lane under construction. */
    private static int emptySlot(int[] lane, int key, int laneMask) {
        int pos = mix(key) & laneMask;
        while (lane[pos] != 0) {
            pos = (pos + 1) & laneMask;
        }
        return pos;
    }

    private static int capacityFor(int expectedSize) {
        long needed = Math.max(MIN_CAPACITY, (long) Math.ceil(expectedSize / (double) LOAD_FACTOR));
        if (needed > (1L << 30)) {
            throw new IllegalArgumentException("expectedSize too large");
        }
        int capacity = 1;
        if (capacity < needed) {
            capacity = (int) (Long.highestOneBit(needed - 1) << 1);
        }
        return capacity;
    }

    private static int thresholdFor(int capacity) {
        return Math.min(capacity - 1, Math.max(1, (int) (capacity * LOAD_FACTOR)));
    }

    private static int mix(int value) {
        int x = value;
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }

    private void checkForComodification(int expectedModCount) {
        if (modCount != expectedModCount) {
            throw new ConcurrentModificationException();
        }
    }
}

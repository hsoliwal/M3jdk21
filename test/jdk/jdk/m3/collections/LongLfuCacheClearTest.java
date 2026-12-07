/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Clear resets LFU eviction history even after the last mapping was removed
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.collections/jdk.m3.collections
 * @run main/othervm LongLfuCacheClearTest
 * @run main/othervm -Xint LongLfuCacheClearTest
 */
import java.util.Arrays;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Random;
import jdk.internal.m3.collections.LongLfuCache;

public final class LongLfuCacheClearTest {
    private static long checks;
    private static final long ABSENT = 0x73a24519beL;

    private static void require(boolean valid, String what) {
        checks++;
        if (!valid) throw new AssertionError(what);
    }

    private static void reject(Class<? extends RuntimeException> expected, Runnable action) {
        try {
            action.run();
            throw new AssertionError("expected " + expected.getName());
        } catch (RuntimeException failure) {
            require(expected.isInstance(failure), "wrong exception: " + failure);
        }
    }

    private static void resetHistory() {
        LongLfuCache cache = new LongLfuCache(1);
        long payload = cache.payloadBytes();
        cache.put(Long.MIN_VALUE, Long.MAX_VALUE);
        cache.put(0, -1);
        require(cache.evictionCount() == 1, "initial eviction count");
        require(cache.lastEvictedKey() == Long.MIN_VALUE, "initial victim key");
        require(cache.lastEvictedValue() == Long.MAX_VALUE, "initial victim value");
        require(cache.remove(0) && cache.isEmpty(), "last mapping removed");
        require(cache.evictionCount() == 1, "remove retains eviction history");
        var empty = cache.keyIterator();
        cache.clear();
        require(cache.evictionCount() == 0, "empty clear retained eviction count");
        reject(IllegalStateException.class, () -> cache.lastEvictedKey());
        reject(IllegalStateException.class, () -> cache.lastEvictedValue());
        require(!empty.hasNext(), "empty clear invalidated an empty iterator");
        reject(NoSuchElementException.class, () -> empty.nextLong());
        require(cache.payloadBytes() == payload, "clear changed primitive payload");
        cache.clear();
        require(cache.evictionCount() == 0, "repeated clear");
        cache.put(7, 77);
        cache.put(8, 88);
        require(cache.evictionCount() == 1, "new epoch eviction count");
        require(cache.lastEvictedKey() == 7 && cache.lastEvictedValue() == 77, "new victim");
        var live = cache.keyIterator();
        cache.clear();
        reject(ConcurrentModificationException.class, () -> live.hasNext());
        require(cache.isEmpty() && cache.evictionCount() == 0, "nonempty clear");
    }

    private static final class Entry {
        long value;
        int frequency = 1;
        long tick;
        Entry(long value, long tick) {
            this.value = value;
            this.tick = tick;
        }
    }

    private static final class Model {
        final int capacity;
        final Map<Long, Entry> entries = new HashMap<>();
        long tick;
        long evictions;
        long victimKey;
        long victimValue;
        Model(int capacity) { this.capacity = capacity; }
        long[] order() {
            return entries.entrySet().stream().sorted(Comparator
                    .comparingInt((Map.Entry<Long, Entry> e) -> e.getValue().frequency)
                    .thenComparingLong(e -> e.getValue().tick))
                    .mapToLong(Map.Entry::getKey).toArray();
        }
        boolean put(long key, long value) {
            Entry entry = entries.get(key);
            if (entry != null) {
                entry.value = value;
                entry.frequency++;
                entry.tick = ++tick;
                return false;
            }
            if (entries.size() == capacity) {
                victimKey = order()[0];
                victimValue = entries.remove(victimKey).value;
                evictions++;
            }
            entries.put(key, new Entry(value, ++tick));
            return true;
        }
        long get(long key) {
            Entry entry = entries.get(key);
            if (entry == null) return ABSENT;
            entry.frequency++;
            entry.tick = ++tick;
            return entry.value;
        }
        void clear() {
            entries.clear();
            evictions = 0;
        }
    }

    private static void compare(LongLfuCache actual, Model expected, long payload) {
        require(actual.size() == expected.entries.size(), "size");
        require(actual.isEmpty() == expected.entries.isEmpty(), "empty");
        require(actual.evictionCount() == expected.evictions, "eviction epoch count");
        if (expected.evictions == 0) {
            reject(IllegalStateException.class, () -> actual.lastEvictedKey());
            reject(IllegalStateException.class, () -> actual.lastEvictedValue());
        } else {
            require(actual.lastEvictedKey() == expected.victimKey, "victim key");
            require(actual.lastEvictedValue() == expected.victimValue, "victim value");
        }
        long[] order = expected.order();
        require(Arrays.equals(actual.keysByEviction(), order), "eviction order");
        require(actual.payloadBytes() == payload, "primitive payload");
        var iterator = actual.keyIterator();
        for (long key : order) {
            require(iterator.hasNext() && iterator.nextLong() == key, "iterator order");
            Entry entry = expected.entries.get(key);
            require(actual.containsKey(key), "membership");
            require(actual.peekOrDefault(key, ABSENT) == entry.value, "value");
            require(actual.frequencyOf(key) == entry.frequency, "frequency");
        }
        require(!iterator.hasNext(), "iterator exhausted");
        require(actual.minFrequency() == (order.length == 0 ? 0
                : expected.entries.get(order[0]).frequency), "minimum frequency");
    }

    private static void differential(int capacity) {
        LongLfuCache actual = new LongLfuCache(capacity);
        Model expected = new Model(capacity);
        long payload = actual.payloadBytes();
        Random random = new Random(0x4c4655434c454152L + capacity);
        for (int step = 0; step < 6000; step++) {
            long key = switch (step % 13) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> 0;
                default -> random.nextInt(capacity * 3 + 7) - capacity;
            };
            switch (random.nextInt(16)) {
                case 0, 1, 2, 3, 4, 5, 6, 7, 8 -> {
                    long value = random.nextLong();
                    require(actual.put(key, value) == expected.put(key, value), "put");
                }
                case 9, 10, 11 -> require(actual.getOrDefault(key, ABSENT)
                        == expected.get(key), "get");
                case 12 -> require(actual.remove(key)
                        == (expected.entries.remove(key) != null), "remove");
                case 13 -> {
                    for (long existing : expected.order()) {
                        require(actual.remove(existing), "drain");
                        expected.entries.remove(existing);
                    }
                    compare(actual, expected, payload);
                    actual.clear();
                    expected.clear();
                }
                case 14 -> { actual.clear(); expected.clear(); }
                default -> require(actual.containsKey(key)
                        == expected.entries.containsKey(key), "contains");
            }
            compare(actual, expected, payload);
        }
    }

    public static void main(String[] args) {
        resetHistory();
        for (int capacity : new int[] {1, 3, 16, 257}) differential(capacity);
        System.out.println("LONG_LFU_CLEAR_PASS checks=" + checks);
    }
}

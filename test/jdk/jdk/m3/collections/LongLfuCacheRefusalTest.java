/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Failed LFU table allocation must retain mappings and eviction metadata
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.collections/jdk.m3.collections
 * @run main/othervm -Xmx32m -XX:+UseSerialGC LongLfuCacheRefusalTest
 * @run main/othervm -Xint -Xmx32m -XX:+UseSerialGC LongLfuCacheRefusalTest
 */
import java.lang.ref.Reference;
import java.util.Arrays;
import jdk.internal.m3.collections.LongLfuCache;
import jdk.m3.collections.LongIterator;

public class LongLfuCacheRefusalTest {
    static final int CAPACITY = 8192;
    static final int TABLE = 16384;
    static final int THRESHOLD = 12288;

    // Choose distinct home slots to exercise occupied/tombstone thresholds deterministically.
    static long[] keys() {
        long[] keys = new long[THRESHOLD + 1];
        int remaining = keys.length;
        for (long k = 1; remaining > 0; k++) {
            long x = k;
            x ^= x >>> 33;
            x *= 0xff51afd7ed558ccdL;
            x ^= x >>> 33;
            x *= 0xc4ceb9fe1a85ec53L;
            x ^= x >>> 33;
            int slot = (int)x & (TABLE - 1);
            if (slot < keys.length && keys[slot] == 0) {
                keys[slot] = k;
                remaining--;
            }
        }
        return keys;
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static boolean refused(Runnable operation) {
        byte[][] ballast = new byte[1024][];
        try {
            for (int i = 0; i < ballast.length; i++) ballast[i] = new byte[65536];
            throw new AssertionError("heap pressure not reached");
        } catch (OutOfMemoryError expected) {
            // Retain pressure across operation, but do not allocate diagnostics here.
        }
        try {
            operation.run();
            return false;
        } catch (OutOfMemoryError expected) {
            return true;
        } finally {
            Reference.reachabilityFence(ballast);
        }
    }

    static void exercise(boolean removal) {
        long[] keys = keys();
        LongLfuCache cache = new LongLfuCache(CAPACITY);
        check(cache.tableCapacity() == TABLE, "fixture table capacity");
        for (int i = 0; i < THRESHOLD; i++) check(cache.put(keys[i], -keys[i]), "setup insert");
        int first = THRESHOLD - CAPACITY;
        if (removal) {
            for (int i = first; i < THRESHOLD / 2; i++) check(cache.remove(keys[i]), "setup remove");
            first = THRESHOLD / 2;
        }
        cache.getOrDefault(keys[THRESHOLD - 1], 0);
        long victim = keys[first], absent = keys[THRESHOLD];
        long[] order = cache.keysByEviction();
        int size = cache.size();
        long count = cache.evictionCount(), last = cache.lastEvictedKey(), value = cache.lastEvictedValue();
        LongIterator iterator = cache.keyIterator();
        Runnable operation = removal ? () -> cache.remove(victim) : () -> cache.put(absent, -absent);
        check(refused(operation), "actual operation did not refuse under heap pressure");
        System.out.printf("%s expected size=%d evictions=%d observed size=%d evictions=%d%n",
                removal ? "remove" : "put", size, count, cache.size(), cache.evictionCount());
        check(cache.size() == size, "refused operation changed size");
        check(cache.evictionCount() == count && cache.lastEvictedKey() == last
                && cache.lastEvictedValue() == value, "refused operation changed eviction metadata");
        check(Arrays.equals(order, cache.keysByEviction()), "refused operation changed order");
        check(!cache.containsKey(absent), "absent key appeared");
        for (long k : order) {
            check(cache.peekOrDefault(k, 0) == -k, "mapping lost");
            check(cache.frequencyOf(k) == (k == keys[THRESHOLD - 1] ? 2 : 1), "frequency changed");
        }
        int seen = 0;
        while (iterator.hasNext()) check(iterator.nextLong() == order[seen++], "iterator changed");
        check(seen == size, "iterator truncated");
        operation.run();
        check(!cache.containsKey(victim), "successful retry kept victim");
        check(cache.size() == (removal ? size - 1 : size), "successful retry size");
        if (!removal) {
            check(cache.evictionCount() == count + 1 && cache.lastEvictedKey() == victim,
                    "successful retry wrong victim");
            check(cache.peekOrDefault(absent, 0) == -absent, "successful retry mapping");
        }
        System.out.println((removal ? "remove" : "put") + " preserved state and retried");
    }

    public static void main(String[] args) {
        if (args.length == 0 || args[0].equals("put")) exercise(false);
        if (args.length == 0 || args[0].equals("remove")) exercise(true);
    }
}

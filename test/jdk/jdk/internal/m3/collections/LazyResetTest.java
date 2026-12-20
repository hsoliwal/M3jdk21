/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A lazy value that is reset while other threads read it is computed again and is
 *          never read as null; a null value is computed once
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @run main/othervm LazyResetTest
 */

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import jdk.internal.m3.collections.Lazy;

public class LazyResetTest {
    private static final int READERS = 3;
    private static final int RESETS = 300_000;

    private static volatile boolean stopped;

    public static void main(String[] args) throws Exception {
        valueIsComputedOnce();
        nullIsComputedOnce();
        resetNeverShowsNull();
    }

    private static void valueIsComputedOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        Lazy<Integer> lazy = lazy(calls::incrementAndGet);
        check(lazy.isInitialized(), false, "initialized before the first read");
        check(lazy.getIfPresent(), Optional.empty(), "present before the first read");
        check(lazy.get(), 1, "the first read");
        check(lazy.get(), 1, "the second read");
        check(lazy.getIfPresent(), Optional.of(1), "present after the first read");
        lazy.reset();
        check(lazy.isInitialized(), false, "initialized after a reset");
        check(lazy.get(), 2, "the first read after a reset");
    }

    private static void nullIsComputedOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        Lazy<Object> lazy = lazy(() -> {
            calls.incrementAndGet();
            return null;
        });
        for (int read = 0; read < 3; read++) {
            check(lazy.get() == null, true, "a null value");
        }
        check(calls.get(), 1, "calls for a null value");
        check(lazy.isInitialized(), true, "initialized with a null value");
    }

    private static void resetNeverShowsNull() throws Exception {
        Object value = new Object();
        Lazy<Object> lazy = lazy(() -> value);
        AtomicLong nulls = new AtomicLong();
        List<Thread> readers = new ArrayList<>();
        for (int thread = 0; thread < READERS; thread++) {
            readers.add(Thread.ofPlatform().start(() -> {
                while (!stopped) {
                    if (lazy.get() == null) {
                        nulls.incrementAndGet();
                    }
                }
            }));
        }
        for (int reset = 0; reset < RESETS; reset++) {
            lazy.get();
            lazy.reset();
        }
        stopped = true;
        for (Thread reader : readers) {
            reader.join();
        }
        check(nulls.get(), 0L, "null reads during " + RESETS + " resets");
    }

    @SuppressWarnings("unchecked")
    private static <T> Lazy<T> lazy(Supplier<T> supplier) throws Exception {
        Constructor<?> constructor = Lazy.class.getDeclaredConstructor(Supplier.class);
        constructor.setAccessible(true);
        return (Lazy<T>) constructor.newInstance(supplier);
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

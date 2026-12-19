/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A fixed window grants its permits once, also to two threads that meet at its start
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm RateLimiterWindowTest
 */

import java.time.Duration;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;

import jdk.internal.m3.paradigm.context.IRateLimiter;

public class RateLimiterWindowTest {
    private static final int WINDOW_MILLIS = 400;
    private static final int LIMITERS = 4_000;
    private static final int ROUNDS = 4;

    private static final AtomicInteger ARRIVALS = new AtomicInteger();

    public static void main(String[] args) throws Exception {
        oneThread();
        for (int round = 0; round < ROUNDS; round++) {
            twoThreadsAtTheStart();
        }
    }

    private static void oneThread() {
        IRateLimiter limiter = IRateLimiter.fixedWindow(3, Duration.ofHours(1));
        for (int left = 3; left > 0; left--) {
            check(limiter.availablePermits(), left, "permits left");
            check(limiter.tryAcquire(), true, "a permit with " + left + " left");
        }
        check(limiter.tryAcquire(), false, "a permit of a used window");
        check(limiter.availablePermits(), 0, "permits of a used window");
        check(limiter.metrics(),
                new IRateLimiter.Metrics(3, Duration.ofHours(1), 0, 3, 1), "metrics");
    }

    /** Both threads find the old window expired; only one of them may get the one permit. */
    private static void twoThreadsAtTheStart() throws Exception {
        IRateLimiter[] limiters = new IRateLimiter[LIMITERS];
        for (int index = 0; index < LIMITERS; index++) {
            limiters[index] = IRateLimiter.fixedWindow(1, Duration.ofMillis(WINDOW_MILLIS));
        }
        Thread.sleep(WINDOW_MILLIS + 1);
        AtomicInteger[] granted = new AtomicInteger[LIMITERS];
        long[][] from = new long[2][LIMITERS];
        long[][] to = new long[2][LIMITERS];
        for (int index = 0; index < LIMITERS; index++) {
            granted[index] = new AtomicInteger();
        }
        ARRIVALS.set(0);
        CyclicBarrier begin = new CyclicBarrier(2);
        Thread[] threads = new Thread[2];
        for (int number = 0; number < threads.length; number++) {
            long[] start = from[number];
            long[] end = to[number];
            threads[number] = Thread.ofPlatform().start(() -> {
                try {
                    begin.await();
                } catch (Exception unexpected) {
                    throw new AssertionError(unexpected);
                }
                for (int index = 0; index < LIMITERS; index++) {
                    ARRIVALS.incrementAndGet();
                    while (ARRIVALS.get() < 2 * index + 2) {
                        Thread.onSpinWait();
                    }
                    start[index] = System.currentTimeMillis();
                    for (int call = 0; call < 2; call++) {
                        if (limiters[index].tryAcquire()) {
                            granted[index].incrementAndGet();
                        }
                    }
                    end[index] = System.currentTimeMillis();
                }
            });
        }
        for (Thread thread : threads) {
            thread.join();
        }
        for (int index = 0; index < LIMITERS; index++) {
            // After a long pause between the calls a second window may have begun.
            long first = Math.min(from[0][index], from[1][index]);
            long last = Math.max(to[0][index], to[1][index]);
            if (last - first < WINDOW_MILLIS) {
                check(granted[index].get(), 1, "permits of window " + index);
            }
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

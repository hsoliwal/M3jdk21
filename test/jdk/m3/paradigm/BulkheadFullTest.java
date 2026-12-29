/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A semaphore or virtual thread bulkhead that has no free permit refuses a call with
 *          the BulkheadFullException that IBulkhead.execute documents
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main BulkheadFullTest
 */

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import jdk.internal.m3.paradigm.context.IBulkhead;

public class BulkheadFullTest {
    private static final Duration LONG = Duration.ofHours(1);

    public static void main(String[] args) throws Exception {
        for (IBulkhead bulkhead : List.of(IBulkhead.semaphore(1), IBulkhead.virtualThreads(1))) {
            String name = bulkhead.getClass().getSimpleName();
            CountDownLatch running = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            Thread holder = Thread.ofPlatform().start(() -> bulkhead.execute(() -> {
                running.countDown();
                awaitUninterruptibly(release);
                return "held";
            }, LONG));
            running.await();
            try {
                bulkhead.execute(() -> "ran", Duration.ofMillis(10));
                throw new AssertionError(name + " ran a call without a free permit");
            } catch (IBulkhead.BulkheadFullException expected) {
                // the documented refusal
            } catch (RuntimeException other) {
                throw new AssertionError(name + " refused a call with " + other, other);
            }
            check(bulkhead.metrics().rejectedCalls(), 1L, name + " rejected calls");
            release.countDown();
            holder.join();
            check(bulkhead.execute(() -> "next", LONG), "next", name + " after the refusal");
        }
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        while (true) {
            try {
                latch.await();
                return;
            } catch (InterruptedException ignored) {
                // only the latch ends this wait
            }
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

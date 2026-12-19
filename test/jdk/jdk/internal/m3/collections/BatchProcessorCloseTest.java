/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An interrupted thread that closes a batch processor delivers the pending items
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main/othervm BatchProcessorCloseTest
 */

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import jdk.internal.m3.collections.BatchProcessor;

public class BatchProcessorCloseTest {
    public static void main(String[] args) throws Exception {
        pendingItemsAreDelivered();
        runningCallbackIsAwaited();
        failureIsReported();
    }

    private static void pendingItemsAreDelivered() {
        List<List<Integer>> batches = new ArrayList<>();
        BatchProcessor<Integer> processor = BatchProcessor.create(
                new BatchProcessor.Config(3, Duration.ofHours(1), 10), batches::add);
        processor.add(1);
        processor.add(2);
        Thread.currentThread().interrupt();
        processor.close();
        check(Thread.interrupted(), true, "the interrupt after the close");
        check(batches, List.of(List.of(1, 2)), "the batches");
        check(processor.pending(), 0, "pending items");
        processor.close();
        check(batches.size(), 1, "batches after a second close");
    }

    /** The timer delivers while the interrupted thread closes; both batches arrive. */
    private static void runningCallbackIsAwaited() throws Exception {
        List<List<Integer>> batches = new ArrayList<>();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        BatchProcessor<Integer> processor = BatchProcessor.create(
                new BatchProcessor.Config(2, Duration.ofMillis(5), 10), batch -> {
                    running.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException unexpected) {
                        throw new AssertionError(unexpected);
                    }
                    batches.add(batch);
                });
        processor.add(1);
        check(running.await(60, TimeUnit.SECONDS), true, "the timer runs");
        processor.add(2);
        Thread closer = new Thread(() -> {
            Thread.currentThread().interrupt();
            processor.close();
        });
        closer.start();
        while (!processor.isClosed()) {
            Thread.sleep(1);
        }
        release.countDown();
        closer.join();
        check(batches, List.of(List.of(1), List.of(2)), "the batches of both threads");
    }

    private static void failureIsReported() {
        RuntimeException planned = new RuntimeException("planned");
        BatchProcessor<Integer> processor = BatchProcessor.create(
                new BatchProcessor.Config(3, Duration.ofHours(1), 10), batch -> {
                    throw planned;
                });
        processor.add(1);
        Thread.currentThread().interrupt();
        Throwable thrown = null;
        try {
            processor.close();
        } catch (RuntimeException expected) {
            thrown = expected;
        }
        check(Thread.interrupted(), true, "the interrupt after a failed close");
        check(thrown == planned, true, "the failure of the callback");
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A wait that times out or is interrupted returns at once, interrupts the task it gave
 *          up, and leaves the caller's interrupt pending; the rate limiters keep their rate
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm TimedWaitTest
 */

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import jdk.internal.m3.collections.RateLimiter;
import jdk.internal.m3.collections.ThreadOps;
import jdk.internal.m3.paradigm.context.IBulkhead;
import jdk.internal.m3.paradigm.context.IRateLimiter;
import jdk.internal.m3.paradigm.context.IVirtualExecutor;

public class TimedWaitTest {
    private static final Duration SHORT = Duration.ofMillis(50);
    private static final Duration LONG = Duration.ofHours(1);

    /** A task that only an interrupt ends. */
    private static final class Stuck implements Callable<String>, Runnable {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch interrupted = new CountDownLatch(1);

        @Override
        public String call() {
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException expected) {
                interrupted.countDown();
            }
            return "stuck";
        }

        @Override
        public void run() {
            call();
        }

        void mustHaveBeenInterrupted() throws InterruptedException {
            interrupted.await();
        }
    }

    private interface Wait {
        Object run(Stuck task, Duration timeout) throws Exception;
    }

    public static void main(String[] args) throws Exception {
        submitDoesNotWait();
        results();
        timeouts();
        interrupts();
        bulkheadsRecover();
        bucketKeepsItsRate();
        bucketGrantsExactly();
        limiterStaysBelowItsRate();
    }

    private static void submitDoesNotWait() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        Future<String> future = ThreadOps.submitVirtual(() -> {
            release.await();
            return "done";
        });
        check(future.isDone(), false, "the future of a running task");
        release.countDown();
        check(future.get(), "done", "the result of the task");
    }

    private static void results() throws Exception {
        check(ThreadOps.withTimeout(() -> "value", LONG, "default"), "value", "withTimeout");
        check(ThreadOps.withTimeoutOrThrow(() -> "value", LONG), "value", "withTimeoutOrThrow");
        check(ThreadOps.runWithTimeout(() -> { }, LONG), true, "runWithTimeout");
        Runnable failing = () -> {
            throw new IllegalStateException("planned");
        };
        check(ThreadOps.runWithTimeout(failing, LONG), false, "a failing run");
        check(ThreadOps.withTimeout(() -> {
            failing.run();
            return "value";
        }, LONG, "default"), "default", "a failing supplier");
        Exception refused = failure(() -> ThreadOps.withTimeoutOrThrow(() -> {
            failing.run();
            return "value";
        }, LONG));
        check(refused.getClass(), ExecutionException.class, "a failing callable");
        IVirtualExecutor.ScopedExecutor scoped = IVirtualExecutor.withTimeout(LONG);
        check(scoped.supplyAsync(() -> "value").get(), "value", "scoped supplyAsync");
        check(scoped.runAsync(() -> { }).thenApply(none -> "ran").get(), "ran",
                "scoped runAsync");
        Exception scopedFailure = failure(() -> scoped.supplyAsync(() -> {
            failing.run();
            return "value";
        }).get());
        check(scopedFailure.getCause().getClass(), IllegalStateException.class,
                "a failing scoped supplier");
    }

    private static void timeouts() throws Exception {
        check(timedOut((task, timeout) -> ThreadOps.withTimeout(task::call, timeout, "default")),
                "default", "withTimeout");
        check(timedOut((task, timeout) -> ThreadOps.runWithTimeout(task, timeout)),
                false, "runWithTimeout");
        check(timedOut((task, timeout) -> ThreadOps.withTimeoutOrThrow(task, timeout)).getClass(),
                TimeoutException.class, "withTimeoutOrThrow");
        check(timedOut((task, timeout) -> IBulkhead.threadPool(1, 1).execute(task::call, timeout))
                .getClass(), IBulkhead.BulkheadFullException.class, "thread pool");
        Exception virtual = (Exception) timedOut((task, timeout) ->
                IBulkhead.virtualThreads(1).execute(task::call, timeout));
        check(virtual.getCause().getClass(), TimeoutException.class, "virtual threads");
        Exception supplied = (Exception) timedOut((task, timeout) ->
                IVirtualExecutor.withTimeout(timeout).supplyAsync(task::call).get());
        check(supplied.getCause().getClass(), TimeoutException.class, "scoped supplyAsync");
        Exception ran = (Exception) timedOut((task, timeout) ->
                IVirtualExecutor.withTimeout(timeout).runAsync(task).get());
        check(ran.getCause().getClass(), TimeoutException.class, "scoped runAsync");
    }

    /**
     * The outcome of a wait that times out; its task must have been interrupted. A task that was
     * given up before it started never runs, so the wait is repeated with a longer timeout.
     */
    private static Object timedOut(Wait wait) throws Exception {
        Stuck task;
        Object outcome;
        Duration timeout = SHORT;
        do {
            task = new Stuck();
            try {
                outcome = wait.run(task, timeout);
            } catch (Exception thrown) {
                outcome = thrown;
            }
            check(Thread.interrupted(), false, "no interrupt after a timeout");
            timeout = timeout.multipliedBy(2);
        } while (task.started.getCount() > 0);
        task.mustHaveBeenInterrupted();
        return outcome;
    }

    private static void interrupts() throws Exception {
        check(interrupted((task, timeout) -> ThreadOps.withTimeout(task::call, timeout, "default"),
                true), "default", "withTimeout");
        check(interrupted((task, timeout) -> ThreadOps.runWithTimeout(task, timeout), true),
                false, "runWithTimeout");
        check(interrupted((task, timeout) -> ThreadOps.withTimeoutOrThrow(task, timeout), false)
                .getClass(), InterruptedException.class, "withTimeoutOrThrow");
        Exception pool = (Exception) interrupted((task, timeout) ->
                IBulkhead.threadPool(1, 1).execute(task::call, timeout), true);
        check(pool.getCause().getClass(), InterruptedException.class, "thread pool");
        check(interrupted((task, timeout) ->
                IBulkhead.virtualThreads(1).execute(task::call, timeout), true).getClass(),
                IBulkhead.BulkheadFullException.class, "virtual threads");
    }

    /** The outcome of a wait that is interrupted once its task runs. */
    private static Object interrupted(Wait wait, boolean staysPending) throws Exception {
        Stuck task = new Stuck();
        List<Object> outcome = new ArrayList<>();
        Thread caller = new Thread(() -> {
            try {
                outcome.add(wait.run(task, LONG));
            } catch (Exception thrown) {
                outcome.add(thrown);
            }
            outcome.add(Thread.interrupted());
        });
        caller.start();
        task.started.await();
        caller.interrupt();
        caller.join();
        task.mustHaveBeenInterrupted();
        check(outcome.get(1), staysPending, "a pending interrupt");
        return outcome.get(0);
    }

    /** After a timeout the only permit is free again and the next operation runs. */
    private static void bulkheadsRecover() throws Exception {
        for (IBulkhead bulkhead : List.of(
                IBulkhead.threadPool(1, 1), IBulkhead.virtualThreads(1))) {
            Stuck task = new Stuck();
            failure(() -> bulkhead.execute(task::call, SHORT));
            check(bulkhead.availablePermits(), 1, "permits after a timeout");
            check(bulkhead.execute(() -> "next", LONG), "next", "the next operation");
        }
    }

    /** Polling between two refills must not lose the time that has already passed. */
    private static void bucketKeepsItsRate() throws Exception {
        long interval = TimeUnit.MILLISECONDS.toNanos(20);
        long before = System.nanoTime();
        IRateLimiter bucket = IRateLimiter.tokenBucket(1000, Duration.ofNanos(1000 * interval));
        long after = System.nanoTime();
        long granted = 0;
        for (int poll = 0; poll < 40; poll++) {
            while (bucket.tryAcquire()) {
                granted++;
            }
            Thread.sleep(13);
        }
        long end = System.nanoTime();
        while (bucket.tryAcquire()) {
            granted++;
        }
        long latest = System.nanoTime();
        check(granted >= 1000 + (end - after) / interval, true, "too few permits: " + granted);
        check(granted <= 1000 + (latest - before) / interval, true, "too many: " + granted);
    }

    private static void bucketGrantsExactly() throws Exception {
        IRateLimiter bucket = IRateLimiter.tokenBucket(1000, Duration.ofDays(1000));
        AtomicInteger granted = new AtomicInteger();
        List<Thread> threads = new ArrayList<>();
        for (int thread = 0; thread < 8; thread++) {
            threads.add(Thread.ofPlatform().start(() -> {
                for (int attempt = 0; attempt < 1000; attempt++) {
                    if (bucket.tryAcquire()) {
                        granted.incrementAndGet();
                    }
                }
            }));
        }
        for (Thread thread : threads) {
            thread.join();
        }
        check(granted.get(), 1000, "permits granted to 8 threads");
        check(bucket.availablePermits(), 0, "permits left");
    }

    /** At 600 calls per second, 61 calls take at least a tenth of a second. */
    private static void limiterStaysBelowItsRate() throws Exception {
        RateLimiter limiter = RateLimiter.ofRate(600);
        check(limiter.tryAcquire(), true, "the first call");
        long start = System.nanoTime();
        for (int call = 0; call < 60; call++) {
            limiter.acquire();
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        check(millis >= 98, true, "60 more calls in ms: " + millis);
    }

    private static Exception failure(Callable<?> action) {
        try {
            action.call();
        } catch (Exception thrown) {
            return thrown;
        }
        throw new AssertionError("no exception");
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A circuit breaker recovers after a trial call threw an error and admits only its trial
 *          calls; a retry delay never overflows; a parallel run reports its timeout, also when a
 *          task ignores its interrupt; a file watcher starts again after it was stopped
 * @modules java.logging
 *          jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm ResilienceContractsTest
 */

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import jdk.internal.m3.paradigm.context.ICircuitBreaker;
import jdk.internal.m3.paradigm.context.IFileWatcher;
import jdk.internal.m3.paradigm.context.IRetryPolicy;
import jdk.internal.m3.paradigm.context.IVirtualExecutor;

public class ResilienceContractsTest {
    private static final Logger BREAKER_LOG =
            Logger.getLogger("jdk.internal.m3.paradigm.context.AbstractCircuitBreaker");

    public static void main(String[] args) throws Exception {
        BREAKER_LOG.setLevel(Level.OFF);
        breakerSurvivesErrors();
        breakerAdmitsOnlyItsTrials();
        breakerCounts();
        delaysDouble();
        delaysNeverOverflow();
        parallelReportsTheTimeout();
        parallelLeavesDeafTasks();
        watcherStartsAgain();
    }

    /** An error in the trial call opens the circuit again; the next trial can still close it. */
    private static void breakerSurvivesErrors() throws Exception {
        ICircuitBreaker breaker = ICircuitBreaker.create(1, Duration.ZERO);
        Error planned = new StackOverflowError("planned");
        for (int round = 0; round < 3; round++) {
            check(thrown(() -> breaker.execute(() -> {
                throw planned;
            })), planned, "the error of the call");
            awaitTrial(breaker);
        }
        check(breaker.execute(() -> "value"), "value", "the trial call");
        check(breaker.state(), ICircuitBreaker.State.CLOSED, "the state after a good trial");
    }

    private static void awaitTrial(ICircuitBreaker breaker) throws InterruptedException {
        while (breaker.state() != ICircuitBreaker.State.HALF_OPEN) {
            Thread.sleep(1);
        }
    }

    /** Threads that meet a circuit at the end of its open time share its trial calls. */
    private static void breakerAdmitsOnlyItsTrials() throws Exception {
        int callers = 8;
        for (int round = 0; round < 60; round++) {
            int trials = 1 + round % 3;
            ICircuitBreaker breaker = ICircuitBreaker.create(1, Duration.ZERO, trials);
            breaker.transitionTo(ICircuitBreaker.State.OPEN);
            Thread.sleep(1);
            CountDownLatch ready = new CountDownLatch(callers);
            CountDownLatch decided = new CountDownLatch(callers);
            AtomicInteger admitted = new AtomicInteger();
            List<Thread> threads = new ArrayList<>();
            for (int caller = 0; caller < callers; caller++) {
                threads.add(Thread.ofPlatform().start(() -> {
                    ready.countDown();
                    await(ready);
                    try {
                        breaker.execute(() -> {
                            admitted.incrementAndGet();
                            decided.countDown();
                            await(decided);
                        });
                    } catch (ICircuitBreaker.CircuitBreakerOpenException rejected) {
                        decided.countDown();
                    }
                }));
            }
            for (Thread thread : threads) {
                thread.join();
            }
            check(admitted.get(), trials, "trial calls in round " + round);
            check(breaker.state(), ICircuitBreaker.State.CLOSED, "the state in round " + round);
        }
    }

    private static void breakerCounts() {
        ICircuitBreaker breaker = ICircuitBreaker.create(2, Duration.ofHours(1));
        breaker.recordFailure();
        breaker.recordSuccess();
        breaker.recordFailure();
        check(breaker.state(), ICircuitBreaker.State.CLOSED, "one failure after a success");
        breaker.recordFailure();
        check(breaker.state(), ICircuitBreaker.State.OPEN, "two failures in a row");
        check(breaker.failureCount(), 2, "failures");
        check(thrown(() -> breaker.execute(() -> "value")).getClass(),
                ICircuitBreaker.CircuitBreakerOpenException.class, "a call to an open circuit");
        check(breaker.metrics(), new ICircuitBreaker.Metrics(1, 1, 3, 1,
                ICircuitBreaker.State.OPEN), "metrics");
    }

    private static void delaysDouble() {
        Duration max = Duration.ofSeconds(60);
        IRetryPolicy policy = IRetryPolicy.exponential(9, Duration.ofMillis(100), max);
        check(policy.delayFor(1), Duration.ofMillis(100), "the first delay");
        check(policy.delayFor(2), Duration.ofMillis(200), "the second delay");
        check(policy.delayFor(10), Duration.ofMillis(51_200), "the last delay below the maximum");
        check(policy.delayFor(11), max, "the first delay at the maximum");
        check(IRetryPolicy.exponential(9, Duration.ofNanos(500_000), max).delayFor(2),
                Duration.ofMillis(1), "a delay below one millisecond, doubled");
        check(IRetryPolicy.exponential(9, Duration.ZERO, max).delayFor(99),
                Duration.ZERO, "no delay, doubled");
    }

    private static void delaysNeverOverflow() {
        Duration max = Duration.ofSeconds(60);
        Duration first = Duration.ofMillis(100);
        IRetryPolicy exact = IRetryPolicy.exponential(Integer.MAX_VALUE, first, max);
        IRetryPolicy jitter = IRetryPolicy.exponentialWithJitter(Integer.MAX_VALUE, first);
        for (int attempt = 11; attempt < 300; attempt++) {
            check(exact.delayFor(attempt), max, "the delay after attempt " + attempt);
            long millis = jitter.delayFor(attempt).toMillis();
            check(millis >= 30_000 && millis <= 90_000, true, "jitter " + millis);
        }
        check(exact.delayFor(Integer.MAX_VALUE), max, "the last delay");
    }

    private static void parallelReportsTheTimeout() throws Exception {
        List<Callable<String>> quick = List.of(() -> "a", () -> "b");
        check(IVirtualExecutor.withTimeout(Duration.ofHours(1)).parallel(quick),
                List.of("a", "b"), "results in order");
        List<Callable<String>> slow = List.of(() -> "a", () -> {
            new CountDownLatch(1).await();
            return "b";
        });
        check(thrown(() -> IVirtualExecutor.withTimeout(Duration.ofMillis(50)).parallel(slow))
                .getClass(), TimeoutException.class, "a task that never ends");
    }

    /** A task that ignores its interrupt does not hold the caller after the timeout. */
    private static void parallelLeavesDeafTasks() {
        AtomicBoolean started = new AtomicBoolean();
        AtomicBoolean ended = new AtomicBoolean();
        CountDownLatch release = new CountDownLatch(1);
        List<Callable<String>> deaf = List.of(() -> {
            started.set(true);
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (release.getCount() > 0 && System.nanoTime() < end) {
                try {
                    release.await(1, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Keep waiting: this is the task that the test is about.
                }
            }
            ended.set(true);
            return "c";
        });
        do {
            check(thrown(() -> IVirtualExecutor.withTimeout(Duration.ofMillis(200)).parallel(deaf))
                    .getClass(), TimeoutException.class, "a task that ignores its interrupt");
        } while (!started.get());
        check(ended.get(), false, "the caller waited for the end of the task");
        release.countDown();
    }

    private static void watcherStartsAgain() throws Exception {
        Path directory = Files.createTempDirectory(Path.of("."), "watched");
        SynchronousQueue<File> created = new SynchronousQueue<>();
        for (boolean virtual : new boolean[] {false, true}) {
            Duration interval = Duration.ofMillis(20);
            IFileWatcher watcher = virtual
                    ? IFileWatcher.createVirtual(interval) : IFileWatcher.create(interval);
            watcher.onCreated(file -> {
                try {
                    created.put(file);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
            watcher.stop();
            for (int run = 0; run < 2; run++) {
                watcher.watch(directory).start();
                check(watcher.isRunning(), true, "running");
                Path file = Files.createFile(directory.resolve("file-" + virtual + run));
                check(created.take().getName(), file.getFileName().toString(), "the new file");
                watcher.stop();
                check(watcher.isRunning(), false, "running after a stop");
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException unexpected) {
            throw new AssertionError(unexpected);
        }
    }

    private static Throwable thrown(Callable<?> action) {
        try {
            action.call();
        } catch (Throwable expected) {
            return expected;
        }
        throw new AssertionError("nothing thrown");
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

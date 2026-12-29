/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */

/*
 * @test
 * @summary Borrowed progress scopes cross ordinary ExecutorService and scheduled worker boundaries
 * @run main/othervm ProgressExecutorScopeTest
 * @run main/othervm -Xint ProgressExecutorScopeTest
 */

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.MonitoredCallable;
import java.util.concurrent.ProgressJob;
import java.util.concurrent.ProgressMonitor;
import java.util.concurrent.ProgressMonitors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ProgressExecutorScopeTest {
    /** Seconds to wait, longer by the timeout factor of jtreg on a slow machine. */
    private static long seconds(long seconds) {
        String factor = System.getProperty("test.timeout.factor", "1");
        return Math.round(seconds * Double.parseDouble(factor));
    }

    private static final long WAIT = seconds(5);

    private static int assertions;

    private static final class Probe implements ProgressMonitor {
        final AtomicInteger checks = new AtomicInteger();
        final AtomicInteger completions = new AtomicInteger();
        final AtomicInteger cancellations = new AtomicInteger();

        @Override public void checkCancelled() {
            check(ProgressMonitors.current() == this, "monitor bound at check");
            checks.incrementAndGet();
            ProgressMonitor.super.checkCancelled();
        }
        @Override public void cancel() { cancellations.incrementAndGet(); }
        @Override public void done() { completions.incrementAndGet(); }
    }

    private static final class JobProbe implements ProgressMonitor {
        final List<String> events = new ArrayList<>();
        final CancellationException cancellation = new CancellationException("probe");
        final int cancelAt;
        int checks;

        JobProbe(int cancelAt) {
            this.cancelAt = cancelAt;
        }

        @Override public void checkCancelled() {
            check(ProgressMonitors.current() == this, "job monitor bound at check");
            events.add("check");
            if (++checks == cancelAt) throw cancellation;
        }

        @Override public void cancel() { throw new AssertionError("borrowed monitor cancelled"); }
        @Override public void done() { throw new AssertionError("borrowed monitor completed"); }

        void body(ProgressMonitor monitor) {
            check(monitor == this && ProgressMonitors.current() == this, "job body monitor");
            events.add("body");
        }

        void expectEvents(String label, String... expected) {
            check(events.equals(List.of(expected)), label + " events: " + events);
        }
    }

    public static void main(String[] args) throws Exception {
        ProgressMonitor fallback = ProgressMonitors.current();
        progressJobWrapping(fallback);
        progressJobFailures(fallback);
        ordinaryCallableDispatchAndNulls(fallback);
        progressJobBulkDefaults(fallback);
        capturedTasks(fallback);
        explicitScope(fallback);
        exceptionsAndQueuedCancellation(fallback);
        delayedAndRejected(fallback);
        check(ProgressMonitors.current() == fallback, "caller restored");
        System.out.println("PROGRESS_EXECUTOR_SCOPE_PASS assertions=" + assertions);
    }

    private static void progressJobWrapping(ProgressMonitor fallback) throws Exception {
        Object result = new Object();
        JobProbe captured = new JobProbe(0);
        JobProbe explicit = new JobProbe(0);
        Callable<Object> task;
        final ProgressMonitors.Scope capture = ProgressMonitors.bind(captured);
        try (capture) {
            task = ProgressMonitors.wrap(job(captured, result, null));
            captured.expectEvents("capture only");
        }

        Probe outer = new Probe();
        final ProgressMonitors.Scope scope = ProgressMonitors.bind(outer);
        try (scope) {
            check(task.call() == result, "captured ProgressJob result identity");
            captured.expectEvents("captured ProgressJob", "check", "body", "check");
            check(ProgressMonitors.current() == outer, "captured job restores parent");
            check(ProgressMonitors.wrap(job(explicit, null, null), explicit).call() == null,
                    "explicit ProgressJob null result");
            explicit.expectEvents("explicit ProgressJob", "check", "body", "check");
            check(ProgressMonitors.current() == outer, "explicit job restores parent");
            check(outer.checks.get() == 0, "job does not check parent");
        }
        check(ProgressMonitors.current() == fallback, "job restores caller fallback");
    }

    private static void progressJobFailures(ProgressMonitor fallback) throws Exception {
        JobProbe before = new JobProbe(1);
        JobProbe after = new JobProbe(2);
        JobProbe failing = new JobProbe(0);
        JobProbe bodyCancelled = new JobProbe(0);
        IOException problem = new IOException("job body failure");
        Probe outer = new Probe();
        final ProgressMonitors.Scope scope = ProgressMonitors.bind(outer);
        try (scope) {
            expectSameFailure(ProgressMonitors.wrap(job(before, null, null), before), before.cancellation);
            before.expectEvents("cancel before job body", "check");
            check(ProgressMonitors.current() == outer, "precheck failure restores parent");

            expectSameFailure(ProgressMonitors.wrap(job(after, null, null), after), after.cancellation);
            after.expectEvents("cancel after job body", "check", "body", "check");
            check(ProgressMonitors.current() == outer, "postcheck failure restores parent");

            expectSameFailure(ProgressMonitors.wrap(job(failing, null, problem), failing), problem);
            failing.expectEvents("checked body failure", "check", "body");
            check(ProgressMonitors.current() == outer, "checked exception restores parent");

            expectSameFailure(ProgressMonitors.wrap(job(bodyCancelled, null, bodyCancelled.cancellation),
                    bodyCancelled), bodyCancelled.cancellation);
            bodyCancelled.expectEvents("body cancellation", "check", "body");
            check(ProgressMonitors.current() == outer, "body cancellation restores parent");
        }
        check(ProgressMonitors.current() == fallback, "failed job restores caller fallback");
    }

    private static void ordinaryCallableDispatchAndNulls(ProgressMonitor fallback) throws Exception {
        JobProbe monitor = new JobProbe(0);
        Object result = new Object();
        MonitoredCallable<Object> ordinary = new MonitoredCallable<>() {
            @Override public Object callMonitored(ProgressMonitor owner) {
                throw new AssertionError("overridden call() bypassed");
            }
            @Override public Object call() {
                monitor.body(ProgressMonitors.current());
                return result;
            }
        };
        check(ProgressMonitors.wrap(ordinary, monitor).call() == result, "ordinary call dispatch");
        monitor.expectEvents("ordinary callable", "check", "body", "check");

        var previous = ProgressMonitors.setSystem(() -> {
            throw new AssertionError("invalid or explicit wrapper resolved fallback");
        });
        try {
            expectNullPointer(() -> ProgressMonitors.wrap((Callable<?>) null), "task");
            expectNullPointer(() -> ProgressMonitors.wrap((Callable<?>) null, null), "task");
            expectNullPointer(() -> ProgressMonitors.wrap(job(monitor, result, null), null), "monitor");
            check(ProgressMonitors.wrap(job(monitor, result, null), monitor) != null,
                    "explicit ProgressJob wrapper does not resolve fallback");
        } finally {
            ProgressMonitors.setSystem(previous);
        }
        check(ProgressMonitors.current() == fallback, "fallback provider restored");
    }

    private static void progressJobBulkDefaults(ProgressMonitor fallback) throws Exception {
        JobProbe allMonitor = new JobProbe(0);
        JobProbe anyMonitor = new JobProbe(0);
        Object result = new Object();
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            var all = pool.invokeAllMonitored(List.of(job(allMonitor, result, null)), allMonitor);
            check(all.size() == 1 && all.getFirst().get() == result, "invokeAll ProgressJob result");
            allMonitor.expectEvents("invokeAll ProgressJob", "check", "body", "check");
            check(pool.invokeAnyMonitored(List.of(job(anyMonitor, result, null)), WAIT,
                    TimeUnit.SECONDS, anyMonitor) == result, "invokeAny ProgressJob result");
            anyMonitor.expectEvents("invokeAny ProgressJob", "check", "body", "check");
            check(pool.submit((Callable<ProgressMonitor>) ProgressMonitors::current)
                    .get(WAIT, TimeUnit.SECONDS) == fallback, "bulk worker scope restored");
        }
        check(ProgressMonitors.current() == fallback, "bulk caller scope restored");
    }

    private static ProgressJob<Object> job(JobProbe probe, Object result, Exception failure) {
        return new ProgressJob<>() {
            @Override protected Object run(ProgressMonitor monitor) throws Exception {
                probe.body(monitor);
                if (failure != null) throw failure;
                return result;
            }
        };
    }

    private static void expectSameFailure(Callable<?> task, Exception failure) throws Exception {
        try {
            task.call();
        } catch (Exception caught) {
            check(caught == failure, "original ProgressJob failure identity");
            return;
        }
        throw new AssertionError("expected ProgressJob failure");
    }

    private static void expectNullPointer(Callable<?> task, String argument) throws Exception {
        try {
            task.call();
        } catch (NullPointerException caught) {
            check(argument.equals(caught.getMessage()), "first invalid argument is " + argument);
            return;
        }
        throw new AssertionError("expected null argument refusal");
    }

    private static void capturedTasks(ProgressMonitor fallback) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> blocked = pool.submit(() -> {
                entered.countDown();
                release.await();
                return null;
            });
            check(entered.await(WAIT, TimeUnit.SECONDS), "worker entered");
            Probe monitor = new Probe();
            Future<?> runnable;
            Future<Integer> callable;
            Future<String> job;
            final ProgressMonitors.Scope scope = ProgressMonitors.bind(monitor);
            try (scope) {
                runnable = pool.submit(ProgressMonitors.wrap((Runnable) () ->
                        check(ProgressMonitors.current() == monitor, "Runnable binding")));
                callable = pool.submit(ProgressMonitors.wrap((Callable<Integer>) () -> {
                    check(ProgressMonitors.current() == monitor, "Callable binding");
                    return 21;
                }));
                ProgressJob<String> template = new ProgressJob<>() {
                    @Override protected String run(ProgressMonitor owner) {
                        check(owner == monitor, "ProgressJob binding");
                        return "job";
                    }
                };
                job = pool.submit(ProgressMonitors.wrap(template));
            }
            check(ProgressMonitors.current() == fallback, "capture does not retain caller scope");
            release.countDown();
            blocked.get(WAIT, TimeUnit.SECONDS);
            runnable.get(WAIT, TimeUnit.SECONDS);
            check(callable.get(WAIT, TimeUnit.SECONDS) == 21, "Callable result");
            check("job".equals(job.get(WAIT, TimeUnit.SECONDS)), "ProgressJob result");
            check(pool.submit((Callable<ProgressMonitor>) ProgressMonitors::current)
                    .get(WAIT, TimeUnit.SECONDS) == fallback, "worker scope restored");
            // One precheck and one postcheck for each of the three wrapped tasks.
            check(monitor.checks.get() == 6, "cancellation checks for three wrapped tasks");
            check(monitor.completions.get() == 0, "borrowed monitor not done");
            check(monitor.cancellations.get() == 0, "borrowed monitor not cancelled");
        } finally {
            release.countDown();
            pool.shutdownNow();
            check(pool.awaitTermination(WAIT, TimeUnit.SECONDS), "worker terminates");
        }
    }

    private static void explicitScope(ProgressMonitor fallback) throws Exception {
        Probe parent = new Probe();
        Probe child = new Probe();
        final ProgressMonitors.Scope scope = ProgressMonitors.bind(parent);
        try (scope) {
            ProgressMonitors.wrap((Runnable) () ->
                    check(ProgressMonitors.current() == child, "explicit Runnable"), child).run();
            String result = ProgressMonitors.wrap((Callable<String>) () -> {
                check(ProgressMonitors.current() == child, "explicit Callable");
                return "ok";
            }, child).call();
            check("ok".equals(result), "explicit result");
            check(ProgressMonitors.current() == parent, "nested scope restored");
            try {
                ProgressMonitors.wrap((Callable<?>) null);
                throw new AssertionError("null callable accepted");
            } catch (NullPointerException expected) {
                check("task".equals(expected.getMessage()), "task checked before capture");
            }
        }
        check(ProgressMonitors.current() == fallback, "outer scope restored");
        check(child.completions.get() == 0, "explicit child borrowed");
    }

    private static void exceptionsAndQueuedCancellation(ProgressMonitor fallback) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Probe owner = new Probe();
            IOException problem = new IOException("checked");
            Future<?> failed = pool.submit(ProgressMonitors.wrap((Callable<Object>) () -> {
                throw problem;
            }, owner));
            try {
                failed.get(WAIT, TimeUnit.SECONDS);
                throw new AssertionError("checked exception missing");
            } catch (ExecutionException expected) {
                check(expected.getCause() == problem, "original exception identity");
            }
            check(pool.submit((Callable<ProgressMonitor>) ProgressMonitors::current)
                    .get(WAIT, TimeUnit.SECONDS) == fallback, "failure restores scope");
            Future<?> blocker = pool.submit(() -> {
                blocked.countDown();
                release.await();
                return null;
            });
            check(blocked.await(WAIT, TimeUnit.SECONDS), "blocker entered");
            AtomicBoolean invoked = new AtomicBoolean();
            Future<?> queued = pool.submit(ProgressMonitors.wrap(
                    (Runnable) () -> invoked.set(true), owner));
            check(queued.cancel(false), "queued Future cancelled");
            release.countDown();
            blocker.get(WAIT, TimeUnit.SECONDS);
            try {
                queued.get();
                throw new AssertionError("cancelled Future completed");
            } catch (CancellationException expected) {
                check(!invoked.get(), "cancelled task not invoked");
            }
            check(owner.completions.get() == 0, "future never completes borrowed monitor");
            check(owner.cancellations.get() == 0, "future never cancels borrowed monitor");
        } finally {
            release.countDown();
            pool.shutdownNow();
            check(pool.awaitTermination(WAIT, TimeUnit.SECONDS), "worker termination");
        }
    }

    private static void delayedAndRejected(ProgressMonitor fallback) throws Exception {
        ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor();
        Probe owner = new Probe();
        try {
            Callable<String> task;
            final ProgressMonitors.Scope scope = ProgressMonitors.bind(owner);
            try (scope) {
                task = ProgressMonitors.wrap((Callable<String>) () -> {
                    check(ProgressMonitors.current() == owner, "scheduled binding");
                    return "scheduled";
                });
            }
            check("scheduled".equals(pool.schedule(task, 0, TimeUnit.MILLISECONDS)
                    .get(WAIT, TimeUnit.SECONDS)), "scheduled result");
            check(pool.submit((Callable<ProgressMonitor>) ProgressMonitors::current)
                    .get(WAIT, TimeUnit.SECONDS) == fallback, "scheduled worker restored");
        } finally {
            pool.shutdownNow();
            check(pool.awaitTermination(WAIT, TimeUnit.SECONDS), "scheduled termination");
        }
        ExecutorService rejected = Executors.newSingleThreadExecutor();
        rejected.shutdown();
        try {
            rejected.execute(ProgressMonitors.wrap((Runnable) () ->
                    { throw new AssertionError("rejected body ran"); }, owner));
            throw new AssertionError("rejection lost");
        } catch (RejectedExecutionException expected) {
            check(owner.completions.get() == 0 && owner.cancellations.get() == 0,
                    "rejection cannot mutate borrowed monitor");
        }
    }

    private static void check(boolean ok, String label) {
        assertions++;
        if (!ok) throw new AssertionError(label);
    }
}

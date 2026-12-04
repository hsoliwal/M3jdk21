/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 */
package java.util.concurrent;

import java.math.BigInteger;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * M3JDK opt-in scoped progress bridge for ordinary Java functions and executors.
 * No task queue, worker threads, retained Java objects, or native ownership.
 */
public final class ProgressMonitors {
    private static final Supplier<? extends ProgressMonitor> NONE = () -> ProgressMonitor.NONE;
    private static final AtomicReference<Supplier<? extends ProgressMonitor>> SYSTEM =
            new AtomicReference<>(NONE);
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private ProgressMonitors() { }

    /**
     * Gets the process fallback monitor. Supplier publication is atomic; the
     * supplier may be called concurrently and must support that use.
     *
     * @return the provider's monitor, or {@link ProgressMonitor#NONE} if it
     *         supplies {@code null}
     */
    public static ProgressMonitor system() {
        ProgressMonitor monitor = SYSTEM.get().get();
        return monitor == null ? ProgressMonitor.NONE : monitor;
    }

    /**
     * Atomically replaces the global fallback provider.
     *
     * @param provider the provider to use when no lexical monitor is bound
     * @return the previous provider
     * @throws NullPointerException if {@code provider} is {@code null}
     */
    public static Supplier<? extends ProgressMonitor> setSystem(
            Supplier<? extends ProgressMonitor> provider) {
        return SYSTEM.getAndSet(Objects.requireNonNull(provider, "provider"));
    }

    /** Restores the global provider that supplies {@link ProgressMonitor#NONE}. */
    /**
     * Resets the process fallback supplier to one that returns {@link ProgressMonitor#NONE}.
     */
    public static void resetSystem() { SYSTEM.set(NONE); }

    /**
     * Gets the lexical monitor, or the process fallback when no scope is active.
     *
     * @return the current monitor, never {@code null}
     */
    public static ProgressMonitor current() {
        Scope scope = CURRENT.get();
        return scope != null ? scope.monitor : system();
    }

    /**
     * Binds a borrowed monitor to this thread until the returned scope closes.
     * Scopes must close on their creating thread in reverse creation order.
     * Closing a scope does not complete its borrowed monitor. Binding is local
     * to this thread and is not automatically propagated to asynchronous tasks.
     *
     * @param monitor the borrowed monitor
     * @return the scope that restores the previous binding when closed
     * @throws NullPointerException if {@code monitor} is {@code null}
     */
    public static Scope bind(ProgressMonitor monitor) {
        Objects.requireNonNull(monitor, "monitor");
        Scope next = new Scope(CURRENT.get(), monitor);
        CURRENT.set(next);
        return next;
    }

    /**
     * Runs a task with a borrowed monitor, restoring the previous binding on exit.
     * Cancellation is checked before the task and after its normal completion;
     * the monitor is not completed by this method.
     *
     * @param task the task to run
     * @param monitor the borrowed monitor
     * @throws NullPointerException if {@code task} or {@code monitor} is null
     * @throws CancellationException if cancellation is observed before or
     *         after the task
     */
    @SuppressWarnings("try")
    public static void run(Runnable task, ProgressMonitor monitor) {
        Objects.requireNonNull(task, "task");
        final Scope scope = bind(monitor);
        try (scope) {
            monitor.checkCancelled();
            task.run();
            monitor.checkCancelled();
        }
    }

    /**
     * Calls a task with a borrowed monitor, restoring the previous binding on exit.
     * Cancellation is checked before the task and after its normal completion;
     * the monitor is not completed by this method.
     *
     * @param <T> the result type
     * @param task the task to call
     * @param monitor the borrowed monitor
     * @return the computed result
     * @throws NullPointerException if {@code task} or {@code monitor} is null
     * @throws CancellationException if cancellation is observed before or
     *         after the task
     * @throws Exception if the task cannot compute a result
     */
    @SuppressWarnings("try")
    public static <T> T call(Callable<T> task, ProgressMonitor monitor) throws Exception {
        Objects.requireNonNull(task, "task");
        final Scope scope = bind(monitor);
        try (scope) {
            monitor.checkCancelled();
            T result = task.call();
            monitor.checkCancelled();
            return result;
        }
    }

    /**
     * Captures the current borrowed monitor for later execution by a Runnable.
     * This does not submit work, own a queue, or complete the borrowed monitor.
     *
     * @param task the task
     * @return a task that restores its worker thread's previous progress scope
     * @throws NullPointerException if task is null
     */
    public static Runnable wrap(Runnable task) {
        Objects.requireNonNull(task, "task");
        return wrap(task, current());
    }

    /**
     * Binds an explicit borrowed monitor only while the Runnable executes.
     *
     * @param task the task
     * @param monitor the borrowed monitor
     * @return a task with scoped progress and ordinary Runnable failure semantics
     * @throws NullPointerException if task or monitor is null
     */
    public static Runnable wrap(Runnable task, ProgressMonitor monitor) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(monitor, "monitor");
        return () -> run(task, monitor);
    }

    /**
     * Captures the current borrowed monitor for a later Callable execution.
     * This preserves checked exceptions, return values and executor semantics.
     *
     * @param <T> the result type
     * @param task the task
     * @return a task with the captured progress scope
     * @throws NullPointerException if task is null
     */
    public static <T> Callable<T> wrap(Callable<T> task) {
        Objects.requireNonNull(task, "task");
        return wrap(task, current());
    }

    /**
     * Binds an explicit borrowed monitor only while the Callable executes.
     * The caller's ExecutorService owns Future completion and cancellation.
     *
     * @param <T> the result type
     * @param task the task
     * @param monitor the borrowed monitor
     * @return a task with scoped progress
     * @throws NullPointerException if task or monitor is null
     */
    public static <T> Callable<T> wrap(Callable<T> task, ProgressMonitor monitor) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(monitor, "monitor");
        if (task instanceof ProgressJob<T> job) {
            // The scoped call owns both checks. The final job body needs no second template.
            return () -> call(() -> job.callMonitored(monitor), monitor);
        }
        return () -> call(task, monitor);
    }

    /**
     * Creates a child whose completed work is scaled to a bounded parent budget.
     * Completing the child credits the remaining budget without completing its
     * parent. A child observes parent cancellation, while cancelling the child
     * does not cancel its parent. A zero budget still observes cancellation.
     * If the parent is {@link ProgressMonitor#NONE}, returns that monitor.
     *
     * <p>The child uses atomic local accounting. Its parent must support any
     * concurrent callbacks caused by callers sharing the child.
     *
     * @param parent the borrowed parent monitor
     * @param name the child description, or {@code null} for no description
     * @param parentTicks the nonnegative work budget credited to the parent
     * @param totalWork the positive child work estimate, or
     *                  {@link ProgressMonitor#UNKNOWN_WORK} to credit only at completion
     * @return the child monitor, or {@code NONE} when the parent is {@code NONE}
     * @throws NullPointerException if {@code parent} is {@code null}
     * @throws IllegalArgumentException if {@code parentTicks} is negative or
     *         {@code totalWork} is neither positive nor {@code UNKNOWN_WORK}
     */
    public static ProgressMonitor child(
            ProgressMonitor parent, String name, long parentTicks, long totalWork) {
        Objects.requireNonNull(parent, "parent");
        if (parentTicks < 0 || totalWork == 0 || totalWork < ProgressMonitor.UNKNOWN_WORK) {
            throw new IllegalArgumentException("Invalid child progress range");
        }
        if (parent == ProgressMonitor.NONE) {
            return ProgressMonitor.NONE;
        }
        return new WeightedChild(parent, name, parentTicks, totalWork);
    }

    /** A borrowed monitor is never completed by an executor task. */
    public static final class Scope implements AutoCloseable {
        private final Scope parent;
        private final ProgressMonitor monitor;
        private final Thread owner = Thread.currentThread();
        private boolean closed;

        private Scope(Scope parent, ProgressMonitor monitor) {
            this.parent = parent;
            this.monitor = monitor;
        }

        /**
         * Restores this thread's previous progress binding. Repeated close on
         * the owning thread has no effect after a successful close.
         *
         * @throws IllegalStateException if called on another thread, or if an
         *         open nested scope must be closed first
         */
        @Override public void close() {
            if (owner != Thread.currentThread()) {
                throw new IllegalStateException("Progress scope belongs to another thread");
            }
            if (closed) return;
            if (CURRENT.get() != this) {
                throw new IllegalStateException("Progress scopes must close in LIFO order");
            }
            if (parent == null) CURRENT.remove();
            else CURRENT.set(parent);
            closed = true;
        }
    }

    private static final class WeightedChild implements ProgressMonitor {
        private final ProgressMonitor parent;
        private final long parentTicks;
        private final long totalWork;
        private final AtomicLong consumed = new AtomicLong();
        private final AtomicLong credited = new AtomicLong();
        private final AtomicBoolean closed = new AtomicBoolean();
        private final AtomicBoolean cancelled = new AtomicBoolean();

        WeightedChild(ProgressMonitor parent, String name, long parentTicks, long totalWork) {
            this.parent = parent;
            String title = Objects.requireNonNullElse(name, "");
            this.parentTicks = parentTicks;
            this.totalWork = totalWork;
            if (!title.isEmpty()) parent.message(title);
        }

        @Override public void worked(long units) {
            if (units < 0) throw new IllegalArgumentException("Negative progress");
            if (closed.get() || units == 0 || totalWork == ProgressMonitor.UNKNOWN_WORK) return;
            long before;
            long after;
            do {
                before = consumed.get();
                after = units > totalWork - before ? totalWork : before + units;
                if (before == after) return;
            } while (!consumed.compareAndSet(before, after));
            credit(scale(after, parentTicks, totalWork));
        }

        private void credit(long target) {
            long before;
            do {
                before = credited.get();
                if (target <= before) return;
            } while (!credited.compareAndSet(before, target));
            parent.worked(target - before);
        }

        private static long scale(long done, long ticks, long total) {
            if (done >= total) return ticks;
            if (done <= 0 || ticks == 0) return 0L;
            if (done <= Long.MAX_VALUE / ticks) return done * ticks / total;
            return BigInteger.valueOf(done).multiply(BigInteger.valueOf(ticks))
                    .divide(BigInteger.valueOf(total)).longValueExact();
        }

        @Override public void message(String text) { parent.message(text); }
        @Override public boolean isCancelled() {
            return cancelled.get() || parent.isCancelled();
        }
        @Override public void cancel() { cancelled.set(true); }
        @Override public void done() {
            if (closed.compareAndSet(false, true)) credit(parentTicks);
        }
    }
}

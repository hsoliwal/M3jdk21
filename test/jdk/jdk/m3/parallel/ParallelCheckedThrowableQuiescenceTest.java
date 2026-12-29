/* SPDX-License-Identifier: Apache-2.0 */
/* Copyright 2026 Hitesh Soliwal and contributors. */
/*
 * @test
 * @summary Checked callback throwables must preserve identity after all active workers return
 * @modules m3.parallel/jdk.m3.parallel
 * @run main/othervm -Djava.util.concurrent.ForkJoinPool.common.parallelism=1
 *      ParallelCheckedThrowableQuiescenceTest caller io
 * @run main/othervm -Djava.util.concurrent.ForkJoinPool.common.parallelism=1
 *      ParallelCheckedThrowableQuiescenceTest caller throwable
 * @run main/othervm -Djava.util.concurrent.ForkJoinPool.common.parallelism=2
 *      ParallelCheckedThrowableQuiescenceTest worker io
 * @run main/othervm -Djava.util.concurrent.ForkJoinPool.common.parallelism=2
 *      ParallelCheckedThrowableQuiescenceTest worker throwable
 */
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import jdk.m3.parallel.Backend;
import jdk.m3.parallel.Grid1D;
import jdk.m3.parallel.IntBuffer;
import jdk.m3.parallel.JavaKernels;
import jdk.m3.parallel.KernelId;
import jdk.m3.parallel.Plan;
import jdk.m3.parallel.Transfer;

/**
 * Extends ParallelFailureQuiescenceProbe's independent observer/latch oracle to
 * checked JVM throwables, which need not be declared by a callback interface.
 * The test alone uses generic rethrow to inject the exact original instance.
 */
public final class ParallelCheckedThrowableQuiescenceTest {
    /** Seconds to wait, longer by the timeout factor of jtreg on a slow machine. */
    private static long seconds(long seconds) {
        String factor = System.getProperty("test.timeout.factor", "1");
        return Math.round(seconds * Double.parseDouble(factor));
    }

    private static final int SIZE = 96;
    private final CountDownLatch blocked = new CountDownLatch(1);
    private final CountDownLatch failing = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch wrote = new CountDownLatch(1);
    private final CountDownLatch returned = new CountDownLatch(1);
    private final AtomicReference<Throwable> outcome = new AtomicReference<>();
    private final AtomicReference<Thread> blocker = new AtomicReference<>();
    private final AtomicInteger lateWrites = new AtomicInteger();
    private final boolean callerFails;
    private final Throwable injected;
    private final String throwableKind;
    private volatile boolean retry;
    private Thread launcher;

    private ParallelCheckedThrowableQuiescenceTest(boolean callerFails, String throwableKind) {
        this.callerFails = callerFails;
        this.throwableKind = throwableKind;
        injected = switch (throwableKind) {
            case "io" -> new IOException("injected checked exception");
            case "throwable" -> new Throwable("injected direct checked throwable");
            default -> throw new IllegalArgumentException("io|throwable");
        };
    }

    private static void await(CountDownLatch latch, String where) {
        try {
            if (!latch.await(seconds(15), TimeUnit.SECONDS)) {
                throw new AssertionError("timeout: " + where);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void throwUnchecked(Throwable failure) throws T {
        throw (T) failure;
    }

    private void fail() {
        await(blocked, "blocked work-item");
        failing.countDown();
        ParallelCheckedThrowableQuiescenceTest.<RuntimeException>throwUnchecked(injected);
    }

    private void kernel(int index, IntBuffer... buffers) {
        if (retry) {
            buffers[0].set(index, index + 1);
            return;
        }
        Thread current = Thread.currentThread();
        if (current == launcher) {
            if (callerFails) fail();
            await(failing, "worker failure");
            return;
        }
        if (!callerFails && !blocker.compareAndSet(null, current) && blocker.get() != current) {
            fail();
        }
        blocked.countDown();
        await(release, "release work-item");
        buffers[0].set(index, -123);
        if (returned.getCount() == 0) lateWrites.incrementAndGet();
        wrote.countDown();
    }

    private void launch(Plan plan) {
        try {
            plan.execute();
            outcome.set(new AssertionError("unexpected normal execution"));
        } catch (Throwable failure) {
            outcome.set(failure);
        } finally {
            returned.countDown();
        }
    }

    private void exercise() throws InterruptedException {
        int expectedParallelism = callerFails ? 1 : 2;
        if (ForkJoinPool.getCommonPoolParallelism() != expectedParallelism) {
            throw new AssertionError("incorrect fixture common-pool parallelism");
        }
        KernelId kernel = JavaKernels.register(KernelId.of("test.parallel.checked-quiescence.v1"),
                this::kernel);
        IntBuffer host = IntBuffer.allocate(SIZE);
        try (Plan plan = Plan.builder(Backend.reference()).kernel(kernel)
                .grid(Grid1D.of(SIZE, 1)).bind(host, Transfer.ON_DEMAND).build()) {
            launcher = new Thread(() -> launch(plan), "parallel-checked-launcher");
            launcher.start();
            boolean escaped;
            try {
                await(blocked, "main blocked work-item");
                await(failing, "main failure observation");
                escaped = returned.await(2, TimeUnit.SECONDS);
                System.out.println("returnedWhileBlocked=" + escaped);
            } finally {
                release.countDown();
            }
            await(wrote, "worker completion");
            await(returned, "launch return");
            launcher.join(seconds(15) * 1_000L);
            if (launcher.isAlive()) throw new AssertionError("launcher still alive");
            System.out.println("lateWrites=" + lateWrites.get());
            System.out.println("throwableIdentity=" + (outcome.get() == injected));
            if (escaped || lateWrites.get() != 0) {
                throw new AssertionError("checked launch escaped with an active work-item",
                        outcome.get());
            }
            if (outcome.get() != injected) {
                throw new AssertionError("unexpected throwable identity", outcome.get());
            }
            if (plan.session().launches() != 0 || !plan.isOpen()) {
                throw new AssertionError("failed launch changed completion count or ownership");
            }
            retry = true;
            if (plan.execute().download(host).launch() != 1) {
                throw new AssertionError("successful retry must be launch one");
            }
            for (int i = 0; i < SIZE; i++) {
                if (host.get(i) != i + 1) throw new AssertionError("retry output " + i);
            }
        }
        System.out.printf("CHECKED_QUIESCENCE_PASS origin=%s throwable=%s retry=%d%n",
                callerFails ? "caller" : "worker", throwableKind, SIZE);
    }

    public static void main(String[] args) throws InterruptedException {
        if (args.length != 2 || !(args[0].equals("caller") || args[0].equals("worker"))
                || !(args[1].equals("io") || args[1].equals("throwable"))) {
            throw new IllegalArgumentException("caller|worker io|throwable");
        }
        new ParallelCheckedThrowableQuiescenceTest(args[0].equals("caller"), args[1]).exercise();
    }
}

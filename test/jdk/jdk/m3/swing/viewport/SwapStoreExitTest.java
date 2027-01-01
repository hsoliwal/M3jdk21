/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A swap file that keeps its name while its store is open, as on Windows, is deleted
 *          when the store is collected without a close, and when the JVM ends without one:
 *          when main returns, at System.exit, for a store that is gone while the cleaner is
 *          busy, and while the cleaner is closing the file of a store that is gone
 * @modules java.base/java.io:+open
 *          java.desktop/jdk.m3.swing.viewport.engine.swap:+open
 * @library /test/lib
 * @run main/othervm -Djava.awt.headless=true SwapStoreExitTest
 */

import java.io.RandomAccessFile;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import jdk.m3.swing.viewport.engine.swap.FileSwapStore;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOps;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOpsSelector;
import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class SwapStoreExitTest {
    /** The store of a JVM that ends while the store is still in use. */
    private static FileSwapStore inUse;

    private static final String HOOK_WAITED = "the hook of the store waited for the cleaner";

    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            useAndEnd(args[0], Path.of(args[1]));
            return;
        }
        for (String end : new String[] {"return", "exit", "gone", "gone-at-exit",
                "cleaner-at-exit"}) {
            Path file = Path.of(end + ".swap").toAbsolutePath();
            OutputAnalyzer jvm = ProcessTools.executeTestJava(
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.desktop/jdk.m3.swing.viewport.engine.swap=ALL-UNNAMED",
                    "-Djava.awt.headless=true", "SwapStoreExitTest", end, file.toString());
            jvm.shouldHaveExitValue(0);
            jvm.shouldContain("named " + file);
            if (Files.exists(file)) {
                throw new AssertionError("the swap file is still there after the JVM ended ("
                        + end + "): " + file);
            }
            if (end.equals("cleaner-at-exit")) {
                jvm.shouldContain(HOOK_WAITED);
            }
        }
    }

    /** Writes a record to a store whose file keeps its name and ends the JVM without close(). */
    private static void useAndEnd(String end, Path file) throws Exception {
        Constructor<FileSwapStore> keepsName = FileSwapStore.class.getDeclaredConstructor(
                Path.class, SwapPageBinaryOps.class, boolean.class);
        keepsName.setAccessible(true);
        FileSwapStore store =
                keepsName.newInstance(file, SwapPageBinaryOpsSelector.select(null), false);
        Field cleanerField = Class.forName(FileSwapStore.class.getName() + "$NamedFile")
                .getDeclaredField("CLEANER");
        cleanerField.setAccessible(true);
        Cleaner cleanup = (Cleaner) cleanerField.get(null);
        byte[] record = {1, 2, 3};
        long id = store.reserve(record.length);
        store.write(Map.of(id, record), null);
        System.out.println(Files.exists(file) ? "named " + file : "no name: " + file);
        switch (end) {
            case "return" -> inUse = store;
            case "exit" -> {
                inUse = store;
                System.exit(0);
            }
            case "gone" -> {
                // The cleaner deletes the file of a store that is collected without close().
                WeakReference<FileSwapStore> collected = new WeakReference<>(store);
                store = null;
                waitFor(() -> collected.get() == null, "the store to be collected");
                waitFor(() -> !Files.exists(file),
                        "the cleaner to delete the file of a collected store: " + file);
            }
            case "gone-at-exit" -> {
                // With the cleaner busy, the hook deletes the file of a store that is gone.
                CountDownLatch never = new CountDownLatch(1);
                AtomicBoolean busy = new AtomicBoolean();
                cleanup.register(new Object(), () -> {
                    busy.set(true);
                    try {
                        never.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                waitFor(busy::get, "the cleaner to be busy");
                WeakReference<FileSwapStore> collected = new WeakReference<>(store);
                store = null;
                waitFor(() -> collected.get() == null, "the store to be collected");
                if (!Files.exists(file)) {
                    throw new AssertionError("deleted while the cleaner was busy: " + file);
                }
            }
            case "cleaner-at-exit" -> {
                // The JVM ends while the cleaner is in RandomAccessFile.close for a store that is
                // gone: the test holds the lock that close takes. A hook of the test lets it go
                // once the hook of the store waits; if that hook ends without waiting, the lock
                // stays held, and the JVM ends before the cleaner can delete the file.
                Field data = FileSwapStore.class.getDeclaredField("data");
                data.setAccessible(true);
                Field closeLock = RandomAccessFile.class.getDeclaredField("closeLock");
                closeLock.setAccessible(true);
                Object lock = closeLock.get(data.get(store));
                Thread cleaner = cleanerThread(cleanup);
                CountDownLatch held = new CountDownLatch(1);
                CountDownLatch letGo = new CountDownLatch(1);
                Thread holder = new Thread(() -> {
                    synchronized (lock) {
                        held.countDown();
                        try {
                            letGo.await(30, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }, "holds closeLock");
                holder.setDaemon(true);
                holder.start();
                held.await();
                WeakReference<FileSwapStore> collected = new WeakReference<>(store);
                store = null;
                waitFor(() -> collected.get() == null, "the store to be collected");
                waitFor(() -> cleaner.getState() == Thread.State.BLOCKED && inClose(cleaner),
                        "the cleaner to wait in RandomAccessFile.close");
                if (!Files.exists(file)) {
                    throw new AssertionError("deleted while close was held: " + file);
                }
                Runtime.getRuntime().addShutdownHook(
                        new Thread(() -> letGoOnceTheHookWaits(letGo), "lets closeLock go"));
            }
            default -> throw new IllegalArgumentException(end);
        }
    }

    /** The thread of the store's cleaner, from an action that it runs. */
    private static Thread cleanerThread(Cleaner cleanup) throws InterruptedException {
        AtomicReference<Thread> thread = new AtomicReference<>();
        cleanup.register(new Object(), () -> thread.set(Thread.currentThread()));
        waitFor(() -> thread.get() != null, "the cleaner to run an action");
        return thread.get();
    }

    private static boolean inClose(Thread thread) {
        for (StackTraceElement frame : thread.getStackTrace()) {
            if (frame.getClassName().equals("java.io.RandomAccessFile")
                    && frame.getMethodName().equals("close")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lets closeLock go once the hook of the store waits (blocked or waiting), and not at all if
     * that hook ends without waiting or is not seen waiting within 10 seconds.
     */
    private static void letGoOnceTheHookWaits(CountDownLatch letGo) {
        long end = System.nanoTime() + 10_000_000_000L;
        boolean seen = false;
        while (System.nanoTime() - end < 0) {
            Thread hook = null;
            for (Thread thread : Thread.getAllStackTraces().keySet()) {
                if (thread.getName().equals("FileSwapStore files")) {
                    hook = thread;
                }
            }
            if (hook != null) {
                seen = true;
                Thread.State state = hook.getState();
                if (state == Thread.State.BLOCKED || state == Thread.State.WAITING) {
                    System.out.println(HOOK_WAITED);
                    letGo.countDown();
                    return;
                }
            } else if (seen) {
                System.out.println("the hook of the store ended without waiting");
                return;
            }
            LockSupport.parkNanos(1_000_000L);
        }
        System.out.println("the hook of the store was not seen waiting");
    }

    /** Calls System.gc() until the condition holds, for at most 10 seconds. */
    private static void waitFor(BooleanSupplier done, String what) throws InterruptedException {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() - end > 0) {
                throw new AssertionError("waited 10 s for " + what);
            }
            System.gc();
            Thread.sleep(20);
        }
    }
}

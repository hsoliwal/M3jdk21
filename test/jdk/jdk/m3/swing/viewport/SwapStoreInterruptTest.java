/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A thread that is interrupted while it uses a swap file reads and writes its records
 *          and leaves the file open for the other threads, with the public API only, as on a
 *          stock JDK 21; the file goes with its store; page operations that fail or have no
 *          library are not chosen
 * @modules java.desktop/jdk.m3.swing.viewport.engine.swap
 * @run main/othervm -Djava.awt.headless=true SwapStoreInterruptTest
 */

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import jdk.m3.swing.viewport.engine.swap.FileSwapStore;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOps;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOpsSelector;

public class SwapStoreInterruptTest {
    private static final int READS = 2_000;

    public static void main(String[] args) throws Exception {
        Path file = Path.of("records.swap").toAbsolutePath();
        FileSwapStore store = new FileSwapStore(file, SwapPageBinaryOpsSelector.select(null));
        try (store) {
            interruptedThreadUsesStore(store);
            interruptsDuringReads(store);
        }
        check(Files.exists(file), false, "the file after the end of its store");
        check(Object.class.getModule().isExported("sun.nio.ch", FileSwapStore.class.getModule()),
                false, "sun.nio.ch exported to the module of the store");
        SwapPageBinaryOps java = SwapPageBinaryOpsSelector.java();
        check(SwapPageBinaryOpsSelector.select(failing(new UnsatisfiedLinkError("copy"))), java,
                "operations without a library");
        check(SwapPageBinaryOpsSelector.select(failing(new IllegalStateException())), java,
                "operations that fail");
        check(SwapPageBinaryOpsSelector.select(java).id(), "parity(java)", "working operations");
    }

    private static SwapPageBinaryOps failing(Throwable failure) {
        InvocationHandler handler = (proxy, method, args) -> {
            throw failure;
        };
        return (SwapPageBinaryOps) Proxy.newProxyInstance(
                SwapStoreInterruptTest.class.getClassLoader(),
                new Class<?>[] {SwapPageBinaryOps.class}, handler);
    }

    private static void interruptedThreadUsesStore(FileSwapStore store) throws Exception {
        byte[] first = {1, 2, 3, 4};
        byte[] second = new byte[10_000];
        Arrays.fill(second, (byte) 7);
        long firstId = store.reserve(first.length);
        long secondId = store.reserve(second.length);
        store.write(Map.of(firstId, first), null);

        Thread.currentThread().interrupt();
        byte[] read = store.read(firstId);
        store.write(Map.of(secondId, second), null);
        long[] ids = store.ids(-1, 10);
        check(Thread.interrupted(), true, "the interrupt after the calls");

        check(Arrays.equals(read, first), true, "the record read by an interrupted thread");
        check(ids.length, 2, "the records found by an interrupted thread");
        check(Arrays.equals(store.read(secondId), second), true,
                "the record written by an interrupted thread");
        store.release(firstId);
        check(store.read(firstId) == null, true, "a released record is absent");
    }

    /** One thread reads while it is interrupted again and again; another one reads along. */
    private static void interruptsDuringReads(FileSwapStore store) throws Exception {
        byte[] record = new byte[100_000];
        Arrays.fill(record, (byte) 9);
        long id = store.reserve(record.length);
        store.write(Map.of(id, record), null);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Runnable reads = () -> {
            try {
                for (int read = 0; read < READS; read++) {
                    check(Arrays.equals(store.read(id), record), true, "record in read " + read);
                    Thread.interrupted();
                }
            } catch (Throwable thrown) {
                failure.compareAndSet(null, thrown);
            }
        };
        Thread interrupted = Thread.ofPlatform().start(reads);
        Thread other = Thread.ofPlatform().start(reads);
        while (interrupted.isAlive()) {
            interrupted.interrupt();
            Thread.sleep(1);
        }
        other.join();
        if (failure.get() != null) {
            throw new AssertionError("a read failed", failure.get());
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

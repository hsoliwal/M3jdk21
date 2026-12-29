/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The spill files of a paged array are deleted at close, when the array is collected
 *          without a close, and when the JVM ends without one: when main returns, at
 *          System.exit, at System.exit from a codec in the middle of a spill, and for an
 *          array that is gone while the cleaner is busy
 * @modules jdk.m3.collections/jdk.internal.m3.collections:+open
 * @library /test/lib
 * @run main/othervm PagedArrayExitTest
 */

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import jdk.internal.m3.collections.MemoryPressure;
import jdk.internal.m3.collections.PagedArray;
import jdk.test.lib.Utils;
import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class PagedArrayExitTest {
    /** The array of a JVM that ends while the array is still in use. */
    private static PagedArray<String> inUse;

    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            useAndEnd(args[0], Path.of(args[1]));
            return;
        }
        for (String end : new String[] {"close", "gone", "return", "exit", "exit-in-spill",
                "gone-at-exit"}) {
            Path dir = Files.createDirectory(Path.of(end).toAbsolutePath());
            OutputAnalyzer jvm = endedJvm(end, dir);
            jvm.shouldHaveExitValue(0);
            jvm.shouldContain("spilled to 2 page files");
            if (end.equals("exit-in-spill")) {
                jvm.shouldMatch("in a spill: \\[.*\\.tmp.*\\]");
            }
            List<Path> left = list(dir);
            if (!left.isEmpty()) {
                throw new AssertionError("spill files are still there after the JVM ended ("
                        + end + "): " + left);
            }
        }
    }

    /** Runs a JVM that spills an array and ends in the given way, for a bounded time. */
    private static OutputAnalyzer endedJvm(String end, Path dir) throws Exception {
        ProcessBuilder pb = ProcessTools.createTestJavaProcessBuilder(
                "--add-exports=jdk.m3.collections/jdk.internal.m3.collections=ALL-UNNAMED",
                "--add-opens=jdk.m3.collections/jdk.internal.m3.collections=ALL-UNNAMED",
                "PagedArrayExitTest", end, dir.toString());
        Path log = Path.of(end + ".log").toAbsolutePath();
        pb.redirectErrorStream(true).redirectOutput(log.toFile());
        Process jvm = pb.start();
        boolean ended = jvm.waitFor(Utils.adjustTimeout(60_000), TimeUnit.MILLISECONDS);
        if (!ended) {
            jvm.destroyForcibly().waitFor();
        }
        String output = Files.readString(log);
        System.out.println("[" + end + "]\n" + output);
        if (!ended) {
            throw new AssertionError("the JVM did not end (" + end + ")");
        }
        return new OutputAnalyzer(output, "", jvm.exitValue());
    }

    /** Spills an array to dir and ends the JVM, or drops the array, without close(). */
    private static void useAndEnd(String end, Path dir) throws Exception {
        PagedArray<String> array = spilled(dir);
        switch (end) {
            case "close" -> {
                array.close();
                expectNoFiles(dir, "close");
            }
            case "gone" -> {
                // The cleaner deletes the files of an array that is collected without close().
                WeakReference<PagedArray<String>> collected = new WeakReference<>(array);
                array = null;
                waitFor(() -> collected.get() == null, "the array to be collected");
                waitFor(() -> list(dir).isEmpty(),
                        "the cleaner to delete the files of a collected array");
            }
            case "return" -> inUse = array;
            case "exit" -> {
                inUse = array;
                System.exit(0);
            }
            case "exit-in-spill" -> {
                // The codec ends the JVM while it writes "exit": the thread holds the lock of
                // the array, and the spill has its .tmp file.
                inUse = array;
                array.add("exit");
                array.add("after");
                throw new AssertionError("the codec did not end the JVM");
            }
            case "gone-at-exit" -> {
                // With the cleaner busy, the hook deletes the files of an array that is gone.
                CountDownLatch never = new CountDownLatch(1);
                AtomicBoolean busy = new AtomicBoolean();
                cleanerOfArrays().register(new Object(), () -> {
                    busy.set(true);
                    try {
                        never.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                waitFor(busy::get, "the cleaner to be busy");
                WeakReference<PagedArray<String>> collected = new WeakReference<>(array);
                array = null;
                waitFor(() -> collected.get() == null, "the array to be collected");
                if (list(dir).isEmpty()) {
                    throw new AssertionError("deleted while the cleaner was busy: " + dir);
                }
            }
            default -> throw new IllegalArgumentException(end);
        }
    }

    /** An array of one value per page and one resident page, with two pages on disk. */
    private static PagedArray<String> spilled(Path dir) throws IOException {
        MemoryPressure.Snapshot calm = new MemoryPressure.Snapshot(1L << 30, 0, 0, -1, -1);
        PagedArray<String> array = new PagedArray<>(dir, 1, 64, 0, 0, 1 << 20, codec(dir),
                () -> calm, 1);
        array.add("a");
        array.add("b");
        array.add("c");
        List<Path> files = list(dir);
        if (files.size() != 2 || !files.stream().allMatch(f -> f.toString().endsWith(".page"))) {
            throw new AssertionError("expected two page files: " + files);
        }
        System.out.println("spilled to 2 page files: " + files);
        return array;
    }

    /** Strings, except that writing "exit" ends the JVM in the middle of a spill. */
    private static PagedArray.Codec<String> codec(Path dir) {
        PagedArray.Codec<String> strings = PagedArray.strings(16);
        return new PagedArray.Codec<>() {
            @Override
            public void write(DataOutput out, String value) throws IOException {
                if (value.equals("exit")) {
                    System.out.println("in a spill: " + list(dir));
                    System.exit(0);
                }
                strings.write(out, value);
            }

            @Override
            public String read(DataInput in) throws IOException {
                return strings.read(in);
            }
        };
    }

    /** The cleaner of the array files, a private field of the array's holder of files. */
    private static Cleaner cleanerOfArrays() throws ReflectiveOperationException {
        Class<?> holder = Class.forName("jdk.internal.m3.collections.PagedArray$SpillFiles");
        Field cleaner = holder.getDeclaredField("CLEANER");
        cleaner.setAccessible(true);
        return (Cleaner) cleaner.get(null);
    }

    private static void expectNoFiles(Path dir, String when) {
        List<Path> left = list(dir);
        if (!left.isEmpty()) {
            throw new AssertionError("spill files are still there after " + when + ": " + left);
        }
    }

    private static List<Path> list(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

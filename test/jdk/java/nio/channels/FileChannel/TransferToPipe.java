/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

/*
 * @test
 * @bug 8310902
 * @summary FileChannel.transferTo sends a file to a pipe without copying it through the heap,
 *          and close and interrupt end a transfer that waits for room in the pipe
 * @requires os.family == "linux"
 * @modules jdk.management
 * @run junit/timeout=120 TransferToPipe
 */

import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.channels.Pipe;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class TransferToPipe {

    private static final int FILE_SIZE = 300_000;
    private static byte[] content;
    private static Path file;

    @BeforeAll
    static void setup() throws IOException {
        content = new byte[FILE_SIZE];
        new Random(8310902).nextBytes(content);
        file = Files.write(Files.createTempFile(Path.of("."), "source", "dat"), content);
    }

    /** All bytes arrive, from platform and virtual threads, for ranges of every kind. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sameContent(boolean virtual) throws Exception {
        int[][] ranges = {{0, 1}, {0, 4096}, {1, 4095}, {4095, 2}, {17, 8192}, {100, 50_000},
                {FILE_SIZE - 5, 5}, {0, FILE_SIZE}};
        for (int[] range : ranges) {
            Pipe pipe = Pipe.open();
            try (var sink = pipe.sink(); var source = pipe.source();
                    var in = FileChannel.open(file)) {
                var received = CompletableFuture.supplyAsync(() -> read(source, range[1]));
                run(virtual, () -> {
                    long position = range[0];
                    long end = position + range[1];
                    while (position < end) {
                        long n = in.transferTo(position, end - position, sink);
                        assertTrue(n > 0, "a blocking pipe took no bytes");
                        position += n;
                    }
                    return null;
                }).get();
                assertArrayEquals(Arrays.copyOfRange(content, range[0], range[0] + range[1]),
                        received.get());
                assertEquals(0, in.position());
            }
        }
    }

    /** Past the end of the file there is nothing to transfer. */
    @Test
    void endOfFile() throws Exception {
        Pipe pipe = Pipe.open();
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            assertEquals(0, in.transferTo(FILE_SIZE, 10, sink));
            assertEquals(0, in.transferTo(FILE_SIZE + 1, 10, sink));
            assertEquals(0, in.transferTo(0, 0, sink));
            assertEquals(3, in.transferTo(FILE_SIZE - 3, 10, sink));
        }
    }

    /** A non-blocking pipe takes what it has room for, then nothing. */
    @Test
    void nonBlocking() throws Exception {
        Pipe pipe = Pipe.open();
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            sink.configureBlocking(false);
            int sent = 0;
            for (long n; (n = in.transferTo(sent, FILE_SIZE - sent, sink)) > 0; ) {
                sent += (int) n;
            }
            assertTrue(sent > 0 && sent < FILE_SIZE, "sent " + sent);
            assertArrayEquals(Arrays.copyOf(content, sent), read(source, sent));
            assertTrue(in.transferTo(sent, 1, sink) == 1, "there is room again");
            assertTrue(sink.isOpen() && in.isOpen());
        }
    }

    /** The bytes do not pass through an array, so their number does not show in the heap. */
    @Test
    void allocation() throws Exception {
        long few = allocated(10);
        long many = allocated(8000);
        assertTrue(many - few < 2000, "10 bytes: " + few + ", 8000 bytes: " + many);
    }

    private static long allocated(int count) throws Exception {
        var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        Pipe pipe = Pipe.open();
        long least = Long.MAX_VALUE;
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            for (int i = 0; i < 50; i++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long n = in.transferTo(0, count, sink);
                least = Math.min(least, threads.getCurrentThreadAllocatedBytes() - before);
                assertEquals(count, n);
                read(source, count);
            }
        }
        return least;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptBlockedTransfer(boolean virtual) throws Exception {
        Pipe pipe = fullPipe();
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            var interrupted = new CompletableFuture<Boolean>();
            var transfer = new FutureTask<>(() -> {
                try {
                    return in.transferTo(0, FILE_SIZE, sink);
                } finally {
                    interrupted.complete(Thread.currentThread().isInterrupted());
                }
            });
            Thread thread = start(virtual, transfer);
            awaitBlocked(thread, virtual);
            thread.interrupt();
            assertEquals(ClosedByInterruptException.class, failure(transfer));
            assertTrue(interrupted.get(), "the interrupt status is kept");
            assertFalse(in.isOpen());
            assertFalse(sink.isOpen());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void closePipeDuringBlockedTransfer(boolean virtual) throws Exception {
        Pipe pipe = fullPipe();
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            var transfer = new FutureTask<>(() -> in.transferTo(0, FILE_SIZE, sink));
            awaitBlocked(start(virtual, transfer), virtual);
            sink.close();
            assertEquals(AsynchronousCloseException.class, failure(transfer));
            assertTrue(in.isOpen());
            assertThrows(ClosedChannelException.class, () -> in.transferTo(0, 1, sink));
            // the write end is really closed: the reader gets to the end of the stream
            ByteBuffer rest = ByteBuffer.allocate(1 << 20);
            while (source.read(rest) >= 0) {
                assertTrue(rest.hasRemaining());
            }
        }
    }

    @Test
    void closeFileDuringBlockedTransfer() throws Exception {
        Pipe pipe = fullPipe();
        try (var sink = pipe.sink(); var source = pipe.source(); var in = FileChannel.open(file)) {
            var transfer = new FutureTask<>(() -> in.transferTo(0, FILE_SIZE, sink));
            awaitBlocked(start(false, transfer), false);
            in.close();
            assertEquals(AsynchronousCloseException.class, failure(transfer));
            assertTrue(sink.isOpen());
            // the pipe can still be used
            read(source, 4096);
            assertEquals(1, sink.write(ByteBuffer.allocate(1)));
        }
    }

    /** A pipe that blocks the next write. */
    private static Pipe fullPipe() throws IOException {
        Pipe pipe = Pipe.open();
        pipe.sink().configureBlocking(false);
        while (pipe.sink().write(ByteBuffer.allocate(4096)) > 0) {
        }
        pipe.sink().configureBlocking(true);
        return pipe;
    }

    private static <T> FutureTask<T> run(boolean virtual, java.util.concurrent.Callable<T> task) {
        var future = new FutureTask<>(task);
        start(virtual, future);
        return future;
    }

    private static Thread start(boolean virtual, Runnable task) {
        return virtual ? Thread.startVirtualThread(task) : Thread.ofPlatform().start(task);
    }

    /** Waits until the thread is in the system call, or is parked if it is virtual. */
    private static void awaitBlocked(Thread thread, boolean virtual) throws InterruptedException {
        long start = System.nanoTime();
        while (virtual ? thread.getState() != Thread.State.WAITING : !inNativeTransfer(thread)) {
            assertTrue(thread.isAlive(), "the transfer did not wait for room in the pipe");
            assertTrue(System.nanoTime() - start < 60_000_000_000L, "no direct transfer, but "
                    + Arrays.toString(thread.getStackTrace()));
            Thread.sleep(5);
        }
        Thread.sleep(50);
    }

    private static boolean inNativeTransfer(Thread thread) {
        StackTraceElement[] stack = thread.getStackTrace();
        return stack.length > 0 && stack[0].getMethodName().equals("transferTo0");
    }

    private static Class<?> failure(FutureTask<?> task) {
        return assertThrows(ExecutionException.class, task::get).getCause().getClass();
    }

    private static byte[] read(Pipe.SourceChannel source, int count) {
        try {
            ByteBuffer bytes = ByteBuffer.allocate(count);
            while (bytes.hasRemaining() && source.read(bytes) >= 0) {
            }
            return Arrays.copyOf(bytes.array(), bytes.position());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}

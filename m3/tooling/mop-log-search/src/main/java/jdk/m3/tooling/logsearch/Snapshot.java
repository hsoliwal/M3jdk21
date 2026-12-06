/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import java.nio.ByteBuffer;
import org.apache.lucene.store.ByteBuffersDataOutput;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.store.IOContext;
import org.apache.lucene.store.NIOFSDirectory;
import org.apache.lucene.store.SingleInstanceLockFactory;

/**
 * Persists a RAM index ({@link ByteBuffersDirectory}) as an {@link FSDirectory} copy and loads such a
 * copy back into RAM. Only index files are copied (never {@code write.lock}); the target directory's
 * previous regular files are removed first. {@link NIOFSDirectory} is used: {@code FSDirectory.open}
 * selects MMapDirectory, whose Java 21 provider (MemorySegmentIndexInputProvider, a multi-release
 * class) jdk.m3.search does not carry, so its class initialization throws LinkageError.
 */
final class Snapshot {
    private static final String LOCK = "write.lock";

    private Snapshot() {
    }

    static List<String> save(Directory ram, Path dir) throws IOException {
        Files.createDirectories(dir);
        try (Stream<Path> old = Files.list(dir)) {
            old.filter(Files::isRegularFile).forEach(Snapshot::delete);
        }
        List<String> names = files(ram);
        try (FSDirectory fs = new NIOFSDirectory(dir)) {
            names.forEach(n -> copy(fs, ram, n));
            fs.sync(names);
            fs.syncMetaData();
        }
        return names;
    }

    /**
     * RAM directory whose blocks are direct (off-heap) ByteBuffers: the index stays in RAM but outside
     * the Java heap, so young collections never copy index bytes (measured: G1 young pauses of 4-9 s
     * with on-heap blocks at 80 threads). Needs {@code -XX:MaxDirectMemorySize}.
     */
    static ByteBuffersDirectory ram() {
        return ram(System.getProperty("logsearch.ram", "direct"));
    }

    /** {@code heap}: Lucene's default on-heap blocks; {@code direct}: off-heap blocks of 64 KiB to 64 MiB. */
    static ByteBuffersDirectory ram(String kind) {
        return "heap".equals(kind) ? new ByteBuffersDirectory()
                : new ByteBuffersDirectory(new SingleInstanceLockFactory(),
                () -> new ByteBuffersDataOutput(16, ByteBuffersDataOutput.DEFAULT_MAX_BITS_PER_BLOCK,
                        ByteBuffer::allocateDirect, ByteBuffersDataOutput.NO_REUSE),
                ByteBuffersDirectory.OUTPUT_AS_MANY_BUFFERS);
    }

    static ByteBuffersDirectory load(Path dir) throws IOException {
        ByteBuffersDirectory ram = ram();
        try (FSDirectory fs = new NIOFSDirectory(dir)) {
            files(fs).forEach(n -> copy(ram, fs, n));
        }
        return ram;
    }

    static long bytes(Directory d) throws IOException {
        return files(d).stream().mapToLong(n -> length(d, n)).sum();
    }

    private static List<String> files(Directory d) throws IOException {
        return Arrays.stream(d.listAll()).filter(n -> !LOCK.equals(n)).sorted().toList();
    }

    private static long length(Directory d, String name) {
        try {
            return d.fileLength(name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void copy(Directory to, Directory from, String name) {
        try {
            to.copyFrom(from, name, name, IOContext.DEFAULT);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path p) {
        try {
            Files.delete(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

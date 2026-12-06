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
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.store.IOContext;
import org.apache.lucene.store.NIOFSDirectory;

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

    static ByteBuffersDirectory load(Path dir) throws IOException {
        ByteBuffersDirectory ram = new ByteBuffersDirectory();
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

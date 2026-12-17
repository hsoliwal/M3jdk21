/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Only the owner can open the swap file of a store, and a store does not use a file
 *          or a link that is already there
 * @modules java.desktop/jdk.m3.swing.viewport.engine.swap
 * @run main/othervm -Djava.awt.headless=true SwapStorePermissionTest
 */

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Map;

import jdk.m3.swing.viewport.engine.swap.FileSwapStore;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOpsSelector;

public class SwapStorePermissionTest {
    private static final Path DESCRIPTORS = Path.of("/proc/self/fd");

    public static void main(String[] args) throws Exception {
        Path file = Path.of("owner.swap").toAbsolutePath();
        try (FileSwapStore store = open(file)) {
            byte[] record = {1, 2, 3};
            long id = store.reserve(record.length);
            store.write(Map.of(id, record), null);
            check(Arrays.equals(store.read(id), record), true, "the record");
            if (Files.isDirectory(DESCRIPTORS)) {
                check(permissions(file), "rw-------", "the permissions of the swap file");
            }
        }
        check(Files.exists(file), false, "the file after the end of its store");

        byte[] content = {4, 5};
        refused(Files.write(file, content));
        check(Arrays.equals(Files.readAllBytes(file), content), true, "the existing file");
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Path target = Path.of("target").toAbsolutePath();
            refused(Files.createSymbolicLink(Path.of("link.swap").toAbsolutePath(), target));
            check(Files.exists(target), false, "the target of a link");
        }
    }

    /** The file has no name any more while its store is open, but its descriptor leads to it. */
    private static String permissions(Path file) throws IOException {
        try (DirectoryStream<Path> descriptors = Files.newDirectoryStream(DESCRIPTORS)) {
            for (Path descriptor : descriptors) {
                // The descriptor of the directory itself is closed again after this loop.
                if (Files.isRegularFile(descriptor)
                        && Files.readSymbolicLink(descriptor).toString().startsWith(file + "")) {
                    return PosixFilePermissions.toString(Files.getPosixFilePermissions(descriptor));
                }
            }
        }
        throw new AssertionError("no descriptor of " + file);
    }

    private static void refused(Path file) throws Exception {
        try (FileSwapStore store = open(file)) {
            throw new AssertionError("used an existing file: " + store);
        } catch (FileAlreadyExistsException expected) {
            // The store must create its file.
        }
    }

    private static FileSwapStore open(Path file) throws Exception {
        return new FileSwapStore(file, SwapPageBinaryOpsSelector.select(null));
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

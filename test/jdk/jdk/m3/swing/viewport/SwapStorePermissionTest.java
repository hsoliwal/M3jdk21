/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Only the owner can open the swap file of a store, a store does not use a file or a
 *          link that is already there, and an Error after the store made its file leaves no file
 * @modules java.desktop/jdk.m3.swing.viewport.engine.swap:+open
 * @run main/othervm -Djava.awt.headless=true SwapStorePermissionTest
 * @run main/othervm -Djava.awt.headless=true -Djava.security.manager=allow
 *      SwapStorePermissionTest error
 */

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.Permission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jdk.m3.swing.viewport.engine.swap.FileSwapStore;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOps;
import jdk.m3.swing.viewport.engine.swap.SwapPageBinaryOpsSelector;

public class SwapStorePermissionTest {
    private static final Path DESCRIPTORS = Path.of("/proc/self/fd");

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("error")) {
            errorLeavesNoFile();
            return;
        }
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

    /**
     * An Error thrown after the store made its file reaches the caller as it was thrown, and the
     * file is gone and no longer open. A security manager throws it from the check that the open
     * of the file makes; for a file without a name while open, from the check that the delete of
     * the name makes; and for a file that keeps its name, from the check made when the first such
     * store adds the shutdown hook that deletes these files.
     */
    @SuppressWarnings("removal")
    private static void errorLeavesNoFile() throws Exception {
        Constructor<FileSwapStore> constructor = FileSwapStore.class.getDeclaredConstructor(
                Path.class, SwapPageBinaryOps.class, boolean.class);
        constructor.setAccessible(true);
        SwapPageBinaryOps ops = SwapPageBinaryOpsSelector.select(null);
        boolean posix = Path.of(".").getFileSystem().supportedFileAttributeViews()
                .contains("posix");
        ErrorOnce manager = new ErrorOnce();
        System.setSecurityManager(manager);
        List<String> failures = new ArrayList<>();
        attempt(constructor, ops, manager, "open-error.swap", false, "read", failures);
        if (posix) {
            attempt(constructor, ops, manager, "delete-error.swap", true, "delete", failures);
        }
        // Last: after its initializer failed, the class that keeps named files cannot be used.
        attempt(constructor, ops, manager, "hook-error.swap", false, "shutdownHooks", failures);
        if (!failures.isEmpty()) throw new AssertionError(failures);
    }

    /** Makes a store whose manager throws its Error once from the {@code check} it makes. */
    private static void attempt(Constructor<FileSwapStore> constructor, SwapPageBinaryOps ops,
            ErrorOnce manager, String name, boolean noName, String check, List<String> failures)
            throws Exception {
        Path file = Path.of(name).toAbsolutePath();
        Error error = new Error("test error for " + file);
        manager.arm(file.toString(), check, error);
        try {
            constructor.newInstance(file, ops, noName).close();
            failures.add(file + ": no Error");
        } catch (InvocationTargetException e) {
            if (e.getCause() != error) failures.add(file + ": " + e.getCause());
        }
        if (!manager.disarm()) failures.add(file + ": the Error was not thrown");
        if (Files.exists(file)) failures.add(file + ": the file is still there");
        if (Files.isDirectory(DESCRIPTORS) && isOpen(file)) {
            failures.add(file + ": the file is still open");
        }
    }

    /** Whether a descriptor of this JVM still leads to {@code file}. */
    private static boolean isOpen(Path file) throws IOException {
        try (DirectoryStream<Path> descriptors = Files.newDirectoryStream(DESCRIPTORS)) {
            for (Path descriptor : descriptors) {
                if (Files.isRegularFile(descriptor)
                        && Files.readSymbolicLink(descriptor).toString().startsWith(file + "")) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Allows everything, and throws its Error once from the read or delete check of its file, or
     * from the check of a runtime permission such as {@code shutdownHooks}.
     */
    @SuppressWarnings("removal")
    private static final class ErrorOnce extends SecurityManager {
        private volatile String file;
        private volatile String check;
        private volatile Error error;
        private volatile boolean thrown;

        void arm(String file, String check, Error error) {
            this.file = file;
            this.check = check;
            this.thrown = false;
            this.error = error;
        }

        /** Throws nothing more; returns whether the Error was thrown. */
        boolean disarm() {
            error = null;
            return thrown;
        }

        @Override
        public void checkPermission(Permission permission) {
            if (permission instanceof RuntimePermission) {
                fire(null, permission.getName()); // not a check of one file
            }
        }

        @Override
        public void checkPermission(Permission permission, Object context) {
        }

        @Override
        public void checkRead(String name) {
            fire(name, "read");
        }

        @Override
        public void checkDelete(String name) {
            fire(name, "delete");
        }

        private void fire(String name, String made) {
            Error armed = error;
            if (armed != null && made.equals(check) && (name == null || name.equals(file))) {
                error = null;
                thrown = true;
                throw armed;
            }
        }
    }

    private static void check(Object actual, Object expected, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": " + actual + " instead of " + expected);
        }
    }
}

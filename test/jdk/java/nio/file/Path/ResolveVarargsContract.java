/*
 * Copyright 2026 Hitesh Soliwal and contributors.
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @bug 8262742
 * @summary Varargs resolution follows each returned Path and the provider's single-element rules
 * @library ../Files
 * @modules jdk.zipfs
 * @run main ResolveVarargsContract
 */

import java.lang.reflect.Method;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.ProviderMismatchException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ResolveVarargsContract {
    public static void main(String[] args) throws Exception {
        for (Class<?> element : List.of(Path.class, String.class)) {
            Method method = Path.class.getMethod("resolve", element, element.arrayType());
            check(method.isDefault() && method.isVarArgs() && method.getReturnType() == Path.class,
                    "incorrect public method contract: " + method);
        }

        FileSystem host = FileSystems.getDefault();
        exercise(host);
        FileSystem wrapped = PassThroughFileSystem.create();
        exercise(wrapped);
        checkDispatch(wrapped);

        Path directory = Files.createTempDirectory("resolve-varargs");
        Path archive = directory.resolve("test.zip");
        try {
            try (FileSystem zip = FileSystems.newFileSystem(archive, Map.of("create", "true"))) {
                exercise(zip);
                Path zipPath = zip.getPath("b");
                expect(ProviderMismatchException.class,
                        () -> wrapped.getPath("base").resolve(wrapped.getPath("a"), zipPath));
            }
        } finally {
            Files.deleteIfExists(archive);
            Files.delete(directory);
        }
    }

    private static void exercise(FileSystem fs) {
        Path root = fs.getRootDirectories().iterator().next();
        List<String> parts = new ArrayList<>(List.of("", "a", "..", root.toString(),
                root.resolve("abs").toString(), "x.y"));
        try {
            fs.getPath("é");
            parts.add("é");
        } catch (InvalidPathException unavailable) {
            Path base = fs.getPath("base");
            expect(InvalidPathException.class, () -> base.resolve("a").resolve("é"));
            expect(InvalidPathException.class, () -> base.resolve("a", "é"));
        }
        for (Path base : List.of(fs.getPath(""), fs.getPath("base"), root)) {
            for (String first : parts) {
                Path firstPath = fs.getPath(first);
                check(base.resolve(first, new String[0]).equals(base.resolve(first)),
                        "empty String array");
                check(base.resolve(firstPath, new Path[0]).equals(base.resolve(firstPath)),
                        "empty Path array");
                for (String second : parts) {
                    for (String third : parts) {
                        Path slow = base.resolve(first).resolve(second).resolve(third);
                        check(base.resolve(first, second, third).equals(slow),
                                "String resolve differs from iterative resolve: " + slow);
                        Path p2 = fs.getPath(second);
                        Path p3 = fs.getPath(third);
                        check(base.resolve(firstPath, p2, p3).equals(
                                base.resolve(firstPath).resolve(p2).resolve(p3)),
                                "Path resolve differs from iterative resolve: " + slow);
                    }
                }
            }
        }
    }

    private static void checkDispatch(FileSystem fs) {
        List<String> calls = new ArrayList<>();
        Path base = new RecordingPath(fs, Path.of("base"), calls);
        Path first = fs.getPath("a");
        Path second = fs.getPath("b");
        Path third = fs.getPath("c");
        check(base.resolve("a", "b", "c").equals(base.resolve(first, second, third)),
                "wrapped provider returned different results");
        checkCalls(calls, "base:S:a", "a:S:b", "b:S:c", "base:P:a", "a:P:b", "b:P:c");

        expect(NullPointerException.class, () -> base.resolve("a", (String[]) null));
        checkCalls(calls, "base:S:a");
        expect(NullPointerException.class, () -> base.resolve(first, (Path[]) null));
        checkCalls(calls, "base:P:a");
        expect(NullPointerException.class, () -> base.resolve("a", null, "unvisited"));
        checkCalls(calls, "base:S:a", "a:S:null");
        expect(NullPointerException.class, () -> base.resolve(first, null, third));
        checkCalls(calls, "base:P:a", "a:P:null");
        expect(InvalidPathException.class, () -> base.resolve("a", "\0", "unvisited"));
        checkCalls(calls, "base:S:a", "a:S:\0");
        expect(ProviderMismatchException.class,
                () -> base.resolve(Path.of("foreign"), (Path[]) null));
        checkCalls(calls, "base:P:foreign");
    }

    private static final class RecordingPath extends PassThroughFileSystem.PassThroughPath {
        private final List<String> calls;

        RecordingPath(FileSystem fs, Path delegate, List<String> calls) {
            super(fs, delegate);
            this.calls = calls;
        }

        @Override
        public Path resolve(String other) {
            calls.add(getFileName() + ":S:" + other);
            return next(super.resolve(other));
        }

        @Override
        public Path resolve(Path other) {
            calls.add(getFileName() + ":P:" + other);
            return next(super.resolve(other));
        }

        private RecordingPath next(Path result) {
            return new RecordingPath(getFileSystem(), PassThroughFileSystem.unwrap(result), calls);
        }
    }

    private static void checkCalls(List<String> calls, String... expected) {
        check(calls.equals(List.of(expected)), "unexpected calls " + calls);
        calls.clear();
    }

    private static void expect(Class<? extends RuntimeException> expected, Runnable run) {
        try {
            run.run();
        } catch (RuntimeException e) {
            if (expected.isInstance(e)) return;
            throw e;
        }
        throw new AssertionError("expected " + expected.getName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

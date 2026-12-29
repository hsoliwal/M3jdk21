/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file).
 */

/*
 * @test
 * @summary Bootstrap M3Object JNI fixtures search native path lists in order
 * @library /test/lib
 * @build jdk.test.lib.process.ProcessTools jdk.test.lib.process.OutputAnalyzer
 * @compile --patch-module java.base=${test.src} --add-reads java.base=ALL-UNNAMED M3ObjectNativeTest.java M3ObjectCacheNativeStressTest.java
 * @run main/othervm/native/timeout=240 M3ObjectNativeLibraryPathTest
 */

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import jdk.test.lib.process.OutputAnalyzer;
import jdk.test.lib.process.ProcessTools;

public class M3ObjectNativeLibraryPathTest {
    private static final String[] FIXTURES = {
            "M3ObjectNativeTest", "M3ObjectCacheNativeStressTest"
    };
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path classes = Path.of(System.getProperty("test.classes")).toAbsolutePath();
        Path nativePath = Path.of(System.getProperty("test.nativepath")).toAbsolutePath();
        Path root = Files.createTempDirectory(Path.of("").toAbsolutePath(),
                "m3-native-library-path-");
        for (String fixture : FIXTURES) {
            checkFixture(fixture, classes, nativePath, root.resolve(fixture));
        }
        System.out.println("M3ObjectNativeLibraryPathTest passed: " + checks + " child VMs");
    }

    private static void checkFixture(String fixture, Path classes,
                                     Path nativePath, Path root) throws Exception {
        String mapped = System.mapLibraryName(fixture);
        Path original = nativePath.resolve(mapped);
        if (!Files.isRegularFile(original)) {
            throw new AssertionError("missing installed native fixture: " + original);
        }
        Files.createDirectories(root);
        Path absentFirst = root.resolve("absent-first");
        Path absentLast = root.resolve("absent-last");
        Path real = Files.createDirectories(root.resolve("real"));
        Files.copy(original, real.resolve(mapped));
        Path spaced = Files.createDirectories(root.resolve("native directory with spaces"));
        Files.copy(original, spaced.resolve(mapped));
        Path invalid = Files.createDirectories(root.resolve("invalid"));
        Files.writeString(invalid.resolve(mapped), "not a native library\n");

        succeeds("single", fixture, classes, root, real.toString());
        succeeds("valid-first", fixture, classes, root,
                paths(real.toString(), invalid.toString(), absentLast.toString()));
        succeeds("valid-middle", fixture, classes, root,
                paths(absentFirst.toString(), real.toString(), absentLast.toString()));
        succeeds("valid-last", fixture, classes, root,
                paths(absentFirst.toString(), absentLast.toString(), real.toString()));
        succeeds("spaces", fixture, classes, root,
                paths(absentFirst.toString(), spaced.toString()));
        succeeds("relative", fixture, classes, root,
                paths("absent-relative", root.relativize(spaced).toString()));

        if (File.pathSeparatorChar == ';') {
            succeeds("windows-quoted-space", fixture, classes, root,
                    paths(absentFirst.toString(), '"' + spaced.toString() + '"'));
            Path semicolon = Files.createDirectories(root.resolve("native;directory"));
            Files.copy(original, semicolon.resolve(mapped));
            succeeds("windows-quoted-separator", fixture, classes, root,
                    paths(absentFirst.toString(), '"' + semicolon.toString() + '"'));
        } else {
            Path quoted = Files.createDirectories(root.resolve("native\"directory"));
            Files.copy(original, quoted.resolve(mapped));
            succeeds("unix-literal-quote", fixture, classes, root,
                    paths(absentFirst.toString(), quoted.toString()));
        }

        // The child working directory is the independent oracle for empty entries.
        Files.copy(original, root.resolve(mapped));
        succeeds("empty", fixture, classes, root, "");
        succeeds("trailing-empty", fixture, classes, root,
                paths(absentFirst.toString(), ""));

        OutputAnalyzer missing = run(fixture, classes, root,
                paths(absentFirst.toString(), absentLast.toString()));
        missing.shouldNotHaveExitValue(0)
                .shouldContain("UnsatisfiedLinkError")
                .shouldContain("no " + fixture + " in java.library.path:");
        passed("missing", fixture);

        // A later valid file must not mask the first existing file's loader failure.
        OutputAnalyzer unloadable = run(fixture, classes, root,
                paths(invalid.toString(), real.toString()));
        unloadable.shouldNotHaveExitValue(0)
                .shouldContain("UnsatisfiedLinkError")
                .shouldContain(invalid.resolve(mapped).toString());
        passed("first-existing-unloadable", fixture);
    }

    private static void succeeds(String scenario, String fixture, Path classes,
                                  Path directory, String paths) throws Exception {
        OutputAnalyzer output = run(fixture, classes, directory, paths);
        output.shouldHaveExitValue(0).shouldContain(fixture);
        output.shouldContain(fixture.equals("M3ObjectNativeTest")
                ? "disabled passed" : "JNI owner index disabled");
        passed(scenario, fixture);
    }

    private static OutputAnalyzer run(String fixture, Path classes,
                                      Path directory, String paths) throws Exception {
        ProcessBuilder process = ProcessTools.createTestJavaProcessBuilder(
                "--patch-module", "java.base=" + classes,
                "--add-reads", "java.base=ALL-UNNAMED",
                "-Xcheck:jni", "-Djdk.m3.objectEvents.enabled=false",
                "-Djava.library.path=" + commandLineText(paths),
                "java.lang." + fixture, "disabled");
        process.directory(directory.toFile());
        // macOS looks for the file name of an absolute path in this variable first, so the valid
        // library there would hide the invalid one that the child is told to load.
        process.environment().remove("DYLD_LIBRARY_PATH");
        // On macOS dlopen searches this variable, which jtreg sets, before the path it is given.
        process.environment().remove("DYLD_LIBRARY_PATH");
        return ProcessTools.executeProcess(process);
    }

    /**
     * Windows joins the arguments into one command line and ProcessBuilder passes an inner quote
     * unescaped, so the child VM's launcher would remove the quotes that this test adds to a path
     * entry. Escaped quotes reach the child as part of the property value.
     */
    private static String commandLineText(String paths) {
        return File.pathSeparatorChar == ';' ? paths.replace("\"", "\\\"") : paths;
    }

    private static String paths(String... entries) {
        return String.join(File.pathSeparator, entries);
    }

    private static void passed(String scenario, String fixture) {
        checks++;
        System.out.println("PASS " + fixture + " " + scenario);
    }
}

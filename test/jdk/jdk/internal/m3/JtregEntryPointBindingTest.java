/*
 * Copyright (c) 2026, M3JDK21 contributors.
 * SPDX-License-Identifier: GPL-2.0-only WITH Classpath-exception-2.0
 *
 * @test
 * @summary Local M3 jtreg main/build/compile targets bind to real Java source owners
 * @run main/othervm JtregEntryPointBindingTest
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks this JDK test directory and its subdirectories. Does not guess tests in other modules,
 * evaluate Java semantics, or replace jtreg's compile/runtime verification.
 */
public final class JtregEntryPointBindingTest {
    private static final Pattern TEST = Pattern.compile("(?m)^\\s*\\*\\s*@test(?:\\s|$)");
    private static final Pattern CLASS = Pattern.compile(
            "(?m)^\\s*public\\s+(?:(?:final|abstract|sealed)\\s+)?class\\s+([\\w$]+)\\b");
    private static final Pattern PACKAGE = Pattern.compile(
            "(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern TAG = Pattern.compile(
            "(?m)^\\s*\\*\\s*@(run|build|compile)\\s+([^\\r\\n]+)");
    /** jtreg continues a tag on the next comment line unless that line starts a new tag. */
    private static final Pattern CONTINUATION = Pattern.compile(
            "\\R[ \\t]*\\*(?!/)[ \\t]*(?![@\\s])");
    private static final String[] VALUE_OPTIONS = {
            "--patch-module", "--module-path", "--class-path", "--add-modules",
            "--add-exports", "--add-opens", "--add-reads", "--limit-modules", "-cp", "-classpath"
    };

    private JtregEntryPointBindingTest() { }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && "--selftest".equals(args[0])) {
            selfTest();
            return;
        }
        if (args.length > 1) {
            throw new IllegalArgumentException("usage: [source directory | --selftest]");
        }
        String configured = System.getProperty("test.src");
        if (args.length == 0 && configured == null) {
            throw new IllegalStateException("jtreg test.src required without a directory argument");
        }
        Path directory = Path.of(args.length == 1 ? args[0] : configured);
        int examined = validateDirectory(directory);
        System.out.println("PASS M3JDK21 jtreg entrypoint bindings: tests=" + examined);
    }

    static int validateDirectory(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("missing source directory: " + directory);
        }
        List<Path> javaFiles;
        try (Stream<Path> children = Files.walk(directory)) {
            javaFiles = children.filter(p -> Files.isRegularFile(p)
                    && p.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
        int checked = 0;
        for (Path file : javaFiles) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!TEST.matcher(text).find()) continue;
            validateFile(file, file.getParent(), text);
            checked++;
        }
        if (checked == 0) {
            throw new AssertionError("no @test source in " + directory);
        }
        return checked;
    }

    private static void validateFile(Path file, Path directory, String source) {
        String filename = file.getFileName().toString();
        String name = filename.substring(0, filename.length() - ".java".length());
        Matcher classMatch = CLASS.matcher(source);
        boolean publicClass = classMatch.find();
        require(!publicClass || name.equals(classMatch.group(1)), file,
                "public class != source filename");
        Matcher pkg = PACKAGE.matcher(source);
        String fqcn = (pkg.find() ? pkg.group(1) + "." : "") + name;
        Matcher tag = TAG.matcher(CONTINUATION.matcher(source).replaceAll(" "));
        while (tag.find()) {
            String kind = tag.group(1);
            String[] tokens = tag.group(2).trim().split("\\s+");
            if ("run".equals(kind)) {
                if (!tokens[0].matches("(?:main|driver|junit|testng)(?:/[^\\s]+)?")) continue;
                // JUnit runs package-private test classes; the other actions need a public one.
                require(publicClass || tokens[0].startsWith("junit"), file,
                        "missing public main source class");
                String target = mainTarget(tokens);
                require(fqcn.equals(target), file, "@run " + tokens[0]
                        + " target=" + target + " expected=" + fqcn);
            } else if ("build".equals(kind)) {
                for (String target : tokens) {
                    if (target.startsWith("-")) continue;
                    String simple = target.substring(target.lastIndexOf('.') + 1);
                    require(Files.isRegularFile(directory.resolve(simple + ".java")),
                            file, "@build missing Java owner " + target);
                }
            } else {
                for (String token : tokens) {
                    if (!token.endsWith(".java")) continue;
                    // Reject stale/missing compile sources before invoking the JDK.
                    require(Files.isRegularFile(directory.resolve(token)),
                            file, "@compile missing Java source " + token);
                }
            }
        }
    }

    private static String mainTarget(String[] tokens) {
        for (int i = 1; i < tokens.length; i++) {
            String token = tokens[i];
            if (optionTakesValue(token)) {
                if (++i >= tokens.length) return "<missing option argument>";
                continue;
            }
            if (!token.startsWith("-")) return token;
        }
        return "<missing class>";
    }

    private static boolean optionTakesValue(String token) {
        for (String option : VALUE_OPTIONS) {
            if (option.equals(token)) return true;
        }
        return false;
    }

    private static void require(boolean okay, Path file, String message) {
        if (!okay) throw new AssertionError(file.getFileName() + ": " + message);
    }

    /** Exercised on the host JDK; exact product jtreg remains a separate gate. */
    private static void selfTest() throws Exception {
        Path root = Files.createTempDirectory("m3-jtreg-entrypoint-fixtures-");
        try {
            Path valid = Files.createDirectory(root.resolve("valid"));
            write(valid, "Example.java", "@run main/othervm -Xint Example", "", "Example");
            check(validateDirectory(valid) == 1, "ordinary main");
            write(valid, "Example.java", "@run main/othervm -Xint M3Example", "", "Example");
            reject(valid, "stale prefixed class");
            write(valid, "Example.java", "@run driver Example build-agent", "", "Example");
            check(validateDirectory(valid) == 1, "driver and args");
            write(valid, "Example.java", "@run main/othervm -javaagent:M3Agent.jar=M3Hook.jar Example", "", "Example");
            check(validateDirectory(valid) == 1, "jar name is not the class name");
            write(valid, "Example.java", "@run main/othervm -Xint Example", "@build MissingHelper", "Example");
            reject(valid, "missing @build owner");
            write(valid, "Example.java", "@run main/othervm -Xint Example", "@compile Missing.java", "Example");
            reject(valid, "missing @compile file");
            write(valid, "Example.java", "@run main/othervm -Xint Example", "", "Other");
            reject(valid, "public class filename mismatch");
            write(valid, "Example.java", "@run main/othervm --patch-module java.base=classes -Xint jdk.internal.m3.Example",
                    "@compile Example.java", "Example", "jdk.internal.m3");
            check(validateDirectory(valid) == 1, "patch-module and package binding");
            write(valid, "Example.java", "@run main/othervm -Xint\n *      Example", "", "Example");
            check(validateDirectory(valid) == 1, "tag continued on the next line");
            write(valid, "Example.java", "@run junit M3Example", "", "Example");
            reject(valid, "stale prefixed JUnit class");
            write(valid, "Example.java", "@run junit Example", "", "Example");
            check(validateDirectory(valid) == 1, "JUnit class");
            Files.writeString(valid.resolve("Example.java"),
                    "/*\n * @test\n * @run main Example\n */\nclass Example { }\n");
            reject(valid, "main class that is not public");
            Files.writeString(valid.resolve("Example.java"),
                    "/*\n * @test\n * @run junit Example\n */\nclass Example { }\n");
            check(validateDirectory(valid) == 1, "package-private JUnit class");
            Path nested = Files.createDirectory(valid.resolve("nested"));
            write(nested, "Inner.java", "@run main M3Inner", "", "Inner");
            reject(valid, "stale class in a subdirectory");
            Files.delete(nested.resolve("Inner.java"));
            Files.delete(valid.resolve("Example.java"));
            reject(valid, "empty directory must fail closed");
            System.out.println("PASS M3JDK21 local entrypoint verifier fixtures=15");
        } finally {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private static void write(Path dir, String name, String run, String extra, String className)
            throws IOException {
        write(dir, name, run, extra, className, null);
    }

    private static void write(Path dir, String name, String run, String extra,
                              String className, String pkg) throws IOException {
        String text = "/*\n * @test\n * " + run + "\n"
                + (extra.isEmpty() ? "" : " * " + extra + "\n")
                + " */\n" + (pkg == null ? "" : "package " + pkg + ";\n")
                + "public class " + className + " { public static void main(String[] args) {} }\n";
        Files.writeString(dir.resolve(name), text, StandardCharsets.UTF_8);
    }

    private static void reject(Path dir, String label) throws IOException {
        try {
            validateDirectory(dir);
            throw new AssertionError("did not reject " + label);
        } catch (AssertionError expected) {
            if (expected.getMessage().startsWith("did not reject")) throw expected;
        }
    }

    private static void check(boolean okay, String label) {
        if (!okay) throw new AssertionError(label);
    }
}

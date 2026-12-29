/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Exercise portable process launch, shell fallback, streams and errors
 * @requires (os.family == "linux")
 * @run main/othervm -Djdk.lang.Process.launchMechanism=POSIX_SPAWN AndroidProcessRuntimeChecks
 * @run main/othervm -Djdk.lang.Process.launchMechanism=FORK AndroidProcessRuntimeChecks
 */

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class AndroidProcessRuntimeChecks {
    /** Seconds to wait, longer by the timeout factor of jtreg on a slow machine. */
    private static long seconds(long seconds) {
        String factor = System.getProperty("test.timeout.factor", "1");
        return Math.round(seconds * Double.parseDouble(factor));
    }

    private static final String SHELL = Files.isExecutable(Path.of("/system/bin/sh"))
            ? "/system/bin/sh" : "/bin/sh";
    private static int checks;

    private static void equal(Object actual, Object expected) {
        if (!actual.equals(expected)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
        checks++;
    }

    // Waits before any stream is read, so the timeout bounds a hung child. Every child here
    // writes far less than a pipe buffer, so it cannot block on a full pipe while it runs.
    private static int finish(Process process) throws Exception {
        if (!process.waitFor(seconds(20), TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new AssertionError("Child process did not finish");
        }
        return process.exitValue();
    }

    private static void failure(ProcessBuilder builder) throws Exception {
        try {
            Process unexpected = builder.start();
            unexpected.destroyForcibly();
            finish(unexpected);
            throw new AssertionError("Launch unexpectedly succeeded: " + builder.command());
        } catch (IOException expected) {
            if (expected.getMessage() == null || expected.getMessage().isEmpty()) {
                throw new AssertionError("Launch failure lost its error message", expected);
            }
            checks++;
        }
    }

    // Arguments, environment values and file names are converted to native bytes with
    // sun.jnu.encoding. Android's native encoding is always UTF-8, but jtreg runs tests with
    // LC_ALL=C, where it is ASCII. The checks run first in the inherited locale with the
    // richest sample text that encoding can represent, and then, when that encoding is not
    // UTF-8, again in a child JVM under C.UTF-8 so the full non-ASCII coverage still runs.
    // The child must exit 0. Only when it reports that C.UTF-8 did not give it UTF-8 (exit 95)
    // and `locale -a` confirms that the platform lists no C.UTF-8 locale is the missing
    // non-ASCII coverage reported as a NOTE instead of a failure.
    static final String UTF8_CHILD = "ANDROID_PROCESS_RUNTIME_CHECKS_UTF8_CHILD";
    static final int UTF8_LOCALE_UNAVAILABLE = 95;
    // Test-only overrides, used by AndroidProcessNativeEncodingTest to drive the NOTE branch:
    // the locale given to the UTF-8 child, and a file that replaces the output of `locale -a`.
    static final String CHILD_LOCALE_PROPERTY = "test.androidProcess.utf8ChildLocale";
    static final String LOCALE_LIST_PROPERTY = "test.androidProcess.localeList";
    private static final List<String> SAMPLES = List.of("\u03bb \u4e2d", "\u03bb", "\u00e9", "ascii");

    /** Sample text and the native charset that converts it; pipes always carry UTF-8 bytes. */
    record NativeText(Charset charset, String sample) {
        static NativeText current() {
            return forCharset(nativeCharset());
        }

        static NativeText forCharset(Charset charset) {
            CharsetEncoder encoder = charset.newEncoder();
            for (String sample : SAMPLES) {
                if (encoder.canEncode(sample)) {
                    return new NativeText(charset, sample);
                }
            }
            throw new AssertionError("native charset cannot encode ASCII: " + charset);
        }

        boolean utf8() {
            return charset.equals(StandardCharsets.UTF_8);
        }

        boolean nonAscii() {
            return !sample.equals("ascii");
        }

        String decode(byte[] bytes) {
            return new String(bytes, charset);
        }
    }

    private static Charset nativeCharset() {
        String encoding = System.getProperty("sun.jnu.encoding");
        try {
            return encoding == null ? StandardCharsets.US_ASCII : Charset.forName(encoding);
        } catch (IllegalArgumentException unknownOrIllegalName) {
            return StandardCharsets.US_ASCII;
        }
    }

    private static void runInUtf8Locale() throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        String mechanism = System.getProperty("jdk.lang.Process.launchMechanism");
        if (mechanism != null) {
            command.add("-Djdk.lang.Process.launchMechanism=" + mechanism);
        }
        for (String key : List.of("test.vm.opts", "test.java.opts")) {
            String options = System.getProperty(key, "").trim();
            if (!options.isEmpty()) {
                command.addAll(List.of(options.split("\\s+")));
            }
        }
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(AndroidProcessRuntimeChecks.class.getName());
        ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
        builder.environment().put("LC_ALL", System.getProperty(CHILD_LOCALE_PROPERTY, "C.UTF-8"));
        builder.environment().put(UTF8_CHILD, "1");
        Process child = builder.start();
        if (!child.waitFor(300, TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new AssertionError("UTF-8 child JVM did not finish");
        }
        int exit = child.exitValue();
        boolean confirmed = exit == UTF8_LOCALE_UNAVAILABLE && noUtf8LocaleConfirmed();
        if (utf8LocaleLimitation(exit, confirmed)) {
            System.out.println("NOTE: locale -a lists no C.UTF-8 locale; non-ASCII process checks"
                    + " were limited to what the inherited native encoding can represent");
            return;
        }
        equal(exit, 0);
    }

    /**
     * Classifies the exit status of the UTF-8 child. Returns false when the child passed and
     * true when the parent may report a NOTE: the child could not get a UTF-8 native encoding
     * and the platform was confirmed to have no C.UTF-8 locale. Any other status fails.
     */
    static boolean utf8LocaleLimitation(int exit, boolean noUtf8LocaleConfirmed) {
        if (exit == 0) {
            return false;
        }
        if (exit == UTF8_LOCALE_UNAVAILABLE && noUtf8LocaleConfirmed) {
            return true;
        }
        throw new AssertionError("UTF-8 child JVM exited with " + exit
                + (exit == UTF8_LOCALE_UNAVAILABLE
                        ? ": its locale did not give it UTF-8, but locale -a did not confirm that the"
                                + " platform has no C.UTF-8 locale"
                        : ""));
    }

    /** True if a line of {@code locale -a} output names C.UTF-8 (spelled C.UTF-8 or C.utf8). */
    static boolean listsUtf8Locale(String localeList) {
        for (String line : localeList.split("\\R")) {
            String name = line.strip().toLowerCase(Locale.ROOT).replace("-", "");
            if (name.equals("c.utf8")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true only if {@code locale -a} ran, exited 0 and lists no C.UTF-8 locale. A
     * missing or failing {@code locale} command cannot confirm anything and returns false.
     */
    private static boolean noUtf8LocaleConfirmed() throws Exception {
        String override = System.getProperty(LOCALE_LIST_PROPERTY);
        if (override != null) {
            return !listsUtf8Locale(Files.readString(Path.of(override), StandardCharsets.ISO_8859_1));
        }
        Path list = Files.createTempFile("locale-a-", ".txt");
        try {
            Process locale;
            try {
                locale = new ProcessBuilder("locale", "-a").redirectOutput(list.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            } catch (IOException unavailable) {
                System.out.println("locale -a could not run: " + unavailable.getMessage());
                return false;
            }
            locale.getOutputStream().close();
            int exit = finish(locale);
            if (exit != 0) {
                System.out.println("locale -a exited with " + exit);
                return false;
            }
            return !listsUtf8Locale(Files.readString(list, StandardCharsets.ISO_8859_1));
        } finally {
            Files.deleteIfExists(list);
        }
    }

    public static void main(String[] args) throws Exception {
        NativeText text = NativeText.current();
        boolean utf8Child = System.getenv(UTF8_CHILD) != null;
        if (utf8Child && !text.utf8()) {
            // Name the locale this child was actually given: C.UTF-8 normally, or the
            // test.androidProcess.utf8ChildLocale override.
            System.out.println("LC_ALL=" + System.getenv("LC_ALL")
                    + " did not select a UTF-8 sun.jnu.encoding: " + System.getProperty("sun.jnu.encoding"));
            System.exit(UTF8_LOCALE_UNAVAILABLE);
        }
        System.out.println("sun.jnu.encoding=" + text.charset() + " sample="
                + (text.nonAscii() ? "non-ASCII" : "ASCII"));
        processChecks(text);
        if (!text.utf8()) {
            runInUtf8Locale();
        }
    }

    private static void processChecks(NativeText text) throws Exception {
        String sample = text.sample();
        Path directory = Files.createTempDirectory("android-process-" + sample.replace(' ', '-') + "-");
        try {
            ProcessBuilder builder = new ProcessBuilder(SHELL, "-c",
                    "printf '%s\\n' \"$1\" \"$PROCESS_TEST_VALUE\"; printf error >&2; exit 37",
                    "arg-zero", "argument " + sample);
            builder.environment().put("PROCESS_TEST_VALUE", "environment " + sample);
            Process child = builder.start();
            child.getOutputStream().close();
            int exit = finish(child);
            equal(text.decode(child.getInputStream().readAllBytes()),
                    "argument " + sample + "\nenvironment " + sample + "\n");
            equal(text.decode(child.getErrorStream().readAllBytes()), "error");
            equal(exit, 37);

            child = new ProcessBuilder(SHELL, "-c", "pwd").directory(directory.toFile()).start();
            child.getOutputStream().close();
            exit = finish(child);
            equal(text.decode(child.getInputStream().readAllBytes()).strip(), directory.toRealPath().toString());
            equal(exit, 0);

            // Pipe contents are bytes chosen by the caller, independent of the native encoding.
            child = new ProcessBuilder(SHELL, "-c", "IFS= read -r value; printf '%s' \"$value\"").start();
            child.getOutputStream().write("pipe \u03bb\n".getBytes(StandardCharsets.UTF_8));
            child.getOutputStream().close();
            exit = finish(child);
            equal(new String(child.getInputStream().readAllBytes(), StandardCharsets.UTF_8), "pipe \u03bb");
            equal(exit, 0);

            child = new ProcessBuilder(SHELL, "-c", "printf out; printf err >&2")
                    .redirectErrorStream(true).start();
            child.getOutputStream().close();
            exit = finish(child);
            equal(text.decode(child.getInputStream().readAllBytes()), "outerr");
            equal(text.decode(child.getErrorStream().readAllBytes()), "");
            equal(exit, 0);

            Path input = Files.writeString(directory.resolve("input"), "redirect-input\n");
            Path output = directory.resolve("output");
            Path error = directory.resolve("error");
            builder = new ProcessBuilder(SHELL, "-c",
                    "IFS= read -r value; printf '%s' \"$value\"; printf err >&2")
                    .redirectInput(input.toFile()).redirectOutput(output.toFile())
                    .redirectError(error.toFile());
            equal(finish(builder.start()), 0);
            equal(Files.readString(output), "redirect-input");
            equal(Files.readString(error), "err");
            equal(finish(new ProcessBuilder(SHELL, "-c", "printf appended")
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(output.toFile())).start()), 0);
            equal(Files.readString(output), "redirect-inputappended");

            // An executable script without a shebang must use the platform shell.
            Path script = Files.writeString(directory.resolve("script-" + sample.replace(' ', '-')),
                    "printf '%s' \"$1\"; exit 19\n");
            Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
            child = new ProcessBuilder(script.toString(), "script " + sample).start();
            child.getOutputStream().close();
            exit = finish(child);
            equal(text.decode(child.getInputStream().readAllBytes()), "script " + sample);
            equal(exit, 19);

            // Executable lookup uses the launching parent's PATH, not the child's.
            builder = new ProcessBuilder("sh", "-c", "printf path");
            builder.environment().put("PATH", directory.resolve("absent-path").toString());
            child = builder.start();
            child.getOutputStream().close();
            exit = finish(child);
            equal(text.decode(child.getInputStream().readAllBytes()), "path");
            equal(exit, 0);

            failure(new ProcessBuilder(directory.resolve("missing-command").toString()));
            failure(new ProcessBuilder(SHELL, "-c", "exit 0")
                    .directory(directory.resolve("missing-directory").toFile()));
            Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rw-------"));
            failure(new ProcessBuilder(script.toString()));

            // Mix success and failure to exercise concurrent pipe cleanup.
            try (var executor = Executors.newFixedThreadPool(4)) {
                List<Callable<Boolean>> work = new ArrayList<>();
                for (int i = 0; i < 64; i++) {
                    final int expected = i % 32;
                    work.add(() -> {
                        Process process = new ProcessBuilder(SHELL, "-c", "exit " + expected).start();
                        process.getOutputStream().close();
                        process.getInputStream().close();
                        process.getErrorStream().close();
                        if (finish(process) != expected) return false;
                        try {
                            Process bad = new ProcessBuilder(directory.resolve("absent-" + expected).toString()).start();
                            bad.destroyForcibly();
                            finish(bad);
                            return false;
                        } catch (IOException wanted) {
                            return wanted.getMessage() != null;
                        }
                    });
                }
                for (var result : executor.invokeAll(work)) equal(result.get(), true);
            }
            System.out.println("PASS: " + checks + " process checks (" + text.charset() + ", "
                    + (text.nonAscii() ? "non-ASCII" : "ASCII") + " sample), including 64 concurrent"
                    + " success/failure pairs");
        } finally {
            try (var files = Files.walk(directory)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary AndroidProcessRuntimeChecks must pick sample text that the native encoding
 *          (sun.jnu.encoding) can represent, keep non-ASCII text wherever it can, and
 *          report a missing UTF-8 locale as a NOTE only when locale -a confirms it
 * @requires (os.family == "linux")
 * @build AndroidProcessRuntimeChecks
 * @run main/othervm AndroidProcessNativeEncodingTest
 */

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class AndroidProcessNativeEncodingTest {
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    public static void main(String[] args) throws Exception {
        sampleSelection();
        exitClassification();
        localeListParsing();

        // The remaining cases need a platform where LC_ALL=C gives a non-UTF-8 native
        // encoding. Android (and any platform whose native encoding is always UTF-8) does not
        // have one, so there a UTF-8 child cannot be made to fail and these cases do not apply.
        String cEncoding = nativeEncodingUnder("C");
        if (Charset.forName(cEncoding).equals(StandardCharsets.UTF_8)) {
            System.out.println("NOTE: LC_ALL=C gives sun.jnu.encoding=" + cEncoding
                    + "; the exit-95 child and NOTE cases need a non-UTF-8 C locale and were not run");
            System.out.println("PASS (sample, classification and locale-list cases)");
            return;
        }
        utf8ChildWithoutUtf8();
        parentNoteBranch(Charset.forName(cEncoding));
        System.out.println("PASS");
    }

    private static void sampleSelection() {
        Map<String, String> expected = Map.of(
                "US-ASCII", "ascii",
                "ISO-8859-1", "\u00e9",
                "ISO-8859-7", "\u03bb",
                "UTF-8", "\u03bb \u4e2d",
                "GB18030", "\u03bb \u4e2d",
                "EUC-JP", "\u03bb \u4e2d");
        for (var entry : expected.entrySet()) {
            if (!Charset.isSupported(entry.getKey())) {
                System.out.println("Charset not supported, skipping sample check: " + entry.getKey());
                continue;
            }
            Charset charset = Charset.forName(entry.getKey());
            var text = AndroidProcessRuntimeChecks.NativeText.forCharset(charset);
            check(text.sample().equals(entry.getValue()), charset + " selected " + text.sample());
            check(charset.newEncoder().canEncode(text.sample()), charset + " cannot encode its sample");
            check(text.decode(text.sample().getBytes(charset)).equals(text.sample()),
                    charset + " sample does not round-trip");
            check(text.utf8() == charset.equals(StandardCharsets.UTF_8), charset + " UTF-8 classification");
            check(text.nonAscii() == !entry.getValue().equals("ascii"), charset + " non-ASCII classification");
        }
    }

    /** Only exit 0 passes; exit 95 is a NOTE only when the missing locale was confirmed. */
    private static void exitClassification() {
        int unavailable = AndroidProcessRuntimeChecks.UTF8_LOCALE_UNAVAILABLE;
        check(!AndroidProcessRuntimeChecks.utf8LocaleLimitation(0, false), "exit 0, not confirmed");
        check(!AndroidProcessRuntimeChecks.utf8LocaleLimitation(0, true), "exit 0, confirmed");
        check(AndroidProcessRuntimeChecks.utf8LocaleLimitation(unavailable, true), "exit 95, confirmed");
        for (int exit : new int[] {unavailable, 1, 2, 134}) {
            for (boolean confirmed : new boolean[] {false, true}) {
                if (exit == unavailable && confirmed) {
                    continue;
                }
                try {
                    AndroidProcessRuntimeChecks.utf8LocaleLimitation(exit, confirmed);
                    throw new IllegalStateException("exit " + exit + " (confirmed=" + confirmed + ") was accepted");
                } catch (AssertionError expected) {
                    check(expected.getMessage().contains("exited with " + exit), "diagnostic: " + expected.getMessage());
                }
            }
        }
    }

    private static void localeListParsing() {
        check(AndroidProcessRuntimeChecks.listsUtf8Locale("C\nC.utf8\nPOSIX\n"), "C.utf8");
        check(AndroidProcessRuntimeChecks.listsUtf8Locale("C\r\nC.UTF-8\r\n"), "C.UTF-8 with CRLF");
        check(AndroidProcessRuntimeChecks.listsUtf8Locale("  c.UTF8  \n"), "case and blanks");
        check(!AndroidProcessRuntimeChecks.listsUtf8Locale("C\nPOSIX\nen_US.utf8\n"), "en_US.utf8 only");
        check(!AndroidProcessRuntimeChecks.listsUtf8Locale("C.utf8x\nxC.utf8\n"), "near misses");
        check(!AndroidProcessRuntimeChecks.listsUtf8Locale(""), "empty list");
    }

    /**
     * A UTF-8 child that still observes a non-UTF-8 native encoding must exit 95 with its
     * diagnostic and must not run the process checks.
     */
    private static void utf8ChildWithoutUtf8() throws Exception {
        Result child = run(List.of("-cp", System.getProperty("test.classes"), "AndroidProcessRuntimeChecks"),
                Map.of("LC_ALL", "C", AndroidProcessRuntimeChecks.UTF8_CHILD, "1"));
        check(child.exit == AndroidProcessRuntimeChecks.UTF8_LOCALE_UNAVAILABLE,
                "unexpected exit " + child.exit + ": " + child.output);
        check(child.output.contains("LC_ALL=C did not select a UTF-8 sun.jnu.encoding"),
                "missing diagnostic naming the locale the child was given: " + child.output);
        check(!child.output.contains("PASS:"), "process checks must not run in a non-UTF-8 UTF-8 child: " + child.output);
    }

    /**
     * Runs the whole parent under LC_ALL=C with a UTF-8 child that is given LC_ALL=C, so the
     * child exits 95. The parent must report a NOTE only when the locale list has no C.UTF-8.
     */
    private static void parentNoteBranch(Charset cCharset) throws Exception {
        Path withoutUtf8 = Files.writeString(Path.of("locales-without-utf8.txt"), "C\nPOSIX\nen_US.iso88591\n");
        Result note = parent(withoutUtf8);
        check(note.exit == 0, "parent must pass with a confirmed missing locale, exit " + note.exit + ": " + note.output);
        check(note.output.contains("NOTE: locale -a lists no C.UTF-8 locale"), "missing NOTE: " + note.output);
        check(note.output.contains("process checks (" + cCharset + ", "),
                "parent checks did not run in the inherited encoding: " + note.output);
        check(note.output.contains("LC_ALL=C did not select a UTF-8 sun.jnu.encoding"),
                "child diagnostic naming LC_ALL=C missing: " + note.output);

        Path withUtf8 = Files.writeString(Path.of("locales-with-utf8.txt"), "C\nC.utf8\nPOSIX\n");
        Result failure = parent(withUtf8);
        check(failure.exit != 0, "parent must fail when C.UTF-8 is listed: " + failure.output);
        check(failure.output.contains("UTF-8 child JVM exited with 95"), "missing failure diagnostic: " + failure.output);
        check(!failure.output.contains("NOTE: locale -a"), "NOTE printed although C.UTF-8 is listed: " + failure.output);

        // Without an override the parent asks locale -a itself.
        Result locale;
        try {
            locale = run0(List.of("locale", "-a"), Map.of(), Path.of("locale-a.txt"));
        } catch (java.io.IOException unavailable) {
            locale = new Result(-1, unavailable.toString());
        }
        boolean confirmed = locale.exit == 0 && !AndroidProcessRuntimeChecks.listsUtf8Locale(locale.output);
        Result actual = parent(null);
        if (confirmed) {
            check(actual.exit == 0 && actual.output.contains("NOTE: locale -a lists no C.UTF-8 locale"),
                    "locale -a lists no C.UTF-8 locale, so the parent must report a NOTE: " + actual.output);
        } else {
            check(actual.exit != 0 && actual.output.contains("UTF-8 child JVM exited with 95"),
                    "locale -a did not confirm a missing C.UTF-8 locale (exit " + locale.exit
                            + "), so the parent must fail: " + actual.output);
        }
    }

    private static Result parent(Path localeList) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                "-D" + AndroidProcessRuntimeChecks.CHILD_LOCALE_PROPERTY + "=C"));
        if (localeList != null) {
            command.add("-D" + AndroidProcessRuntimeChecks.LOCALE_LIST_PROPERTY + "=" + localeList.toAbsolutePath());
        }
        command.addAll(List.of("-cp", System.getProperty("test.classes"), "AndroidProcessRuntimeChecks"));
        return run(command, Map.of("LC_ALL", "C"));
    }

    private static String nativeEncodingUnder(String locale) throws Exception {
        Result settings = run(List.of("-XshowSettings:properties", "-version"), Map.of("LC_ALL", locale));
        check(settings.exit == 0, "java -XshowSettings failed: " + settings.output);
        for (String line : settings.output.split("\\R")) {
            line = line.strip();
            if (line.startsWith("sun.jnu.encoding = ")) {
                return line.substring("sun.jnu.encoding = ".length());
            }
        }
        throw new AssertionError("no sun.jnu.encoding in: " + settings.output);
    }

    private record Result(int exit, String output) {}

    private static int runs;

    private static Result run(List<String> javaArguments, Map<String, String> environment) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(JAVA);
        command.addAll(javaArguments);
        return run0(command, environment, Path.of("run-" + (++runs) + ".txt"));
    }

    /** Output goes to a file and is read only after the bounded wait. */
    private static Result run0(List<String> command, Map<String, String> environment, Path output)
            throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(output.toFile());
        builder.environment().remove(AndroidProcessRuntimeChecks.UTF8_CHILD);
        builder.environment().putAll(environment);
        Process process = builder.start();
        process.getOutputStream().close();
        if (!process.waitFor(240, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new AssertionError("did not finish: " + command);
        }
        return new Result(process.exitValue(), Files.readString(output, StandardCharsets.ISO_8859_1));
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

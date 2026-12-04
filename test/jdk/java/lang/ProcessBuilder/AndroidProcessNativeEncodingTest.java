/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary AndroidProcessRuntimeChecks must pick sample text that the native encoding
 *          (sun.jnu.encoding) can represent, keep non-ASCII text wherever it can, and
 *          report a platform without a UTF-8 locale distinctly instead of failing
 * @requires (os.family == "linux")
 * @build AndroidProcessRuntimeChecks
 * @run main/othervm AndroidProcessNativeEncodingTest
 */

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class AndroidProcessNativeEncodingTest {
    public static void main(String[] args) throws Exception {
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

        // A UTF-8 child that still observes a non-UTF-8 native encoding (no C.UTF-8 locale)
        // must exit with the distinct status the parent treats as a platform limitation.
        ProcessBuilder builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("test.classes"), "AndroidProcessRuntimeChecks");
        builder.environment().put("LC_ALL", "C");
        builder.environment().put(AndroidProcessRuntimeChecks.UTF8_CHILD, "1");
        builder.redirectErrorStream(true);
        Process child = builder.start();
        String output = new String(child.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!child.waitFor(120, TimeUnit.SECONDS)) {
            child.destroyForcibly();
            throw new AssertionError("child did not finish");
        }
        check(child.exitValue() == AndroidProcessRuntimeChecks.UTF8_LOCALE_UNAVAILABLE,
                "unexpected exit " + child.exitValue() + ": " + output);
        check(output.contains("did not select a UTF-8 sun.jnu.encoding"), "missing diagnostic: " + output);
        check(!output.contains("PASS:"), "process checks must not run in a non-UTF-8 UTF-8 child: " + output);
        System.out.println("PASS");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The SLF4J copy in jdk.m3.search reads the system properties of its relocated
 *          package, not those an application sets for its own SLF4J
 * @modules jdk.m3.search/jdk.internal.search.slf4j
 *          jdk.m3.search/jdk.internal.search.slf4j.helpers
 * @run main/othervm --add-modules jdk.m3.search -Dslf4j.detectLoggerNameMismatch=true
 *      -Dslf4j.internal.report.stream=stdout Slf4jPropertyTest original
 * @run main/othervm --add-modules jdk.m3.search -Dslf4j.internal.verbosity=ERROR
 *      Slf4jPropertyTest original
 * @run main/othervm --add-modules jdk.m3.search
 *      -Djdk.internal.search.slf4j.detectLoggerNameMismatch=true
 *      -Djdk.internal.search.slf4j.internal.report.stream=stdout
 *      -Djdk.internal.search.slf4j.internal.verbosity=WARN Slf4jPropertyTest relocated
 */

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jdk.internal.search.slf4j.Logger;
import jdk.internal.search.slf4j.LoggerFactory;
import jdk.internal.search.slf4j.helpers.Reporter;

/**
 * Asks for a logger named after another class, which SLF4J reports when its name check is on,
 * and makes one report of level INFO and one of level WARN. With only the property names of the
 * original SLF4J set, the copy keeps its defaults: no name check, and both reports on
 * System.err. With the relocated names, the name check is on and the reports of level WARN and
 * above go to System.out.
 */
public class Slf4jPropertyTest {
    public static void main(String[] args) {
        PrintStream out = System.out;
        PrintStream err = System.err;
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        System.setOut(new PrintStream(outBytes, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(errBytes, true, StandardCharsets.UTF_8));
        try {
            LoggerFactory.getLogger(Logger.class);
            Reporter.info("probe info");
            Reporter.warn("probe warn");
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
        List<String> stdout = outBytes.toString(StandardCharsets.UTF_8).lines().toList();
        List<String> stderr = errBytes.toString(StandardCharsets.UTF_8).lines().toList();
        System.out.println("stdout: " + stdout);
        System.out.println("stderr: " + stderr);
        if (args[0].equals("original")) {
            expect(List.of(), stdout);
            expect(List.of("SLF4J(I): probe info", "SLF4J(W): probe warn"), stderr);
        } else {
            expect(List.of(), stderr);
            expect(3, stdout.size());
            expect(true, stdout.get(0).startsWith("SLF4J(W): Detected logger name mismatch."));
            expect(true, stdout.get(1).startsWith("SLF4J(W): See "));
            expect("SLF4J(W): probe warn", stdout.get(2));
        }
    }

    private static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected " + expected + ", got " + actual);
        }
    }
}

// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A quote in a prompt or path cannot end the argument on a Windows command line
 * @modules jdk.m3.llm/jdk.m3.llm.chrome:+open
 * @compile --patch-module jdk.m3.llm=${test.src} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          ChromeMlWindowsArgumentsTest.java
 * @run junit/othervm --patch-module jdk.m3.llm=${test.classes} --add-reads jdk.m3.llm=ALL-UNNAMED
 *          jdk.m3.llm.chrome.ChromeMlWindowsArgumentsTest
 */

package jdk.m3.llm.chrome;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ChromeMlWindowsArgumentsTest {
    private static final String MODE = "jdk.lang.Process.allowAmbiguousCommands";
    private static final List<String> VALUES = List.of("plain", "two words", "", "C:\\dir\\",
            "C:\\a dir\\", "say \"hi\"", "\"", "\"\"", "\"quoted\"", "\"a\" and \"b\"",
            "x\" --dll C:\\other.dll \"", "a\\\"b", "a\\\\\"b c\\", "end\\\"", "\\\\\"",
            "tab\t\"t\"", "line\n\"next\"", "{\"key\": \"C:\\\\dir\\\\\"}");

    @Test void keepsEveryArgument() {
        assertArguments(VALUES);
        var random = new Random(35);
        for (int round = 0; round < 20_000; round++) {
            var values = new ArrayList<String>();
            for (int count = 1 + random.nextInt(4); count > 0; count--) {
                var value = new StringBuilder();
                for (int length = random.nextInt(9); length > 0; length--) {
                    value.append("ab \\\\\"\"\t".charAt(random.nextInt(8)));
                }
                values.add(value.toString());
            }
            assertArguments(values);
        }
    }

    @Test void quotesOnlyWhatNeedsIt() {
        assertEquals(List.of("run \"me\".exe", "a b", "\"say \\\"hi\\\"\"", "\"a\\\\\\\"b\\\\\""),
                ChromeMlProcessRunner.windowsArguments(
                        List.of("run \"me\".exe", "a b", "say \"hi\"", "a\\\"b\\")));
    }

    @Test void builderQuotesForWindowsOnly() {
        List<String> command = List.of("runner.exe", "--prompt", "say \"hi\"");
        String system = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Linux");
            assertEquals(command, builtCommand(command));
            System.setProperty("os.name", "Windows 11");
            assertEquals(ChromeMlProcessRunner.windowsArguments(command), builtCommand(command));
            // In this mode ProcessBuilder escapes the quotes itself.
            System.setProperty(MODE, "false");
            assertEquals(command, builtCommand(command));
        } finally {
            System.setProperty("os.name", system);
            System.clearProperty(MODE);
        }
    }

    @Test void childProcessReceivesTheArguments() throws Exception {
        var command = new ArrayList<String>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--patch-module", "jdk.m3.llm=" + System.getProperty("test.classes"),
                "-m", "jdk.m3.llm/" + ChromeMlWindowsArgumentsTest.class.getName()));
        command.addAll(VALUES);
        Process child = ChromeMlProcessRunner.builder(command, Path.of("").toAbsolutePath())
                .redirectErrorStream(true).start();
        var lines = new String(child.getInputStream().readAllBytes(), StandardCharsets.US_ASCII)
                .lines().toList();
        assertEquals(0, child.waitFor(), lines::toString);
        assertEquals(VALUES.stream().map(ChromeMlWindowsArgumentsTest::hex).toList(), lines);
    }

    /** The child process prints its arguments. */
    public static void main(String[] args) {
        for (String argument : args) {
            System.out.println(hex(argument));
        }
    }

    private static String hex(String value) {
        return "<" + HexFormat.of().formatHex(value.getBytes(StandardCharsets.UTF_8)) + ">";
    }

    private static List<String> builtCommand(List<String> command) {
        ProcessBuilder builder = ChromeMlProcessRunner.builder(command, Path.of("work"));
        assertEquals(Path.of("work").toFile(), builder.directory());
        return builder.command();
    }

    private static void assertArguments(List<String> values) {
        var command = new ArrayList<String>(List.of("runner.exe"));
        command.addAll(values);
        List<String> arguments = ChromeMlProcessRunner.windowsArguments(command);
        assertSame(command.get(0), arguments.get(0));
        String line = commandLine(arguments);
        assertEquals(command, parse(line), line);
    }

    /** What ProcessImpl of Windows makes of the arguments in its default mode. */
    private static String commandLine(List<String> arguments) {
        var line = new StringBuilder(arguments.get(0));
        for (String argument : arguments.subList(1, arguments.size())) {
            boolean quoted = argument.length() > 1
                    && argument.startsWith("\"") && argument.endsWith("\"");
            boolean spaces = argument.chars().anyMatch(Character::isWhitespace);
            line.append(' ');
            if (argument.isEmpty() || (spaces && !quoted)) {
                int end = argument.length();
                while (end > 0 && argument.charAt(end - 1) == '\\') {
                    end--;
                }
                line.append('"').append(argument).append(argument, end, argument.length())
                        .append('"');
            } else {
                line.append(argument);
            }
        }
        return line.toString();
    }

    /** The rules by which the C runtime of Windows splits a command line. */
    private static List<String> parse(String line) {
        var arguments = new ArrayList<String>();
        int i = 0;
        while (i < line.length()) {
            if (line.charAt(i) == ' ' || line.charAt(i) == '\t') {
                i++;
                continue;
            }
            var argument = new StringBuilder();
            boolean quoted = false;
            while (i < line.length()) {
                char c = line.charAt(i);
                if (!quoted && (c == ' ' || c == '\t')) {
                    break;
                }
                int slashes = 0;
                while (i < line.length() && line.charAt(i) == '\\') {
                    slashes++;
                    i++;
                }
                if (i < line.length() && line.charAt(i) == '"') {
                    argument.repeat('\\', slashes / 2);
                    if (slashes % 2 == 1) {
                        argument.append('"');
                    } else if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        argument.append('"');
                        i++;
                    } else {
                        quoted = !quoted;
                    }
                    i++;
                } else {
                    argument.repeat('\\', slashes);
                    if (slashes == 0) {
                        argument.append(c);
                        i++;
                    }
                }
            }
            assertTrue(!quoted, line);
            arguments.add(argument.toString());
        }
        return arguments;
    }
}

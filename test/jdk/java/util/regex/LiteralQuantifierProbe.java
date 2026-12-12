// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Compare quoted repetition and supplementary control escapes with Java pattern semantics.
 * @modules java.base/jdk.internal.mindex
 * @run main LiteralQuantifierProbe
 * @run main/othervm -Xint LiteralQuantifierProbe
 */

import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import jdk.internal.mindex.M3RegExpCompiler;
import jdk.internal.mindex.M3RunTable;

public class LiteralQuantifierProbe {
    private static final String FACE = "\uD83D\uDE00";
    private static final String CONTROL = "\uD83D\uDE40";
    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        String ctrl = "\\c" + FACE;
        for (String pattern : List.of("\\Qab\\E+", "\\Qab\\E{2}", "\\Qab\\E?", "\\Qab\\E*?",
                "\\Qa.\\E+", "\\Qx" + FACE + "\\E+", "\\Q.\\\\E+", "a\\Q\\E+", "(?:\\Qab\\E)+",
                "\\Qa\\E+", "\\Qab\\E", "\\Qab", "\\Q\\E", "a\\Q\\E", "a\\Q\\E\\Q\\E{2}",
                "\\Qab\\E\\Q\\E+", "\\Qab\\E+?", "x\\Qab\\E+y", "\\Qab\\E+|z", "^\\Qab\\E+$",
                "\\Qab\\E{1,2}?", "\\Qab\\E{0}", ctrl, "[" + ctrl + "]", "[^" + ctrl + "]",
                "[" + ctrl + "-\\x{1f64f}]", "\\cA", "[\\cA]", "\\\\Qab", "\\Qab\\E\\Qcd\\E?")) {
            compare(pattern);
        }
        for (String regex : List.of("\\Q\\E+", "\\Q\\E?", "\\c\\Q", "\\c\\\\Qx\\E")) {
            try {
                Pattern.compile(regex);
                throw new AssertionError("Unexpectedly accepted by Java " + regex);
            } catch (PatternSyntaxException expected) {
                check(!M3RegExpCompiler.compile(regex, 0).admitted(), "invalid", regex, "");
            }
        }
        for (String regex : List.of("a+\\Q\\E+", "\\Qab\\E++")) {
            Pattern.compile(regex);
            check(!M3RegExpCompiler.compile(regex, 0).admitted(), "possessive", regex, "");
        }
        System.out.println("checks=" + checks + " failures=" + failures);
        if (failures != 0) {
            throw new AssertionError(failures);
        }
    }

    private static void compare(String regex) {
        Pattern oracle = Pattern.compile(regex);
        var candidate = M3RegExpCompiler.compile(regex, 0);
        check(candidate.admitted(), "admission", regex, "");
        if (!candidate.admitted()) {
            return;
        }
        for (String text : List.of("", "a", "aa", "ab", "abb", "abab", "xabby", "xababy", "z",
                "a..", "a.a.", "x" + FACE + FACE, "x" + FACE + "x" + FACE, ".\\\\", ".\\.\\",
                FACE, CONTROL, "\uD83D\uDE4F", "\uD83D\uDE3F", "\u0001", "\\Qab", "abc", "abcd")) {
            check(candidate.matches(text) == verdict(oracle.matcher(text).matches()),
                    "matches", regex, text);
            check(candidate.lookingAt(text) == verdict(oracle.matcher(text).lookingAt()),
                    "lookingAt", regex, text);
            int found = candidate.find(text);
            boolean bmp = text.codePointCount(0, text.length()) == text.length();
            if (found != M3RunTable.UNSUPPORTED || bmp) {
                check(found == verdict(oracle.matcher(text).find()), "find", regex, text);
            }
        }
    }

    private static int verdict(boolean matched) {
        return matched ? M3RunTable.TRUE : M3RunTable.FALSE;
    }

    private static void check(boolean ok, String operation, String regex, String text) {
        checks++;
        if (!ok && ++failures <= 10) {
            System.err.println(operation + " /" + regex + "/ '" + text + "'");
        }
    }
}

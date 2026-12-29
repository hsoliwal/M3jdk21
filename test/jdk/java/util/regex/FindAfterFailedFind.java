/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 */

/*
/*
 * @test
 * @summary A failed find() can move the position at which the next find() starts, also if the
 *          search of a String was answered without running the pattern
 * @run main FindAfterFailedFind
 */

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FindAfterFailedFind {
    private static final Pattern ANY = Pattern.compile("(?s).");
    private static final Pattern WORD = Pattern.compile("\\w");

    private static final String[] ABSENT = {
        "https?://", "(?=ab)abcd", "(?<=ab)cdef", "(?>ab)cdef", "(?:ab)?+cdef", "(ab){1,2}cdef",
        "ab{2}cdef", "\\Gabcdef", "(ab|a)cdef", "abcdef"
    };
    private static final String[] INPUTS = {
        "", "a", "ab", "x ab y", "ahttpsb, c", "httpsb ahttpsc d", "ababc abb", "abce", "cde ab cd"
    };

    public static void main(String[] args) {
        check(nextWord("https?://", "ahttpsb, c") == 6, "optional character");
        check(nextWord("(?=ab)abcd", "x ab y") == 5, "lookahead");

        Matcher twice = Pattern.compile("https?://").matcher("httpsb ahttpsc d");
        check(!twice.find() && !twice.find(), "absent twice");
        check(twice.usePattern(WORD).find() && twice.start() == 13, "after two failed finds");

        Matcher looking = Pattern.compile("https?://").matcher("httpsb ahttpsc d");
        check(!looking.find() && !looking.lookingAt(), "absent at the start");
        check(looking.usePattern(WORD).find() && looking.start() == 5, "after lookingAt");

        Matcher last = Pattern.compile("https?://").matcher("ahttpsb, c");
        check(!last.find(), "absent before \\G");
        check(last.usePattern(Pattern.compile("\\Gb")).find() && last.start() == 6, "\\G");

        Matcher bounds = Pattern.compile("(?=abc)abcd").matcher("xabce").region(0, 3);
        check(!bounds.find(), "absent in the region");
        bounds.useTransparentBounds(true).usePattern(WORD);
        check(bounds.find() && bounds.start() == 0, "bounds changed after the search");

        Matcher reset = Pattern.compile("https?://").matcher("ahttpsb, c");
        check(!reset.find(), "absent before reset");
        check(reset.reset().usePattern(WORD).find() && reset.start() == 0, "after reset");

        for (String regex : ABSENT) {
            for (String input : INPUTS) {
                compare(Pattern.compile(regex), input);
            }
        }
    }

    private static int nextWord(String absent, CharSequence input) {
        Matcher matcher = Pattern.compile(absent).matcher(input);
        check(!matcher.find(), absent + " is absent");
        return matcher.usePattern(WORD).find() ? matcher.start() : -1;
    }

    /** The search of a StringBuilder always runs the pattern. */
    private static void compare(Pattern absent, String input) {
        Matcher string = absent.matcher(input);
        Matcher builder = absent.matcher(new StringBuilder(input));
        String message = absent + " in \"" + input + '"';
        check(!string.find() && !builder.find(), message);
        check(string.hitEnd() == builder.hitEnd(), message + " hitEnd");
        string.usePattern(ANY);
        builder.usePattern(ANY);
        boolean more = builder.find();
        check(string.find() == more, message + " then any");
        check(!more || string.start() == builder.start(), message + " then any, start");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

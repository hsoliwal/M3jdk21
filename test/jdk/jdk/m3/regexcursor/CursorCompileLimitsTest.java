/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Cursor patterns agree with java.util.regex on nested classes, long patterns and deep
 *          nesting, and token patterns report their limits as IllegalArgumentException
 * @modules java.base/jdk.m3.regexcursor
 * @run main CursorCompileLimitsTest
 */

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import jdk.m3.regexcursor.CharSequenceCursor;
import jdk.m3.regexcursor.CursorMatcher;
import jdk.m3.regexcursor.CursorRegex;
import jdk.m3.regexcursor.TokenCursor;
import jdk.m3.regexcursor.TokenPattern;

public final class CursorCompileLimitsTest {
    private static final int LONG = 20_000;

    private CursorCompileLimitsTest() { }

    public static void main(String[] args) {
        // A '-' before '[' is a literal followed by a nested class, not a range.
        for (String regex : new String[] {
                "[!-[b]]", "[a-[c-d]x]", "[^!-[b]]", "[!-\\[]", "[a-c[x]]"}) {
            same(regex, "!-bZ]acdx[");
        }

        // Long sequences and alternations must not need one stack frame per item.
        same("x*y" + "ab".repeat(LONG), "xy" + "ab".repeat(LONG));
        String words = IntStream.range(0, LONG).mapToObj(i -> "w" + i + ";")
                .collect(Collectors.joining("|"));
        same(words, "w7;-w19999;w20000;");

        // The only exception type which the method documents.
        refused("<1>{100000}");
        refused("(".repeat(LONG) + "<1>" + ")".repeat(LONG));
        refused("(?:".repeat(LONG) + "<1>" + ")".repeat(LONG));
        refused("<" + "!".repeat(LONG) + "1>");
        CursorMatcher tokens = TokenPattern.compile("<1>{3}")
                .matcher(TokenCursor.of(new int[] {2, 1, 1, 1}));
        if (!tokens.find() || tokens.start() != 1 || tokens.end() != 4) {
            throw new AssertionError("token match");
        }

        for (String open : new String[] {"(", "(?:", "(?:b", "(?:b|"}) {
            for (int depth = 100; depth <= 4_000; depth += 130) nested(open, depth);
        }
    }

    private static void refused(String notation) {
        try {
            TokenPattern.compile(notation);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted " + notation.substring(0, 12) + "...");
    }

    /** Deep groups compile as long as java.util.regex compiles them. */
    private static void nested(String open, int depth) {
        String regex = open.repeat(depth) + "a" + ")".repeat(depth);
        try {
            CursorRegex.compile(regex);
        } catch (PatternSyntaxException tooDeep) {
            // The stock parser ran out of stack: the same exception as of Pattern.compile.
        } catch (StackOverflowError wrong) {
            throw new AssertionError(open + " nested " + depth + " times");
        }
    }

    private static void same(String regex, String text) {
        Matcher stock = Pattern.compile(regex).matcher(text);
        CursorMatcher cursor = CursorRegex.compile(regex).matcher(CharSequenceCursor.whole(text));
        StringBuilder expected = new StringBuilder();
        while (stock.find()) expected.append(stock.start() + "-" + stock.end() + " ");
        StringBuilder actual = new StringBuilder();
        while (cursor.find()) actual.append(cursor.start() + "-" + cursor.end() + " ");
        if (!expected.toString().contentEquals(actual)) {
            String name = regex.length() > 40 ? regex.substring(0, 40) + "..." : regex;
            throw new AssertionError(name + ": expected " + expected + " but was " + actual);
        }
    }
}

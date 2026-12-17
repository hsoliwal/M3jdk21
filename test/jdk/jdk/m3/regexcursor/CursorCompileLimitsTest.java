/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary Cursor patterns agree with java.util.regex on nested classes and long patterns,
 *          and token patterns report their size limit as IllegalArgumentException
 * @modules java.base/jdk.m3.regexcursor
 * @run main CursorCompileLimitsTest
 */

import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

        try {
            TokenPattern.compile("<1>{100000}");
            throw new AssertionError("pattern above the state limit was accepted");
        } catch (IllegalArgumentException expected) {
            // The only exception type which the method documents.
        }
        CursorMatcher tokens = TokenPattern.compile("<1>{3}")
                .matcher(TokenCursor.of(new int[] {2, 1, 1, 1}));
        if (!tokens.find() || tokens.start() != 1 || tokens.end() != 4) {
            throw new AssertionError("token match");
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

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=regex
 * @summary The cursor regex parser refuses groups nested more than 96 deep with its own
 *          refusal instead of a StackOverflowError, and CursorRegex then uses the stock engine
 * @modules java.base/jdk.m3.regexcursor:+open
 * @run main/othervm DeepNestingRefusalTest regex
 */

/*
 * @test id=token
 * @summary The token pattern parser refuses groups and negations nested more than 96 deep with
 *          IllegalArgumentException instead of a StackOverflowError
 * @modules java.base/jdk.m3.regexcursor:+open
 * @run main/othervm DeepNestingRefusalTest token
 */

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.regexcursor.CharSequenceCursor;
import jdk.m3.regexcursor.CursorMatcher;
import jdk.m3.regexcursor.CursorRegex;
import jdk.m3.regexcursor.TokenCursor;
import jdk.m3.regexcursor.TokenPattern;

public final class DeepNestingRefusalTest {
    /** MAX_NESTING of RegexSubsetParser and of TokenPatternParser. */
    private static final int NESTING = 96;
    /** Deeper than a thread stack holds when every group takes a few frames. */
    private static final int DEEP = 100_000;
    private static final String[] OPENS = {"(", "(?:", "(?:b", "(?:b|"};

    private DeepNestingRefusalTest() { }

    public static void main(String[] args) throws ReflectiveOperationException {
        switch (args[0]) {
            case "regex" -> regex();
            case "token" -> token();
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    private static void regex() throws ReflectiveOperationException {
        Method parse = parser("RegexSubsetParser", String.class, int.class);
        for (String open : OPENS) {
            for (int depth : new int[] {DEEP, NESTING + 1}) {
                Throwable refusal = thrown(parse, nested(open, depth, "a"), 0);
                check(refusal != null
                        && refusal.getClass().getName().equals("jdk.m3.regexcursor.RegexRefusal")
                        && "nesting".equals(refusal.getMessage()),
                        open + " nested " + depth + " times: " + refusal);
            }
            Throwable none = thrown(parse, nested(open, NESTING, "a"), 0);
            check(none == null, open + " nested " + NESTING + " times: " + none);
        }

        // At the bound the cursor engines run; one group deeper the stock engine does.
        String deepest = nested("(", NESTING, "a");
        CursorRegex cursor = CursorRegex.compile(deepest);
        check(cursor.refusal() == null && cursor.strategy() != CursorRegex.STRATEGY_STOCK,
                "the cursor engines refused " + NESTING + " groups: " + cursor.refusal());
        same(deepest, "xaya");
        String deeper = nested("(", NESTING + 1, "a");
        cursor = CursorRegex.compile(deeper);
        check(cursor.strategy() == CursorRegex.STRATEGY_STOCK && "nesting".equals(cursor.refusal()),
                "strategy " + cursor.strategy() + ", refusal " + cursor.refusal());
        same(deeper, "xaya");
    }

    private static void token() throws ReflectiveOperationException {
        Method parse = parser("TokenPatternParser", String.class, Map.class);
        String[] deep = {nested("(", DEEP, "<1>"), nested("(?:", DEEP, "<1>"),
            "<" + "!".repeat(DEEP) + "1>"};
        for (String notation : deep) {
            Throwable error = thrown(parse, notation, Map.of());
            check(error instanceof IllegalArgumentException
                    && error.getMessage().startsWith("more than " + NESTING + " nested "),
                    notation.substring(0, 6) + "... " + DEEP + " deep: " + error);
        }

        TokenPattern groups = TokenPattern.compile(nested("(", NESTING, "<1>"));
        check(groups.groupCount() == NESTING, "groups " + groups.groupCount());
        found(groups, 1);
        // An even number of negations is the class itself, an odd number its complement.
        found(TokenPattern.compile("<" + "!".repeat(NESTING) + "1>"), 1);
        found(TokenPattern.compile("<" + "!".repeat(NESTING - 1) + "1>"), 0);
        refused(nested("(", NESTING + 1, "<1>"));
        refused(nested("(?:", NESTING + 1, "<1>"));
        refused("<" + "!".repeat(NESTING + 1) + "1>");
    }

    private static Method parser(String name, Class<?>... parameters)
            throws ReflectiveOperationException {
        Method parse = Class.forName("jdk.m3.regexcursor." + name)
                .getDeclaredMethod("parse", parameters);
        parse.setAccessible(true);
        return parse;
    }

    /** What {@code parse} threw, or {@code null} when it returned. */
    private static Throwable thrown(Method parse, Object... arguments)
            throws IllegalAccessException {
        try {
            parse.invoke(null, arguments);
            return null;
        } catch (InvocationTargetException failed) {
            return failed.getCause();
        }
    }

    private static String nested(String open, int depth, String inner) {
        return open.repeat(depth) + inner + ")".repeat(depth);
    }

    private static void same(String regex, String text) {
        Matcher stock = Pattern.compile(regex).matcher(text);
        CursorMatcher cursor = CursorRegex.compile(regex).matcher(CharSequenceCursor.whole(text));
        StringBuilder expected = new StringBuilder();
        while (stock.find()) {
            expected.append(stock.start() + "-" + stock.end() + "/"
                    + stock.start(stock.groupCount()) + " ");
        }
        StringBuilder actual = new StringBuilder();
        while (cursor.find()) {
            actual.append(cursor.start() + "-" + cursor.end() + "/"
                    + cursor.start(cursor.groupCount()) + " ");
        }
        check(expected.length() > 0 && expected.toString().contentEquals(actual),
                "expected " + expected + "but was " + actual);
    }

    private static void found(TokenPattern pattern, int start) {
        CursorMatcher tokens = pattern.matcher(TokenCursor.of(new int[] {2, 1}));
        check(tokens.find() && tokens.start() == start && tokens.end() == start + 1,
                "token match of " + pattern.notation().substring(0, 6) + "...");
    }

    private static void refused(String notation) {
        try {
            TokenPattern.compile(notation);
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("more than " + NESTING + " nested "),
                    expected.getMessage().substring(0, 40));
            return;
        }
        throw new AssertionError("accepted " + notation.substring(0, 6) + "...");
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}

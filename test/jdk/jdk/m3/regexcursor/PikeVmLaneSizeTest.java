// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors

/*
 * @test
 * @summary A pattern whose PikeVM capture lanes need more ints than an array holds runs on the
 *          stock engine with the stock results, not into a NegativeArraySizeException; token
 *          patterns report it as IllegalArgumentException
 * @modules java.base/jdk.m3.regexcursor:+open
 * @run main/othervm -Xmx256m PikeVmLaneSizeTest
 */

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.regexcursor.CharSequenceCursor;
import jdk.m3.regexcursor.CursorMatcher;
import jdk.m3.regexcursor.CursorRegex;
import jdk.m3.regexcursor.TokenCursor;
import jdk.m3.regexcursor.TokenPattern;

public class PikeVmLaneSizeTest {
    private static int checks;
    private static int failed;

    public static void main(String[] args) throws Throwable {
        // The stock engine matches 23,200 groups by recursion: give it a deep stack
        Throwable[] escaped = new Throwable[1];
        Thread deep = new Thread(null, () -> {
            try {
                run();
            } catch (Throwable t) {
                escaped[0] = t;
            }
        }, "deep", 256L << 20);
        deep.start();
        deep.join();
        if (escaped[0] != null) throw escaped[0];
        if (failed != 0) {
            throw new AssertionError(failed + " of " + checks + " checks failed");
        }
        System.out.println("PikeVmLaneSizeTest PASS checks=" + checks);
    }

    private static void run() throws Exception {
        // "^" + n empty groups: 2n + 4 NFA states of 2n + 2 slots; n = 23,169 is the first count
        // whose lanes exceed an int array
        strategy(23_168, CursorRegex.STRATEGY_PIKEVM, null);
        strategy(23_169, CursorRegex.STRATEGY_STOCK, "pikevm size");

        String wide = "()".repeat(23_200);
        sameAsStock("^" + wide, "");
        sameAsStock("^" + wide, "ab");
        // Without an anchor the lazy DFA finds the match and the PikeVM resolves the groups
        sameAsStock(wide + "b", "ab");

        tokens("^" + wide);

        // Small patterns keep their engines
        CursorMatcher small = CursorRegex.compile("^(a)(b)")
                .matcher(CharSequenceCursor.whole("ab"));
        check(small.find() && small.engine() == CursorMatcher.ENGINE_PIKEVM
                && small.start(1) == 0 && small.end(1) == 1 && small.start(2) == 1
                && small.end(2) == 2, "^(a)(b) on the PikeVM");
        CursorMatcher dfa = CursorRegex.compile("(a)[bc]").matcher(CharSequenceCursor.whole("xab"));
        check(dfa.find() && dfa.engine() == CursorMatcher.ENGINE_DFA && dfa.start(1) == 1
                && dfa.end(1) == 2, "(a)[bc] on the DFA, its group by the PikeVM");

        backstop();
    }

    private static void strategy(int groups, int expected, String refusal) {
        String what = "^ and " + groups + " groups";
        try {
            CursorRegex regex = CursorRegex.compile("^" + "()".repeat(groups));
            check(regex.strategy() == expected && Objects.equals(regex.refusal(), refusal),
                    what + ": strategy " + regex.strategy() + ", refusal " + regex.refusal());
        } catch (RuntimeException | Error e) {
            check(false, what + ": " + e);
        }
    }

    private static void sameAsStock(String regex, String text) {
        String what = (regex.startsWith("^") ? "^ and " : "") + regex.length()
                + " units of pattern on \"" + text + "\"";
        try {
            Matcher stock = Pattern.compile(regex).matcher(text);
            CursorRegex compiled = CursorRegex.compile(regex);
            what += ", strategy " + compiled.strategy();
            CursorMatcher cursor = compiled.matcher(CharSequenceCursor.whole(text));
            boolean expected = stock.find();
            boolean actual = cursor.find();
            boolean same = expected == actual;
            if (same && expected) {
                for (int group = 0; group <= stock.groupCount(); group++) {
                    if (stock.start(group) != cursor.start(group)
                            || stock.end(group) != cursor.end(group)) {
                        same = false;
                        what += ", group " + group;
                        break;
                    }
                }
            }
            check(same, what + ": find " + actual + ", stock " + expected);
        } catch (RuntimeException | Error e) {
            check(false, what + ": " + e);
        }
    }

    private static void tokens(String notation) {
        String what = "token pattern of " + notation.length() + " units";
        try {
            CursorMatcher matcher = TokenPattern.compile(notation)
                    .matcher(TokenCursor.of(new int[] {1}));
            boolean found = matcher.find();
            check(false, what + ": compiled, find " + found);
        } catch (IllegalArgumentException expected) {
            check("token pattern: pikevm size".equals(expected.getMessage()),
                    what + ": " + expected.getMessage());
        } catch (RuntimeException | Error e) {
            check(false, what + ": " + e);
        }
    }

    /** The lane product of the PikeVM itself: 4 states of 2^29 + 2 slots. */
    private static void backstop() throws Exception {
        String what = "PikeVM of 4 states and 268,435,456 groups";
        try {
            Class<?> parser = Class.forName("jdk.m3.regexcursor.RegexSubsetParser");
            Class<?> ast = Class.forName("jdk.m3.regexcursor.RegexAst");
            Class<?> nfa = Class.forName("jdk.m3.regexcursor.CursorNfa");
            Class<?> pike = Class.forName("jdk.m3.regexcursor.CursorPikeVm");
            Method parse = parser.getDeclaredMethod("parse", String.class, int.class);
            parse.setAccessible(true);
            Method forward = nfa.getDeclaredMethod("forward", ast, boolean.class);
            forward.setAccessible(true);
            Object states = forward.invoke(null, parse.invoke(null, "a", 0), false);
            Constructor<?> create = pike.getDeclaredConstructor(nfa, int.class, boolean.class);
            create.setAccessible(true);
            create.newInstance(states, 268_435_456, false);
            check(false, what + ": built");
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            check(cause instanceof ArithmeticException, what + ": " + cause);
        }
    }

    private static void check(boolean result, String what) {
        checks++;
        if (!result) {
            failed++;
            System.out.println("failed: " + what);
        } else {
            System.out.println("ok: " + what);
        }
    }
}

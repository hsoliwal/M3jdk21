// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary A full match of one dot-star among mandatory atoms stays with the engine: the
 *          predicate derives no Boolean plan for that shape, and every result is unchanged
 * @modules java.base/java.util.regex:+open
 * @run main/othervm -Xmx512m M3RegexDotStarPlanTest
 */

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class M3RegexDotStarPlanTest {
    private static final Field PLAN;
    private static int checks;

    static {
        try {
            PLAN = Pattern.class.getDeclaredField("m3BooleanPlan");
            PLAN.setAccessible(true);
        } catch (ReflectiveOperationException problem) {
            throw new ExceptionInInitializerError(problem);
        }
    }

    // One dot-star and at least one mandatory atom: the engine is cheaper, no plan.
    private static final String[] REFUSED = {
        ".*w", ".*needle i", "abc.*", "x.*y", "needle i.*", ".*\\d", "[a-z].*", "a.*b.c",
        ".*z", "(?s).*w", "(?d)x.*y", ".*\u00e9", "\\Qclass\\E.*"
    };
    // Repeated backtracking, a lone dot-star or other starred atoms: the plan is kept.
    private static final String[] KEPT = {
        ".*", "(?s).*", ".*a.*b", "a*b", "a*bc.*", "(?s).*a*", "\\p{L}*X", "a*.*", ".*b*",
        "a*a*b", "[a-z]*w"
    };
    private static final int[] FLAGS = {0, Pattern.DOTALL, Pattern.UNIX_LINES,
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE, Pattern.UNICODE_CHARACTER_CLASS,
        Pattern.MULTILINE, Pattern.COMMENTS};

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    // The plan the predicate uses, read after one use so eager and lazy derivation agree.
    private static Object plan(Pattern pattern) throws Exception {
        pattern.asMatchPredicate().test("");
        return PLAN.get(pattern);
    }

    private static List<String> inputs() {
        List<String> inputs = new ArrayList<>(List.of("", "w", "xw", "x", "y", "xy", "x y",
                "abc", "abcdef", "abc\n", "needle i", "needle i!", "a needle i", "7", "q7",
                "a\nw", "a\rw", "\nw", "\u0085w", "\u2028w", "\u2029w", "\u00e9", "q\u00e9",
                "\u00c9", "\ud83d\ude00w", "\ud83d\ude00z", "\ud83d\ude00q",
                "\ud800w", "w\udc00", "\udc00", "aXb", "abxc", "ab",
                "ac", "aab", "aaa", "bbb", "class X {}", "Class", "\u0130", "W"));
        String long1 = "the quick brown fox ".repeat(50);
        inputs.add(long1 + "w");
        inputs.add(long1 + "x");
        inputs.add(long1 + "needle i");
        inputs.add("abc" + long1);
        inputs.add("x" + long1 + "y");
        inputs.add("x" + long1 + "\ny");
        inputs.add("x" + "\u00e9".repeat(300) + "y");
        inputs.add("\u20ac".repeat(300) + "w");
        // Short enough for the quadratic backtracking of the kept shapes in every mode.
        inputs.add("a".repeat(100));
        inputs.add("a".repeat(100) + "b");
        inputs.add("a" + long1 + "b" + "c");
        return inputs;
    }

    // The engine over a non-String sequence is the reference for every public entry point.
    private static void compare(Pattern pattern, String input) {
        boolean expected = pattern.matcher(new StringBuilder(input)).matches();
        check(pattern.asMatchPredicate().test(input) == expected,
                "predicate " + pattern + " flags=" + pattern.flags() + " input=" + input);
        check(pattern.matcher(input).matches() == expected, "matcher " + pattern);
        if (pattern.flags() == 0) {
            check(Pattern.matches(pattern.pattern(), input) == expected, "Pattern.matches");
            check(input.matches(pattern.pattern()) == expected, "String.matches");
        }
    }

    public static void main(String[] args) throws Exception {
        List<String> inputs = inputs();
        for (int flags : FLAGS) {
            for (String regex : REFUSED) {
                Pattern pattern = Pattern.compile(regex, flags);
                check(plan(pattern) == null, "plan for one dot-star: " + regex + " " + flags);
                for (String input : inputs) compare(pattern, input);
            }
            for (String regex : KEPT) {
                Pattern pattern = Pattern.compile(regex, flags);
                if (flags == 0) check(plan(pattern) != null, "plan refused: " + regex);
                for (String input : inputs) compare(pattern, input);
            }
        }
        // The rule holds up to the atom bound; above it nothing was ever admitted.
        check(plan(Pattern.compile(".*" + "a".repeat(255))) == null, "255 mandatory atoms");
        check(plan(Pattern.compile("a".repeat(255) + ".*")) == null, "dot-star last");
        check(plan(Pattern.compile(".*" + "a".repeat(254) + "b*")) != null, "two stars kept");
        String many = "a".repeat(600);
        compare(Pattern.compile(".*" + "a".repeat(255)), many);
        compare(Pattern.compile(".*" + "a".repeat(255)), many + "b");
        compare(Pattern.compile(".*" + "a".repeat(254) + "b*"), many + "bb");
        // M3PatternMixedAsciiTest's ".*b" island inputs now reach the engine; keep the plan's
        // alternating ASCII and non-ASCII runs covered with a kept two-star shape.
        Pattern islands = Pattern.compile(".*.*b", Pattern.DOTALL);
        check(plan(islands) != null, "two dot-stars kept");
        for (int run : new int[] {8, 32}) {
            String text = ("\u00e9" + "a".repeat(run)).repeat(20000);
            check(islands.asMatchPredicate().test(text + "b"), "islands " + run);
            check(!islands.asMatchPredicate().test(text + "c"), "islands miss " + run);
        }
        System.out.println("M3_DOT_STAR_PLAN checks=" + checks);
    }
}

// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Compiled trigram Boolean short-circuiting is a sound Matcher.find absence gate
 * @modules java.base/java.util.regex:+open
 *          java.base/jdk.internal.mindex
 * @run main/othervm -Xmx512m M3RegexShortCircuitTest
 */

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.internal.mindex.M3TQ;

public final class M3RegexShortCircuitTest {
    private static final Field QUERY;
    // Pattern.m3Tq() derives the query on its first call; compile() does not.
    private static final Method DERIVED_QUERY;
    // 954fcf1234bc (merge-loss leaf 71) removed Matcher.m3TqScanQuery: the Boolean scan verdict now lives in the
    // Facts stamp slots while no Facts are retained (from = allowed ? regionStart : ~regionStart, to = regionEnd).
    private static final Field STAMP_FROM;
    private static final Field STAMP_TO;
    private static final Field CACHED_FACTS;
    private static long comparisons;

    static {
        try {
            QUERY = Pattern.class.getDeclaredField("m3Tq");
            QUERY.setAccessible(true);
            DERIVED_QUERY = Pattern.class.getDeclaredMethod("m3Tq");
            DERIVED_QUERY.setAccessible(true);
            STAMP_FROM = Matcher.class.getDeclaredField("m3TqFactsFrom");
            STAMP_FROM.setAccessible(true);
            STAMP_TO = Matcher.class.getDeclaredField("m3TqFactsTo");
            STAMP_TO.setAccessible(true);
            CACHED_FACTS = Matcher.class.getDeclaredField("m3TqFacts");
            CACHED_FACTS.setAccessible(true);
        } catch (ReflectiveOperationException problem) {
            throw new ExceptionInInitializerError(problem);
        }
    }

    private static void sameResult(Pattern gatedPattern, Pattern original, String text,
                                   int from, int to) throws ReflectiveOperationException {
        Matcher gated = gatedPattern.matcher(text).region(from, to);
        Matcher baseline = original.matcher(text).region(from, to);
        for (int i = 0; i < 3; i++) {
            boolean candidate = gated.find();
            boolean expected = baseline.find();
            if (candidate != expected || gated.hitEnd() != baseline.hitEnd()
                    || gated.requireEnd() != baseline.requireEnd()) {
                throw new AssertionError("find/state diverged for " + gatedPattern
                        + " at " + from + ":" + to + " on " + printable(text));
            }
            if (candidate) {
                if (gated.start() != baseline.start() || gated.end() != baseline.end()
                        || gated.groupCount() != baseline.groupCount()) {
                    throw new AssertionError("group offsets diverged");
                }
                for (int g = 0; g <= gated.groupCount(); g++) {
                    if (gated.start(g) != baseline.start(g)
                            || gated.end(g) != baseline.end(g)
                            || !java.util.Objects.equals(gated.group(g), baseline.group(g))) {
                        throw new AssertionError("group " + g + " diverged");
                    }
                }
            }
            comparisons++;
        }
        gated.reset();
        baseline.reset();
        if (gated.matches() != baseline.matches()
                || gated.lookingAt() != baseline.lookingAt()) {
            throw new AssertionError("anchored operation diverged");
        }
        comparisons += 2;
    }

    private static String printable(String text) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            builder.append(String.format("%04x", (int) text.charAt(i)));
        }
        return builder.toString();
    }

    public static void main(String[] args) throws Exception {
        List<String> patterns = List.of("abc|xyz", "abc.*xyz", "(abc|xyz)qqq", "abc",
                "(abc)z{1,2}", "(?i)abc", "^abc$", "\\babc\\b", "a*", "\\Qabc\\E");
        char[] units = { 'a', 'b', 'c', 'x', 'y', 'z', 'q', '\0', '\ud800', '\udc00', ' ' };
        Random random = new Random(0x4D335451L);
        int admitted = 0;
        for (String regex : patterns) {
            Pattern gated = Pattern.compile(regex);
            Pattern baseline = Pattern.compile(regex);
            DERIVED_QUERY.invoke(baseline); // derived once, so the null below stays
            QUERY.set(baseline, null); // exact same compiled JDK engine, prefilter disabled
            M3TQ compiled = (M3TQ) DERIVED_QUERY.invoke(gated);
            if (compiled != null && compiled.hasScanPlan()) admitted++;
            for (int sample = 0; sample < 500; sample++) {
                int len = random.nextInt(40);
                StringBuilder builder = new StringBuilder(len);
                for (int u = 0; u < len; u++) {
                    builder.append(units[random.nextInt(units.length)]);
                }
                String text = builder.toString();
                sameResult(gated, baseline, text, 0, text.length());
                int from = random.nextInt(len + 1);
                int to = from + random.nextInt(len - from + 1);
                sameResult(gated, baseline, text, from, to);
            }
        }
        if (admitted < 2) throw new AssertionError("streaming plan not installed");

        Pattern first = Pattern.compile("abc|xyz");
        Pattern second = Pattern.compile("qqq|zzz");
        Matcher reused = first.matcher("abc........qqq");
        if (!reused.find()) throw new AssertionError("first pattern");
        if (QUERY.get(first) == null || CACHED_FACTS.get(reused) != null
                || STAMP_FROM.getInt(reused) != 0 || STAMP_TO.getInt(reused) != 14) {
            throw new AssertionError("compiled scan verdict not stamped");
        }
        reused.usePattern(second).reset();
        if (!reused.find() || !"qqq".equals(reused.group())) {
            throw new AssertionError("cache leaked through Matcher.usePattern");
        }
        reused.reset("no candidate here");
        if (reused.find()) throw new AssertionError("new subject leaked old cache");
        Matcher sliced = first.matcher("abc---qqq").region(3, 9);
        if (sliced.find() || STAMP_FROM.getInt(sliced) != ~3 || STAMP_TO.getInt(sliced) != 9) {
            throw new AssertionError("region absence was not stamped");
        }
        sliced.region(0, 9);
        if (!sliced.find() || !"abc".equals(sliced.group())) {
            throw new AssertionError("region expansion reused a stale negative");
        }
        Matcher mutable = first.matcher(new StringBuilder("abc---qqq"));
        if (!mutable.find() || STAMP_FROM.getInt(mutable) != -1 || STAMP_TO.getInt(mutable) != -1) {
            throw new AssertionError("mutable input must bypass the candidate stamps");
        }
        // Pattern.LITERAL must retain the older shared facts cache for reuse
        // across a usePattern() transition, even when a scan plan is available.
        Matcher literal = Pattern.compile("acb", Pattern.LITERAL)
                .matcher("abc".repeat(100));
        if (literal.find()) throw new AssertionError("literal cold rejection");
        Object facts = CACHED_FACTS.get(literal);
        if (facts == null) throw new AssertionError("literal facts not populated");
        literal.reset();
        if (literal.find() || CACHED_FACTS.get(literal) != facts) {
            throw new AssertionError("literal reset did not preserve immutable facts");
        }
        literal.usePattern(Pattern.compile("abc", Pattern.LITERAL));
        if (!literal.find() || CACHED_FACTS.get(literal) != facts) {
            throw new AssertionError("literal facts were not shared across queries");
        }
        // Pattern.compile derives neither the query nor the Boolean plan; first use does.
        Pattern lazy = Pattern.compile("abcd");
        Field plan = Pattern.class.getDeclaredField("m3BooleanPlan");
        plan.setAccessible(true);
        Pattern star = Pattern.compile("c*a*b");
        if (QUERY.get(lazy) != null || plan.get(star) != null) {
            throw new AssertionError("Pattern.compile derived the query or the Boolean plan");
        }
        if (!lazy.matcher("xabcd").find() || QUERY.get(lazy) == null) {
            throw new AssertionError("the first search did not derive the query");
        }
        if (!star.asMatchPredicate().test("aab") || plan.get(star) == null) {
            throw new AssertionError("the first full match did not derive the Boolean plan");
        }
        System.out.println("PASS product JDK matcher comparisons=" + comparisons);
    }
}

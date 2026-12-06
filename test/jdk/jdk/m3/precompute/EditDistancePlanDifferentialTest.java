/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary EditDistancePlan agrees with a reference unit-cost UTF-16 Levenshtein DP on distance, within, banded
 *          thresholds, Myers (1..63 units) and two-row DP (0 or >63 units) paths, frontier rows / chunked appends /
 *          exact minimum-completion bounds / budgets, CharSequence view and payload accounting
 *          (MOP lane 10 mutation-kill candidate).
 * @modules java.base/jdk.m3.precompute
 * @run main/othervm EditDistancePlanDifferentialTest
 */

import java.util.Arrays;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.m3.precompute.EditDistancePlan;
import jdk.m3.precompute.EditDistancePlan.Frontier;
import jdk.m3.precompute.EditDistancePlan.FrontierLimits;
import jdk.m3.precompute.Progress;

public class EditDistancePlanDifferentialTest {
    private static final String[] ALPHABETS = {"ab", "abc", "abcd", "aAbB😀", "xyz019"};
    private static final int[] PATTERN_LENGTHS = {0, 1, 2, 3, 5, 8, 13, 31, 32, 33, 62, 63, 64, 65, 90, 130};
    private static long checks;

    public static void main(String[] args) {
        Random r = new Random(20261206L);
        for (int round = 0; round < 700; round++) {
            String alphabet = ALPHABETS[round % ALPHABETS.length];
            int m = PATTERN_LENGTHS[r.nextInt(PATTERN_LENGTHS.length)];
            String p = random(r, alphabet, m);
            String v = r.nextInt(4) == 0 ? mutate(r, p, alphabet) : random(r, alphabet, r.nextInt(m + 12));
            check(p, v, r, "round=" + round);
        }
        contracts();
        System.out.println("EDIT_DISTANCE_PLAN_DIFFERENTIAL_PASS checks=" + checks);
    }

    private static void check(String p, String v, Random r, String at) {
        EditDistancePlan plan = EditDistancePlan.compile(p);
        int m = p.length();
        at = at + " p=" + p + " v=" + v;
        eq(m, plan.patternLength(), at + " patternLength");
        eq(m >= 1 && m <= 63, plan.usesMyers(), at + " usesMyers");
        eq(true, plan.usesUtf16CodeUnits(), at + " flag");
        eq(false, EditDistancePlan.compile(p, false).usesUtf16CodeUnits(), at + " flag false");
        eq(p, plan.toString(), at + " toString");
        eq(m, plan.length(), at + " length");
        if (m > 0) {
            int i = r.nextInt(m);
            eq(p.charAt(i), plan.charAt(i), at + " charAt");
            int j = i + r.nextInt(m - i + 1);
            eq(p.substring(i, j), plan.subSequence(i, j).toString(), at + " subSequence");
        }
        long unique = p.chars().distinct().count();
        long payload = 2L * m + (plan.usesMyers() ? 10L * unique : 0L);
        eq(payload, plan.primitivePayloadBytes(), at + " primitivePayloadBytes");
        int d = ref(p, v);
        eq(d, plan.distance(v), at + " distance");
        EditDistancePlan.Workspace ws = plan.workspace();
        eq(d, plan.distance(v, ws, null), at + " distance(ws)");
        eq(d, plan.distance(v, ws, Progress.none()), at + " distance(ws reuse)");
        for (int k = 0; k <= d + 2; k++) {
            eq(d <= k, plan.within(v, k), at + " within " + k);
            eq(d <= k, plan.within(v, ws, k, Progress.none()), at + " within(ws) " + k);
        }
        eq(d, plan.distance(new StringBuilder(v)), at + " distance(StringBuilder)");
        frontier(plan, p, v, r, at);
    }

    private static void frontier(EditDistancePlan plan, String p, String v, Random r, String at) {
        int m = p.length();
        Frontier f = plan.frontier();
        eq(plan, f.plan(), at + " frontier.plan");
        eq(FrontierLimits.DEFAULT, f.limits(), at + " frontier.limits");
        eq(m, f.distance(), at + " empty frontier distance");
        int pos = 0;
        while (pos < v.length()) {
            int end = pos + 1 + r.nextInt(v.length() - pos);
            Frontier before = f;
            int beforeDistance = before.distance();
            f = r.nextBoolean() ? f.append(v.substring(pos, end)) : f.append(v, pos, end, Progress.none());
            eq(beforeDistance, before.distance(), at + " frontier immutability");
            pos = end;
            String prefix = v.substring(0, pos);
            eq(Arrays.toString(refRow(p, prefix)), Arrays.toString(f.rowCopy()), at + " rowCopy@" + pos);
        }
        eq(f, f.append(""), at + " empty append returns same checkpoint");
        int d = ref(p, v);
        eq(d, f.distance(), at + " frontier distance");
        eq(v.length(), f.inputUnits(), at + " inputUnits");
        eq((long) v.length() * Math.max(1, m), f.cellUpdates(), at + " cellUpdates");
        eq(4L * (m + 1), f.primitivePayloadBytes(), at + " frontier payload");
        for (int k = 0; k <= d + 1; k++) {
            eq(d <= k, f.within(k), at + " frontier.within " + k);
        }
        for (int rem = 0; rem <= m + 3; rem++) {
            long bound = f.minimumPossibleDistance(rem);
            String best = rem <= m ? v + p.substring(m - rem) : v + p + "#".repeat(rem - m);
            if (rem <= m) {
                eq((long) ref(p, best), bound, at + " minimumPossibleDistance attained " + rem);
            } else {
                eq((long) v.length() + rem - m, bound, at + " minimumPossibleDistance long " + rem);
            }
            String any = v + random(r, "ab#", rem);
            eq(true, bound <= ref(p, any), at + " minimumPossibleDistance lower bound " + rem);
        }
    }

    private static void contracts() {
        EditDistancePlan plan = EditDistancePlan.compile("abc");
        eq("IllegalArgumentException", outcome(() -> plan.within("abc", -1)), "within negative");
        eq("IllegalArgumentException", outcome(() -> plan.frontier().within(-1)), "frontier within negative");
        eq("IllegalArgumentException", outcome(() -> plan.frontier().minimumPossibleDistance(-1)), "negative rem");
        eq("IllegalArgumentException", outcome(() -> new FrontierLimits(-1, 1, 1)), "limits units");
        eq("IllegalArgumentException", outcome(() -> new FrontierLimits(Integer.MAX_VALUE, 1, 1)), "limits max");
        eq("IllegalArgumentException", outcome(() -> new FrontierLimits(1, -1, 1)), "limits cells");
        eq("IllegalArgumentException", outcome(() -> new FrontierLimits(1, 1, -1)), "limits bytes");
        FrontierLimits two = new FrontierLimits(2, 1000, 1 << 20);
        Frontier f = plan.frontier(two, null);
        eq("R:2", outcome(() -> f.append("ab").inputUnits()), "input budget exact");
        eq("IllegalArgumentException", outcome(() -> f.append("abc")), "input budget exceeded");
        FrontierLimits cells = new FrontierLimits(100, 6, 1 << 20);
        eq("R:6", outcome(() -> plan.frontier(cells, null).append("xy").cellUpdates()), "cell budget exact");
        eq("IllegalArgumentException", outcome(() -> plan.frontier(cells, null).append("xyz")), "cell budget exceeded");
        FrontierLimits bytes = new FrontierLimits(100, 1000, 2L * 4 * 4);
        eq("R:1", outcome(() -> plan.frontier(bytes, null).append("x").inputUnits()), "byte budget exact");
        FrontierLimits small = new FrontierLimits(100, 1000, 2L * 4 * 4 - 1);
        eq("IllegalArgumentException", outcome(() -> plan.frontier(small, null).append("x")), "byte budget exceeded");
        eq("IllegalArgumentException", outcome(() -> plan.frontier(new FrontierLimits(1, 1, 15), null)),
                "frontier workspace budget");
        eq("R:3", outcome(() -> plan.frontier(new FrontierLimits(1, 1, 16), null).distance()), "workspace exact");
        eq("IllegalArgumentException", outcome(() -> plan.distance("x", EditDistancePlan.compile("abc").workspace(),
                null)), "foreign workspace");
        eq("IndexOutOfBoundsException", outcome(() -> plan.frontier().append("ab", 1, 3, null)), "append range");
        eq("NullPointerException", outcome(() -> EditDistancePlan.compile(null)), "null pattern");
        eq("R:0", outcome(() -> EditDistancePlan.compile("").distance("")), "empty/empty");
        eq("R:4", outcome(() -> EditDistancePlan.compile("").distance("abcd")), "empty pattern");
        eq("R:false", outcome(() -> EditDistancePlan.compile("").within("abcd", 3)), "empty pattern within");
        eq("R:true", outcome(() -> EditDistancePlan.compile("").within("abcd", 4)), "empty pattern within eq");
    }

    static int ref(String p, String v) {
        return refRow(p, v)[p.length()];
    }

    /** row[j] = distance(p[0,j), v). */
    static int[] refRow(String p, String v) {
        int m = p.length();
        int[] prev = new int[m + 1];
        for (int j = 0; j <= m; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= v.length(); i++) {
            int[] cur = new int[m + 1];
            cur[0] = i;
            for (int j = 1; j <= m; j++) {
                int sub = prev[j - 1] + (p.charAt(j - 1) == v.charAt(i - 1) ? 0 : 1);
                cur[j] = Math.min(sub, Math.min(prev[j] + 1, cur[j - 1] + 1));
            }
            prev = cur;
        }
        return prev;
    }

    static String random(Random r, String alphabet, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            b.append(alphabet.charAt(r.nextInt(alphabet.length())));
        }
        return b.toString();
    }

    static String mutate(Random r, String p, String alphabet) {
        StringBuilder b = new StringBuilder(p);
        int edits = r.nextInt(4);
        for (int e = 0; e < edits; e++) {
            int op = r.nextInt(3);
            char c = alphabet.charAt(r.nextInt(alphabet.length()));
            if (op == 0 || b.length() == 0) {
                b.insert(r.nextInt(b.length() + 1), c);
            } else if (op == 1) {
                b.deleteCharAt(r.nextInt(b.length()));
            } else {
                b.setCharAt(r.nextInt(b.length()), c);
            }
        }
        return b.toString();
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static void eq(Object expected, Object actual, String what) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}

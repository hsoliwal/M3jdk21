/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary LaneAlgorithms agrees with straightforward models on sub-ranges of int[] / long[] lanes and BitSet-layout
 *          state masks: reverse, rotate (three-reversal and cycle-leader, any distance), bit reverse / rotate,
 *          stable mask compaction with mask realignment, three-way partition bounds, cyclic placement,
 *          firstAbsent / firstMissingPositive / missingNumber, sliding-window maximum indices (earliest index on
 *          ties) and range validation; untouched lane slots outside [from, to) stay intact
 *          (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @run main/othervm LaneAlgorithmsModelTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.internal.m3.collections.LaneAlgorithms;

public class LaneAlgorithmsModelTest {
    private static long checks;

    public static void main(String[] args) {
        Random r = new Random(20261206L);
        for (int round = 0; round < 4000; round++) {
            String at = "round=" + round;
            lanes(r, at);
            bits(r, at);
            placement(r, at);
            sliding(r, at);
        }
        validation();
        System.out.println("LANE_ALGORITHMS_MODEL_PASS checks=" + checks);
    }

    private static int[] ints(Random r, int n, int bound) {
        int[] a = new int[n];
        for (int i = 0; i < n; i++) {
            a[i] = r.nextInt(bound) - bound / 3;
        }
        return a;
    }

    private static long[] widen(int[] a) {
        return Arrays.stream(a).mapToLong(x -> x * 1_000_003L + (x < 0 ? Long.MIN_VALUE / 2 : 0)).toArray();
    }

    private static void lanes(Random r, String at) {
        int n = r.nextInt(20);
        int[] a = ints(r, n, 9);
        long[] l = widen(a);
        int from = r.nextInt(n + 1);
        int to = from + r.nextInt(n - from + 1);
        int dist = r.nextInt(5) == 0 ? (r.nextBoolean() ? Integer.MIN_VALUE : Integer.MAX_VALUE) : r.nextInt(41) - 20;
        String rq = at + " " + Arrays.toString(a) + " [" + from + "," + to + ") d=" + dist;
        int[] ea = a.clone();
        reverseModel(ea, from, to);
        int[] ga = a.clone();
        LaneAlgorithms.reverse(ga, from, to);
        eq(Arrays.toString(ea), Arrays.toString(ga), rq + " reverse int");
        long[] el = l.clone();
        Collections.reverse(asList(el).subList(from, to));
        long[] gl = l.clone();
        LaneAlgorithms.reverse(gl, from, to);
        eq(Arrays.toString(sub(el, l, from, to)), Arrays.toString(gl), rq + " reverse long");
        int[] ra = rotateModel(a, from, to, dist);
        int[] g1 = a.clone();
        LaneAlgorithms.rotate(g1, from, to, dist);
        eq(Arrays.toString(ra), Arrays.toString(g1), rq + " rotate int");
        int[] g2 = a.clone();
        LaneAlgorithms.rotateByCycles(g2, from, to, dist);
        eq(Arrays.toString(ra), Arrays.toString(g2), rq + " rotateByCycles int");
        long[] rl = widen(ra);
        long[] g3 = l.clone();
        LaneAlgorithms.rotate(g3, from, to, dist);
        eq(Arrays.toString(rl), Arrays.toString(g3), rq + " rotate long");
        long[] g4 = l.clone();
        LaneAlgorithms.rotateByCycles(g4, from, to, dist);
        eq(Arrays.toString(rl), Arrays.toString(g4), rq + " rotateByCycles long");
        int pivot = r.nextInt(9) - 3;
        int[] pa = a.clone();
        long packed = LaneAlgorithms.partition3(pa, from, to, pivot);
        partitionCheck(a, pa, from, to, pivot, packed, rq + " partition3 int");
        int[] pp = a.clone();
        long packed2 = LaneAlgorithms.partition3Prepared(pp, from, to, pivot, false);
        partitionCheck(a, pp, from, to, pivot, packed2, rq + " partition3Prepared int");
        long[] pl = l.clone();
        long lp = widen(new int[] {pivot})[0];
        long packed3 = LaneAlgorithms.partition3(pl, from, to, lp);
        long[] pl2 = l.clone();
        long packed4 = LaneAlgorithms.partition3Prepared(pl2, from, to, lp, false);
        eq(packed, packed3, rq + " partition3 long bounds");
        eq(packed, packed4, rq + " partition3Prepared long bounds");
        eq(sortedRange(l, from, to), sortedRange(pl, from, to), rq + " partition3 long multiset");
        // compaction
        long[] keep = new long[(n + 63) / 64 + 1];
        BitSet kb = new BitSet();
        for (int i = 0; i < n; i++) {
            if (r.nextBoolean()) {
                kb.set(i);
            }
        }
        long[] kw = kb.toLongArray();
        System.arraycopy(kw, 0, keep, 0, kw.length);
        List<Integer> kept = new ArrayList<>();
        for (int i = from; i < to; i++) {
            if (kb.get(i)) {
                kept.add(a[i]);
            }
        }
        int[] ca = a.clone();
        long[] keepI = keep.clone();
        int cnt = LaneAlgorithms.compact(ca, keepI, from, to);
        eq(kept.size(), cnt, rq + " compact count");
        for (int i = 0; i < cnt; i++) {
            eq(kept.get(i), ca[from + i], rq + " compact value " + i);
        }
        for (int i = 0; i < n; i++) {
            if (i < from || i >= to) {
                eq(a[i], ca[i], rq + " compact outside " + i);
            }
        }
        BitSet expMask = (BitSet) kb.clone();
        expMask.clear(from, to);
        expMask.set(from, from + cnt);
        eq(expMask, BitSet.valueOf(keepI), rq + " compact mask");
        long[] cl = l.clone();
        long[] keepL = keep.clone();
        eq(cnt, LaneAlgorithms.compact(cl, keepL, from, to), rq + " compact long count");
        eq(expMask, BitSet.valueOf(keepL), rq + " compact long mask");
        for (int i = 0; i < cnt; i++) {
            eq(widen(new int[] {kept.get(i)})[0], cl[from + i], rq + " compact long value " + i);
        }
    }

    private static void partitionCheck(int[] orig, int[] got, int from, int to, int pivot, long packed, String at) {
        int low = LaneAlgorithms.lowBound(packed);
        int high = LaneAlgorithms.highBound(packed);
        int lt = 0;
        int eqc = 0;
        for (int i = from; i < to; i++) {
            lt += orig[i] < pivot ? 1 : 0;
            eqc += orig[i] == pivot ? 1 : 0;
        }
        eq(from + lt, low, at + " low");
        eq(from + lt + eqc, high, at + " high");
        for (int i = from; i < to; i++) {
            int c = Integer.compare(got[i], pivot);
            eq(i < low ? -1 : i < high ? 0 : 1, c, at + " region " + i);
        }
        for (int i = 0; i < orig.length; i++) {
            if (i < from || i >= to) {
                eq(orig[i], got[i], at + " outside " + i);
            }
        }
        int[] s1 = Arrays.copyOfRange(orig, from, to);
        int[] s2 = Arrays.copyOfRange(got, from, to);
        Arrays.sort(s1);
        Arrays.sort(s2);
        eq(Arrays.toString(s1), Arrays.toString(s2), at + " multiset");
    }

    private static void bits(Random r, String at) {
        int words = 1 + r.nextInt(3);
        long[] w = new long[words];
        for (int i = 0; i < words; i++) {
            w[i] = r.nextLong();
        }
        int nbits = words * 64;
        int from = r.nextInt(nbits + 1);
        int to = from + r.nextInt(nbits - from + 1);
        int dist = r.nextInt(301) - 150;
        BitSet b = BitSet.valueOf(w);
        List<Boolean> seq = new ArrayList<>();
        for (int i = from; i < to; i++) {
            seq.add(b.get(i));
        }
        List<Boolean> rev = new ArrayList<>(seq);
        Collections.reverse(rev);
        long[] g = w.clone();
        LaneAlgorithms.reverseBits(g, from, to);
        eq(render(w, from, to, rev), BitSet.valueOf(g).toString(), at + " reverseBits [" + from + "," + to + ")");
        List<Boolean> rot = new ArrayList<>(seq);
        Collections.rotate(rot, dist);
        long[] g2 = w.clone();
        LaneAlgorithms.rotateBits(g2, from, to, dist);
        eq(render(w, from, to, rot), BitSet.valueOf(g2).toString(), at + " rotateBits d=" + dist);
    }

    private static String render(long[] w, int from, int to, List<Boolean> mid) {
        BitSet b = BitSet.valueOf(w);
        for (int i = from; i < to; i++) {
            b.set(i, mid.get(i - from));
        }
        return b.toString();
    }

    private static void placement(Random r, String at) {
        int n = r.nextInt(16);
        int base = r.nextInt(4) == 0 ? (r.nextBoolean() ? -5 : Integer.MAX_VALUE - 40) : r.nextInt(3);
        int[] a = new int[n + 2];
        for (int i = 0; i < a.length; i++) {
            a[i] = base + r.nextInt(n + 4) - 2;
        }
        int from = r.nextInt(3);
        int to = Math.min(a.length, from + n);
        String rq = at + " place " + Arrays.toString(a) + " [" + from + "," + to + ") base=" + base;
        int[] p = a.clone();
        LaneAlgorithms.cyclicPlace(p, from, to, base);
        long[] pl = Arrays.stream(a).mapToLong(x -> x).toArray();
        LaneAlgorithms.cyclicPlace(pl, from, to, (long) base);
        int m = to - from;
        for (int i = from; i < to; i++) {
            long want = (long) base + (i - from);
            boolean present = false;
            for (int j = from; j < to; j++) {
                present |= a[j] == want;
            }
            if (present) {
                eq((int) want, p[i], rq + " cyclicPlace slot " + i);
                eq(want, pl[i], rq + " cyclicPlace long slot " + i);
            }
        }
        eq(sortedRange(a, from, to), sortedRange(p, from, to), rq + " cyclicPlace multiset");
        long expected = (long) base + m;
        for (int k = m - 1; k >= 0; k--) {
            boolean present = false;
            for (int j = from; j < to; j++) {
                present |= a[j] == (long) base + k;
            }
            expected = present ? expected : (long) base + k;
        }
        if ((long) base + m <= Integer.MAX_VALUE) {
            eq((int) expected, LaneAlgorithms.firstAbsent(a.clone(), from, to, base), rq + " firstAbsent");
        } else {
            eq("IllegalArgumentException", outcome(() -> LaneAlgorithms.firstAbsent(a.clone(), from, to, base)),
                    rq + " firstAbsent overflow");
        }
        eq(expected, LaneAlgorithms.firstAbsent(Arrays.stream(a).mapToLong(x -> x).toArray(), from, to, (long) base),
                rq + " firstAbsent long");
        if (base == 1) {
            eq((int) expected, LaneAlgorithms.firstMissingPositive(a.clone(), from, to), rq + " firstMissingPositive");
        }
        if (base == 0) {
            eq((int) expected, LaneAlgorithms.missingNumber(a.clone(), from, to), rq + " missingNumber");
        }
    }

    private static void sliding(Random r, String at) {
        int n = 1 + r.nextInt(15);
        long[] v = new long[n];
        for (int i = 0; i < n; i++) {
            v[i] = r.nextInt(5) - 2;
        }
        int w = 1 + r.nextInt(n);
        int[] exp = new int[n - w + 1];
        for (int s = 0; s + w <= n; s++) {
            int best = s;
            for (int i = s; i < s + w; i++) {
                best = v[i] > v[best] ? i : best;
            }
            exp[s] = best;
        }
        eq(Arrays.toString(exp), Arrays.toString(LaneAlgorithms.slidingMaximumIndices(v, w)),
                at + " sliding " + Arrays.toString(v) + " w=" + w);
        int[] out = new int[exp.length + 3];
        Arrays.fill(out, -1);
        LaneAlgorithms.slidingMaximumIndicesInto(v, 0, n, w, out, 2, false);
        eq(-1, out[1], at + " slidingInto prefix");
        eq(Arrays.toString(exp), Arrays.toString(Arrays.copyOfRange(out, 2, 2 + exp.length)), at + " slidingInto");
        if (n > 2) {
            int from = 1;
            int to = n - 1;
            if (w <= to - from) {
                int[] sub = new int[to - from - w + 1];
                LaneAlgorithms.slidingMaximumIndicesInto(v, from, to, w, sub, 0, false);
                for (int s = 0; s < sub.length; s++) {
                    int best = from + s;
                    for (int i = from + s; i < from + s + w; i++) {
                        best = v[i] > v[best] ? i : best;
                    }
                    eq(best, sub[s], at + " slidingInto absolute index " + s);
                }
            }
        }
    }

    private static void validation() {
        int[] a = {1, 2, 3};
        long[] l = {1, 2, 3};
        eq("IndexOutOfBoundsException", outcome(() -> { LaneAlgorithms.reverse(a, 2, 1); return null; }), "reverse inverted");
        eq("IndexOutOfBoundsException", outcome(() -> { LaneAlgorithms.reverse(l, 0, 4); return null; }), "reverse long oob");
        eq("IndexOutOfBoundsException", outcome(() -> { LaneAlgorithms.rotate(a, -1, 2, 1); return null; }), "rotate negative");
        eq("IndexOutOfBoundsException", outcome(() -> { LaneAlgorithms.reverseBits(new long[1], 0, 65); return null; }),
                "reverseBits oob");
        eq("R:null", outcome(() -> { LaneAlgorithms.reverseBits(new long[1], 0, 64); return null; }), "reverseBits full");
        eq("IndexOutOfBoundsException", outcome(() -> LaneAlgorithms.compact(a, new long[0], 0, 1)), "compact mask oob");
        eq("IllegalArgumentException", outcome(() -> LaneAlgorithms.slidingMaximumIndices(l, 0)), "window 0");
        eq("IllegalArgumentException", outcome(() -> LaneAlgorithms.slidingMaximumIndices(l, 4)), "window > n");
        eq("IllegalArgumentException", outcome(() -> LaneAlgorithms.firstAbsent(new long[2], 0, 2, Long.MAX_VALUE - 1)),
                "long overflow");
        eq("R:" + (Long.MAX_VALUE - 2), outcome(() -> LaneAlgorithms.firstAbsent(new long[2], 0, 2, Long.MAX_VALUE - 2)),
                "long edge");
        eq("R:" + Integer.MAX_VALUE, outcome(() -> LaneAlgorithms.firstAbsent(new int[] {Integer.MAX_VALUE - 1}, 0, 1,
                Integer.MAX_VALUE - 1)), "int edge");
        if (!LaneAlgorithms.partition3NativeAvailable()) {
            eq("UnsatisfiedLinkError", outcomeError(() -> LaneAlgorithms.partition3Prepared(a, 0, 3, 2, true)),
                    "native partition refusal");
        }
        if (!LaneAlgorithms.slidingMaximumNativeAvailable()) {
            eq("UnsatisfiedLinkError", outcomeError(() -> {
                LaneAlgorithms.slidingMaximumIndicesInto(l, 0, 3, 2, new int[2], 0, true);
                return null;
            }), "native sliding refusal");
        }
    }

    private static void reverseModel(int[] a, int from, int to) {
        for (int i = from, j = to - 1; i < j; i++, j--) {
            int t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
    }

    private static int[] rotateModel(int[] a, int from, int to, int dist) {
        int[] out = a.clone();
        List<Integer> s = new ArrayList<>();
        for (int i = from; i < to; i++) {
            s.add(a[i]);
        }
        Collections.rotate(s, dist);
        for (int i = from; i < to; i++) {
            out[i] = s.get(i - from);
        }
        return out;
    }

    private static List<Long> asList(long[] a) {
        List<Long> out = new ArrayList<>();
        for (long x : a) {
            out.add(x);
        }
        return out;
    }

    private static long[] sub(long[] unused, long[] orig, int from, int to) {
        long[] out = orig.clone();
        for (int i = from, j = to - 1; i < j; i++, j--) {
            long t = out[i];
            out[i] = out[j];
            out[j] = t;
        }
        return out;
    }

    private static String sortedRange(int[] a, int from, int to) {
        int[] s = Arrays.copyOfRange(a, from, to);
        Arrays.sort(s);
        return Arrays.toString(s);
    }

    private static String sortedRange(long[] a, int from, int to) {
        long[] s = Arrays.copyOfRange(a, from, to);
        Arrays.sort(s);
        return Arrays.toString(s);
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName();
        }
    }

    private static String outcomeError(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (RuntimeException | LinkageError e) {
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

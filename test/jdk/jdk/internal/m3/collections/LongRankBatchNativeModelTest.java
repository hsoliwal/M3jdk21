/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary LongRankBatchNative Java paths agree with brute-force models on seeded sorted signed-long lanes (including
 *          Long.MIN_VALUE / MAX_VALUE): lower / upper / equal / floor / count / range bounds with offset windows,
 *          multiset and distinct intersection / union / difference / symmetric difference, run statistics, top-k
 *          frequency, K-diff pairs, pair-distance counts and k-th pair distance, merged selection, two-sum
 *          indices, k-closest window starts, distinct triplet sums and count-smaller-right
 *          (MOP lane 10 mutation-kill candidate).
 * @compile --patch-module jdk.m3.collections=${test.src} LongRankBatchNativeModelTest.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      jdk.internal.m3.collections.LongRankBatchNativeModelTest
 */
package jdk.internal.m3.collections;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

public class LongRankBatchNativeModelTest {
    private static long checks;

    public static void main(String[] args) {
        Random r = new Random(20261206L);
        for (int round = 0; round < 1500; round++) {
            long[] a = sorted(r, r.nextInt(24));
            long[] b = sorted(r, r.nextInt(24));
            String at = "round=" + round + " a=" + Arrays.toString(a);
            bounds(r, a, at);
            sets(a, b, at + " b=" + Arrays.toString(b));
            pairs(r, a, at);
            selection(r, a, b, at);
            misc(r, a, at);
        }
        System.out.println("LONG_RANK_BATCH_NATIVE_MODEL_PASS checks=" + checks);
    }

    private static long[] sorted(Random r, int n) {
        long[] v = new long[n];
        for (int i = 0; i < n; i++) {
            int k = r.nextInt(30);
            v[i] = k == 0 ? Long.MIN_VALUE : k == 1 ? Long.MAX_VALUE : k == 2 ? Long.MIN_VALUE + 1 : r.nextInt(13) - 6;
        }
        Arrays.sort(v);
        return v;
    }

    private static long[] queries(Random r, long[] a, int n) {
        long[] q = new long[n];
        for (int i = 0; i < n; i++) {
            q[i] = a.length > 0 && r.nextBoolean() ? a[r.nextInt(a.length)] + r.nextInt(3) - 1 : r.nextInt(17) - 8;
        }
        return q;
    }

    private static void bounds(Random r, long[] a, String at) {
        long[] q = queries(r, a, 1 + r.nextInt(8));
        int n = q.length;
        int[] lo = new int[n];
        int[] hi = new int[n];
        int[] fl = new int[n];
        for (int i = 0; i < n; i++) {
            int l = 0;
            while (l < a.length && a[l] < q[i]) {
                l++;
            }
            int h = l;
            while (h < a.length && a[h] <= q[i]) {
                h++;
            }
            lo[i] = l;
            hi[i] = h;
            fl[i] = h - 1;
        }
        String aq = at + " q=" + Arrays.toString(q);
        eq(Arrays.toString(lo), Arrays.toString(LongRankBatchNative.lowerBounds(a, q)), aq + " lowerBounds");
        eq(Arrays.toString(hi), Arrays.toString(LongRankBatchNative.upperBounds(a, q)), aq + " upperBounds");
        eq(Arrays.toString(fl), Arrays.toString(LongRankBatchNative.floorIndices(a, q)), aq + " floorIndices");
        int[] cnt = new int[n];
        int[] eqr = new int[2 * n];
        for (int i = 0; i < n; i++) {
            cnt[i] = hi[i] - lo[i];
            eqr[2 * i] = lo[i];
            eqr[2 * i + 1] = hi[i];
        }
        eq(Arrays.toString(cnt), Arrays.toString(LongRankBatchNative.counts(a, q)), aq + " counts");
        eq(Arrays.toString(eqr), Arrays.toString(LongRankBatchNative.equalRanges(a, q)), aq + " equalRanges");
        eq(Arrays.toString(eqr), Arrays.toString(LongRankBatchNative.lowerUpperBounds(a, q)), aq + " lowerUpperBounds");
        int qf = r.nextInt(n + 1);
        int len = r.nextInt(n - qf + 1);
        int of = r.nextInt(3);
        int[] out = filled(len + of + 2, -7);
        LongRankBatchNative.lowerBoundsInto(a, q, qf, len, out, of);
        window(lo, qf, len, out, of, aq + " lowerBoundsInto");
        out = filled(len + of + 2, -7);
        LongRankBatchNative.upperBoundsInto(a, q, qf, len, out, of);
        window(hi, qf, len, out, of, aq + " upperBoundsInto");
        out = filled(len + of + 2, -7);
        LongRankBatchNative.countInto(a, q, qf, len, out, of);
        window(cnt, qf, len, out, of, aq + " countInto");
        out = filled(len + of + 2, -7);
        LongRankBatchNative.floorIndicesInto(a, q, qf, len, out, of, false);
        window(fl, qf, len, out, of, aq + " floorIndicesInto");
        out = filled(2 * len + of + 2, -7);
        LongRankBatchNative.equalRangesInto(a, q, qf, len, out, of);
        window(eqr, 2 * qf, 2 * len, out, of, aq + " equalRangesInto");
        long[] from = queries(r, a, n);
        long[] to = new long[n];
        int[] rc = new int[n];
        for (int i = 0; i < n; i++) {
            int d = r.nextInt(6);
            to[i] = from[i] > Long.MAX_VALUE - d ? Long.MAX_VALUE : from[i] + d;
            for (long x : a) {
                rc[i] += x >= from[i] && x < to[i] ? 1 : 0;
            }
        }
        eq(Arrays.toString(rc), Arrays.toString(LongRankBatchNative.rangeCounts(a, from, to)), aq + " rangeCounts");
        out = filled(len + of + 2, -7);
        LongRankBatchNative.rangeCountInto(a, from, to, qf, len, out, of);
        window(rc, qf, len, out, of, aq + " rangeCountInto");
        eq("IndexOutOfBoundsException", outcome(() -> {
            LongRankBatchNative.lowerBoundsInto(a, q, 0, n, new int[n], 1);
            return null;
        }), aq + " output window refused");
    }

    private static void sets(long[] a, long[] b, String at) {
        TreeMap<Long, Integer> fa = freq(a);
        TreeMap<Long, Integer> fb = freq(b);
        Set<Long> keys = new java.util.TreeSet<>(fa.keySet());
        keys.addAll(fb.keySet());
        List<Long> inter = new ArrayList<>();
        List<Long> interD = new ArrayList<>();
        List<Long> union = new ArrayList<>();
        List<Long> unionD = new ArrayList<>();
        List<Long> diff = new ArrayList<>();
        List<Long> diffD = new ArrayList<>();
        List<Long> sym = new ArrayList<>();
        List<Long> symD = new ArrayList<>();
        for (long k : keys) {
            int x = fa.getOrDefault(k, 0);
            int y = fb.getOrDefault(k, 0);
            rep(inter, k, Math.min(x, y));
            rep(interD, k, x > 0 && y > 0 ? 1 : 0);
            rep(union, k, Math.max(x, y));
            rep(unionD, k, 1);
            rep(diff, k, Math.max(0, x - y));
            rep(diffD, k, x > 0 && y == 0 ? 1 : 0);
            rep(sym, k, Math.abs(x - y));
            rep(symD, k, (x > 0) != (y > 0) ? 1 : 0);
        }
        eq((long) inter.size(), LongRankBatchNative.intersectionCount(a, b), at + " intersectionCount");
        eq(inter.toString(), Arrays.toString(LongRankBatchNative.intersectionValues(a, b, false)), at + " intersection");
        eq(interD.toString(), Arrays.toString(LongRankBatchNative.intersectionValues(a, b, true)), at + " intersection distinct");
        eq(union.toString(), Arrays.toString(LongRankBatchNative.unionValues(a, b, false)), at + " union");
        eq(unionD.toString(), Arrays.toString(LongRankBatchNative.unionValues(a, b, true)), at + " union distinct");
        eq(diff.toString(), Arrays.toString(LongRankBatchNative.differenceValues(a, b, false)), at + " difference");
        eq(diffD.toString(), Arrays.toString(LongRankBatchNative.differenceValues(a, b, true)), at + " difference distinct");
        eq(sym.toString(), Arrays.toString(LongRankBatchNative.symmetricDifferenceValues(a, b, false)), at + " symmetric");
        eq(symD.toString(), Arrays.toString(LongRankBatchNative.symmetricDifferenceValues(a, b, true)),
                at + " symmetric distinct");
        int lf = a.length == 0 ? 0 : a.length / 3;
        int ll = a.length - lf - (a.length > 2 ? 1 : 0);
        int rf = b.length == 0 ? 0 : b.length / 4;
        int rl = b.length - rf;
        long[] aw = Arrays.copyOfRange(a, lf, lf + ll);
        long[] bw = Arrays.copyOfRange(b, rf, rf + rl);
        TreeMap<Long, Integer> wa = freq(aw);
        TreeMap<Long, Integer> wb = freq(bw);
        long multi = 0;
        long distinct = 0;
        for (Map.Entry<Long, Integer> e : wa.entrySet()) {
            int y = wb.getOrDefault(e.getKey(), 0);
            multi += Math.min(e.getValue(), y);
            distinct += y > 0 ? 1 : 0;
        }
        eq(multi, LongRankBatchNative.intersectionWindowCount(a, lf, ll, b, rf, rl, false), at + " window multiset");
        eq(distinct, LongRankBatchNative.intersectionWindowCount(a, lf, ll, b, rf, rl, true), at + " window distinct");
    }

    private static void pairs(Random r, long[] a, String at) {
        long[] small = Arrays.stream(a).filter(x -> x > -1000 && x < 1000).toArray();
        List<BigInteger> dist = new ArrayList<>();
        for (int i = 0; i < a.length; i++) {
            for (int j = i + 1; j < a.length; j++) {
                dist.add(BigInteger.valueOf(a[j]).subtract(BigInteger.valueOf(a[i])));
            }
        }
        dist.sort(null);
        long[] th = {0, 1, 2, 5, Long.MAX_VALUE};
        long[] exp = new long[th.length];
        for (int t = 0; t < th.length; t++) {
            for (BigInteger d : dist) {
                exp[t] += d.compareTo(BigInteger.valueOf(th[t])) <= 0 ? 1 : 0;
            }
        }
        eq(Arrays.toString(exp), Arrays.toString(LongRankBatchNative.pairDistanceCounts(a, th)), at + " pairDistanceCounts");
        long total = (long) a.length * (a.length - 1) / 2;
        if (total > 0) {
            long rank = 1 + r.nextInt((int) total);
            BigInteger d = dist.get((int) rank - 1);
            String e = d.bitLength() < 64 ? "R:" + d.longValue() : "ArithmeticException";
            String got = outcome(() -> LongRankBatchNative.kthPairDistance(a, rank));
            if (d.bitLength() < 64) {
                eq(e, got, at + " kthPairDistance " + rank);
            }
            long[] ranks = {1, rank, total};
            long[] kd = new long[5];
            Arrays.fill(kd, -9);
            boolean representable = dist.get((int) total - 1).bitLength() < 64;
            if (representable) {
                LongRankBatchNative.kthPairDistancesInto(a, ranks, 1, 2, kd, 2, false);
                eq(-9L, kd[1], at + " kthInto prefix");
                eq(dist.get((int) rank - 1).longValue(), kd[2], at + " kthInto rank");
                eq(dist.get((int) total - 1).longValue(), kd[3], at + " kthInto total");
                eq(Arrays.toString(new long[] {dist.get(0).longValue(), d.longValue()}),
                        Arrays.toString(LongRankBatchNative.kthPairDistances(a, new long[] {1, rank})), at + " kthPairDistances");
            }
        }
        eq("IndexOutOfBoundsException", outcome(() -> LongRankBatchNative.kthPairDistance(a, 0)), at + " rank 0");
        eq("IndexOutOfBoundsException", outcome(() -> LongRankBatchNative.kthPairDistance(a, total + 1)), at + " rank > total");
        for (long k = 0; k <= 3; k++) {
            Set<Long> firsts = new HashSet<>();
            for (int i = 0; i < small.length; i++) {
                for (int j = i + 1; j < small.length; j++) {
                    if (small[j] - small[i] == k) {
                        firsts.add(small[i]);
                    }
                }
            }
            eq((long) firsts.size(), LongRankBatchNative.distinctDifferencePairCount(small, k), at + " K-diff " + k);
        }
        long[] targets = queries(r, small, 6);
        int[] ps = LongRankBatchNative.pairSumIndices(small, targets);
        for (int t = 0; t < targets.length; t++) {
            boolean exists = false;
            for (int i = 0; i < small.length; i++) {
                for (int j = i + 1; j < small.length; j++) {
                    exists |= small[i] + small[j] == targets[t];
                }
            }
            if (!exists) {
                eq("-1,-1", ps[2 * t] + "," + ps[2 * t + 1], at + " pairSum absent " + targets[t]);
            } else {
                eq(true, ps[2 * t] >= 0 && ps[2 * t] < ps[2 * t + 1] && ps[2 * t + 1] < small.length
                        && small[ps[2 * t]] + small[ps[2 * t + 1]] == targets[t], at + " pairSum " + targets[t]);
            }
        }
    }

    private static void selection(Random r, long[] a, long[] b, String at) {
        long[] m = new long[a.length + b.length];
        System.arraycopy(a, 0, m, 0, a.length);
        System.arraycopy(b, 0, m, a.length, b.length);
        Arrays.sort(m);
        for (int k = 0; k < m.length; k++) {
            eq(m[k], LongRankBatchNative.selectMerged(a, b, k), at + " selectMerged " + k);
        }
        eq("IndexOutOfBoundsException", outcome(() -> LongRankBatchNative.selectMerged(a, b, m.length)), at + " rank oob");
        if (m.length > 0) {
            long[] ranks = {0, m.length - 1, r.nextInt(m.length), r.nextInt(m.length)};
            long[] out = new long[6];
            Arrays.fill(out, -5);
            LongRankBatchNative.selectMergedInto(a, b, ranks, 1, 3, out, 2, false);
            eq(-5L, out[1], at + " selectMergedInto prefix");
            for (int i = 0; i < 3; i++) {
                eq(m[(int) ranks[1 + i]], out[2 + i], at + " selectMergedInto " + i);
            }
        }
        long[] small = Arrays.stream(a).filter(x -> x > -1000 && x < 1000).toArray();
        if (small.length > 0) {
            int k = 1 + r.nextInt(small.length);
            long[] targets = queries(r, small, 5);
            int[] starts = LongRankBatchNative.closestWindowStarts(small, targets, k);
            for (int t = 0; t < targets.length; t++) {
                eq(closest(small, targets[t], k), starts[t], at + " closestWindow k=" + k + " x=" + targets[t]
                        + " in " + Arrays.toString(small));
            }
            eq("IllegalArgumentException", outcome(() -> LongRankBatchNative.closestWindowStarts(small, targets,
                    small.length + 1)), at + " k too large");
        }
    }

    /** LC 658 by definition: the k values nearest x (ties to smaller values); earliest window holding them. */
    private static int closest(long[] s, long x, int k) {
        List<Long> all = new ArrayList<>();
        for (long v : s) {
            all.add(v);
        }
        all.sort((p, q) -> {
            int c = Long.compare(Math.abs(p - x), Math.abs(q - x));
            return c != 0 ? c : Long.compare(p, q);
        });
        List<Long> want = new ArrayList<>(all.subList(0, k));
        want.sort(null);
        for (int st = 0; st + k <= s.length; st++) {
            List<Long> w = new ArrayList<>();
            for (int i = st; i < st + k; i++) {
                w.add(s[i]);
            }
            if (w.equals(want)) {
                return st;
            }
        }
        return -1;
    }

    private static void misc(Random r, long[] a, String at) {
        TreeMap<Long, Integer> f = freq(a);
        int run = 0;
        int best = 0;
        Long prev = null;
        for (long k : f.keySet()) {
            run = prev != null && prev != Long.MAX_VALUE && k == prev + 1 ? run + 1 : 1;
            best = Math.max(best, run);
            prev = k;
        }
        eq(((long) f.size() << 32) | best, LongRankBatchNative.runStatistics(a), at + " runStatistics");
        int k = 1 + r.nextInt(4);
        List<Long> top = new ArrayList<>(f.keySet());
        top.sort((x, y) -> f.get(x).equals(f.get(y)) ? Long.compare(x, y) : f.get(y) - f.get(x));
        List<Long> want = new ArrayList<>(top.subList(0, Math.min(k, top.size())));
        want.sort(null);
        long[] got = LongRankBatchNative.topKFrequent(a, k);
        Arrays.sort(got);
        eq(want.toString(), Arrays.toString(got), at + " topKFrequent k=" + k);
        long[] small = Arrays.stream(a).filter(x -> x > -1000 && x < 1000).toArray();
        long target = r.nextInt(9) - 4;
        Set<String> trip = new HashSet<>();
        for (int i = 0; i < small.length; i++) {
            for (int j = i + 1; j < small.length; j++) {
                for (int l = j + 1; l < small.length; l++) {
                    if (small[i] + small[j] + small[l] == target) {
                        trip.add(small[i] + "," + small[j] + "," + small[l]);
                    }
                }
            }
        }
        eq((long) trip.size(), LongRankBatchNative.distinctTripletSumCount(small, target), at + " triplets " + target);
        long[] values = new long[a.length];
        for (int i = 0; i < values.length; i++) {
            values[i] = r.nextInt(5) == 0 ? a[r.nextInt(a.length)] : r.nextInt(7) - 3;
        }
        long[] copy = values.clone();
        int[] smaller = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            for (int j = i + 1; j < values.length; j++) {
                smaller[i] += values[j] < values[i] ? 1 : 0;
            }
        }
        eq(Arrays.toString(smaller), Arrays.toString(LongRankBatchNative.countSmallerRight(values)), at + " countSmallerRight");
        eq(Arrays.toString(copy), Arrays.toString(values), at + " countSmallerRight input untouched");
    }

    private static TreeMap<Long, Integer> freq(long[] a) {
        TreeMap<Long, Integer> f = new TreeMap<>();
        for (long x : a) {
            f.merge(x, 1, Integer::sum);
        }
        return f;
    }

    private static void rep(List<Long> out, long k, int n) {
        for (int i = 0; i < n; i++) {
            out.add(k);
        }
    }

    private static int[] filled(int n, int v) {
        int[] a = new int[n];
        Arrays.fill(a, v);
        return a;
    }

    private static void window(int[] expected, int from, int len, int[] out, int of, String at) {
        for (int i = 0; i < of; i++) {
            eq(-7, out[i], at + " prefix untouched");
        }
        for (int i = 0; i < len; i++) {
            eq(expected[from + i], out[of + i], at + " slot " + i);
        }
        for (int i = of + len; i < out.length; i++) {
            eq(-7, out[i], at + " suffix untouched");
        }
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

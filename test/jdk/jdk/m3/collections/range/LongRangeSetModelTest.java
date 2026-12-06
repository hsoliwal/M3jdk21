/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary LongRangeSet agrees with a boolean-array point model on seeded add / remove / addAll / clear workloads:
 *          canonical sorted, disjoint, nonadjacent lanes; contains / intersects / covers / cardinality /
 *          copyRangeContaining / span / indexed access / forEach; addAll merge path equals one-by-one adds
 *          (ranges, capacity, payload); snapshot detachment; JAVA-backend state selection; extreme coordinates
 *          (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.collections
 * @run main/othervm LongRangeSetModelTest
 */

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;
import jdk.m3.collections.IndexPathMasks;
import jdk.m3.collections.range.LongRangeSet;

public class LongRangeSetModelTest {
    private static final int LO = -48;
    private static final int HI = 48;
    private static long checks;

    public static void main(String[] args) {
        for (long seed = 1; seed <= 60; seed++) {
            run(seed);
        }
        extremes();
        contracts();
        System.out.println("LONG_RANGE_SET_MODEL_PASS checks=" + checks);
    }

    private static void run(long seed) {
        Random r = new Random(seed);
        LongRangeSet s = new LongRangeSet(r.nextInt(3));
        boolean[] model = new boolean[HI - LO];
        for (int step = 0; step < 250; step++) {
            String at = "seed=" + seed + " step=" + step;
            long a = LO + r.nextInt(HI - LO + 1);
            long b = Math.min(HI, a + r.nextInt(12));
            switch (r.nextInt(9)) {
                case 0, 1, 2, 3 -> {
                    s.add(a, b);
                    set(model, a, b, true);
                }
                case 4, 5 -> {
                    s.remove(a, b);
                    set(model, a, b, false);
                }
                case 6 -> addAllBothWays(r, s, model, at);
                case 7 -> {
                    String before = canonical(s);
                    LongRangeSet snap = s.snapshot();
                    s.add(LO, LO + 1);
                    set(model, LO, LO + 1, true);
                    eq(before, canonical(snap), at + " snapshot detached");
                    snap.clear();
                    eq(0, snap.rangeCount(), at + " snapshot cleared");
                }
                default -> {
                    if (r.nextInt(20) == 0) {
                        s.clear();
                        Arrays.fill(model, false);
                    } else {
                        s.add(a, a);
                        s.remove(b, b);
                    }
                }
            }
            compare(s, model, r, at);
        }
    }

    private static void addAllBothWays(Random r, LongRangeSet s, boolean[] model, String at) {
        LongRangeSet src = new LongRangeSet();
        int n = r.nextInt(9);
        for (int i = 0; i < n; i++) {
            long a = LO + r.nextInt(HI - LO);
            long b = Math.min(HI, a + 1 + r.nextInt(6));
            src.add(a, b);
        }
        LongRangeSet oneByOne = s.snapshot();
        LongRangeSet sameCapacity = new LongRangeSet(s.capacity());
        sameCapacity.addAll(s);
        long[] st = src.startsToArray();
        long[] en = src.endsToArray();
        for (int i = 0; i < st.length; i++) {
            oneByOne.add(st[i], en[i]);
        }
        LongRangeSet merged = s.snapshot();
        merged.addAll(src);
        eq(canonical(oneByOne), canonical(merged), at + " addAll ranges");
        eq(oneByOne.capacity(), merged.capacity(), at + " addAll capacity");
        eq(oneByOne.payloadBytes(), merged.payloadBytes(), at + " addAll payload");
        s.addAll(src);
        s.addAll(s);
        for (int i = 0; i < st.length; i++) {
            set(model, st[i], en[i], true);
        }
    }

    private static void compare(LongRangeSet s, boolean[] model, Random r, String at) {
        s.verifyInvariants();
        List<long[]> runs = runs(model);
        eq(render(runs), canonical(s), at + " ranges");
        eq(runs.size(), s.rangeCount(), at + " rangeCount");
        eq(runs.isEmpty(), s.isEmpty(), at + " isEmpty");
        eq(true, s.capacity() >= s.rangeCount(), at + " capacity >= count");
        eq(16L * s.capacity(), s.payloadBytes(), at + " payloadBytes");
        long card = 0;
        for (boolean x : model) {
            card += x ? 1 : 0;
        }
        eq(BigInteger.valueOf(card), s.cardinality(), at + " cardinality");
        for (int i = 0; i < runs.size(); i++) {
            eq(runs.get(i)[0], s.startAt(i), at + " startAt " + i);
            eq(runs.get(i)[1], s.endAt(i), at + " endAt " + i);
        }
        eq("IndexOutOfBoundsException", outcome(() -> s.startAt(runs.size())), at + " startAt oob");
        eq("IndexOutOfBoundsException", outcome(() -> s.endAt(-1)), at + " endAt oob");
        eq(runs.isEmpty() ? "NoSuchElementException" : "R:" + runs.get(0)[0], outcome(s::spanStart), at + " spanStart");
        eq(runs.isEmpty() ? "NoSuchElementException" : "R:" + runs.get(runs.size() - 1)[1], outcome(s::spanEnd),
                at + " spanEnd");
        eq(Arrays.toString(s.startsToArray()), Arrays.toString(s.startsArray()), at + " startsArray");
        eq(Arrays.toString(s.endsToArray()), Arrays.toString(s.endsArray()), at + " endsArray");
        StringBuilder fe = new StringBuilder();
        s.forEach((x, y) -> fe.append('[').append(x).append(',').append(y).append(')'));
        eq(render(runs), fe.toString(), at + " forEach");
        for (long p = LO - 2; p <= HI + 2; p++) {
            boolean in = p >= LO && p < HI && model[(int) (p - LO)];
            eq(in, s.contains(p), at + " contains " + p);
            long[] buf = {7, 7, 7, 7};
            boolean hit = s.copyRangeContaining(p, buf, 1);
            eq(in, hit, at + " copyRangeContaining " + p);
            if (in) {
                final long pp = p;
                long[] run = runs.stream().filter(q -> q[0] <= pp && pp < q[1]).findFirst().orElseThrow();
                eq(run[0] + "," + run[1], buf[1] + "," + buf[2], at + " copied range " + p);
            } else {
                eq("7,7,7,7", buf[0] + "," + buf[1] + "," + buf[2] + "," + buf[3], at + " buffer untouched " + p);
            }
        }
        for (int q = 0; q < 40; q++) {
            long a = LO - 2 + r.nextInt(HI - LO + 4);
            long b = a + r.nextInt(10);
            boolean any = false;
            for (long p = a; p < b; p++) {
                any |= p >= LO && p < HI && model[(int) (p - LO)];
            }
            boolean oneRun = a == b || runs.stream().anyMatch(x -> x[0] <= a && b <= x[1]);
            eq(any, s.intersects(a, b), at + " intersects " + a + "," + b);
            eq(oneRun, s.covers(a, b), at + " covers " + a + "," + b);
        }
        selection(s, runs, r, at);
    }

    private static void selection(LongRangeSet s, List<long[]> runs, Random r, String at) {
        int[] states = new int[runs.size()];
        for (int i = 0; i < states.length; i++) {
            states[i] = r.nextInt(8);
        }
        int required = r.nextInt(4);
        int forbidden = 4 & (r.nextBoolean() ? 4 : 0);
        LongRangeSet sel = s.selectedByState(states, required, forbidden, IndexPathMasks.Backend.JAVA);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < runs.size(); i++) {
            if ((states[i] & required) == required && (states[i] & forbidden) == 0) {
                b.append('[').append(runs.get(i)[0]).append(',').append(runs.get(i)[1]).append(')');
            }
        }
        eq(b.toString(), canonical(sel), at + " selectedByState");
        eq("IllegalArgumentException", outcome(() -> s.selectedByState(new int[states.length + 1], 0, 0,
                IndexPathMasks.Backend.JAVA)), at + " unaligned states");
    }

    private static void extremes() {
        LongRangeSet s = new LongRangeSet();
        s.add(Long.MIN_VALUE, Long.MAX_VALUE);
        eq(BigInteger.TWO.pow(64).subtract(BigInteger.ONE), s.cardinality(), "full signed span cardinality");
        eq(true, s.contains(Long.MIN_VALUE), "contains MIN");
        eq(false, s.contains(Long.MAX_VALUE), "MAX excluded");
        s.remove(-1, 1);
        eq(2, s.rangeCount(), "split around zero");
        eq(BigInteger.TWO.pow(64).subtract(BigInteger.valueOf(3)), s.cardinality(), "split cardinality");
        eq(false, s.contains(0), "zero removed");
        eq(true, s.covers(Long.MIN_VALUE, -1), "covers left piece");
        eq(false, s.covers(Long.MIN_VALUE, 0), "does not cover gap");
        LongRangeSet t = new LongRangeSet();
        t.add(Long.MAX_VALUE - 3, Long.MAX_VALUE);
        t.add(Long.MIN_VALUE, Long.MIN_VALUE + 2);
        eq("[" + Long.MIN_VALUE + "," + (Long.MIN_VALUE + 2) + ")[" + (Long.MAX_VALUE - 3) + "," + Long.MAX_VALUE + ")",
                canonical(t), "extreme ordering");
        eq(BigInteger.valueOf(5), t.cardinality(), "extreme cardinality");
    }

    private static void contracts() {
        LongRangeSet s = new LongRangeSet();
        eq("IllegalArgumentException", outcome(() -> new LongRangeSet(-1)), "negative expected");
        eq("IllegalArgumentException", outcome(() -> { s.add(2, 1); return null; }), "reversed add");
        eq("IllegalArgumentException", outcome(() -> { s.remove(2, 1); return null; }), "reversed remove");
        eq("IllegalArgumentException", outcome(() -> s.intersects(2, 1)), "reversed intersects");
        eq("IllegalArgumentException", outcome(() -> s.covers(2, 1)), "reversed covers");
        eq("R:true", outcome(() -> s.covers(5, 5)), "empty query covered");
        eq("R:false", outcome(() -> s.intersects(5, 5)), "empty query never intersects");
        eq("IndexOutOfBoundsException", outcome(() -> s.copyRangeContaining(0, new long[2], 1)), "copy bounds");
        eq("NullPointerException", outcome(() -> { s.addAll(null); return null; }), "addAll null");
        eq(0, s.capacity(), "zero initial capacity");
        s.add(1, 3);
        eq(true, s.capacity() >= 1, "capacity grows");
        s.add(3, 5);
        eq("[1,5)", canonical(s), "touching ranges merge");
        s.add(7, 9);
        s.add(4, 8);
        eq("[1,9)", canonical(s), "bridge merges");
        s.remove(1, 9);
        eq("", canonical(s), "remove all");
        eq(0, s.rangeCount(), "empty after remove");
        LongRangeSet cme = new LongRangeSet();
        cme.add(0, 1);
        cme.add(2, 3);
        eq("ConcurrentModificationException", outcome(() -> {
            cme.forEachRange((x, y) -> cme.add(10, 11));
            return null;
        }), "forEachRange detects modification");
    }

    private static void set(boolean[] model, long a, long b, boolean v) {
        for (long p = a; p < b; p++) {
            model[(int) (p - LO)] = v;
        }
    }

    private static List<long[]> runs(boolean[] model) {
        List<long[]> out = new ArrayList<>();
        int i = 0;
        while (i < model.length) {
            if (!model[i]) {
                i++;
                continue;
            }
            int j = i;
            while (j < model.length && model[j]) {
                j++;
            }
            out.add(new long[] {LO + i, LO + j});
            i = j;
        }
        return out;
    }

    private static String render(List<long[]> runs) {
        StringBuilder b = new StringBuilder();
        runs.forEach(x -> b.append('[').append(x[0]).append(',').append(x[1]).append(')'));
        return b.toString();
    }

    private static String canonical(LongRangeSet s) {
        long[] st = s.startsToArray();
        long[] en = s.endsToArray();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < st.length; i++) {
            b.append('[').append(st[i]).append(',').append(en[i]).append(')');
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

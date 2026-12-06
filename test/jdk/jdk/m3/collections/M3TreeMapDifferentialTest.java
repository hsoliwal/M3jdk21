/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary M3TreeMap (with its SlotMap / OrderedSlotMap bases) agrees with java.util.TreeMap on seeded random
 *          put / remove / poll / iterator-remove workloads, every navigation probe, bounded and descending views,
 *          view writes, Map equality and hashCode (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.collections
 * @run main/othervm M3TreeMapDifferentialTest
 */

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Supplier;
import jdk.m3.collections.M3TreeMap;

public class M3TreeMapDifferentialTest {
    private static long checks;

    public static void main(String[] args) {
        for (long seed = 1; seed <= 16; seed++) {
            run(seed, null);
            run(seed, Comparator.reverseOrder());
        }
        emptyAndNullContract();
        System.out.println("M3_TREEMAP_DIFFERENTIAL_PASS checks=" + checks);
    }

    private static void run(long seed, Comparator<Integer> cmp) {
        Random r = new Random(seed);
        M3TreeMap<Integer, String> m = cmp == null ? new M3TreeMap<>() : new M3TreeMap<>(cmp);
        TreeMap<Integer, String> t = new TreeMap<>(cmp);
        int bound = 6 + r.nextInt(90);
        String ctx = "seed=" + seed + " cmp=" + (cmp == null ? "natural" : "reverse");
        for (int step = 0; step < 400; step++) {
            int k = r.nextInt(bound);
            String v = "v" + r.nextInt(1000);
            String at = ctx + " step=" + step;
            switch (r.nextInt(12)) {
                case 0, 1, 2, 3 -> eq(t.put(k, v), m.put(k, v), at + " put");
                case 4, 5 -> eq(t.remove(k), m.remove(k), at + " remove");
                case 6 -> eq(entry(t.pollFirstEntry()), entry(m.pollFirstEntry()), at + " pollFirst");
                case 7 -> eq(entry(t.pollLastEntry()), entry(m.pollLastEntry()), at + " pollLast");
                case 8 -> viewWrites(r, t, m, bound, at);
                case 9 -> iteratorRemove(r, t, m, at);
                case 10 -> eq(t.containsValue(v), m.containsValue(v), at + " containsValue");
                default -> eq(t.getOrDefault(k, "dflt"), m.getOrDefault(k, "dflt"), at + " getOrDefault");
            }
            compare(t, m, bound, at);
            if (step % 7 == 0) {
                views(r, t, m, bound, at);
            }
            if (step % 25 == 0) {
                m.verifyInvariants();
            }
        }
        m.clear();
        t.clear();
        compare(t, m, bound, ctx + " cleared");
    }

    private static void views(Random r, NavigableMap<Integer, String> t, NavigableMap<Integer, String> m, int bound,
                              String at) {
        int a = r.nextInt(bound + 2) - 1;
        int b = r.nextInt(bound + 2) - 1;
        Comparator<? super Integer> c = t.comparator() == null ? Comparator.naturalOrder() : t.comparator();
        int lo = c.compare(a, b) <= 0 ? a : b;
        int hi = c.compare(a, b) <= 0 ? b : a;
        boolean li = r.nextBoolean();
        boolean hiInc = r.nextBoolean();
        compare(t.subMap(lo, li, hi, hiInc), m.subMap(lo, li, hi, hiInc), bound, at + " subMap" + lo + li + hi + hiInc);
        compare(t.headMap(hi, hiInc), m.headMap(hi, hiInc), bound, at + " headMap" + hi + hiInc);
        compare(t.tailMap(lo, li), m.tailMap(lo, li), bound, at + " tailMap" + lo + li);
        compare(t.descendingMap(), m.descendingMap(), bound, at + " descending");
        compare(t.subMap(lo, li, hi, hiInc).descendingMap(), m.subMap(lo, li, hi, hiInc).descendingMap(), bound,
                at + " subMapDescending");
        compare(t.descendingMap().headMap(lo, li), m.descendingMap().headMap(lo, li), bound, at + " descHead");
        eq(t.subMap(lo, hi).size(), m.subMap(lo, hi).size(), at + " subMap(lo,hi).size");
        eq(new ArrayList<>(t.headMap(hi).keySet()), new ArrayList<>(m.headMap(hi).keySet()), at + " headMap(hi)");
        eq(new ArrayList<>(t.tailMap(lo).keySet()), new ArrayList<>(m.tailMap(lo).keySet()), at + " tailMap(lo)");
        eq(new ArrayList<>(t.descendingKeySet()), new ArrayList<>(m.descendingKeySet()), at + " descendingKeySet");
    }

    private static void viewWrites(Random r, TreeMap<Integer, String> t, M3TreeMap<Integer, String> m, int bound,
                                   String at) {
        int lo = r.nextInt(bound);
        int hi = lo + r.nextInt(bound - lo + 1);
        if (t.comparator() != null) {
            int x = lo;
            lo = hi;
            hi = x;
        }
        NavigableMap<Integer, String> tv = t.subMap(lo, true, hi, false);
        NavigableMap<Integer, String> mv = m.subMap(lo, true, hi, false);
        int k = r.nextInt(bound);
        String v = "w" + k;
        eq(outcome(() -> tv.put(k, v)), outcome(() -> mv.put(k, v)), at + " view.put " + k);
        int k2 = r.nextInt(bound);
        eq(outcome(() -> tv.remove(k2)), outcome(() -> mv.remove(k2)), at + " view.remove " + k2);
        eq(entry(tv.pollFirstEntry()), entry(mv.pollFirstEntry()), at + " view.pollFirst");
        eq(entry(tv.pollLastEntry()), entry(mv.pollLastEntry()), at + " view.pollLast");
        eq(outcome(() -> tv.keySet().remove(k)), outcome(() -> mv.keySet().remove(k)), at + " view.keySet.remove");
    }

    private static void iteratorRemove(Random r, NavigableMap<Integer, String> t, NavigableMap<Integer, String> m,
                                       String at) {
        int mod = 2 + r.nextInt(3);
        int rem = r.nextInt(mod);
        boolean desc = r.nextBoolean();
        Iterator<Map.Entry<Integer, String>> ti = (desc ? t.descendingMap() : t).entrySet().iterator();
        Iterator<Map.Entry<Integer, String>> mi = (desc ? m.descendingMap() : m).entrySet().iterator();
        while (ti.hasNext()) {
            eq(true, mi.hasNext(), at + " iterator.hasNext");
            Map.Entry<Integer, String> te = ti.next();
            Map.Entry<Integer, String> me = mi.next();
            eq(entry(te), entry(me), at + " iterator.next");
            if (Math.floorMod(te.getKey(), mod) == rem) {
                ti.remove();
                mi.remove();
            }
        }
        eq(false, mi.hasNext(), at + " iterator.exhausted");
        eq("NoSuchElementException", outcome(mi::next), at + " iterator.next past end");
    }

    private static void compare(NavigableMap<Integer, String> t, NavigableMap<Integer, String> m, int bound,
                                String at) {
        eq(t.size(), m.size(), at + " size");
        eq(t.isEmpty(), m.isEmpty(), at + " isEmpty");
        eq(entries(t), entries(m), at + " entries");
        eq(new ArrayList<>(t.values()), new ArrayList<>(m.values()), at + " values");
        eq(true, t.equals(m) && m.equals(t), at + " equals");
        eq(t.hashCode(), m.hashCode(), at + " hashCode");
        eq(outcome(t::firstKey), outcome(m::firstKey), at + " firstKey");
        eq(outcome(t::lastKey), outcome(m::lastKey), at + " lastKey");
        eq(entry(t.firstEntry()), entry(m.firstEntry()), at + " firstEntry");
        eq(entry(t.lastEntry()), entry(m.lastEntry()), at + " lastEntry");
        for (int p = -2; p <= bound + 1; p++) {
            final int q = p;
            eq(outcome(() -> t.lowerKey(q)), outcome(() -> m.lowerKey(q)), at + " lowerKey " + p);
            eq(outcome(() -> t.floorKey(q)), outcome(() -> m.floorKey(q)), at + " floorKey " + p);
            eq(outcome(() -> t.ceilingKey(q)), outcome(() -> m.ceilingKey(q)), at + " ceilingKey " + p);
            eq(outcome(() -> t.higherKey(q)), outcome(() -> m.higherKey(q)), at + " higherKey " + p);
            eq(outcome(() -> entry(t.floorEntry(q))), outcome(() -> entry(m.floorEntry(q))), at + " floorEntry " + p);
            eq(outcome(() -> entry(t.higherEntry(q))), outcome(() -> entry(m.higherEntry(q))), at + " higherEntry " + p);
            eq(outcome(() -> t.containsKey(q)), outcome(() -> m.containsKey(q)), at + " containsKey " + p);
            eq(outcome(() -> t.get(q)), outcome(() -> m.get(q)), at + " get " + p);
        }
    }

    private static void emptyAndNullContract() {
        M3TreeMap<Integer, String> m = new M3TreeMap<>();
        TreeMap<Integer, String> t = new TreeMap<>();
        compare(t, m, 4, "empty");
        eq(outcome(() -> t.put(null, "x")), outcome(() -> m.put(null, "x")), "put(null) natural");
        eq(outcome(() -> t.subMap(5, true, 1, true)), outcome(() -> m.subMap(5, true, 1, true)), "inverted subMap");
        m.put(3, "a");
        t.put(3, "a");
        eq(outcome(() -> t.headMap(3, false).put(3, "b")), outcome(() -> m.headMap(3, false).put(3, "b")),
                "out-of-range view put");
        compare(t, m, 4, "after rejected view put");
    }

    private static String entries(Map<Integer, String> map) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            b.append(e.getKey()).append('=').append(e.getValue()).append(';');
        }
        return b.toString();
    }

    private static String entry(Map.Entry<Integer, String> e) {
        return e == null ? "null" : e.getKey() + "=" + e.getValue();
    }

    private static String outcome(Supplier<?> s) {
        try {
            return "R:" + s.get();
        } catch (NoSuchElementException | IllegalArgumentException | NullPointerException | ClassCastException e) {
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

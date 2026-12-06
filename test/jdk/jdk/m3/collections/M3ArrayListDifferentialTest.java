/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary M3ArrayList agrees with java.util.ArrayList on seeded List workloads (indexed and bulk mutation,
 *          removeIf atomicity, sort, subList, list iterators, fail-fast iteration, toArray, equals / hashCode,
 *          capacity management, clone, serialization) and its IndexedListSnapshot projections (subList, slice,
 *          filtered, sorted, filteredSorted, physical indices / windows / masks, immutability)
 *          (MOP lane 10 mutation-kill candidate).
 * @modules jdk.m3.collections
 * @run main/othervm M3ArrayListDifferentialTest
 */

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.Random;
import java.util.function.Predicate;
import java.util.function.Supplier;
import jdk.m3.collections.IndexedListSnapshot;
import jdk.m3.collections.M3ArrayList;

public class M3ArrayListDifferentialTest {
    private static long checks;

    public static void main(String[] args) throws Exception {
        for (long seed = 1; seed <= 40; seed++) {
            run(seed);
        }
        contracts();
        System.out.println("M3_ARRAYLIST_DIFFERENTIAL_PASS checks=" + checks);
    }

    private static Integer val(Random r) {
        return r.nextInt(10) == 0 ? null : r.nextInt(30);
    }

    private static void run(long seed) throws Exception {
        Random r = new Random(seed);
        M3ArrayList<Integer> m = seed % 3 == 0 ? new M3ArrayList<>(r.nextInt(5)) : new M3ArrayList<>();
        ArrayList<Integer> a = new ArrayList<>();
        for (int step = 0; step < 300; step++) {
            String at = "seed=" + seed + " step=" + step;
            Integer v = val(r);
            int n = a.size();
            int i = r.nextInt(n + 1);
            switch (r.nextInt(18)) {
                case 0, 1, 2 -> eq(a.add(v), m.add(v), at + " add");
                case 3 -> eq(outcome(() -> { a.add(i, v); return a.size(); }),
                        outcome(() -> { m.add(i, v); return m.size(); }), at + " add(i)");
                case 4 -> eq(outcome(() -> a.set(i, v)), outcome(() -> m.set(i, v)), at + " set");
                case 5 -> eq(outcome(() -> a.remove(i)), outcome(() -> m.remove(i)), at + " remove(i)");
                case 6 -> eq(a.remove(v), m.remove(v), at + " remove(o)");
                case 7 -> {
                    List<Integer> src = randomList(r);
                    eq(a.addAll(src), m.addAll(src), at + " addAll");
                }
                case 8 -> {
                    List<Integer> src = randomList(r);
                    eq(outcome(() -> a.addAll(i, src)), outcome(() -> m.addAll(i, src)), at + " addAll(i)");
                }
                case 9 -> {
                    List<Integer> src = randomList(r);
                    eq(a.removeAll(src), m.removeAll(src), at + " removeAll");
                }
                case 10 -> {
                    List<Integer> src = randomList(r);
                    src.addAll(randomList(r));
                    eq(a.retainAll(src), m.retainAll(src), at + " retainAll");
                }
                case 11 -> {
                    int mod = 2 + r.nextInt(4);
                    Predicate<Integer> p = x -> x == null || x % mod == 0;
                    eq(a.removeIf(p), m.removeIf(p), at + " removeIf");
                }
                case 12 -> {
                    Comparator<Integer> c = Comparator.nullsFirst(r.nextBoolean() ? Comparator.<Integer>naturalOrder()
                            : Comparator.<Integer>reverseOrder());
                    a.sort(c);
                    m.sort(c);
                }
                case 13 -> subList(r, a, m, at);
                case 14 -> iterators(r, a, m, at);
                case 15 -> capacity(r, m, at);
                case 16 -> {
                    if (r.nextInt(8) == 0) {
                        a.clear();
                        m.clear();
                    }
                }
                default -> snapshot(r, m, at);
            }
            compare(a, m, at);
        }
        M3ArrayList<Integer> c = m.clone();
        eq(a, c, "seed=" + seed + " clone");
        c.add(99);
        eq(a, m, "seed=" + seed + " clone detached");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(m);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            Object back = in.readObject();
            eq(M3ArrayList.class, back.getClass(), "seed=" + seed + " serial class");
            eq(a, back, "seed=" + seed + " serial roundtrip");
        }
    }

    private static List<Integer> randomList(Random r) {
        List<Integer> out = new ArrayList<>();
        int n = r.nextInt(6);
        for (int i = 0; i < n; i++) {
            out.add(val(r));
        }
        return out;
    }

    private static void compare(List<Integer> a, M3ArrayList<Integer> m, String at) {
        eq(a.size(), m.size(), at + " size");
        eq(a.isEmpty(), m.isEmpty(), at + " isEmpty");
        eq(a.toString(), m.toString(), at + " contents");
        eq(true, a.equals(m) && m.equals(a), at + " equals");
        eq(a.hashCode(), m.hashCode(), at + " hashCode");
        eq(Arrays.toString(a.toArray()), Arrays.toString(m.toArray()), at + " toArray");
        Integer[] small = new Integer[Math.max(0, a.size() - 1)];
        eq(Arrays.toString(a.toArray(small)), Arrays.toString(m.toArray(new Integer[small.length])), at + " toArray(T[])");
        Integer[] big = new Integer[a.size() + 3];
        Integer[] big2 = new Integer[a.size() + 3];
        Arrays.fill(big, -7);
        Arrays.fill(big2, -7);
        eq(Arrays.toString(a.toArray(big)), Arrays.toString(m.toArray(big2)), at + " toArray(big)");
        for (Integer probe : new Integer[] {null, 0, 3, 7, 29}) {
            eq(a.indexOf(probe), m.indexOf(probe), at + " indexOf " + probe);
            eq(a.lastIndexOf(probe), m.lastIndexOf(probe), at + " lastIndexOf " + probe);
            eq(a.contains(probe), m.contains(probe), at + " contains " + probe);
        }
        eq(outcome(() -> a.get(a.size())), outcome(() -> m.get(m.size())), at + " get oob");
        eq(outcome(() -> a.get(-1)), outcome(() -> m.get(-1)), at + " get negative");
        eq(true, m.capacity() >= m.size(), at + " capacity >= size");
    }

    private static void subList(Random r, List<Integer> a, M3ArrayList<Integer> m, String at) {
        int n = a.size();
        int from = r.nextInt(n + 1);
        int to = from + r.nextInt(n - from + 1);
        List<Integer> as = a.subList(from, to);
        List<Integer> ms = m.subList(from, to);
        eq(as, ms, at + " subList");
        Integer v = val(r);
        as.add(v);
        ms.add(v);
        if (!as.isEmpty()) {
            int k = r.nextInt(as.size());
            eq(as.remove(k), ms.remove(k), at + " subList.remove");
        }
        as.removeIf(Objects::isNull);
        ms.removeIf(Objects::isNull);
        eq(as, ms, at + " subList after writes");
        if (r.nextBoolean()) {
            as.clear();
            ms.clear();
        }
    }

    private static void iterators(Random r, List<Integer> a, M3ArrayList<Integer> m, String at) {
        int start = r.nextInt(a.size() + 1);
        ListIterator<Integer> ai = a.listIterator(start);
        ListIterator<Integer> mi = m.listIterator(start);
        while (ai.hasNext()) {
            eq(ai.nextIndex(), mi.nextIndex(), at + " nextIndex");
            eq(ai.next(), mi.next(), at + " next");
            int op = r.nextInt(5);
            if (op == 0) {
                ai.remove();
                mi.remove();
            } else if (op == 1) {
                ai.set(-1);
                mi.set(-1);
            } else if (op == 2) {
                ai.add(-2);
                mi.add(-2);
            }
        }
        eq(false, mi.hasNext(), at + " exhausted");
        while (ai.hasPrevious()) {
            eq(ai.previousIndex(), mi.previousIndex(), at + " previousIndex");
            eq(ai.previous(), mi.previous(), at + " previous");
        }
        Iterator<Integer> it = m.iterator();
        if (it.hasNext()) {
            it.next();
            m.add(5);
            a.add(5);
            eq("ConcurrentModificationException", outcome(it::next), at + " fail-fast");
        }
    }

    private static void capacity(Random r, M3ArrayList<Integer> m, String at) {
        int want = m.size() + r.nextInt(40);
        m.ensureCapacity(want);
        eq(true, m.capacity() >= want, at + " ensureCapacity");
        if (r.nextBoolean()) {
            m.trimToSize();
            eq(m.size(), m.capacity(), at + " trimToSize");
            Iterator<Integer> it = m.iterator();
            m.trimToSize(true);
            eq(m.size(), m.capacity(), at + " trimToSize(true)");
            eq("ConcurrentModificationException", outcome(it::next), at + " explicit trim invalidates");
            Iterator<Integer> it2 = m.iterator();
            m.trimToSize(false);
            eq(m.isEmpty() ? "NoSuchElementException" : "R:" + m.get(0), outcome(it2::next), at + " no-op trim keeps");
        }
    }

    private static void snapshot(Random r, M3ArrayList<Integer> m, String at) {
        List<Integer> base = new ArrayList<>(m);
        IndexedListSnapshot<Integer> s = m.snapshot();
        m.add(123);
        m.remove(Integer.valueOf(123));
        eq(base, s, at + " snapshot contents");
        eq("UnsupportedOperationException", outcome(() -> s.add(1)), at + " snapshot add");
        eq("UnsupportedOperationException", outcome(() -> s.set(0, 1)), at + " snapshot set");
        eq("UnsupportedOperationException", outcome(() -> s.removeIf(x -> true)), at + " snapshot removeIf");
        eq("UnsupportedOperationException", outcome(() -> { s.clear(); return null; }), at + " snapshot clear");
        int mod = 2 + r.nextInt(3);
        Predicate<Integer> p = x -> x != null && x % mod != 0;
        IndexedListSnapshot<Integer> f = s.filtered(p);
        List<Integer> ef = base.stream().filter(p).toList();
        eq(ef, f, at + " filtered");
        physical(base, f, at + " filtered");
        Comparator<Integer> c = Comparator.nullsLast(Comparator.<Integer>naturalOrder());
        List<Integer> es = new ArrayList<>(base);
        es.sort(c);
        IndexedListSnapshot<Integer> so = s.sorted(c);
        eq(es, so, at + " sorted");
        physical(base, so, at + " sorted");
        List<Integer> efs = new ArrayList<>(ef);
        efs.sort(c);
        IndexedListSnapshot<Integer> fs = s.filteredSorted(p, c);
        eq(efs, fs, at + " filteredSorted");
        physical(base, fs, at + " filteredSorted");
        IndexedListSnapshot<Integer> all = s.filteredSorted(x -> true, c);
        eq(es, all, at + " filteredSorted all-pass");
        eq(base, s, at + " parent intact after fused sort");
        int n = base.size();
        int from = r.nextInt(n + 1);
        int len = r.nextInt(n - from + 1);
        eq(base.subList(from, from + len), s.slice(from, len), at + " slice");
        eq(base.subList(from, from + len), s.subList(from, from + len), at + " subList");
        physical(base, s.slice(from, len), at + " slice");
        List<Integer> rev = new ArrayList<>(base);
        java.util.Collections.reverse(rev);
        eq(rev, s.reversed(), at + " reversed");
        eq("IndexOutOfBoundsException", outcome(() -> s.slice(n, 1)), at + " slice oob");
        int[] dest = new int[n + 4];
        Arrays.fill(dest, -9);
        int first = r.nextInt(f.size() + 1);
        int count = f.copyPhysicalWindow(first, 3, dest, 2);
        eq(Math.min(3, f.size() - first), count, at + " copyPhysicalWindow count");
        for (int k = 0; k < count; k++) {
            eq(f.physicalIndex(first + k), dest[2 + k], at + " copyPhysicalWindow " + k);
        }
        eq(-9, dest[0], at + " window prefix untouched");
        eq("IndexOutOfBoundsException", outcome(() -> f.copyPhysicalWindow(0, -1, dest, 0)), at + " negative page");
    }

    private static void physical(List<Integer> base, IndexedListSnapshot<Integer> v, String at) {
        int[] idx = v.physicalIndices();
        eq(v.size(), idx.length, at + " physicalIndices length");
        BitSet expected = new BitSet();
        for (int k = 0; k < idx.length; k++) {
            eq(idx[k], v.physicalIndex(k), at + " physicalIndex " + k);
            eq(base.get(idx[k]), v.get(k), at + " physical value " + k);
            expected.set(idx[k]);
        }
        eq(expected, v.physicalMaskCopy(), at + " physicalMaskCopy");
        for (int k = -1; k <= base.size(); k++) {
            eq(expected.get(Math.max(0, k)) && k >= 0 && k < base.size(), v.includesPhysicalIndex(k),
                    at + " includesPhysicalIndex " + k);
        }
    }

    private static void contracts() {
        eq("IllegalArgumentException", outcome(() -> new M3ArrayList<Integer>(-1)), "negative capacity");
        eq("NullPointerException", outcome(() -> new M3ArrayList<Integer>(null)), "null source");
        M3ArrayList<Integer> m = new M3ArrayList<>(List.of(3, 1, 2));
        eq(List.of(3, 1, 2), m, "copy constructor");
        eq(3, m.capacity(), "copy constructor capacity");
        eq("IllegalArgumentException", outcome(() -> { m.ensureCapacity(-1); return null; }), "negative ensure");
        M3ArrayList<Integer> e = new M3ArrayList<>();
        eq(0, e.capacity(), "empty capacity");
        e.add(1);
        eq(true, e.capacity() >= 1, "first growth");
        M3ArrayList<Integer> atomic = new M3ArrayList<>(List.of(1, 2, 3, 4));
        eq("IllegalStateException", outcome(() -> atomic.removeIf(x -> {
            if (x == 3) {
                throw new IllegalStateException("boom");
            }
            return x % 2 == 1;
        })), "removeIf predicate failure");
        eq(List.of(1, 2, 3, 4), atomic, "removeIf commits only after predicates succeed");
        eq("NullPointerException", outcome(() -> IndexedListSnapshot.copyOf((List<Integer>) null)), "copyOf null");
        eq(List.of(5, 6), IndexedListSnapshot.copyOf(new Integer[] {5, 6}), "copyOf array");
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

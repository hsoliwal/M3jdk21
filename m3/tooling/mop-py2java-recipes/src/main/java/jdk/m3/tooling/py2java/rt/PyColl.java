// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Python list/set/dict/tuple operations. Lists are {@link ArrayList}; dicts are insertion-ordered
 * {@link LinkedHashMap} (exact Python 3.7+ order); sets are {@link LinkedHashSet}: first-insertion order,
 * which is deterministic but is NOT CPython's hash order (typed caveat SET_ORDER). Tuples:
 * {@link PyTuple.Tup} (immutable, {@code repr} with parentheses).
 */
public final class PyColl {
    private PyColl() { }

    /** Insertion-ordered dict with a fluent {@link #with} for literal construction. */
    public static class Dict<K, V> extends LinkedHashMap<K, V> {
        private static final long serialVersionUID = 1L;

        /** Puts one entry ({@code d[k] = v}) and returns this dict. */
        public Dict<K, V> with(K key, V value) {
            put(key, value);
            return this;
        }

        /** Puts every entry of {@code m} ({@code **m} in a dict display) and returns this dict. */
        public Dict<K, V> withAll(Map<? extends K, ? extends V> m) {
            putAll(m);
            return this;
        }

        /** @return {@code d[k]} for a key that is absent (KeyError; subclasses supply a default) */
        V missing(Object key) {
            throw PyError.of("KeyError", Py.repr(key));
        }
    }

    /** {@code collections.defaultdict(factory)}: {@code d[k]} inserts {@code factory()} when absent. */
    public static final class DefaultDict<K, V> extends Dict<K, V> {
        private static final long serialVersionUID = 1L;
        private final transient Supplier<? extends V> factory;

        /** @param factory default value factory */
        public DefaultDict(Supplier<? extends V> factory) {
            this.factory = factory;
        }

        @Override
        @SuppressWarnings("unchecked")
        V missing(Object key) {
            V v = factory.get();
            put((K) key, v);
            return v;
        }
    }

    /** {@code collections.Counter}: {@code c[k]} is 0 when absent (not inserted). */
    public static final class Counter<K> extends Dict<K, Long> {
        private static final long serialVersionUID = 1L;

        @Override
        Long missing(Object key) {
            return 0L;
        }

        /** {@code c.update(items)}: counts each item. */
        public void count(Iterable<? extends K> items) {
            for (K x : items) {
                merge(x, 1L, Long::sum);
            }
        }

        /** @return {@code c.most_common(n)} ({@code n < 0}: all), stable by insertion order on ties */
        public List<PyTuple.T2<K, Long>> mostCommon(long n) {
            List<PyTuple.T2<K, Long>> all = new ArrayList<>();
            forEach((k, v) -> all.add(new PyTuple.T2<>(k, v)));
            all.sort((x, y) -> Py.lt(y.b(), x.b()) ? -1 : Py.lt(x.b(), y.b()) ? 1 : 0);
            return n < 0 || n >= all.size() ? all : new ArrayList<>(all.subList(0, (int) n));
        }
    }

    /** @return {@code Counter(items)} */
    public static <K> Counter<K> counter(Iterable<? extends K> items) {
        Counter<K> c = new Counter<>();
        c.count(items);
        return c;
    }

    /** @return {@code Counter()} */
    public static <K> Counter<K> counter() {
        return new Counter<>();
    }

    /** @return {@code defaultdict(factory)} */
    public static <K, V> DefaultDict<K, V> defaultdict(Supplier<? extends V> factory) {
        return new DefaultDict<>(factory);
    }

    /** @return {@code [a, b, ...]} */
    @SafeVarargs
    public static <T> List<T> list(T... items) {
        List<T> out = new ArrayList<>(items.length);
        for (T x : items) {
            out.add(x);
        }
        return out;
    }

    /** @return {@code list(items)} */
    public static <T> List<T> listOf(Iterable<? extends T> items) {
        List<T> out = new ArrayList<>();
        items.forEach(out::add);
        return out;
    }

    /** @return {@code (a, b, ...)} for a homogeneous tuple (immutable) */
    @SafeVarargs
    public static <T> PyTuple.Tup<T> tuple(T... items) {
        List<T> out = new ArrayList<>(items.length);
        for (T x : items) {
            out.add(x);
        }
        return new PyTuple.Tup<>(out);
    }

    /** @return {@code tuple(items)} */
    public static <T> PyTuple.Tup<T> tupleOf(Iterable<? extends T> items) {
        return new PyTuple.Tup<>(listOf(items));
    }

    /** @return {@code {a, b, ...}} */
    @SafeVarargs
    public static <T> Set<T> set(T... items) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : items) {
            out.add(x);
        }
        return out;
    }

    /** @return {@code set(items)} */
    public static <T> Set<T> setOf(Iterable<? extends T> items) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : items) {
            out.add(hashed(x));
        }
        return out;
    }

    private static <T> T hashed(T x) {
        if (x instanceof List<?> || x instanceof Map<?, ?> || x instanceof Set<?>) {
            Py.hashable(x);
        }
        return x;
    }

    /** @return {@code {}} / {@code dict()} */
    public static <K, V> Dict<K, V> dict() {
        return new Dict<>();
    }

    /** @return {@code dict(m)} (shallow copy, insertion order kept) */
    public static <K, V> Dict<K, V> dictOf(Map<? extends K, ? extends V> m) {
        Dict<K, V> out = new Dict<>();
        out.putAll(m);
        return out;
    }

    /** @return {@code dict(pairs)} */
    public static <K, V> Dict<K, V> dictOfPairs(Iterable<? extends PyTuple.T2<? extends K, ? extends V>> pairs) {
        Dict<K, V> out = new Dict<>();
        for (PyTuple.T2<? extends K, ? extends V> p : pairs) {
            out.put(p.a(), p.b());
        }
        return out;
    }

    /** @return {@code dict.fromkeys(keys, value)} */
    public static <K, V> Dict<K, V> fromkeys(Iterable<? extends K> keys, V value) {
        Dict<K, V> out = new Dict<>();
        for (K k : keys) {
            out.put(hashed(k), value);
        }
        return out;
    }

    /** @return {@code a | b} for sets (new set, a's order then b's new elements) */
    public static <T> Set<T> union(Set<? extends T> a, Collection<? extends T> b) {
        Set<T> out = new LinkedHashSet<>(a);
        out.addAll(b);
        return out;
    }

    /** @return {@code s.union(*iterables)} */
    public static <T> Set<T> unionAll(Set<? extends T> s, Iterable<? extends Iterable<? extends T>> iterables) {
        Set<T> out = new LinkedHashSet<>(s);
        for (Iterable<? extends T> it : iterables) {
            it.forEach(out::add);
        }
        return out;
    }

    /** @return {@code a & b} for sets */
    public static <T> Set<T> intersection(Set<? extends T> a, Collection<?> b) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : a) {
            if (b.contains(x)) {
                out.add(x);
            }
        }
        return out;
    }

    /** @return {@code a - b} for sets */
    public static <T> Set<T> difference(Set<? extends T> a, Collection<?> b) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : a) {
            if (!b.contains(x)) {
                out.add(x);
            }
        }
        return out;
    }

    /** @return {@code a ^ b} for sets */
    public static <T> Set<T> symmetricDifference(Set<? extends T> a, Set<? extends T> b) {
        Set<T> out = difference(a, b);
        for (T x : b) {
            if (!a.contains(x)) {
                out.add(x);
            }
        }
        return out;
    }

    /** @return {@code a <= b} for sets */
    public static boolean issubset(Set<?> a, Collection<?> b) {
        return b.containsAll(a);
    }

    /** @return {@code a + b} for lists */
    public static <T> List<T> concat(List<? extends T> a, List<? extends T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    /** @return {@code a + b} for tuples */
    public static <T> PyTuple.Tup<T> concatTuple(List<? extends T> a, List<? extends T> b) {
        return new PyTuple.Tup<>(concat(a, b));
    }

    /** @return {@code l * n} */
    public static <T> List<T> repeat(List<? extends T> l, long n) {
        List<T> out = new ArrayList<>();
        for (long i = 0; i < n; i++) {
            out.addAll(l);
        }
        return l instanceof PyTuple ? new PyTuple.Tup<>(out) : out;
    }

    /** @return {@code len(c)} */
    public static long len(Collection<?> c) {
        return c.size();
    }

    /** @return {@code len(m)} */
    public static long len(Map<?, ?> m) {
        return m.size();
    }

    /** @return the Java index for Python index {@code i} of a sequence of {@code size}, or IndexError */
    public static int index(int size, long i) {
        return index(size, i, "list index out of range");
    }

    /** @return the Java index for Python index {@code i}, or IndexError with {@code message} */
    public static int index(int size, long i, String message) {
        long k = i < 0 ? i + size : i;
        if (k < 0 || k >= size) {
            throw PyError.of("IndexError", message);
        }
        return (int) k;
    }

    /**
     * @return a clamped step-1 slice bound; an omitted start is passed as {@link Long#MIN_VALUE} and an
     *     omitted stop as {@link Long#MAX_VALUE}, which clamp to 0 and {@code n} like Python's defaults
     */
    public static int sliceIndex(long i, int n, int dflt) {
        long k = i < 0 ? i + n : i;
        return (int) Math.max(0, Math.min(n, k));
    }

    /** @return the indices selected by {@code [start:stop:step]} of a sequence of length {@code n} */
    public static int[] sliceIndices(int n, long start, long stop, long step) {
        if (step == 0) {
            throw PyError.of("ValueError", "slice step cannot be zero");
        }
        long a;
        long b;
        if (step > 0) {
            a = start == Long.MIN_VALUE ? 0 : clamp(start < 0 ? start + n : start, 0, n);
            b = stop == Long.MAX_VALUE ? n : clamp(stop < 0 ? stop + n : stop, 0, n);
        } else {
            a = start == Long.MIN_VALUE ? n - 1 : clamp(start < 0 ? start + n : start, -1, n - 1);
            b = stop == Long.MAX_VALUE ? -1 : clamp(stop < 0 ? stop + n : stop, -1, n - 1);
        }
        List<Integer> out = new ArrayList<>();
        for (long i = a; step > 0 ? i < b : i > b; i += step) {
            out.add((int) i);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** @return {@code l[start:stop]} (a new list; a tuple when {@code l} is a tuple) */
    public static <T> List<T> slice(List<T> l, long start, long stop) {
        int n = l.size();
        int a = sliceIndex(start, n, 0);
        int b = sliceIndex(stop, n, n);
        List<T> out = new ArrayList<>(b > a ? l.subList(a, b) : List.of());
        return l instanceof PyTuple ? new PyTuple.Tup<>(out) : out;
    }

    /** @return {@code l[start:stop:step]} */
    public static <T> List<T> slice(List<T> l, long start, long stop, long step) {
        List<T> out = new ArrayList<>();
        for (int i : sliceIndices(l.size(), start, stop, step)) {
            out.add(l.get(i));
        }
        return l instanceof PyTuple ? new PyTuple.Tup<>(out) : out;
    }

    /** @return {@code l[i]} */
    public static <T> T getitem(List<T> l, long i) {
        return l.get(index(l.size(), i, l instanceof PyTuple ? "tuple index out of range" : "list index out of range"));
    }

    /** @return {@code d[k]} (KeyError when absent; defaultdict/Counter defaults) */
    @SuppressWarnings("unchecked")
    public static <K, V> V getitem(Map<K, V> d, Object k) {
        V v = d.get(k);
        if (v != null || d.containsKey(k)) {
            return v;
        }
        if (d instanceof Dict<K, V> dd) {
            return dd.missing(Py.hashable(k));
        }
        Py.hashable(k);
        throw PyError.of("KeyError", Py.repr(k));
    }

    /** {@code l[i] = v} */
    public static <T> void setitem(List<T> l, long i, T v) {
        l.set(index(l.size(), i, "list assignment index out of range"), v);
    }

    /** {@code del l[i]} */
    public static <T> void delitem(List<T> l, long i) {
        l.remove(index(l.size(), i, "list assignment index out of range"));
    }

    /** {@code del d[k]} */
    public static <K, V> void delitem(Map<K, V> d, Object k) {
        if (!d.containsKey(k)) {
            throw PyError.of("KeyError", Py.repr(k));
        }
        d.remove(k);
    }

    /** @return {@code d.get(k, dflt)} */
    public static <K, V> V get(Map<K, V> d, Object k, V dflt) {
        V v = d.get(k);
        return v != null || d.containsKey(k) ? v : dflt;
    }

    /** @return {@code d.get(k)} ({@code None} when absent) */
    public static <K, V> V get(Map<K, V> d, Object k) {
        return d.get(k);
    }

    /** @return {@code d.setdefault(k, dflt)} */
    public static <K, V> V setdefault(Map<K, V> d, K k, V dflt) {
        if (d.containsKey(k)) {
            return d.get(k);
        }
        d.put(k, dflt);
        return dflt;
    }

    /** @return {@code d.pop(k)} (KeyError when absent) */
    public static <K, V> V pop(Map<K, V> d, Object k) {
        if (!d.containsKey(k)) {
            throw PyError.of("KeyError", Py.repr(k));
        }
        return d.remove(k);
    }

    /** @return {@code d.pop(k, dflt)} */
    public static <K, V> V pop(Map<K, V> d, Object k, V dflt) {
        return d.containsKey(k) ? d.remove(k) : dflt;
    }

    /** @return {@code l.pop()} */
    public static <T> T pop(List<T> l) {
        if (l.isEmpty()) {
            throw PyError.of("IndexError", "pop from empty list");
        }
        return l.remove(l.size() - 1);
    }

    /** @return {@code l.pop(i)} */
    public static <T> T pop(List<T> l, long i) {
        if (l.isEmpty()) {
            throw PyError.of("IndexError", "pop from empty list");
        }
        return l.remove(index(l.size(), i, "pop index out of range"));
    }

    /** {@code l.insert(i, x)} (clamped like Python) */
    public static <T> void insert(List<T> l, long i, T x) {
        int n = l.size();
        long k = i < 0 ? Math.max(0, i + n) : Math.min(i, n);
        l.add((int) k, x);
    }

    /** @return {@code l.index(x)} */
    public static long indexOf(List<?> l, Object x) {
        for (int i = 0; i < l.size(); i++) {
            if (Py.eq(l.get(i), x)) {
                return i;
            }
        }
        throw PyError.of("ValueError", Py.repr(x) + " is not in list");
    }

    /** @return {@code l.count(x)} */
    public static long count(Collection<?> l, Object x) {
        return l.stream().filter(e -> Py.eq(e, x)).count();
    }

    /** {@code l.remove(x)}: the first equal element (ValueError when absent) */
    public static void removeValue(List<?> l, Object x) {
        for (int i = 0; i < l.size(); i++) {
            if (Py.eq(l.get(i), x)) {
                l.remove(i);
                return;
            }
        }
        throw PyError.of("ValueError", "list.remove(x): x not in list");
    }

    /** @return {@code s.pop()} for sets: the first element in iteration order (KeyError when empty) */
    public static <T> T popSet(Set<T> s) {
        java.util.Iterator<T> it = s.iterator();
        if (!it.hasNext()) {
            throw PyError.of("KeyError", "'pop from an empty set'");
        }
        T x = it.next();
        it.remove();
        return x;
    }

    /** @return {@code dict(o)} for a dynamic value: a mapping copy or (key, value) pairs */
    public static Dict<Object, Object> dictFrom(Object o) {
        if (o instanceof Map<?, ?> m) {
            return dictOf(m);
        }
        Dict<Object, Object> out = new Dict<>();
        for (Object pair : Py.iter(o)) {
            List<Object> kv = unpack(pair, 2);
            out.put(Py.hashable(kv.get(0)), kv.get(1));
        }
        return out;
    }

    /** {@code s.remove(x)} for sets (KeyError when absent) */
    public static void removeFromSet(Set<?> s, Object x) {
        if (!s.remove(x)) {
            throw PyError.of("KeyError", Py.repr(x));
        }
    }

    /** @return {@code list(reversed(l))} */
    public static <T> List<T> reversed(Iterable<? extends T> l) {
        List<T> out = listOf(l);
        Collections.reverse(out);
        return out;
    }

    /** Python's ordering for sorting: built on {@code <} only, as CPython's sort is. */
    public static final Comparator<Object> NATURAL = (a, b) -> Py.lt(a, b) ? -1 : Py.lt(b, a) ? 1 : 0;

    /** @return Python {@code <} as a comparison of two orderable values */
    public static int compare(Object a, Object b) {
        return NATURAL.compare(a, b);
    }

    /** @return {@code sorted(items)} (stable, Python ordering) */
    public static <T> List<T> sorted(Iterable<? extends T> items) {
        List<T> out = listOf(items);
        sortInPlace(out, null, false);
        return out;
    }

    /** @return {@code sorted(items, key=key, reverse=reverse)} (stable in both directions) */
    public static <T, K> List<T> sorted(Iterable<? extends T> items, Function<? super T, ? extends K> key,
            boolean reverse) {
        List<T> out = listOf(items);
        sortInPlace(out, key, reverse);
        return out;
    }

    /** {@code l.sort(key=key, reverse=reverse)}: keys computed once per element, stable */
    public static <T, K> void sortInPlace(List<T> l, Function<? super T, ? extends K> key, boolean reverse) {
        List<PyTuple.T2<Object, T>> dec = new ArrayList<>(l.size());
        for (T x : l) {
            dec.add(new PyTuple.T2<>(key == null ? x : key.apply(x), x));
        }
        Comparator<PyTuple.T2<Object, T>> cmp = (x, y) -> NATURAL.compare(x.a(), y.a());
        if (reverse) {
            Collections.reverse(dec);
        }
        dec.sort(cmp);
        if (reverse) {
            Collections.reverse(dec);
        }
        for (int i = 0; i < l.size(); i++) {
            l.set(i, dec.get(i).b());
        }
    }

    /** {@code l.sort()} */
    public static <T> void sortInPlace(List<T> l) {
        sortInPlace(l, null, false);
    }

    /** {@code l.sort(reverse=reverse)} */
    public static <T> void sortInPlace(List<T> l, boolean reverse) {
        sortInPlace(l, null, reverse);
    }

    /** @return {@code max(items)}: the first maximal element (ValueError when empty) */
    public static <T> T max(Iterable<? extends T> items) {
        return best(items, null, true, "max");
    }

    /** @return {@code min(items)}: the first minimal element (ValueError when empty) */
    public static <T> T min(Iterable<? extends T> items) {
        return best(items, null, false, "min");
    }

    /** @return {@code max(items, key=key)} */
    public static <T> T max(Iterable<? extends T> items, Function<? super T, ?> key) {
        return best(items, key, true, "max");
    }

    /** @return {@code min(items, key=key)} */
    public static <T> T min(Iterable<? extends T> items, Function<? super T, ?> key) {
        return best(items, key, false, "min");
    }

    private static <T> T best(Iterable<? extends T> items, Function<? super T, ?> key, boolean max, String name) {
        T best = null;
        Object bestKey = null;
        boolean first = true;
        for (T x : items) {
            Object k = key == null ? x : key.apply(x);
            if (first || (max ? Py.lt(bestKey, k) : Py.lt(k, bestKey))) {
                best = x;
                bestKey = k;
                first = false;
            }
        }
        if (first) {
            throw PyError.of("ValueError", name + "() iterable argument is empty");
        }
        return best;
    }

    /** @return {@code l} after checking that it unpacks into exactly {@code n} targets (ValueError otherwise) */
    public static <T> List<T> unpack(List<T> l, int n) {
        if (l.size() != n) {
            throw PyError.of("ValueError", l.size() > n ? "too many values to unpack (expected " + n + ")"
                    : "not enough values to unpack (expected " + n + ", got " + l.size() + ")");
        }
        return l;
    }

    /** @return the items of iterable {@code o}, checked to unpack into exactly {@code n} targets */
    public static List<Object> unpack(Object o, int n) {
        return unpack(listOf(Py.iter(o)), n);
    }

    /** @return {@code max(items, default=dflt)} */
    public static <T> T maxDefault(Iterable<? extends T> items, T dflt) {
        return items.iterator().hasNext() ? max(items) : dflt;
    }

    /** @return {@code min(items, default=dflt)} */
    public static <T> T minDefault(Iterable<? extends T> items, T dflt) {
        return items.iterator().hasNext() ? min(items) : dflt;
    }

    /** @return {@code max(items, key=key, default=dflt)} */
    public static <T> T maxDefault(Iterable<? extends T> items, Function<? super T, ?> key, T dflt) {
        return items.iterator().hasNext() ? max(items, key) : dflt;
    }

    /** @return {@code min(items, key=key, default=dflt)} */
    public static <T> T minDefault(Iterable<? extends T> items, Function<? super T, ?> key, T dflt) {
        return items.iterator().hasNext() ? min(items, key) : dflt;
    }

    /** {@code d.update(other)}: a Counter adds the other's counts, a dict takes its entries */
    @SuppressWarnings("unchecked")
    public static <K, V> void update(Map<K, V> d, Map<? extends K, ? extends V> other) {
        if (d instanceof Counter<?> c) {
            Counter<Object> cc = (Counter<Object>) c;
            other.forEach((k, v) -> cc.put(k, Py.asInt(v) + cc.getOrDefault(k, 0L)));
            return;
        }
        d.putAll(other);
    }

    /** {@code d.update(iterable)}: a Counter counts the elements, a dict takes (key, value) pairs */
    public static void updateFrom(Map<Object, Object> d, Iterable<?> items) {
        if ((Object) d instanceof Counter<?>) {
            for (Object x : items) {
                d.merge(Py.hashable(x), 1L, (a, b) -> (Long) a + (Long) b);
            }
            return;
        }
        for (Object pair : items) {
            List<Object> kv = unpack(pair, 2);
            d.put(Py.hashable(kv.get(0)), kv.get(1));
        }
    }

    /** @return {@code a + b} for Counters (only positive counts kept) */
    public static <K> Counter<K> counterAdd(Map<K, Long> a, Map<K, Long> b) {
        requireCounters(a, b, "+");
        Counter<K> out = new Counter<>();
        a.forEach((k, v) -> {
            long n = v + b.getOrDefault(k, 0L);
            if (n > 0) {
                out.put(k, n);
            }
        });
        b.forEach((k, v) -> {
            if (!a.containsKey(k) && v > 0) {
                out.put(k, v);
            }
        });
        return out;
    }

    /** @return {@code a - b} for Counters (only positive counts kept) */
    public static <K> Counter<K> counterSub(Map<K, Long> a, Map<K, Long> b) {
        requireCounters(a, b, "-");
        Counter<K> out = new Counter<>();
        a.forEach((k, v) -> {
            long n = v - b.getOrDefault(k, 0L);
            if (n > 0) {
                out.put(k, n);
            }
        });
        b.forEach((k, v) -> {
            if (!a.containsKey(k) && v < 0) {
                out.put(k, -v);
            }
        });
        return out;
    }

    private static void requireCounters(Map<?, ?> a, Map<?, ?> b, String op) {
        if (!(a instanceof Counter<?>) || !(b instanceof Counter<?>)) {
            throw PyError.of("TypeError", "unsupported operand type(s) for " + op + ": '" + Py.typeName(a) + "' and '"
                    + Py.typeName(b) + "'");
        }
    }

    /** @return {@code {**a, **b}} (insertion order of a, then b's new keys) */
    public static <K, V> Dict<K, V> merge(Map<? extends K, ? extends V> a, Map<? extends K, ? extends V> b) {
        Dict<K, V> out = new Dict<>();
        out.putAll(a);
        out.putAll(b);
        return out;
    }
}

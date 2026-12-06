// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Python list/set/dict/tuple operations. Lists are {@link ArrayList}; dicts are insertion-ordered
 * {@link LinkedHashMap} (exact Python 3.7+ order); sets are {@link LinkedHashSet}: first-insertion order,
 * which is deterministic but is NOT CPython's hash order (typed caveat SET_ORDER).
 */
public final class PyColl {
    private PyColl() { }

    /** Insertion-ordered dict with a fluent {@link #with} for literal construction. */
    public static final class Dict<K, V> extends LinkedHashMap<K, V> {
        private static final long serialVersionUID = 1L;

        /** Puts one entry ({@code d[k] = v}) and returns this dict. */
        public Dict<K, V> with(K key, V value) {
            put(key, value);
            return this;
        }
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
    public static <T> List<T> tuple(T... items) {
        List<T> out = new ArrayList<>(items.length);
        for (T x : items) {
            out.add(x);
        }
        return java.util.Collections.unmodifiableList(out);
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
        items.forEach(out::add);
        return out;
    }

    /** @return {@code {}} / {@code dict()} */
    public static <K, V> Dict<K, V> dict() {
        return new Dict<>();
    }

    /** @return {@code a | b} for sets (new set, a's order then b's new elements) */
    public static <T> Set<T> union(Set<? extends T> a, Set<? extends T> b) {
        Set<T> out = new LinkedHashSet<>(a);
        out.addAll(b);
        return out;
    }

    /** @return {@code a & b} for sets */
    public static <T> Set<T> intersection(Set<? extends T> a, Set<?> b) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : a) {
            if (b.contains(x)) {
                out.add(x);
            }
        }
        return out;
    }

    /** @return {@code a - b} for sets */
    public static <T> Set<T> difference(Set<? extends T> a, Set<?> b) {
        Set<T> out = new LinkedHashSet<>();
        for (T x : a) {
            if (!b.contains(x)) {
                out.add(x);
            }
        }
        return out;
    }

    /** @return {@code a + b} for lists */
    public static <T> List<T> concat(List<? extends T> a, List<? extends T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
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
        long k = i < 0 ? i + size : i;
        if (k < 0 || k >= size) {
            throw PyError.of("IndexError", "index out of range");
        }
        return (int) k;
    }

    /** @return {@code l[i]} */
    public static <T> T getitem(List<T> l, long i) {
        return l.get(index(l.size(), i));
    }

    /** @return {@code d[k]} (KeyError when absent) */
    public static <K, V> V getitem(Map<K, V> d, Object k) {
        if (!d.containsKey(k)) {
            throw PyError.of("KeyError", Py.repr(k));
        }
        return d.get(k);
    }

    /** @return {@code d.get(k, dflt)} */
    public static <K, V> V get(Map<K, V> d, Object k, V dflt) {
        return d.containsKey(k) ? d.get(k) : dflt;
    }

    /** @return {@code d.get(k)} ({@code None} when absent) */
    public static <K, V> V get(Map<K, V> d, Object k) {
        return d.get(k);
    }

    /** Python's natural ordering for int/float/str/bool values (mixed str/number raises TypeError). */
    public static final Comparator<Object> NATURAL = PyColl::compare;

    /** @return Python {@code <} as a comparison of two orderable values */
    public static int compare(Object a, Object b) {
        if (a instanceof String sa && b instanceof String sb) {
            return PyStr.compare(sa, sb);
        }
        if ((a instanceof Number || a instanceof Boolean) && (b instanceof Number || b instanceof Boolean)) {
            return Py.eq(a, b) ? 0 : toDouble(a) < toDouble(b) ? -1 : 1;
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            for (int i = 0; i < Math.min(la.size(), lb.size()); i++) {
                if (!Py.eq(la.get(i), lb.get(i))) {
                    return compare(la.get(i), lb.get(i));
                }
            }
            return Integer.compare(la.size(), lb.size());
        }
        if (a instanceof PyTuple ta && b instanceof PyTuple tb) {
            return compare(ta.items(), tb.items());
        }
        throw PyError.of("TypeError", "'<' not supported between " + Py.typeName(a) + " and " + Py.typeName(b));
    }

    private static double toDouble(Object o) {
        return o instanceof Boolean b ? (b ? 1.0 : 0.0) : ((Number) o).doubleValue();
    }

    /** @return {@code sorted(items)} (stable, Python ordering) */
    public static <T> List<T> sorted(Iterable<? extends T> items) {
        List<T> out = listOf(items);
        out.sort(NATURAL);
        return out;
    }

    /** @return {@code sorted(items, key=key, reverse=reverse)} (stable in both directions) */
    public static <T, K> List<T> sorted(Iterable<? extends T> items, Function<? super T, ? extends K> key,
            boolean reverse) {
        List<T> out = listOf(items);
        Comparator<T> cmp = (x, y) -> compare(key.apply(x), key.apply(y));
        out.sort(reverse ? cmp.reversed() : cmp);
        return out;
    }

    /** @return {@code max(items)}: the first maximal element (ValueError when empty) */
    public static <T> T max(Iterable<? extends T> items) {
        T best = null;
        boolean first = true;
        for (T x : items) {
            if (first || compare(x, best) > 0) {
                best = x;
                first = false;
            }
        }
        if (first) {
            throw PyError.of("ValueError", "max() iterable argument is empty");
        }
        return best;
    }

    /** @return {@code min(items)}: the first minimal element (ValueError when empty) */
    public static <T> T min(Iterable<? extends T> items) {
        T best = null;
        boolean first = true;
        for (T x : items) {
            if (first || compare(x, best) < 0) {
                best = x;
                first = false;
            }
        }
        if (first) {
            throw PyError.of("ValueError", "min() iterable argument is empty");
        }
        return best;
    }
}

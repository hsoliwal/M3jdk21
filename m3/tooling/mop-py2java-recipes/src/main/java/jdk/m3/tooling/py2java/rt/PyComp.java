// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

/**
 * Comprehensions and the builtins that consume generator expressions, preserving Python's evaluation
 * order and laziness: one generator ({@code for target in source}), its {@code if} filters ({@code cond})
 * and the element expression ({@code elt}). {@code any/all/next} stop at the first deciding element.
 */
public final class PyComp {
    private PyComp() { }

    /** @return {@code [elt for x in src if cond]} */
    public static <T, R> List<R> list(Iterable<T> src, Predicate<? super T> cond, Function<? super T, ? extends R> elt) {
        List<R> out = new ArrayList<>();
        for (T x : src) {
            if (cond.test(x)) {
                out.add(elt.apply(x));
            }
        }
        return out;
    }

    /** @return {@code (elt for x in src if cond)} as a materialized iterable */
    public static <T, R> Iterable<R> map(Iterable<T> src, Predicate<? super T> cond, Function<? super T, ? extends R> elt) {
        return list(src, cond, elt);
    }

    /** @return the concatenation of {@code inner(x)} for each {@code x in src if cond} (nested for clauses) */
    public static <T, R> Iterable<R> flatMap(Iterable<T> src, Predicate<? super T> cond,
            Function<? super T, ? extends Iterable<? extends R>> inner) {
        List<R> out = new ArrayList<>();
        for (T x : src) {
            if (cond.test(x)) {
                inner.apply(x).forEach(out::add);
            }
        }
        return out;
    }

    /** @return {@code enumerate(src, start)} */
    public static <T> Iterable<PyTuple.T2<Long, T>> enumerate(Iterable<T> src, long start) {
        List<PyTuple.T2<Long, T>> out = new ArrayList<>();
        long i = start;
        for (T x : src) {
            out.add(new PyTuple.T2<>(i++, x));
        }
        return out;
    }

    /** @return {@code zip(a, b, c)} */
    public static <A, B, C> Iterable<PyTuple.T3<A, B, C>> zip(Iterable<A> a, Iterable<B> b, Iterable<C> c) {
        List<PyTuple.T3<A, B, C>> out = new ArrayList<>();
        Iterator<A> ia = a.iterator();
        Iterator<B> ib = b.iterator();
        Iterator<C> ic = c.iterator();
        while (ia.hasNext() && ib.hasNext() && ic.hasNext()) {
            out.add(new PyTuple.T3<>(ia.next(), ib.next(), ic.next()));
        }
        return out;
    }

    /** @return {@code {elt for x in src if cond}} */
    public static <T, R> Set<R> set(Iterable<T> src, Predicate<? super T> cond, Function<? super T, ? extends R> elt) {
        Set<R> out = new LinkedHashSet<>();
        for (T x : src) {
            if (cond.test(x)) {
                out.add(elt.apply(x));
            }
        }
        return out;
    }

    /** @return {@code {key: value for x in src if cond}} */
    public static <T, K, V> Map<K, V> dict(Iterable<T> src, Predicate<? super T> cond,
            Function<? super T, ? extends K> key, Function<? super T, ? extends V> value) {
        Map<K, V> out = PyColl.dict();
        for (T x : src) {
            if (cond.test(x)) {
                out.put(key.apply(x), value.apply(x));
            }
        }
        return out;
    }

    /** @return {@code any(elt for x in src if cond)} */
    public static <T> boolean any(Iterable<T> src, Predicate<? super T> cond, Predicate<? super T> elt) {
        for (T x : src) {
            if (cond.test(x) && elt.test(x)) {
                return true;
            }
        }
        return false;
    }

    /** @return {@code all(elt for x in src if cond)} */
    public static <T> boolean all(Iterable<T> src, Predicate<? super T> cond, Predicate<? super T> elt) {
        for (T x : src) {
            if (cond.test(x) && !elt.test(x)) {
                return false;
            }
        }
        return true;
    }

    /** @return {@code next((elt for x in src if cond), dflt)} */
    public static <T, R> R next(Iterable<T> src, Predicate<? super T> cond, Function<? super T, ? extends R> elt, R dflt) {
        for (T x : src) {
            if (cond.test(x)) {
                return elt.apply(x);
            }
        }
        return dflt;
    }

    /** @return {@code next(elt for x in src if cond)} (StopIteration when exhausted) */
    public static <T, R> R next(Iterable<T> src, Predicate<? super T> cond, Function<? super T, ? extends R> elt) {
        for (T x : src) {
            if (cond.test(x)) {
                return elt.apply(x);
            }
        }
        throw PyError.of("StopIteration", "");
    }

    /** @return {@code sum(elt for x in src if cond)} for int elements */
    public static <T> long sumInt(Iterable<T> src, Predicate<? super T> cond, ToLongFunction<? super T> elt) {
        long total = 0;
        for (T x : src) {
            if (cond.test(x)) {
                total = Math.addExact(total, elt.applyAsLong(x));
            }
        }
        return total;
    }

    /**
     * {@code sum(elt for x in src if cond)} for float elements: CPython 3.12+ Neumaier summation.
     * Caveat SUM_EMPTY_INT: Python returns int {@code 0} for an empty input; this returns {@code 0.0}.
     */
    public static <T> double sumFloat(Iterable<T> src, Predicate<? super T> cond, ToDoubleFunction<? super T> elt) {
        PyFloat.Sum s = new PyFloat.Sum();
        for (T x : src) {
            if (cond.test(x)) {
                s.add(elt.applyAsDouble(x));
            }
        }
        return s.value();
    }

    /** @return {@code enumerate(src)} as (index, item) tuples */
    public static <T> Iterable<PyTuple.T2<Long, T>> enumerate(Iterable<T> src) {
        return () -> new Iterator<>() {
            private final Iterator<T> it = src.iterator();
            private long i;

            @Override public boolean hasNext() {
                return it.hasNext();
            }

            @Override public PyTuple.T2<Long, T> next() {
                return new PyTuple.T2<>(i++, it.next());
            }
        };
    }

    /** @return {@code range(start, stop, step)} */
    public static Iterable<Long> range(long start, long stop, long step) {
        if (step == 0) {
            throw PyError.of("ValueError", "range() arg 3 must not be zero");
        }
        return () -> new Iterator<>() {
            private long i = start;

            @Override public boolean hasNext() {
                return step > 0 ? i < stop : i > stop;
            }

            @Override public Long next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                long v = i;
                i += step;
                return v;
            }
        };
    }

    /** @return {@code zip(a, b)} */
    public static <A, B> Iterable<PyTuple.T2<A, B>> zip(Iterable<A> a, Iterable<B> b) {
        return () -> new Iterator<>() {
            private final Iterator<A> ia = a.iterator();
            private final Iterator<B> ib = b.iterator();

            @Override public boolean hasNext() {
                return ia.hasNext() && ib.hasNext();
            }

            @Override public PyTuple.T2<A, B> next() {
                return new PyTuple.T2<>(ia.next(), ib.next());
            }
        };
    }

    /** @return {@code iter(s)} for a str: one string per code point */
    public static Iterable<String> chars(String s) {
        List<String> out = new ArrayList<>();
        s.codePoints().forEach(cp -> out.add(new String(Character.toChars(cp))));
        return out;
    }

    /** @return {@code d.items()} */
    public static <K, V> Iterable<PyTuple.T2<K, V>> items(Map<K, V> d) {
        List<PyTuple.T2<K, V>> out = new ArrayList<>(d.size());
        d.forEach((k, v) -> out.add(new PyTuple.T2<>(k, v)));
        return out;
    }
}

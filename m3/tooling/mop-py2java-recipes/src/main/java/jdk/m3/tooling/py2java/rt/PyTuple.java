// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.RandomAccess;

/**
 * Python tuples. {@code T2..T8}: fixed arity with static element types (fields {@code a..h});
 * {@link Tup}: any arity, one element type (homogeneous or dynamic). Equality and hashing follow the
 * element sequence, so every representation of the same tuple is equal (Python {@code ==}/{@code hash}).
 * {@link #items()} gives the JSON/list view.
 */
public interface PyTuple {
    /** @return the elements in order */
    List<Object> items();

    /** @return a dynamic tuple of {@code items} */
    static Tup<Object> of(Object... items) {
        return new Tup<>(Arrays.asList(items.clone()));
    }

    /** Immutable tuple of any arity backed by a list snapshot. */
    final class Tup<T> extends AbstractList<T> implements PyTuple, RandomAccess {
        private final List<T> items;

        /** Wraps {@code items} (not copied: callers pass a fresh list). */
        public Tup(List<T> items) {
            this.items = items;
        }

        @Override public T get(int index) {
            return items.get(index);
        }

        @Override public int size() {
            return items.size();
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<Object> items() {
            return (List<Object>) items;
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items.equals(t.items());
        }

        @Override public int hashCode() {
            return items.hashCode();
        }
    }

    /** Two-element tuple. */
    record T2<A, B>(A a, B b) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Three-element tuple. */
    record T3<A, B, C>(A a, B b, C c) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Four-element tuple. */
    record T4<A, B, C, D>(A a, B b, C c, D d) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c, d);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Five-element tuple. */
    record T5<A, B, C, D, E>(A a, B b, C c, D d, E e) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c, d, e);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Six-element tuple. */
    record T6<A, B, C, D, E, F>(A a, B b, C c, D d, E e, F f) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c, d, e, f);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Seven-element tuple. */
    record T7<A, B, C, D, E, F, G>(A a, B b, C c, D d, E e, F f, G g) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c, d, e, f, g);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

    /** Eight-element tuple. */
    record T8<A, B, C, D, E, F, G, H>(A a, B b, C c, D d, E e, F f, G g, H h) implements PyTuple {
        @Override public List<Object> items() {
            return Arrays.asList(a, b, c, d, e, f, g, h);
        }

        @Override public boolean equals(Object o) {
            return o instanceof PyTuple t && items().equals(t.items());
        }

        @Override public int hashCode() {
            return items().hashCode();
        }
    }

}

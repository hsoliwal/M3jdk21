// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.List;

/** Fixed-arity Python tuples with static element types; {@link #items()} gives the JSON/list view. */
public sealed interface PyTuple permits PyTuple.T2, PyTuple.T3, PyTuple.T4 {
    /** @return the elements in order */
    List<Object> items();

    /** Two-element tuple. */
    record T2<A, B>(A a, B b) implements PyTuple {
        @Override public List<Object> items() { return java.util.Arrays.asList(a, b); }
    }

    /** Three-element tuple. */
    record T3<A, B, C>(A a, B b, C c) implements PyTuple {
        @Override public List<Object> items() { return java.util.Arrays.asList(a, b, c); }
    }

    /** Four-element tuple. */
    record T4<A, B, C, D>(A a, B b, C c, D d) implements PyTuple {
        @Override public List<Object> items() { return java.util.Arrays.asList(a, b, c, d); }
    }
}

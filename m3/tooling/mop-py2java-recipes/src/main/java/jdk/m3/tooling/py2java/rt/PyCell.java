// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

/** A closure cell: a local that a nested function rebinds through {@code nonlocal}. */
public final class PyCell<T> {
    /** The current value. */
    public T v;

    /** @param initial initial value */
    public PyCell(T initial) {
        this.v = initial;
    }
}

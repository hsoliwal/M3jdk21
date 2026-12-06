// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.Collection;
import java.util.Map;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Python {@code a or b} / {@code a and b} as values: the result is one of the operands, and the right
 * operand is evaluated only when needed (hence the supplier).
 */
public final class PyBool {
    private PyBool() { }

    /** @return {@code a or b} for str */
    public static String orStr(String a, Supplier<String> b) {
        return !a.isEmpty() ? a : b.get();
    }

    /** @return {@code a or b} for float */
    public static double orFloat(double a, DoubleSupplier b) {
        return a != 0.0 ? a : b.getAsDouble();
    }

    /** @return {@code a or b} for int */
    public static long orInt(long a, LongSupplier b) {
        return a != 0L ? a : b.getAsLong();
    }

    /** @return {@code a or b} for list/set */
    public static <T extends Collection<?>> T orColl(T a, Supplier<T> b) {
        return !a.isEmpty() ? a : b.get();
    }

    /** @return {@code a or b} for dict */
    public static <T extends Map<?, ?>> T orMap(T a, Supplier<T> b) {
        return !a.isEmpty() ? a : b.get();
    }

    /** @return {@code a or b} for dynamic values */
    public static Object orObj(Object a, Supplier<Object> b) {
        return Py.truthy(a) ? a : b.get();
    }

    /** @return {@code a and b} for str */
    public static String andStr(String a, Supplier<String> b) {
        return a.isEmpty() ? a : b.get();
    }

    /** @return {@code a and b} for float */
    public static double andFloat(double a, DoubleSupplier b) {
        return a == 0.0 ? a : b.getAsDouble();
    }

    /** @return {@code a and b} for int */
    public static long andInt(long a, LongSupplier b) {
        return a == 0L ? a : b.getAsLong();
    }

    /** @return {@code a and b} for dynamic values */
    public static Object andObj(Object a, Supplier<Object> b) {
        return !Py.truthy(a) ? a : b.get();
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigInteger;

/** Python numeric operators and the {@code math} module, with CPython's errors and tie rules. */
public final class PyMath {
    private static final long EXACT = 1L << 53;

    private PyMath() { }

    /** @return {@code a / b} for floats (ZeroDivisionError on zero) */
    public static double div(double a, double b) {
        if (b == 0.0) {
            throw PyError.of("ZeroDivisionError", "float division by zero");
        }
        return a / b;
    }

    /** @return {@code a / b} for ints: correctly rounded true division */
    public static double div(long a, long b) {
        if (b == 0) {
            throw PyError.of("ZeroDivisionError", "division by zero");
        }
        if (Math.abs(a) <= EXACT && Math.abs(b) <= EXACT) {
            return (double) a / (double) b;
        }
        double q = PyFloat.divide(BigInteger.valueOf(a).abs(), BigInteger.valueOf(b).abs());
        return (a < 0) != (b < 0) ? -q : q;
    }

    /** @return {@code a // b} for ints (floor) */
    public static long floordiv(long a, long b) {
        if (b == 0) {
            throw PyError.of("ZeroDivisionError", "integer division or modulo by zero");
        }
        return Math.floorDiv(a, b);
    }

    /** @return {@code a % b} for ints (sign of the divisor) */
    public static long mod(long a, long b) {
        if (b == 0) {
            throw PyError.of("ZeroDivisionError", "integer modulo by zero");
        }
        return Math.floorMod(a, b);
    }

    /** @return {@code min(a, b)}: {@code b} only if {@code b < a} */
    public static double min(double a, double b) {
        return b < a ? b : a;
    }

    /** @return {@code max(a, b)}: {@code b} only if {@code b > a} */
    public static double max(double a, double b) {
        return b > a ? b : a;
    }

    /** @return {@code min(a, b)} for ints */
    public static long min(long a, long b) {
        return Math.min(a, b);
    }

    /** @return {@code max(a, b)} for ints */
    public static long max(long a, long b) {
        return Math.max(a, b);
    }

    /** @return {@code round(x)}: half-even to int (ValueError for NaN, OverflowError for inf/out of range) */
    public static long round(double x) {
        if (Double.isNaN(x)) {
            throw PyError.of("ValueError", "cannot convert float NaN to integer");
        }
        double r = Math.rint(x);
        if (Double.isInfinite(x) || r >= 0x1p63 || r < -0x1p63) {
            throw PyError.of("OverflowError", "int too large for this translation (int64)");
        }
        return (long) r;
    }

    /** @return {@code math.log(x)} (ValueError "math domain error" for x <= 0) */
    public static double log(double x) {
        if (Double.isNaN(x) || x == Double.POSITIVE_INFINITY) {
            return x;
        }
        if (x <= 0.0) {
            throw PyError.of("ValueError", "math domain error");
        }
        return Libm.platform().log(x);
    }

    /** @return {@code math.log(x, base)}: {@code log(x) / log(base)} as CPython computes it */
    public static double log(double x, double base) {
        return div(log(x), log(base));
    }

    /** @return {@code math.exp(x)} (OverflowError when the result overflows) */
    public static double exp(double x) {
        double r = Libm.platform().exp(x);
        if (Double.isInfinite(r) && Double.isFinite(x)) {
            throw PyError.of("OverflowError", "math range error");
        }
        return r;
    }

    /** @return {@code math.sqrt(x)} (correctly rounded on every platform) */
    public static double sqrt(double x) {
        if (x < 0.0) {
            throw PyError.of("ValueError", "math domain error");
        }
        return Math.sqrt(x);
    }

    /** @return {@code abs(x)} for ints */
    public static long abs(long x) {
        return Math.absExact(x);
    }

    /** @return {@code abs(x)} for floats */
    public static double abs(double x) {
        return Math.abs(x);
    }
}

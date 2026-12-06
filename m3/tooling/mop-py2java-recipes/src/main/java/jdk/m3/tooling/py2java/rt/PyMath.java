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

    /** @return {@code a // b} for floats (CPython {@code float_floor_div}) */
    public static double floordiv(double a, double b) {
        if (b == 0.0) {
            throw PyError.of("ZeroDivisionError", "float floor division by zero");
        }
        return divmod(a, b)[0];
    }

    /** @return {@code a % b} for floats (sign of the divisor, CPython {@code float_rem}) */
    public static double mod(double a, double b) {
        if (b == 0.0) {
            throw PyError.of("ZeroDivisionError", "float modulo by zero");
        }
        return divmod(a, b)[1];
    }

    /** CPython {@code _float_div_mod}: {floordiv, mod}. */
    private static double[] divmod(double vx, double wx) {
        double mod = vx % wx;
        double div = (vx - mod) / wx;
        if (mod != 0.0) {
            if ((wx < 0) != (mod < 0)) {
                mod += wx;
                div -= 1.0;
            }
        } else {
            mod = Math.copySign(0.0, wx);
        }
        double floordiv;
        if (div != 0.0) {
            floordiv = Math.floor(div);
            if (div - floordiv > 0.5) {
                floordiv += 1.0;
            }
        } else {
            floordiv = Math.copySign(0.0, vx / wx);
        }
        return new double[] {floordiv, mod};
    }

    /** @return {@code a ** b} for ints ({@code b >= 0}: exact int; negative: float) */
    public static long ipow(long a, long b) {
        if (b < 0) {
            return Py.residue("int ** negative int (float result)");
        }
        return java.math.BigInteger.valueOf(a).pow(Math.toIntExact(b)).longValueExact();
    }

    /** @return {@code a ** b} for floats (C {@code pow} with CPython's error checks) */
    public static double pow(double a, double b) {
        if (a == 0.0 && b < 0.0 && Double.isFinite(b)) {
            throw PyError.of("ZeroDivisionError", "zero to a negative power");
        }
        if (a < 0.0 && Double.isFinite(a) && Double.isFinite(b) && b != Math.rint(b)) {
            return Py.residue("negative float ** fractional (complex result)");
        }
        double r = Libm.platform().pow(a, b);
        if (Double.isInfinite(r) && Double.isFinite(a) && Double.isFinite(b)) {
            throw PyError.of("OverflowError", "(34, 'Result too large')");
        }
        return r;
    }

    /** @return {@code math.floor(x)} */
    public static long floor(double x) {
        return toInt(Math.floor(x));
    }

    /** @return {@code math.ceil(x)} */
    public static long ceil(double x) {
        return toInt(Math.ceil(x));
    }

    /** @return {@code int(x)} for a float (truncation) */
    public static long trunc(double x) {
        return toInt(x < 0 ? Math.ceil(x) : Math.floor(x));
    }

    private static long toInt(double r) {
        if (Double.isNaN(r)) {
            throw PyError.of("ValueError", "cannot convert float NaN to integer");
        }
        if (Double.isInfinite(r)) {
            throw PyError.of("OverflowError", "cannot convert float infinity to integer");
        }
        if (r >= 0x1p63 || r < -0x1p63) {
            return Py.residue("int beyond int64 (INT64_RANGE)");
        }
        return (long) r;
    }

    /** @return {@code math.sin(x)} (platform libm; ValueError for infinities) */
    public static double sin(double x) {
        if (Double.isInfinite(x)) {
            throw PyError.of("ValueError", "math domain error");
        }
        return Libm.platform().sin(x);
    }

    /** @return {@code math.cos(x)} (platform libm; ValueError for infinities) */
    public static double cos(double x) {
        if (Double.isInfinite(x)) {
            throw PyError.of("ValueError", "math domain error");
        }
        return Libm.platform().cos(x);
    }

    /** @return {@code math.log2(x)} */
    public static double log2(double x) {
        if (Double.isNaN(x) || x == Double.POSITIVE_INFINITY) {
            return x;
        }
        if (x <= 0.0) {
            throw PyError.of("ValueError", "expected a positive input");
        }
        return Libm.platform().log2(x);
    }

    /** @return {@code math.log10(x)} */
    public static double log10(double x) {
        if (Double.isNaN(x) || x == Double.POSITIVE_INFINITY) {
            return x;
        }
        if (x <= 0.0) {
            throw PyError.of("ValueError", "expected a positive input");
        }
        return Libm.platform().log10(x);
    }

    /** @return {@code math.isclose(a, b)} with the default tolerances */
    public static boolean isclose(double a, double b) {
        if (a == b) {
            return true;
        }
        if (Double.isInfinite(a) || Double.isInfinite(b)) {
            return false;
        }
        double diff = Math.abs(b - a);
        return diff <= Math.abs(1e-09 * b) || diff <= Math.abs(1e-09 * a) || diff <= 0.0;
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

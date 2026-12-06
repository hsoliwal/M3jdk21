// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Python {@code int()} / {@code float()} conversions and {@code round()} on ints and dynamic numbers. */
public final class PyNum {
    private PyNum() { }

    private static String clean(String s, String what) {
        String t = PyStr.strip(s);
        if (t.isEmpty() || t.startsWith("_") || t.endsWith("_") || t.contains("__")) {
            throw PyError.of("ValueError", "invalid literal for " + what + ": " + PyStr.repr(s));
        }
        return t.replace("_", "");
    }

    /** @return {@code int(s)} for a str (base 10, sign, surrounding whitespace, digit underscores) */
    public static long parseInt(String s) {
        String t = clean(s, "int() with base 10");
        StringBuilder ascii = new StringBuilder();
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (i == Character.charCount(cp) && (cp == '+' || cp == '-')) {
                ascii.append((char) cp);
            } else if (PyUnicode.isDecimal(cp)) {
                ascii.append(Character.forDigit(Character.digit(cp, 10) < 0 ? 0 : Character.digit(cp, 10), 10));
            } else {
                throw PyError.of("ValueError", "invalid literal for int() with base 10: " + PyStr.repr(s));
            }
        }
        try {
            return new BigInteger(ascii.toString()).longValueExact();
        } catch (NumberFormatException e) {
            throw PyError.of("ValueError", "invalid literal for int() with base 10: " + PyStr.repr(s));
        } catch (ArithmeticException e) {
            return Py.residue("int beyond int64 (INT64_RANGE)");
        }
    }

    /** @return {@code float(s)} for a str */
    public static double parseFloat(String s) {
        String t = clean(s, "float()").toLowerCase(java.util.Locale.ROOT);
        String body = t.startsWith("+") || t.startsWith("-") ? t.substring(1) : t;
        double sign = t.startsWith("-") ? -1.0 : 1.0;
        if (body.equals("inf") || body.equals("infinity")) {
            return sign * Double.POSITIVE_INFINITY;
        }
        if (body.equals("nan")) {
            return Double.NaN;
        }
        if (!body.matches("(\\d+\\.?\\d*|\\.\\d+)(e[+-]?\\d+)?")) {
            throw PyError.of("ValueError", "could not convert string to float: " + PyStr.repr(s));
        }
        return Double.parseDouble(t);
    }

    /** @return {@code int(o)} for a dynamic value */
    public static long toInt(Object o) {
        if (o instanceof String s) {
            return parseInt(s);
        }
        if (o instanceof Double d) {
            return PyMath.trunc(d);
        }
        return Py.asInt(o);
    }

    /** @return {@code float(o)} for a dynamic value */
    public static double toFloat(Object o) {
        if (o instanceof String s) {
            return parseFloat(s);
        }
        return Py.asFloat(o);
    }

    /** @return {@code round(x, n)} for ints (negative n rounds half-even to tens, hundreds, ...) */
    public static long roundInt(long x, long n) {
        if (n >= 0) {
            return x;
        }
        return new BigDecimal(x).setScale((int) n, RoundingMode.HALF_EVEN).longValueExact();
    }

    /** @return {@code round(x, n)} for a dynamic number */
    public static Object round(Object x, long n) {
        if (x instanceof Double d) {
            return PyFloat.round(d, n);
        }
        if (Py.isInt(x) || x instanceof Boolean) {
            return roundInt(Py.asInt(x), n);
        }
        throw PyError.of("TypeError", "type " + Py.typeName(x) + " doesn't define __round__ method");
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * CPython builtins over the JSON value model ({@link Map}, {@link List}, {@link String}, {@link Long},
 * {@link BigInteger}, {@link Integer}, {@link Double}, {@link Boolean}, {@code null}): {@code str()},
 * {@code repr()}, {@code int()}, {@code bool()}, {@code type().__name__}, {@code list()} and ordering.
 */
final class PyValues {
    private PyValues() { }

    /** @return {@code type(v).__name__} */
    static String typeName(Object v) {
        if (v == null) {
            return "NoneType";
        }
        if (v instanceof Boolean) {
            return "bool";
        }
        if (v instanceof Long || v instanceof Integer || v instanceof BigInteger) {
            return "int";
        }
        if (v instanceof Double) {
            return "float";
        }
        if (v instanceof String) {
            return "str";
        }
        if (v instanceof List<?>) {
            return "list";
        }
        if (v instanceof Map<?, ?>) {
            return "dict";
        }
        return v.getClass().getSimpleName();
    }

    /** @return {@code str(v)} */
    static String str(Object v) {
        return v instanceof String s ? s : repr(v);
    }

    /** @return {@code repr(v)} */
    static String repr(Object v) {
        if (v == null) {
            return "None";
        }
        if (v instanceof Boolean b) {
            return b ? "True" : "False";
        }
        if (v instanceof Double d) {
            return Double.isNaN(d) ? "nan" : Double.isInfinite(d) ? d > 0 ? "inf" : "-inf" : PyFloat.repr(d);
        }
        if (v instanceof String s) {
            return PyUrl.repr(s);
        }
        if (v instanceof List<?> l) {
            List<String> parts = new ArrayList<>();
            l.forEach(x -> parts.add(repr(x)));
            return "[" + String.join(", ", parts) + "]";
        }
        if (v instanceof Map<?, ?> m) {
            List<String> parts = new ArrayList<>();
            m.forEach((k, x) -> parts.add(repr(k) + ": " + repr(x)));
            return "{" + String.join(", ", parts) + "}";
        }
        return String.valueOf(v);
    }

    /** @return {@code repr(tuple(items))} */
    static String tupleRepr(List<?> items) {
        List<String> parts = new ArrayList<>();
        items.forEach(x -> parts.add(repr(x)));
        return "(" + String.join(", ", parts) + (items.size() == 1 ? ",)" : ")");
    }

    /** @return {@code bool(v)} */
    static boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Long n) {
            return n != 0;
        }
        if (v instanceof Integer n) {
            return n != 0;
        }
        if (v instanceof BigInteger n) {
            return n.signum() != 0;
        }
        if (v instanceof Double d) {
            return d != 0.0;
        }
        if (v instanceof String s) {
            return !s.isEmpty();
        }
        if (v instanceof List<?> l) {
            return !l.isEmpty();
        }
        if (v instanceof Map<?, ?> m) {
            return !m.isEmpty();
        }
        return true;
    }

    /** @return {@code int(v)} for the JSON value model (ints, floats, bools and decimal strings) */
    static BigInteger toInt(Object v) {
        if (v instanceof Boolean b) {
            return b ? BigInteger.ONE : BigInteger.ZERO;
        }
        if (v instanceof Long || v instanceof Integer) {
            return BigInteger.valueOf(((Number) v).longValue());
        }
        if (v instanceof BigInteger n) {
            return n;
        }
        if (v instanceof Double d) {
            if (d.isNaN()) {
                throw PyException.valueError("cannot convert float NaN to integer");
            }
            if (d.isInfinite()) {
                throw new PyException("OverflowError", "cannot convert float infinity to integer");
            }
            return new BigDecimal(d).setScale(0, RoundingMode.DOWN).toBigIntegerExact();
        }
        if (v instanceof String s) {
            String t = PyText.strip(s);
            if (t.matches("[+-]?[0-9]+(_[0-9]+)*")) {
                return new BigInteger(t.replace("_", "").replace("+", ""));
            }
            throw PyException.valueError("invalid literal for int() with base 10: " + PyUrl.repr(s));
        }
        throw PyException.typeError("int() argument must be a string, a bytes-like object or a real number, not '"
                + typeName(v) + "'");
    }

    /** @return {@code list(v)} for lists, strings (characters) and dicts (keys) */
    static List<Object> list(Object v) {
        if (v instanceof List<?> l) {
            return new ArrayList<>(l);
        }
        if (v instanceof String s) {
            List<Object> out = new ArrayList<>();
            s.codePoints().forEach(cp -> out.add(new String(Character.toChars(cp))));
            return out;
        }
        if (v instanceof Map<?, ?> m) {
            return new ArrayList<>(m.keySet());
        }
        throw PyException.typeError("'" + typeName(v) + "' object is not iterable");
    }

    /** @return Python's {@code <} ordering for numbers (bool as int) and strings; mixed kinds raise */
    static int compare(Object a, Object b) {
        if (isNumber(a) && isNumber(b)) {
            return toDecimal(a).compareTo(toDecimal(b));
        }
        if (a instanceof String x && b instanceof String y) {
            return PyText.compareCodePoints(x, y);
        }
        throw PyException.typeError("'<' not supported between instances of '" + typeName(a) + "' and '"
                + typeName(b) + "'");
    }

    private static boolean isNumber(Object v) {
        return v instanceof Long || v instanceof Integer || v instanceof BigInteger || v instanceof Boolean
                || v instanceof Double d && Double.isFinite(d);
    }

    private static BigDecimal toDecimal(Object v) {
        if (v instanceof Double d) {
            return new BigDecimal(d);
        }
        return new BigDecimal(toInt(v));
    }
}

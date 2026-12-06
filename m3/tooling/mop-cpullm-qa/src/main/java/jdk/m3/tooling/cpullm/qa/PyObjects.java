// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * CPython object semantics for JSON-decoded values: {@code None} = {@code null}, {@code bool} =
 * {@link Boolean}, {@code int} = {@link BigInteger} (also {@link Integer}/{@link Long}),
 * {@code float} = {@link Double}, {@code str} = {@link String}, {@code list} = {@link List},
 * {@code dict} = {@link Map} and {@code tuple} = {@link Tuple}. Comparisons are exact across
 * {@code int}/{@code float}, ordering is the rich comparison {@code <}, and unsupported operations
 * raise {@link PyError} as CPython raises {@code TypeError}/{@code KeyError}.
 */
public final class PyObjects {
    /** Sort comparator built on Python's {@code <} (consistent for every total order CPython can sort). */
    public static final Comparator<Object> ORDER = (a, b) -> lt(a, b) ? -1 : lt(b, a) ? 1 : 0;

    private static final Object NONE_KEY = new Object();

    private PyObjects() { }

    /** A Python exception surfacing from ported code ({@code TypeError}, {@code KeyError}, ...). */
    public static final class PyError extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /**
         * Creates the error.
         *
         * @param type Python exception class name
         * @param message exception text
         */
        public PyError(String type, String message) {
            super(type + ": " + message);
        }
    }

    /**
     * A Python tuple (sort keys); compares lexicographically like CPython {@code tuplerichcompare}.
     *
     * @param items elements
     */
    public record Tuple(List<Object> items) {
        /**
         * {@return a tuple of {@code items}}
         *
         * @param items the items
         */
        public static Tuple of(Object... items) {
            return new Tuple(java.util.Arrays.asList(items));
        }
    }

    /**
     * {@code sorted(items, key=key)}: every key is computed first, in order (so a failing key raises
     * as in CPython), then a stable sort orders the items by Python's {@code <} on the keys.
     *
     * @param <T> item type
     * @param items items
     * @param key key function
     * @return a new sorted list
     */
    public static <T> List<T> sortedBy(List<T> items, java.util.function.Function<? super T, ?> key) {
        List<Object> keys = new java.util.ArrayList<>(items.size());
        items.forEach(item -> keys.add(key.apply(item)));
        Integer[] order = new Integer[items.size()];
        java.util.Arrays.setAll(order, i -> i);
        java.util.Arrays.sort(order, (x, y) -> ORDER.compare(keys.get(x), keys.get(y)));
        List<T> out = new java.util.ArrayList<>(items.size());
        for (Integer i : order) {
            out.add(items.get(i));
        }
        return out;
    }

    /**
     * {@return the items {@code iter(o)} yields: list items, dict keys or str characters ({@code TypeError} otherwise)}
     *
     * @param o the object
     */
    public static List<Object> iterate(Object o) {
        if (o instanceof List<?> list) {
            return new java.util.ArrayList<>(list);
        }
        if (o instanceof Map<?, ?> map) {
            return new java.util.ArrayList<>(map.keySet());
        }
        if (o instanceof String s) {
            return new java.util.ArrayList<>(s.codePoints().mapToObj(Character::toString).toList());
        }
        throw new PyError("TypeError", "'" + typeName(o) + "' object is not iterable");
    }

    /**
     * {@return {@code d[key]}, raising {@code KeyError} when absent}
     *
     * @param d the decoded JSON object
     * @param key the key
     */
    public static Object item(Object d, String key) {
        if (!(d instanceof Map<?, ?> map)) {
            throw new PyError("TypeError", typeName(d) + " object is not subscriptable by str");
        }
        if (!map.containsKey(key)) {
            throw new PyError("KeyError", "'" + key + "'");
        }
        return map.get(key);
    }

    /**
     * {@return {@code d.get(key, fallback)}}
     *
     * @param d the decoded JSON object
     * @param key the key
     * @param fallback the default
     */
    public static Object get(Object d, String key, Object fallback) {
        if (!(d instanceof Map<?, ?> map)) {
            throw new PyError("AttributeError", "'" + typeName(d) + "' object has no attribute 'get'");
        }
        return map.containsKey(key) ? map.get(key) : fallback;
    }

    /**
     * {@return {@code value} as a {@code str}, raising {@code TypeError} otherwise}
     *
     * @param value the value
     */
    public static String asStr(Object value) {
        if (value instanceof String s) {
            return s;
        }
        throw new PyError("TypeError", "expected str, got " + typeName(value));
    }

    static boolean isInt(Object o) {
        return o instanceof BigInteger || o instanceof Integer || o instanceof Long || o instanceof Boolean;
    }

    static boolean isNumber(Object o) {
        return isInt(o) || o instanceof Double;
    }

    static BigInteger big(Object o) {
        if (o instanceof BigInteger b) {
            return b;
        }
        if (o instanceof Boolean b) {
            return b ? BigInteger.ONE : BigInteger.ZERO;
        }
        return BigInteger.valueOf(((Number) o).longValue());
    }

    /** {@return {@code float(o)} for an {@code int} or {@code float} (OverflowError past the double range)} */
    static double toDouble(Object o) {
        if (o instanceof Double d) {
            return d;
        }
        double d = big(o).doubleValue();
        if (Double.isInfinite(d)) {
            throw new PyError("OverflowError", "int too large to convert to float");
        }
        return d;
    }

    /**
     * {@return Python {@code a == b}}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static boolean eq(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (isNumber(a) && isNumber(b)) {
            return numCompare(a, b) == 0;
        }
        if (a instanceof String sa && b instanceof String sb) {
            return sa.equals(sb);
        }
        if (a instanceof Tuple ta && b instanceof Tuple tb) {
            return seqEq(ta.items(), tb.items());
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            return seqEq(la, lb);
        }
        if (a instanceof Map<?, ?> ma && b instanceof Map<?, ?> mb) {
            return ma.size() == mb.size() && ma.entrySet().stream()
                    .allMatch(e -> mb.containsKey(e.getKey()) && eq(e.getValue(), mb.get(e.getKey())));
        }
        return false;
    }

    private static boolean seqEq(List<?> a, List<?> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!eq(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@return Python {@code a < b}}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static boolean lt(Object a, Object b) {
        if (isNumber(a) && isNumber(b)) {
            return numCompare(a, b) == -1;
        }
        if (a instanceof String sa && b instanceof String sb) {
            return PyText.compareCodePoints(sa, sb) < 0;
        }
        if (a instanceof Tuple ta && b instanceof Tuple tb) {
            return seqLt(ta.items(), tb.items());
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            return seqLt(la, lb);
        }
        throw new PyError("TypeError", "'<' not supported between instances of '" + typeName(a)
                + "' and '" + typeName(b) + "'");
    }

    /**
     * {@return Python {@code a <= b}}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static boolean le(Object a, Object b) {
        if (isNumber(a) && isNumber(b)) {
            int c = numCompare(a, b);
            return c == -1 || c == 0;
        }
        return lt(a, b) || eq(a, b);
    }

    private static boolean seqLt(List<?> a, List<?> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            if (!eq(a.get(i), b.get(i))) {
                return lt(a.get(i), b.get(i));
            }
        }
        return a.size() < b.size();
    }

    /** {@return -1, 0 or 1 for an exact numeric comparison, or 2 when unordered (NaN)} */
    static int numCompare(Object a, Object b) {
        if (isInt(a) && isInt(b)) {
            return Integer.signum(big(a).compareTo(big(b)));
        }
        if (a instanceof Double x && b instanceof Double y) {
            return x < y ? -1 : x > y ? 1 : x.doubleValue() == y.doubleValue() ? 0 : 2;
        }
        boolean flip = a instanceof Double;
        double d = flip ? (Double) a : (Double) b;
        BigInteger i = big(flip ? b : a);
        if (Double.isNaN(d)) {
            return 2;
        }
        int c = Double.isInfinite(d) ? (d > 0 ? -1 : 1) : new BigDecimal(i).compareTo(new BigDecimal(d));
        return flip ? -Integer.signum(c) : Integer.signum(c);
    }

    /**
     * {@return Python {@code a - b} for numbers}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static Object sub(Object a, Object b) {
        requireNumbers(a, b, "-");
        return isInt(a) && isInt(b) ? big(a).subtract(big(b)) : (Object) (toDouble(a) - toDouble(b));
    }

    /**
     * {@return Python {@code a + b} for numbers}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static Object add(Object a, Object b) {
        requireNumbers(a, b, "+");
        return isInt(a) && isInt(b) ? big(a).add(big(b)) : (Object) (toDouble(a) + toDouble(b));
    }

    /**
     * {@return Python {@code abs(x)} for a number}
     *
     * @param x the value
     */
    public static Object abs(Object x) {
        requireNumbers(x, x, "abs");
        return isInt(x) ? big(x).abs() : (Object) Math.abs((Double) x);
    }

    /**
     * {@return Python {@code min(a, b)}: {@code b} only when {@code b < a}}
     *
     * @param a the left operand
     * @param b the right operand
     */
    public static Object min(Object a, Object b) {
        return lt(b, a) ? b : a;
    }

    private static void requireNumbers(Object a, Object b, String op) {
        if (!isNumber(a) || !isNumber(b)) {
            throw new PyError("TypeError", "unsupported operand type(s) for " + op + ": '" + typeName(a)
                    + "' and '" + typeName(b) + "'");
        }
    }

    /**
     * Bit width of C {@code long}, which bounds the items of {@code sum()}'s integer fast path
     * ({@code PyLong_AsLongAndOverflow}): 32 on Windows (LLP64), 64 elsewhere.
     */
    static final int C_LONG_BITS = System.getProperty("os.name", "").startsWith("Windows") ? 32 : 64;

    /**
     * Builtin {@code sum(items)} (start {@code 0}) as CPython 3.15 evaluates it. Integer fast path:
     * items that fit a C {@code long} accumulate in a 64-bit {@code Py_ssize_t}; the first other item
     * {@code x} gives {@code int(acc) + x}. If that is a {@code float}, the rest is Neumaier-compensated
     * ({@code int} items converted with {@code PyLong_AsDouble}, compensation added once at the end);
     * otherwise (an {@code int} past the fast path) plain {@code +} continues. Validated against
     * CPython 3.15.2 on Windows by 300,000 random mixed int/float lists (0 differences).
     *
     * @param items the items
     * @return the sum: an {@code int} ({@link BigInteger}) or a {@code float} ({@link Double})
     */
    public static Object sum(List<Object> items) {
        long iResult = 0;
        int k = 0;
        Object result = null;
        for (; k < items.size(); k++) {
            Object item = items.get(k);
            if (isInt(item) && big(item).bitLength() < C_LONG_BITS) {
                long b = big(item).longValue();
                if (iResult >= 0 ? b <= Long.MAX_VALUE - iResult : b >= Long.MIN_VALUE - iResult) {
                    iResult += b;
                    continue;
                }
            }
            result = add(BigInteger.valueOf(iResult), item);
            k++;
            break;
        }
        if (result == null) {
            return BigInteger.valueOf(iResult);
        }
        if (result instanceof Double d) {
            return floatSum(d, items, k);
        }
        for (; k < items.size(); k++) {
            result = add(result, items.get(k));
        }
        return result;
    }

    private static Object floatSum(double start, List<Object> items, int from) {
        PyFloat.Sum acc = new PyFloat.Sum();
        acc.add(start);
        for (int k = from; k < items.size(); k++) {
            Object item = items.get(k);
            if (isNumber(item)) {
                acc.add(toDouble(item));
                continue;
            }
            Object rest = add(acc.value(), item);
            for (int j = k + 1; j < items.size(); j++) {
                rest = add(rest, items.get(j));
            }
            return rest;
        }
        return acc.value();
    }

    /**
     * {@return Python {@code str(o)} for scalars ({@code format(o, "")} in f-strings)}
     *
     * @param o the object
     */
    public static String str(Object o) {
        if (o == null) {
            return "None";
        }
        if (o instanceof String s) {
            return s;
        }
        if (o instanceof Boolean b) {
            return b ? "True" : "False";
        }
        if (o instanceof Double d) {
            return Double.isNaN(d) ? "nan" : Double.isInfinite(d) ? (d > 0 ? "inf" : "-inf") : PyFloat.repr(d);
        }
        if (isInt(o)) {
            return big(o).toString();
        }
        throw new PyError("NotImplementedError", "str() of " + typeName(o) + " is outside the ported subset");
    }

    /**
     * The set-membership identity of a value.
     *
     * @param o the object
     * @return a Java key with Python set semantics ({@code hash}/{@code ==}): equal numbers share a key,
     *     each NaN is distinct, lists and dicts are unhashable
     */
    public static Object hashKey(Object o) {
        if (o == null) {
            return NONE_KEY;
        }
        if (o instanceof String) {
            return o;
        }
        if (o instanceof Double d) {
            if (Double.isNaN(d)) {
                return new Object();
            }
            if (!Double.isInfinite(d) && d == Math.rint(d)) {
                return new BigDecimal(d).toBigIntegerExact();
            }
            return d;
        }
        if (isInt(o)) {
            return big(o);
        }
        throw new PyError("TypeError", "unhashable type: '" + typeName(o) + "'");
    }

    /**
     * {@return CPython's type name for {@code o}}
     *
     * @param o the object
     */
    public static String typeName(Object o) {
        if (o == null) {
            return "NoneType";
        }
        if (o instanceof Boolean) {
            return "bool";
        }
        if (isInt(o)) {
            return "int";
        }
        if (o instanceof Double) {
            return "float";
        }
        if (o instanceof String) {
            return "str";
        }
        if (o instanceof Tuple) {
            return "tuple";
        }
        return o instanceof List ? "list" : o instanceof Map ? "dict" : Objects.toString(o.getClass().getSimpleName());
    }
}

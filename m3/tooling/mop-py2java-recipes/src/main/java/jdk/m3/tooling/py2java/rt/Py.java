// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dynamic Python operations for values whose static type the transpiler could not narrow
 * ({@code Object}): truthiness, comparisons, arithmetic, {@code in}, {@code len}, subscription,
 * iteration, {@code str()} and {@code repr()}. Value model: String, Long/Integer/BigInteger (int), Double
 * (float), Boolean, null (None), List, Set, Map, {@link PyTuple}, byte[] (bytes), {@link PyObject}.
 * Exact mixed int/float comparison and CPython's {@code sum()} are adapted from lane P1
 * ({@code jdk.m3.tooling.cpullm.qa.PyObjects}, commit {@code 4002138e}).
 */
public final class Py {
    private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private Py() { }

    // ---- truthiness and equality -------------------------------------------------------------------

    /** @return {@code bool(o)} */
    public static boolean truthy(Object o) {
        if (o == null) {
            return false;
        }
        if (o instanceof Boolean b) {
            return b;
        }
        if (o instanceof Double d) {
            return d != 0.0;
        }
        if (o instanceof Number n) {
            return !isZero(n);
        }
        if (o instanceof String s) {
            return !s.isEmpty();
        }
        if (o instanceof Collection<?> c) {
            return !c.isEmpty();
        }
        if (o instanceof PyTuple t) {
            return !t.items().isEmpty();
        }
        if (o instanceof byte[] b) {
            return b.length > 0;
        }
        return !(o instanceof Map<?, ?> m) || !m.isEmpty();
    }

    private static boolean isZero(Number n) {
        return n instanceof BigInteger b ? b.signum() == 0 : n.longValue() == 0L;
    }

    /** @return Python {@code a == b} (numbers by exact value, containers element-wise) */
    public static boolean eq(Object a, Object b) {
        if (a == b) {
            return !(a instanceof Double d) || !d.isNaN();
        }
        if (a == null || b == null) {
            return false;
        }
        if (isNumber(a) && isNumber(b)) {
            return numCompare(a, b) == 0;
        }
        if (a instanceof String || b instanceof String) {
            return a.equals(b);
        }
        if (a instanceof PyTuple ta && b instanceof PyTuple tb) {
            return seqEq(ta.items(), tb.items());
        }
        if (a instanceof PyTuple || b instanceof PyTuple) {
            return false;
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            return seqEq(la, lb);
        }
        if (a instanceof Map<?, ?> ma && b instanceof Map<?, ?> mb) {
            return mapEq(ma, mb);
        }
        if (a instanceof Set<?> sa && b instanceof Set<?> sb) {
            return sa.size() == sb.size() && sa.stream().allMatch(x -> contains(sb, x));
        }
        if (a instanceof byte[] x && b instanceof byte[] y) {
            return java.util.Arrays.equals(x, y);
        }
        return a.equals(b);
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

    private static boolean mapEq(Map<?, ?> a, Map<?, ?> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (Map.Entry<?, ?> e : a.entrySet()) {
            if (!b.containsKey(e.getKey()) || !eq(e.getValue(), b.get(e.getKey()))) {
                return false;
            }
        }
        return true;
    }

    // ---- numbers -----------------------------------------------------------------------------------

    /** @return whether {@code o} is a Python number (bool, int, float) */
    public static boolean isNumber(Object o) {
        return o instanceof Number || o instanceof Boolean;
    }

    /** @return whether {@code o} is a Python int (bool excluded) */
    public static boolean isInt(Object o) {
        return o instanceof Long || o instanceof Integer || o instanceof BigInteger || o instanceof Short
                || o instanceof Byte;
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

    private static boolean intLike(Object o) {
        return isInt(o) || o instanceof Boolean;
    }

    /** @return the canonical int object: Long when it fits, else BigInteger */
    public static Object intValue(BigInteger b) {
        return b.compareTo(LONG_MIN) >= 0 && b.compareTo(LONG_MAX) <= 0 ? (Object) b.longValue() : b;
    }

    /** @return {@code float(o)} for a number */
    public static double toDouble(Object o) {
        if (o instanceof Double d) {
            return d;
        }
        if (o instanceof PyFraction f) {
            return f.doubleValue();
        }
        if (o instanceof Boolean b) {
            return b ? 1.0 : 0.0;
        }
        if (o instanceof BigInteger b) {
            double d = b.doubleValue();
            if (Double.isInfinite(d)) {
                throw PyError.of("OverflowError", "int too large to convert to float");
            }
            return d;
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        throw PyError.of("TypeError", "must be real number, not " + typeName(o));
    }

    /** @return -1, 0 or 1 for an exact numeric comparison, or 2 when unordered (NaN) */
    static int numCompare(Object a, Object b) {
        if (a instanceof PyFraction || b instanceof PyFraction) {
            PyFraction x = PyFraction.from(a);
            PyFraction y = PyFraction.from(b);
            return x == null || y == null ? 2 : Integer.signum(PyFraction.compare(x, y));
        }
        if (intLike(a) && intLike(b)) {
            if (!(a instanceof BigInteger) && !(b instanceof BigInteger)) {
                return Long.compare(big(a).longValue(), big(b).longValue());
            }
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

    private static PyError unsupported(String op, Object a, Object b) {
        return PyError.of("TypeError", "unsupported operand type(s) for " + op + ": '" + typeName(a) + "' and '"
                + typeName(b) + "'");
    }

    private static boolean fraction(Object a, Object b) {
        return (a instanceof PyFraction || b instanceof PyFraction) && !(a instanceof Double) && !(b instanceof Double);
    }

    /** @return Python {@code a + b} */
    public static Object add(Object a, Object b) {
        if (fraction(a, b)) {
            return PyFraction.add(a, b);
        }
        if (isNumber(a) && isNumber(b)) {
            return intLike(a) && intLike(b) ? intValue(big(a).add(big(b))) : (Object) (toDouble(a) + toDouble(b));
        }
        if (a instanceof String x && b instanceof String y) {
            return x + y;
        }
        if (a instanceof PyTuple x && b instanceof PyTuple y) {
            List<Object> out = new ArrayList<>(x.items());
            out.addAll(y.items());
            return new PyTuple.Tup<>(out);
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            List<Object> out = new ArrayList<>(x);
            out.addAll(y);
            return out;
        }
        throw unsupported("+", a, b);
    }

    /** @return Python {@code a - b} */
    public static Object sub(Object a, Object b) {
        if (fraction(a, b)) {
            return PyFraction.sub(a, b);
        }
        if (isNumber(a) && isNumber(b)) {
            return intLike(a) && intLike(b) ? intValue(big(a).subtract(big(b))) : (Object) (toDouble(a) - toDouble(b));
        }
        if (a instanceof Set<?> x && b instanceof Set<?> y) {
            return PyColl.difference(x, y);
        }
        throw unsupported("-", a, b);
    }

    /** @return Python {@code a * b} */
    public static Object mul(Object a, Object b) {
        if (fraction(a, b)) {
            return PyFraction.mul(a, b);
        }
        if (isNumber(a) && isNumber(b)) {
            return intLike(a) && intLike(b) ? intValue(big(a).multiply(big(b))) : (Object) (toDouble(a) * toDouble(b));
        }
        if (a instanceof String s && intLike(b)) {
            return PyStr.repeat(s, big(b).longValueExact());
        }
        if (b instanceof String s && intLike(a)) {
            return PyStr.repeat(s, big(a).longValueExact());
        }
        throw unsupported("*", a, b);
    }

    /** @return Python {@code a / b} */
    public static Object truediv(Object a, Object b) {
        if (!isNumber(a) || !isNumber(b)) {
            throw unsupported("/", a, b);
        }
        if (fraction(a, b)) {
            return PyFraction.div(a, b);
        }
        if (intLike(a) && intLike(b)) {
            BigInteger x = big(a);
            BigInteger y = big(b);
            if (y.signum() == 0) {
                throw PyError.of("ZeroDivisionError", "division by zero");
            }
            double q = PyFloat.divide(x.abs(), y.abs());
            return x.signum() * y.signum() < 0 ? -q : q;
        }
        return PyMath.div(toDouble(a), toDouble(b));
    }

    /** @return Python {@code a // b} */
    public static Object floordiv(Object a, Object b) {
        if (intLike(a) && intLike(b)) {
            BigInteger y = big(b);
            if (y.signum() == 0) {
                throw PyError.of("ZeroDivisionError", "integer division or modulo by zero");
            }
            BigInteger[] qr = big(a).divideAndRemainder(y);
            BigInteger q = qr[1].signum() != 0 && qr[1].signum() != y.signum() ? qr[0].subtract(BigInteger.ONE) : qr[0];
            return intValue(q);
        }
        if (isNumber(a) && isNumber(b)) {
            return PyMath.floordiv(toDouble(a), toDouble(b));
        }
        throw unsupported("//", a, b);
    }

    /** @return Python {@code a % b} */
    public static Object mod(Object a, Object b) {
        if (intLike(a) && intLike(b)) {
            BigInteger y = big(b);
            if (y.signum() == 0) {
                throw PyError.of("ZeroDivisionError", "integer modulo by zero");
            }
            BigInteger r = big(a).mod(y.abs());
            return intValue(y.signum() < 0 && r.signum() != 0 ? r.add(y) : r);
        }
        if (isNumber(a) && isNumber(b)) {
            return PyMath.mod(toDouble(a), toDouble(b));
        }
        throw unsupported("%", a, b);
    }

    /** @return Python {@code -x} */
    public static Object neg(Object x) {
        if (x instanceof PyFraction f) {
            return f.neg();
        }
        if (intLike(x)) {
            return intValue(big(x).negate());
        }
        if (x instanceof Double d) {
            return -d;
        }
        throw PyError.of("TypeError", "bad operand type for unary -: '" + typeName(x) + "'");
    }

    /** @return Python {@code abs(x)} */
    public static Object abs(Object x) {
        if (intLike(x)) {
            return intValue(big(x).abs());
        }
        if (x instanceof Double d) {
            return Math.abs(d);
        }
        throw PyError.of("TypeError", "bad operand type for abs(): '" + typeName(x) + "'");
    }

    /** @return Python {@code a < b} */
    public static boolean lt(Object a, Object b) {
        if (isNumber(a) && isNumber(b)) {
            return numCompare(a, b) == -1;
        }
        if (a instanceof String sa && b instanceof String sb) {
            return PyStr.compare(sa, sb) < 0;
        }
        if (a instanceof PyTuple ta && b instanceof PyTuple tb) {
            return seqLt(ta.items(), tb.items());
        }
        if (a instanceof List<?> la && b instanceof List<?> lb && !(a instanceof PyTuple) && !(b instanceof PyTuple)) {
            return seqLt(la, lb);
        }
        if (a instanceof Set<?> sa && b instanceof Set<?> sb) {
            return sa.size() < sb.size() && PyColl.issubset(sa, sb);
        }
        throw PyError.of("TypeError", "'<' not supported between instances of '" + typeName(a) + "' and '"
                + typeName(b) + "'");
    }

    /** @return Python {@code a <= b} */
    public static boolean le(Object a, Object b) {
        if (isNumber(a) && isNumber(b)) {
            int c = numCompare(a, b);
            return c == -1 || c == 0;
        }
        if (a instanceof Set<?> sa && b instanceof Set<?> sb) {
            return PyColl.issubset(sa, sb);
        }
        return lt(a, b) || eq(a, b);
    }

    /** @return Python {@code a > b} */
    public static boolean gt(Object a, Object b) {
        return lt(b, a);
    }

    /** @return Python {@code a >= b} */
    public static boolean ge(Object a, Object b) {
        return le(b, a);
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

    /** @return Python {@code min(a, b)}: {@code b} only when {@code b < a} */
    public static Object min(Object a, Object b) {
        return lt(b, a) ? b : a;
    }

    /** @return Python {@code max(a, b)}: {@code b} only when {@code b > a} */
    public static Object max(Object a, Object b) {
        return lt(a, b) ? b : a;
    }

    /**
     * Bit width of C {@code long}, which bounds the items of {@code sum()}'s integer fast path
     * ({@code PyLong_AsLongAndOverflow}): 32 on Windows (LLP64), 64 elsewhere (lane P1 finding).
     */
    static final int C_LONG_BITS = System.getProperty("os.name", "").startsWith("Windows") ? 32 : 64;

    /**
     * Builtin {@code sum(items)} (start {@code 0}) as CPython 3.15 evaluates it (lane P1 model): integer fast
     * path for items fitting a C {@code long}, then plain {@code +}, or Neumaier compensation once a float
     * appears. Validated by lane P1 against CPython 3.15.2 on Windows (300,000 random lists, 0 differences).
     */
    public static Object sum(Iterable<?> iterable) {
        List<Object> items = new ArrayList<>();
        iterable.forEach(items::add);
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
            result = add(iResult, item);
            k++;
            break;
        }
        if (result == null) {
            return iResult;
        }
        if (result instanceof Double d) {
            return floatSum(d, items, k);
        }
        for (; k < items.size(); k++) {
            result = add(result, items.get(k));
        }
        return result;
    }

    /** @return builtin {@code sum(items, start)} for a non-int start: plain {@code +} left to right */
    public static Object sumStart(Iterable<?> items, Object start) {
        Object acc = start;
        for (Object x : items) {
            acc = add(acc, x);
        }
        return acc;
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

    // ---- containers --------------------------------------------------------------------------------

    /** @return Python {@code item in container} */
    public static boolean contains(Object container, Object item) {
        if (container instanceof String s) {
            if (!(item instanceof String sub)) {
                throw PyError.of("TypeError", "'in <string>' requires string as left operand, not " + typeName(item));
            }
            return s.contains(sub);
        }
        if (container instanceof Map<?, ?> m) {
            return m.containsKey(hashable(item));
        }
        if (container instanceof Set<?> set && set.contains(hashable(item))) {
            return true;
        }
        if (container instanceof Set<?> && (item instanceof String || item instanceof Long)) {
            return false;
        }
        for (Object e : iter(container)) {
            if (eq(item, e)) {
                return true;
            }
        }
        return false;
    }

    /** @return {@code key} after Python's hashability check (TypeError for list/dict/set keys) */
    public static Object hashable(Object key) {
        if (key instanceof List<?> && !(key instanceof PyTuple) || key instanceof Map<?, ?> || key instanceof Set<?>) {
            throw PyError.of("TypeError", "unhashable type: '" + typeName(key) + "'");
        }
        return key;
    }

    /** @return Python {@code o[key]} */
    public static Object getitem(Object o, Object key) {
        if (o instanceof Map<?, ?> m) {
            return PyColl.getitem(m, key);
        }
        if (o instanceof PyTuple t && isIndexValue(key)) {
            List<Object> items = t.items();
            return items.get(PyColl.index(items.size(), big(key).longValue(), "tuple index out of range"));
        }
        if (o instanceof List<?> l && isIndexValue(key)) {
            return l.get(PyColl.index(l.size(), big(key).longValue(), "list index out of range"));
        }
        if (o instanceof String s && isIndexValue(key)) {
            return PyStr.getitem(s, big(key).longValue());
        }
        if (o instanceof List<?> || o instanceof String || o instanceof PyTuple) {
            throw PyError.of("TypeError", typeName(o) + " indices must be integers or slices, not " + typeName(key));
        }
        throw PyError.of("TypeError", "'" + typeName(o) + "' object is not subscriptable");
    }

    private static boolean isIndexValue(Object key) {
        return intLike(key);
    }

    /** {@code o[key] = value} */
    @SuppressWarnings("unchecked")
    public static void setitem(Object o, Object key, Object value) {
        if (o instanceof Map<?, ?> m) {
            ((Map<Object, Object>) m).put(hashable(key), value);
        } else if (o instanceof List<?> l && !(o instanceof PyTuple) && isIndexValue(key)) {
            ((List<Object>) l).set(PyColl.index(l.size(), big(key).longValue(), "list assignment index out of range"),
                    value);
        } else {
            throw PyError.of("TypeError", "'" + typeName(o) + "' object does not support item assignment");
        }
    }

    /** @return Python {@code o[start:stop]} for a dynamic sequence */
    public static Object slice(Object o, long start, long stop) {
        if (o instanceof String s) {
            return PyStr.slice(s, start, stop);
        }
        if (o instanceof PyTuple t) {
            return new PyTuple.Tup<>(PyColl.slice(t.items(), start, stop));
        }
        if (o instanceof List<?> l) {
            return PyColl.slice(l, start, stop);
        }
        throw PyError.of("TypeError", "'" + typeName(o) + "' object is not subscriptable");
    }

    /** @return Python {@code len(o)} */
    public static long len(Object o) {
        if (o instanceof String s) {
            return PyStr.len(s);
        }
        if (o instanceof Collection<?> c) {
            return c.size();
        }
        if (o instanceof Map<?, ?> m) {
            return m.size();
        }
        if (o instanceof PyTuple t) {
            return t.items().size();
        }
        if (o instanceof byte[] b) {
            return b.length;
        }
        throw PyError.of("TypeError", "object of type '" + typeName(o) + "' has no len()");
    }

    /** @return Python {@code iter(o)} as an Iterable (str yields one-code-point strings, dict yields keys) */
    @SuppressWarnings("unchecked")
    public static Iterable<Object> iter(Object o) {
        if (o instanceof String s) {
            List<Object> out = new ArrayList<>();
            s.codePoints().forEach(cp -> out.add(new String(Character.toChars(cp))));
            return out;
        }
        if (o instanceof Map<?, ?> m) {
            return new ArrayList<>(m.keySet());
        }
        if (o instanceof PyTuple t) {
            return t.items();
        }
        if (o instanceof Iterable<?> it) {
            return (Iterable<Object>) it;
        }
        throw PyError.of("TypeError", "'" + typeName(o) + "' object is not iterable");
    }

    /** @return {@code o} viewed as an Iterator source */
    public static Iterator<Object> iterator(Object o) {
        return iter(o).iterator();
    }

    // ---- str / repr --------------------------------------------------------------------------------

    /** @return Python {@code str(o)} */
    public static String str(Object o) {
        if (o instanceof String s) {
            return s;
        }
        if (o instanceof PyObject p) {
            return p.pyStr();
        }
        if (o instanceof PyError e) {
            return e.str();
        }
        return repr(o);
    }

    /** @return Python {@code str(x)} for a float */
    public static String str(double x) {
        return PyFloat.reprPython(x);
    }

    /** @return Python {@code str(x)} for an int */
    public static String str(long x) {
        return Long.toString(x);
    }

    /** @return Python {@code str(x)} for a bool */
    public static String str(boolean x) {
        return x ? "True" : "False";
    }

    /** @return Python {@code repr(o)} (containers recurse with repr) */
    public static String repr(Object o) {
        if (o == null) {
            return "None";
        }
        if (o instanceof Boolean b) {
            return b ? "True" : "False";
        }
        if (o instanceof Double d) {
            return PyFloat.reprPython(d);
        }
        if (o instanceof String s) {
            return PyStr.repr(s);
        }
        if (o instanceof PyObject p) {
            return p.pyRepr();
        }
        if (o instanceof Map<?, ?> m) {
            return joinRepr("{", m.entrySet(), "}", true);
        }
        if (o instanceof PyTuple t) {
            return t.items().size() == 1 ? "(" + repr(t.items().get(0)) + ",)" : joinRepr("(", t.items(), ")", false);
        }
        if (o instanceof Set<?> s) {
            return s.isEmpty() ? "set()" : joinRepr("{", s, "}", false);
        }
        if (o instanceof List<?> l) {
            return joinRepr("[", l, "]", false);
        }
        if (o instanceof byte[] b) {
            return PyBytes.repr(b);
        }
        if (o instanceof PyError e) {
            return e.type() + "(" + PyStr.repr(e.str()) + ")";
        }
        return String.valueOf(o);
    }

    private static String joinRepr(String open, Collection<?> items, String close, boolean entries) {
        StringBuilder b = new StringBuilder(open);
        String sep = "";
        for (Object item : items) {
            b.append(sep);
            sep = ", ";
            if (entries) {
                Map.Entry<?, ?> e = (Map.Entry<?, ?>) item;
                b.append(repr(e.getKey())).append(": ").append(repr(e.getValue()));
            } else {
                b.append(repr(item));
            }
        }
        return b.append(close).toString();
    }

    /** @return the Python type name of {@code o} */
    public static String typeName(Object o) {
        if (o == null) {
            return "NoneType";
        }
        if (o instanceof String) {
            return "str";
        }
        if (o instanceof Boolean) {
            return "bool";
        }
        if (o instanceof Double) {
            return "float";
        }
        if (o instanceof Number) {
            return "int";
        }
        if (o instanceof PyObject p) {
            return p.pyTypeName();
        }
        if (o instanceof Map) {
            return "dict";
        }
        if (o instanceof Set) {
            return "set";
        }
        if (o instanceof byte[]) {
            return "bytes";
        }
        return o instanceof PyTuple ? "tuple" : o instanceof List ? "list" : o.getClass().getSimpleName();
    }

    /** @return {@code isinstance(o, <builtin type name>)} for str/int/float/bool/list/dict/set/tuple/bytes */
    public static boolean isinstance(Object o, String type) {
        return switch (type) {
            case "str" -> o instanceof String;
            case "int" -> intLike(o);
            case "float" -> o instanceof Double;
            case "bool" -> o instanceof Boolean;
            case "list" -> o instanceof List<?> && !(o instanceof PyTuple);
            case "tuple" -> o instanceof PyTuple;
            case "dict" -> o instanceof Map<?, ?>;
            case "set" -> o instanceof Set<?>;
            case "bytes" -> o instanceof byte[];
            case "NoneType" -> o == null;
            case "Mapping", "MutableMapping" -> o instanceof Map<?, ?>;
            case "Sequence" -> o instanceof List<?> || o instanceof PyTuple || o instanceof String || o instanceof byte[];
            case "MutableSequence" -> o instanceof List<?> && !(o instanceof PyTuple);
            case "Set", "AbstractSet", "MutableSet" -> o instanceof Set<?>;
            case "Iterable", "Collection" -> o instanceof Iterable<?> || o instanceof Map<?, ?> || o instanceof String
                    || o instanceof PyTuple || o instanceof byte[];
            default -> o instanceof PyObject p && p.pyIsInstance(type);
        };
    }

    // ---- conversions of dynamic values to static types ---------------------------------------------

    /** @return {@code o} as str, or Python's TypeError */
    public static String asStr(Object o) {
        if (o instanceof String s) {
            return s;
        }
        throw PyError.of("TypeError", "expected str, got " + typeName(o));
    }

    /** @return {@code o} as str or None ({@code null}) */
    public static String asOptStr(Object o) {
        return o == null ? null : asStr(o);
    }

    /** @return {@code o} as int, or Python's TypeError */
    public static long asInt(Object o) {
        if (o instanceof Long || o instanceof Integer || o instanceof Boolean) {
            return big(o).longValue();
        }
        if (o instanceof BigInteger b) {
            return b.longValueExact();
        }
        throw PyError.of("TypeError", "expected int, got " + typeName(o));
    }

    /** @return {@code o} as float (int widens as Python's float(int) does) */
    public static double asFloat(Object o) {
        if (isNumber(o)) {
            return toDouble(o);
        }
        throw PyError.of("TypeError", "expected float, got " + typeName(o));
    }

    /** @return {@code o} as bool (only bool values; other values raise TypeError) */
    public static boolean asBool(Object o) {
        if (o instanceof Boolean b) {
            return b;
        }
        throw PyError.of("TypeError", "expected bool, got " + typeName(o));
    }

    private static PyError noAttr(Object o, String attr) {
        return PyError.of("AttributeError", "'" + typeName(o) + "' object has no attribute '" + attr + "'");
    }

    /** @return receiver {@code o} of a str method {@code attr} (AttributeError otherwise) */
    public static String strRecv(Object o, String attr) {
        if (o instanceof String s) {
            return s;
        }
        throw noAttr(o, attr);
    }

    /** @return receiver {@code o} of a dict method {@code attr} (AttributeError otherwise) */
    @SuppressWarnings("unchecked")
    public static Map<Object, Object> dictRecv(Object o, String attr) {
        if (o instanceof Map<?, ?> m) {
            return (Map<Object, Object>) m;
        }
        throw noAttr(o, attr);
    }

    /** @return receiver {@code o} of a list method {@code attr} (AttributeError otherwise) */
    @SuppressWarnings("unchecked")
    public static List<Object> listRecv(Object o, String attr) {
        if (o instanceof List<?> l && !(o instanceof PyTuple)) {
            return (List<Object>) l;
        }
        throw noAttr(o, attr);
    }

    /** @return receiver {@code o} of a set method {@code attr} (AttributeError otherwise) */
    @SuppressWarnings("unchecked")
    public static Set<Object> setRecv(Object o, String attr) {
        if (o instanceof Set<?> s) {
            return (Set<Object>) s;
        }
        throw noAttr(o, attr);
    }

    /** @return {@code o} with an unchecked static type change (generic containers: erased, Python-dynamic) */
    @SuppressWarnings("unchecked")
    public static <T> T cast(Object o) {
        return (T) o;
    }

    /**
     * Marks a construct the transpiler could not translate; generated code compiles but fails
     * at runtime here. Every call site is a typed residue row.
     */
    public static <T> T residue(String what) {
        throw new UnsupportedOperationException("py2java residue: " + what);
    }
}

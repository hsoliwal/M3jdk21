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
 * ({@code Object}): truthiness, {@code ==}, {@code in}, {@code len}, subscription, iteration,
 * {@code str()} and {@code repr()}. Value model: String, Long/Integer/BigInteger (int), Double
 * (float), Boolean, null (None), List, Set, Map, {@link PyTuple}.
 */
public final class Py {
    private Py() { }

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
        return !(o instanceof Map<?, ?> m) || !m.isEmpty();
    }

    private static boolean isZero(Number n) {
        return n instanceof BigInteger b ? b.signum() == 0 : n.longValue() == 0L;
    }

    /** @return Python {@code a == b} (numbers by exact value, containers element-wise) */
    public static boolean eq(Object a, Object b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (isNumber(a) && isNumber(b)) {
            return numericEq(a, b);
        }
        if (a instanceof PyTuple ta && b instanceof PyTuple tb) {
            return eq(ta.items(), tb.items());
        }
        if (a instanceof List<?> la && b instanceof List<?> lb) {
            return listEq(la, lb);
        }
        if (a instanceof Map<?, ?> ma && b instanceof Map<?, ?> mb) {
            return mapEq(ma, mb);
        }
        return a.equals(b);
    }

    private static boolean isNumber(Object o) {
        return o instanceof Number || o instanceof Boolean;
    }

    private static boolean numericEq(Object a, Object b) {
        BigDecimal x = exact(a);
        BigDecimal y = exact(b);
        return x != null && y != null && x.compareTo(y) == 0;
    }

    private static BigDecimal exact(Object o) {
        if (o instanceof Boolean bo) {
            return bo ? BigDecimal.ONE : BigDecimal.ZERO;
        }
        if (o instanceof Double d) {
            return Double.isFinite(d) ? new BigDecimal(d) : null;
        }
        if (o instanceof BigInteger bi) {
            return new BigDecimal(bi);
        }
        return BigDecimal.valueOf(((Number) o).longValue());
    }

    private static boolean listEq(List<?> a, List<?> b) {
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

    /** @return Python {@code item in container} */
    public static boolean contains(Object container, Object item) {
        if (container instanceof String s) {
            if (!(item instanceof String sub)) {
                throw PyError.of("TypeError", "'in <string>' requires string as left operand");
            }
            return s.contains(sub);
        }
        if (container instanceof Map<?, ?> m) {
            return m.containsKey(item);
        }
        if (container instanceof Set<?> set && set.contains(item)) {
            return true;
        }
        for (Object e : iter(container)) {
            if (eq(item, e)) {
                return true;
            }
        }
        return false;
    }

    /** @return Python {@code o[key]} */
    public static Object getitem(Object o, Object key) {
        if (o instanceof Map<?, ?> m) {
            if (!m.containsKey(key)) {
                throw PyError.of("KeyError", repr(key));
            }
            return m.get(key);
        }
        if (o instanceof List<?> l && isIndex(key)) {
            return l.get(PyColl.index(l.size(), ((Number) key).longValue()));
        }
        if (o instanceof PyTuple t && isIndex(key)) {
            return t.items().get(PyColl.index(t.items().size(), ((Number) key).longValue()));
        }
        if (o instanceof String s && isIndex(key)) {
            return PyStr.getitem(s, ((Number) key).longValue());
        }
        throw PyError.of("TypeError", typeName(o) + " object is not subscriptable with " + typeName(key));
    }

    private static boolean isIndex(Object key) {
        return key instanceof Long || key instanceof Integer;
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
        throw PyError.of("TypeError", "object of type '" + typeName(o) + "' has no len()");
    }

    /** @return Python {@code iter(o)} as an Iterable (str yields one-code-point strings, dict yields keys) */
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
            return () -> {
                Iterator<?> i = it.iterator();
                return new Iterator<>() {
                    @Override public boolean hasNext() { return i.hasNext(); }
                    @Override public Object next() { return i.next(); }
                };
            };
        }
        throw PyError.of("TypeError", "'" + typeName(o) + "' object is not iterable");
    }

    /** @return Python {@code str(o)} */
    public static String str(Object o) {
        if (o instanceof String s) {
            return s;
        }
        return repr(o);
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
        if (o instanceof Map) {
            return "dict";
        }
        if (o instanceof Set) {
            return "set";
        }
        return o instanceof PyTuple ? "tuple" : o instanceof List ? "list" : o.getClass().getSimpleName();
    }

    /** @return {@code o} as str, or Python's TypeError */
    public static String asStr(Object o) {
        if (o instanceof String s) {
            return s;
        }
        throw PyError.of("TypeError", "expected str, got " + typeName(o));
    }

    /** @return {@code o} as int, or Python's TypeError */
    public static long asInt(Object o) {
        if (o instanceof Long || o instanceof Integer) {
            return ((Number) o).longValue();
        }
        throw PyError.of("TypeError", "expected int, got " + typeName(o));
    }

    /** @return {@code o} as float (int widens as Python's float(int) does) */
    public static double asFloat(Object o) {
        if (o instanceof Double d) {
            return d;
        }
        if (o instanceof Long || o instanceof Integer) {
            return ((Number) o).doubleValue();
        }
        throw PyError.of("TypeError", "expected float, got " + typeName(o));
    }

    /**
     * Marks a construct the transpiler could not translate; generated code compiles but fails
     * at runtime here. Every call site is a typed residue row.
     */
    public static <T> T residue(String what) {
        throw new UnsupportedOperationException("py2java residue: " + what);
    }
}

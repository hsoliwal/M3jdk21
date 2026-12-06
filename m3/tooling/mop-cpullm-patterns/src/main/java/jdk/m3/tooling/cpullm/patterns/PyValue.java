// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * CPython 3.15 builtins over the JSON value model ({@code json.loads} output: {@link Map},
 * {@link List}, {@link String}, {@link Long}/{@link BigInteger}, {@link Double}, {@link Boolean},
 * {@code null}): {@code str}, {@code repr}, truthiness, iteration, subscription, {@code dict.get},
 * hashability and UTF-8 encoding, each with CPython's exception type and message.
 *
 * <p>{@code str.isprintable} (used by {@code repr}) follows Java 21's Unicode 15.0 tables; CPython
 * 3.15 uses Unicode 17.0, so code points assigned after 15.0 are escaped here and not in CPython.
 */
public final class PyValue {
    private PyValue() { }

    /**
     * {@code type(v).__name__}.
     *
     * @param v value
     * @return the CPython type name
     */
    public static String typeName(Object v) {
        if (v == null) {
            return "NoneType";
        }
        return switch (v) {
            case Boolean b -> "bool";
            case Integer i -> "int";
            case Long l -> "int";
            case BigInteger b -> "int";
            case Double d -> "float";
            case String s -> "str";
            case List<?> l -> "list";
            case Map<?, ?> m -> "dict";
            default -> throw PyError.domain("not a JSON value: " + v.getClass().getName());
        };
    }

    /**
     * {@code str(v)}.
     *
     * @param v value
     * @return the text
     */
    public static String str(Object v) {
        return v instanceof String s ? s : repr(v);
    }

    /**
     * {@code repr(v)}.
     *
     * @param v value
     * @return the text
     */
    public static String repr(Object v) {
        if (v == null) {
            return "None";
        }
        return switch (v) {
            case Boolean b -> b ? "True" : "False";
            case Integer i -> i.toString();
            case Long l -> l.toString();
            case BigInteger b -> b.toString();
            case Double d -> PyFloat.pyRepr(d);
            case String s -> reprString(s);
            case List<?> l -> reprList(l, "[", "]");
            case Map<?, ?> m -> reprMap(m);
            default -> throw PyError.domain("not a JSON value: " + v.getClass().getName());
        };
    }

    /**
     * {@code repr} of a sequence with the given brackets: {@code [a, b]} (list) or {@code (a, b)} with
     * the one-element tuple spelled {@code (a,)}.
     *
     * @param items elements
     * @param open opening bracket
     * @param close closing bracket
     * @return the text
     */
    public static String reprList(List<?> items, String open, String close) {
        StringBuilder b = new StringBuilder(open);
        for (int i = 0; i < items.size(); i++) {
            b.append(i == 0 ? "" : ", ").append(repr(items.get(i)));
        }
        return b.append("(".equals(open) && items.size() == 1 ? "," : "").append(close).toString();
    }

    private static String reprMap(Map<?, ?> m) {
        StringBuilder b = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<?, ?> e : m.entrySet()) {
            b.append(first ? "" : ", ").append(repr(e.getKey())).append(": ").append(repr(e.getValue()));
            first = false;
        }
        return b.append('}').toString();
    }

    /**
     * CPython {@code unicode_repr}: quote choice, escapes and {@code isprintable}.
     *
     * @param s text
     * @return the quoted literal
     */
    public static String reprString(String s) {
        char quote = s.indexOf('\'') >= 0 && s.indexOf('"') < 0 ? '"' : '\'';
        StringBuilder b = new StringBuilder().append(quote);
        s.codePoints().forEach(cp -> appendReprChar(b, cp, quote));
        return b.append(quote).toString();
    }

    private static void appendReprChar(StringBuilder b, int cp, char quote) {
        if (cp == quote || cp == '\\') {
            b.append('\\').appendCodePoint(cp);
        } else if (cp == '\t') {
            b.append("\\t");
        } else if (cp == '\n') {
            b.append("\\n");
        } else if (cp == '\r') {
            b.append("\\r");
        } else if (cp < ' ' || cp == 0x7f) {
            b.append(String.format("\\x%02x", cp));
        } else if (cp < 0x7f || isPrintable(cp)) {
            b.appendCodePoint(cp);
        } else {
            b.append(escape(cp));
        }
    }

    private static String escape(int cp) {
        return cp <= 0xff ? String.format("\\x%02x", cp)
                : cp <= 0xffff ? String.format("\\u%04x", cp) : String.format("\\U%08x", cp);
    }

    /**
     * {@code str.isprintable()} for one code point: not Cc, Cf, Cs, Co, Cn, Zl, Zp, or Zs other than
     * the ASCII space.
     *
     * @param cp code point
     * @return whether {@code repr} keeps it unescaped
     */
    public static boolean isPrintable(int cp) {
        if (cp == ' ') {
            return true;
        }
        int type = Character.getType(cp);
        return type != Character.CONTROL && type != Character.FORMAT && type != Character.SURROGATE
                && type != Character.PRIVATE_USE && type != Character.UNASSIGNED
                && type != Character.LINE_SEPARATOR && type != Character.PARAGRAPH_SEPARATOR
                && type != Character.SPACE_SEPARATOR;
    }

    /**
     * {@code bool(v)}.
     *
     * @param v value
     * @return CPython truthiness
     */
    public static boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        return switch (v) {
            case Boolean b -> b;
            case Integer i -> i != 0;
            case Long l -> l != 0;
            case BigInteger b -> b.signum() != 0;
            case Double d -> d != 0.0;
            case String s -> !s.isEmpty();
            case List<?> l -> !l.isEmpty();
            case Map<?, ?> m -> !m.isEmpty();
            default -> throw PyError.domain("not a JSON value: " + v.getClass().getName());
        };
    }

    /**
     * {@code isinstance(v, int) and v > 0} ({@code bool} is an {@code int}).
     *
     * @param v value
     * @return the predicate
     */
    public static boolean isPositiveInt(Object v) {
        return switch (v) {
            case Boolean b -> b;
            case Integer i -> i > 0;
            case Long l -> l > 0;
            case BigInteger b -> b.signum() > 0;
            case null, default -> false;
        };
    }

    /**
     * {@code list(v)} / {@code for x in v}: a list's items, a string's code points, a dict's keys.
     *
     * @param v value
     * @return the items in iteration order
     */
    public static List<Object> iterate(Object v) {
        return switch (v) {
            case List<?> l -> new ArrayList<>(l);
            case String s -> new ArrayList<>(s.codePoints().mapToObj(Character::toString).toList());
            case Map<?, ?> m -> new ArrayList<>(m.keySet());
            case null, default -> throw PyError.typeError("'" + typeName(v) + "' object is not iterable");
        };
    }

    /**
     * {@code v[key]} with a {@code str} key.
     *
     * @param v container
     * @param key key
     * @return the value
     */
    public static Object getItem(Object v, String key) {
        return switch (v) {
            case Map<?, ?> m -> {
                if (!m.containsKey(key)) {
                    throw PyError.keyError(key);
                }
                yield m.get(key);
            }
            case List<?> l -> throw PyError.typeError("list indices must be integers or slices, not str");
            case String s -> throw PyError.typeError("string indices must be integers, not 'str'");
            case null, default -> throw PyError.typeError("'" + typeName(v) + "' object is not subscriptable");
        };
    }

    /**
     * {@code v.get(key, dflt)}.
     *
     * @param v receiver
     * @param key key
     * @param dflt default
     * @return the value, or {@code dflt} when absent
     */
    public static Object get(Object v, String key, Object dflt) {
        if (v instanceof Map<?, ?> m) {
            return m.containsKey(key) ? m.get(key) : dflt;
        }
        throw new PyError("AttributeError", "'" + typeName(v) + "' object has no attribute 'get'");
    }

    /**
     * Fails like CPython when {@code v} is unhashable ({@code list}, {@code dict}).
     *
     * @param v value used as a key or set element
     * @param role {@code "dict key"} or {@code "set element"}
     * @return {@code v}
     */
    public static Object hashable(Object v, String role) {
        if (v instanceof List<?> || v instanceof Map<?, ?>) {
            String t = typeName(v);
            throw PyError.typeError("cannot use '" + t + "' as a " + role + " (unhashable type: '" + t + "')");
        }
        return v;
    }

    /**
     * {@code s.encode("utf-8")} (errors {@code strict}): lone surrogates raise
     * {@code UnicodeEncodeError} over the whole run of consecutive surrogates, positions in code points.
     *
     * @param s text
     * @return the bytes
     */
    public static byte[] utf8Strict(String s) {
        int[] cps = s.codePoints().toArray();
        for (int i = 0; i < cps.length; i++) {
            if (isSurrogate(cps[i])) {
                int end = i + 1;
                while (end < cps.length && isSurrogate(cps[end])) {
                    end++;
                }
                throw new PyError("UnicodeEncodeError", end - i == 1
                        ? "'utf-8' codec can't encode character '" + escape(cps[i]) + "' in position " + i
                                + ": surrogates not allowed"
                        : "'utf-8' codec can't encode characters in position " + i + "-" + (end - 1)
                                + ": surrogates not allowed");
            }
        }
        return utf8SurrogatePass(s);
    }

    /**
     * {@code s.encode("utf-8", "surrogatepass")}: lone surrogates as their 3-byte forms.
     *
     * @param s text
     * @return the bytes
     */
    public static byte[] utf8SurrogatePass(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(s.length() + 16);
        s.codePoints().forEach(cp -> {
            if (cp < 0x80) {
                out.write(cp);
            } else if (cp < 0x800) {
                out.write(0xc0 | cp >> 6);
                out.write(0x80 | cp & 0x3f);
            } else if (cp < 0x10000) {
                out.write(0xe0 | cp >> 12);
                out.write(0x80 | cp >> 6 & 0x3f);
                out.write(0x80 | cp & 0x3f);
            } else {
                out.write(0xf0 | cp >> 18);
                out.write(0x80 | cp >> 12 & 0x3f);
                out.write(0x80 | cp >> 6 & 0x3f);
                out.write(0x80 | cp & 0x3f);
            }
        });
        return out.toByteArray();
    }

    private static boolean isSurrogate(int cp) {
        return cp >= 0xd800 && cp <= 0xdfff;
    }
}

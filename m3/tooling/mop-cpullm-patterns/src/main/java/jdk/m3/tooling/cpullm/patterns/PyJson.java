// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Byte-exact counterpart of CPython {@code json.dumps} for the value model used by the ports:
 * {@link Map} (insertion-ordered; sorted when {@code sort_keys}), {@link List}, {@link String},
 * {@link Integer}/{@link Long}/{@link BigInteger} ({@code int}), {@link Double} ({@code float}),
 * {@link Boolean} and {@code null}.
 *
 * <p>Copied from {@code jdk.m3.tooling.summary.PyJson} (branch {@code mop/cpu-summary-java-20261206},
 * commit {@code edbbd81d}, Lane J3). Changes: {@link BigInteger} values (Python's unbounded
 * {@code int}) and the {@link #COMPACT} constant; the hashing helpers are not copied, because the
 * pattern ports encode with {@link PyValue#utf8Strict(String)} (CPython raises on lone surrogates).
 *
 * @param sortKeys {@code sort_keys}
 * @param ensureAscii {@code ensure_ascii}
 * @param indent {@code indent}, or -1 for none
 * @param itemSeparator item separator
 * @param keySeparator key separator
 * @param allowNan {@code allow_nan}
 */
public record PyJson(boolean sortKeys, boolean ensureAscii, int indent, String itemSeparator,
        String keySeparator, boolean allowNan) {
    /** {@code json.dumps(v, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)}. */
    public static final PyJson CANONICAL = new PyJson(true, false, -1, ",", ":", false);
    /** {@code json.dumps(v, ensure_ascii=False, separators=(",", ":"))}: insertion order kept. */
    public static final PyJson COMPACT = new PyJson(false, false, -1, ",", ":", true);

    /**
     * Serializes one value.
     *
     * @param value value of the model above
     * @return the JSON text
     */
    public String dumps(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 0);
        return out.toString();
    }

    private void write(StringBuilder out, Object value, int depth) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String s) {
            writeString(out, s);
        } else if (value instanceof Boolean b) {
            out.append(b ? "true" : "false");
        } else if (value instanceof Double d) {
            writeDouble(out, d);
        } else if (value instanceof Integer || value instanceof Long || value instanceof BigInteger) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            writeMap(out, map, depth);
        } else if (value instanceof List<?> list) {
            writeList(out, list, depth);
        } else {
            throw new IllegalArgumentException("not JSON serializable: " + value.getClass());
        }
    }

    private void writeDouble(StringBuilder out, double d) {
        if (!allowNan && !Double.isFinite(d)) {
            throw new PyError("ValueError", "Out of range float values are not JSON compliant: "
                    + PyFloat.pyRepr(d));
        }
        out.append(PyFloat.repr(d));
    }

    private void writeMap(StringBuilder out, Map<?, ?> map, int depth) {
        if (map.isEmpty()) {
            out.append("{}");
            return;
        }
        List<String> keys = new ArrayList<>();
        map.keySet().forEach(k -> keys.add((String) k));
        if (sortKeys) {
            keys.sort(PyText.CODE_POINT_ORDER);
        }
        out.append('{');
        for (int i = 0; i < keys.size(); i++) {
            out.append(i == 0 ? "" : itemSeparator);
            newline(out, depth + 1);
            writeString(out, keys.get(i));
            out.append(keySeparator);
            write(out, map.get(keys.get(i)), depth + 1);
        }
        newline(out, depth);
        out.append('}');
    }

    private void writeList(StringBuilder out, List<?> list, int depth) {
        if (list.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append('[');
        for (int i = 0; i < list.size(); i++) {
            out.append(i == 0 ? "" : itemSeparator);
            newline(out, depth + 1);
            write(out, list.get(i), depth + 1);
        }
        newline(out, depth);
        out.append(']');
    }

    private void newline(StringBuilder out, int depth) {
        if (indent >= 0) {
            out.append('\n').append(" ".repeat(indent * depth));
        }
    }

    private void writeString(StringBuilder out, String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20 || ensureAscii && c > 0x7e) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Byte-exact {@code json.dumps} (adapted from {@code jdk.m3.tooling.summary.PyJson},
 * mop/cpu-summary-java-20261206, Apache-2.0) and a strict {@code json.loads}. Value model: Map
 * (insertion-ordered; sorted when {@code sort_keys}), List/{@link PyTuple}, String, Long/Integer/BigInteger,
 * Double, Boolean, null.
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

    /** @return the JSON text */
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
            if (!allowNan && !Double.isFinite(d)) {
                throw PyError.of("ValueError", "Out of range float values are not JSON compliant");
            }
            out.append(PyFloat.json(d));
        } else if (value instanceof Long || value instanceof Integer || value instanceof BigInteger) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            writeMap(out, map, depth);
        } else if (value instanceof PyTuple t) {
            writeList(out, t.items(), depth);
        } else if (value instanceof List<?> list) {
            writeList(out, list, depth);
        } else {
            throw PyError.of("TypeError", "Object of type " + Py.typeName(value) + " is not JSON serializable");
        }
    }

    private void writeMap(StringBuilder out, Map<?, ?> map, int depth) {
        if (map.isEmpty()) {
            out.append("{}");
            return;
        }
        List<String> keys = new ArrayList<>();
        for (Object k : map.keySet()) {
            if (!(k instanceof String s)) {
                throw new UnsupportedOperationException("py2java residue: json.dumps with non-str dict keys");
            }
            keys.add(s);
        }
        if (sortKeys) {
            keys.sort(PyStr.CODE_POINT_ORDER);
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

    private void writeList(StringBuilder out, Collection<?> list, int depth) {
        if (list.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append('[');
        int i = 0;
        for (Object item : list) {
            out.append(i++ == 0 ? "" : itemSeparator);
            newline(out, depth + 1);
            write(out, item, depth + 1);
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

    /** @return {@code json.loads(text)} */
    public static Object loads(String text) {
        if (text.startsWith("\ufeff")) {
            throw PyError.of("JSONDecodeError", "Unexpected UTF-8 BOM (decode using utf-8-sig)");
        }
        Reader r = new Reader(text);
        r.ws();
        Object v = r.value();
        r.ws();
        if (r.pos != text.length()) {
            throw PyError.of("JSONDecodeError", "Extra data at " + r.pos);
        }
        return v;
    }

    /** Recursive-descent reader with CPython's json scanner rules (strict=True). */
    private static final class Reader {
        private final String s;
        private int pos;

        Reader(String s) {
            this.s = s;
        }

        void ws() {
            while (pos < s.length() && " \t\n\r".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
        }

        private PyError fail(String what) {
            return PyError.of("JSONDecodeError", what + " at char " + pos);
        }

        Object value() {
            if (pos >= s.length()) {
                throw fail("Expecting value");
            }
            char c = s.charAt(pos);
            if (c == '{') {
                return object();
            }
            if (c == '[') {
                return array();
            }
            if (c == '"') {
                return string();
            }
            for (String w : new String[] {"true", "false", "null", "NaN", "Infinity", "-Infinity"}) {
                if (s.startsWith(w, pos)) {
                    pos += w.length();
                    return switch (w) {
                        case "true" -> Boolean.TRUE;
                        case "false" -> Boolean.FALSE;
                        case "null" -> null;
                        case "NaN" -> Double.NaN;
                        case "Infinity" -> Double.POSITIVE_INFINITY;
                        default -> Double.NEGATIVE_INFINITY;
                    };
                }
            }
            return number();
        }

        private Map<String, Object> object() {
            Map<String, Object> m = PyColl.dict();
            pos++;
            ws();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return m;
            }
            while (true) {
                ws();
                if (pos >= s.length() || s.charAt(pos) != '"') {
                    throw fail("Expecting property name enclosed in double quotes");
                }
                String key = string();
                ws();
                expect(':');
                ws();
                m.put(key, value());
                ws();
                if (pos < s.length() && s.charAt(pos) == '}') {
                    pos++;
                    return m;
                }
                expect(',');
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            pos++;
            ws();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return l;
            }
            while (true) {
                ws();
                l.add(value());
                ws();
                if (pos < s.length() && s.charAt(pos) == ']') {
                    pos++;
                    return l;
                }
                expect(',');
            }
        }

        private void expect(char c) {
            if (pos >= s.length() || s.charAt(pos) != c) {
                throw fail("Expecting '" + c + "' delimiter");
            }
            pos++;
        }

        private String string() {
            pos++;
            StringBuilder b = new StringBuilder();
            while (true) {
                if (pos >= s.length()) {
                    throw fail("Unterminated string");
                }
                char c = s.charAt(pos++);
                if (c == '"') {
                    return b.toString();
                }
                if (c < 0x20) {
                    throw fail("Invalid control character");
                }
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                if (pos >= s.length()) {
                    throw fail("Unterminated string");
                }
                char e = s.charAt(pos++);
                switch (e) {
                    case '"', '\\', '/' -> b.append(e);
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'n' -> b.append('\n');
                    case 'r' -> b.append('\r');
                    case 't' -> b.append('\t');
                    case 'u' -> b.append(hex4());
                    default -> throw fail("Invalid \\escape");
                }
            }
        }

        private char hex4() {
            if (pos + 4 > s.length() || !s.substring(pos, pos + 4).matches("[0-9a-fA-F]{4}")) {
                throw fail("Invalid \\uXXXX escape");
            }
            char c = (char) Integer.parseInt(s.substring(pos, pos + 4), 16);
            pos += 4;
            return c;
        }

        private Object number() {
            int start = pos;
            if (pos < s.length() && s.charAt(pos) == '-') {
                pos++;
            }
            int intStart = pos;
            if (pos < s.length() && s.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
            }
            if (pos == intStart) {
                pos = start;
                throw fail("Expecting value");
            }
            boolean real = false;
            if (pos + 1 < s.length() && s.charAt(pos) == '.' && Character.isDigit(s.charAt(pos + 1))
                    && s.charAt(pos + 1) < 0x80) {
                real = true;
                pos++;
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
            }
            int save = pos;
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                    pos++;
                }
                int digits = pos;
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
                if (pos == digits) {
                    pos = save;
                } else {
                    real = true;
                }
            }
            String lexeme = s.substring(start, pos);
            if (real) {
                return Double.parseDouble(lexeme);
            }
            BigInteger big = new BigInteger(lexeme);
            return big.bitLength() < 64 ? (Object) big.longValue() : big;
        }
    }
}

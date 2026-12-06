// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CPython {@code json} for the Python value model: {@link Map} (dict, insertion ordered), {@link List},
 * {@link String}, {@link Long}/{@link BigInteger} (int), {@link Double} (float), {@link Boolean}, {@code null}.
 */
public final class PyJson {
    private PyJson() { }

    /**
     * {@code json.dumps(v, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)}.
     *
     * @param value value
     * @return JSON text
     */
    public static String canonical(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    /**
     * {@code hashlib.sha256(text.encode("utf-8")).hexdigest()}.
     *
     * @param text text
     * @return lowercase hex digest
     */
    public static String sha256Hex(String text) {
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * {@code hashlib.sha256(raw).hexdigest()}.
     *
     * @param raw bytes
     * @return lowercase hex digest
     */
    public static String sha256Hex(byte[] raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String s) {
            writeString(out, s);
        } else if (value instanceof Boolean b) {
            out.append(b ? "true" : "false");
        } else if (value instanceof Double d) {
            if (!Double.isFinite(d)) {
                throw new PyError("ValueError", "Out of range float values are not JSON compliant: " + PyFloat.repr(d));
            }
            out.append(PyFloat.repr(d));
        } else if (value instanceof Long || value instanceof Integer || value instanceof BigInteger) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            List<String> keys = new ArrayList<>();
            map.keySet().forEach(k -> keys.add((String) k));
            keys.sort(PyUnicode::compare);
            out.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                writeString(out, keys.get(i));
                out.append(':');
                write(out, map.get(keys.get(i)));
            }
            out.append('}');
        } else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                write(out, list.get(i));
            }
            out.append(']');
        } else {
            throw new PyError("TypeError", "Object of type " + value.getClass().getSimpleName() + " is not JSON serializable");
        }
    }

    private static void writeString(StringBuilder out, String s) {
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
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    /**
     * {@code json.loads(text)}: objects keep insertion order (last duplicate key wins, first position kept),
     * integers become {@link Long} or {@link BigInteger}, other numbers {@link Double}.
     *
     * @param text JSON text
     * @return value
     */
    public static Object loads(String text) {
        Reader r = new Reader(text);
        Object v = r.value();
        r.ws();
        if (r.pos != text.length()) {
            throw new PyError("JSONDecodeError", "Extra data");
        }
        return v;
    }

    private static final class Reader {
        private final String s;
        private int pos;

        Reader(String s) {
            this.s = s;
        }

        void ws() {
            while (pos < s.length() && " \t\r\n".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
        }

        Object value() {
            ws();
            if (pos >= s.length()) {
                throw new PyError("JSONDecodeError", "Expecting value");
            }
            char c = s.charAt(pos);
            return switch (c) {
                case '{' -> object();
                case '[' -> array();
                case '"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> number();
            };
        }

        Object literal(String word, Object value) {
            if (!s.startsWith(word, pos)) {
                throw new PyError("JSONDecodeError", "Expecting value");
            }
            pos += word.length();
            return value;
        }

        Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            pos++;
            ws();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return m;
            }
            while (true) {
                ws();
                String key = string();
                ws();
                expect(':');
                m.put(key, value());
                ws();
                if (pos < s.length() && s.charAt(pos) == '}') {
                    pos++;
                    return m;
                }
                expect(',');
            }
        }

        List<Object> array() {
            List<Object> l = new ArrayList<>();
            pos++;
            ws();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return l;
            }
            while (true) {
                l.add(value());
                ws();
                if (pos < s.length() && s.charAt(pos) == ']') {
                    pos++;
                    return l;
                }
                expect(',');
            }
        }

        void expect(char c) {
            if (pos >= s.length() || s.charAt(pos) != c) {
                throw new PyError("JSONDecodeError", "Expecting '" + c + "'");
            }
            pos++;
        }

        String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                if (pos >= s.length()) {
                    throw new PyError("JSONDecodeError", "Unterminated string");
                }
                char c = s.charAt(pos++);
                if (c == '"') {
                    return b.toString();
                }
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                char e = s.charAt(pos++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 'r' -> b.append('\r');
                    case 't' -> b.append('\t');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> b.append(e);
                }
            }
        }

        Object number() {
            int start = pos;
            boolean isFloat = false;
            while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                char c = s.charAt(pos);
                isFloat |= c == '.' || c == 'e' || c == 'E';
                pos++;
            }
            if (start == pos) {
                throw new PyError("JSONDecodeError", "Expecting value");
            }
            String lexeme = s.substring(start, pos);
            if (isFloat) {
                return new BigDecimal(lexeme).doubleValue();
            }
            BigInteger v = new BigInteger(lexeme);
            return v.bitLength() < 64 ? (Object) v.longValue() : v;
        }
    }
}

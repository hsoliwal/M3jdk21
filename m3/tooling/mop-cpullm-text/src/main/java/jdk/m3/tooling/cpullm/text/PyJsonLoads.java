// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CPython {@code json.loads(str)} with default arguments: objects become insertion-ordered maps (a repeated
 * key keeps its first position and takes the last value), integers {@link Long} or {@link BigInteger},
 * other numbers {@link Double} (correctly rounded, like {@code float()}), {@code NaN}/{@code Infinity}
 * literals accepted, strict strings (no raw control characters), lone surrogate escapes kept. Any decode
 * error raises {@link PyException} of type {@code JSONDecodeError} (a {@code ValueError}).
 */
final class PyJsonLoads {
    private final String s;
    private int pos;

    private PyJsonLoads(String s) {
        this.s = s;
    }

    /**
     * @param text JSON text
     * @return the decoded value
     */
    static Object loads(String text) {
        if (text.startsWith("\uFEFF")) {
            throw error("Unexpected UTF-8 BOM (decode using utf-8-sig)");
        }
        PyJsonLoads p = new PyJsonLoads(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.pos != text.length()) {
            throw error("Extra data");
        }
        return v;
    }

    private static PyException error(String message) {
        return new PyException("JSONDecodeError", message);
    }

    private void ws() {
        while (pos < s.length() && " \t\n\r".indexOf(s.charAt(pos)) >= 0) {
            pos++;
        }
    }

    private Object value() {
        if (pos >= s.length()) {
            throw error("Expecting value");
        }
        char c = s.charAt(pos);
        switch (c) {
            case '{':
                return object();
            case '[':
                return array();
            case '"':
                pos++;
                return string();
            default:
                break;
        }
        for (Object[] lit : new Object[][] {{"null", null}, {"true", Boolean.TRUE}, {"false", Boolean.FALSE},
                {"NaN", Double.NaN}, {"Infinity", Double.POSITIVE_INFINITY},
                {"-Infinity", Double.NEGATIVE_INFINITY}}) {
            if (s.startsWith((String) lit[0], pos)) {
                pos += ((String) lit[0]).length();
                return lit[1];
            }
        }
        return number();
    }

    private Object number() {
        int start = pos;
        int i = pos;
        if (i < s.length() && s.charAt(i) == '-') {
            i++;
        }
        if (i < s.length() && s.charAt(i) == '0') {
            i++;
        } else if (i < s.length() && s.charAt(i) >= '1' && s.charAt(i) <= '9') {
            while (i < s.length() && isDigit(s.charAt(i))) {
                i++;
            }
        } else {
            throw error("Expecting value");
        }
        boolean real = false;
        if (i + 1 < s.length() && s.charAt(i) == '.' && isDigit(s.charAt(i + 1))) {
            i += 2;
            while (i < s.length() && isDigit(s.charAt(i))) {
                i++;
            }
            real = true;
        }
        if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < s.length() && (s.charAt(j) == '+' || s.charAt(j) == '-')) {
                j++;
            }
            if (j < s.length() && isDigit(s.charAt(j))) {
                while (j < s.length() && isDigit(s.charAt(j))) {
                    j++;
                }
                i = j;
                real = true;
            }
        }
        pos = i;
        String lexeme = s.substring(start, i);
        if (real) {
            return Double.parseDouble(lexeme);
        }
        BigInteger v = new BigInteger(lexeme);
        return v.bitLength() < 64 ? (Object) v.longValue() : v;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private Map<String, Object> object() {
        pos++;
        Map<String, Object> m = new LinkedHashMap<>();
        ws();
        if (pos < s.length() && s.charAt(pos) == '}') {
            pos++;
            return m;
        }
        while (true) {
            if (pos >= s.length() || s.charAt(pos) != '"') {
                throw error("Expecting property name enclosed in double quotes");
            }
            pos++;
            String key = string();
            ws();
            if (pos >= s.length() || s.charAt(pos) != ':') {
                throw error("Expecting ':' delimiter");
            }
            pos++;
            ws();
            m.put(key, value());
            ws();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return m;
            }
            if (pos >= s.length() || s.charAt(pos) != ',') {
                throw error("Expecting ',' delimiter");
            }
            pos++;
            ws();
        }
    }

    private List<Object> array() {
        pos++;
        List<Object> out = new ArrayList<>();
        ws();
        if (pos < s.length() && s.charAt(pos) == ']') {
            pos++;
            return out;
        }
        while (true) {
            out.add(value());
            ws();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return out;
            }
            if (pos >= s.length() || s.charAt(pos) != ',') {
                throw error("Expecting ',' delimiter");
            }
            pos++;
            ws();
        }
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        while (true) {
            if (pos >= s.length()) {
                throw error("Unterminated string starting at");
            }
            char c = s.charAt(pos++);
            if (c == '"') {
                return b.toString();
            }
            if (c < 0x20) {
                throw error("Invalid control character at");
            }
            if (c != '\\') {
                b.append(c);
                continue;
            }
            if (pos >= s.length()) {
                throw error("Unterminated string starting at");
            }
            char e = s.charAt(pos++);
            switch (e) {
                case '"', '\\', '/' -> b.append(e);
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'n' -> b.append('\n');
                case 'r' -> b.append('\r');
                case 't' -> b.append('\t');
                case 'u' -> b.append(unicodeEscape());
                default -> throw error("Invalid \\escape");
            }
        }
    }

    private char[] unicodeEscape() {
        char u = hex4();
        if (Character.isHighSurrogate(u) && s.startsWith("\\u", pos)) {
            int save = pos;
            pos += 2;
            char lo = hex4();
            if (Character.isLowSurrogate(lo)) {
                return new char[] {u, lo};
            }
            pos = save;
        }
        return new char[] {u};
    }

    private char hex4() {
        if (pos + 4 > s.length()) {
            throw error("Invalid \\uXXXX escape");
        }
        String h = s.substring(pos, pos + 4);
        for (int i = 0; i < 4; i++) {
            if (Character.digit(h.charAt(i), 16) < 0 || h.charAt(i) > 0x7f) {
                throw error("Invalid \\uXXXX escape");
            }
        }
        pos += 4;
        return (char) Integer.parseInt(h, 16);
    }
}

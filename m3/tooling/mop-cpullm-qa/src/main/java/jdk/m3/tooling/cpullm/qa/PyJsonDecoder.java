// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CPython {@code json.loads(s)} (default {@code JSONDecoder}, {@code strict=True}) into the
 * {@link PyObjects} value model: objects keep first-insertion order with last-value-wins, integers are
 * {@link BigInteger} (at most 4300 digits, CPython's {@code int_max_str_digits}), numbers with a
 * fraction or exponent are correctly rounded {@link Double}s ({@code 1e400} is infinity),
 * {@code NaN}/{@code Infinity}/{@code -Infinity} are accepted, control characters inside strings are
 * rejected and {@code \\u} escapes join surrogate pairs. Errors raise {@link PyObjects.PyError}
 * ({@code JSONDecodeError}).
 */
public final class PyJsonDecoder {
    private static final int MAX_INT_DIGITS = 4300;

    private final String s;
    private int pos;

    private PyJsonDecoder(String s) {
        this.s = s;
    }

    /**
     * {@return {@code json.loads(text)}}
     *
     * @param text the text
     */
    public static Object loads(String text) {
        if (text.startsWith("\ufeff")) {
            throw error("Unexpected UTF-8 BOM (decode using utf-8-sig)", 0);
        }
        PyJsonDecoder d = new PyJsonDecoder(text);
        d.ws();
        Object value = d.value();
        d.ws();
        if (d.pos != text.length()) {
            throw error("Extra data", d.pos);
        }
        return value;
    }

    private static PyObjects.PyError error(String message, int at) {
        return new PyObjects.PyError("JSONDecodeError", message + " (char " + at + ")");
    }

    private void ws() {
        while (pos < s.length() && " \t\n\r".indexOf(s.charAt(pos)) >= 0) {
            pos++;
        }
    }

    private Object value() {
        if (pos >= s.length()) {
            throw error("Expecting value", pos);
        }
        char c = s.charAt(pos);
        return switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 'n' -> literal("null", null);
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'N' -> literal("NaN", Double.NaN);
            case 'I' -> literal("Infinity", Double.POSITIVE_INFINITY);
            default -> c == '-' && s.startsWith("-Infinity", pos) ? literal("-Infinity", Double.NEGATIVE_INFINITY)
                    : number();
        };
    }

    private Object literal(String word, Object value) {
        if (!s.startsWith(word, pos)) {
            throw error("Expecting value", pos);
        }
        pos += word.length();
        return value;
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        pos++;
        ws();
        if (pos < s.length() && s.charAt(pos) == '}') {
            pos++;
            return m;
        }
        while (true) {
            if (pos >= s.length() || s.charAt(pos) != '"') {
                throw error("Expecting property name enclosed in double quotes", pos);
            }
            String key = string();
            ws();
            expect(':', "Expecting ':' delimiter");
            ws();
            m.put(key, value());
            ws();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return m;
            }
            expect(',', "Expecting ',' delimiter");
            ws();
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
            l.add(value());
            ws();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return l;
            }
            expect(',', "Expecting ',' delimiter");
            ws();
        }
    }

    private void expect(char c, String message) {
        if (pos >= s.length() || s.charAt(pos) != c) {
            throw error(message, pos);
        }
        pos++;
    }

    private String string() {
        int begin = pos++;
        StringBuilder b = new StringBuilder();
        while (true) {
            if (pos >= s.length()) {
                throw error("Unterminated string starting at", begin);
            }
            char c = s.charAt(pos++);
            if (c == '"') {
                return b.toString();
            }
            if (c < 0x20) {
                throw error("Invalid control character at", pos - 1);
            }
            if (c != '\\') {
                b.append(c);
                continue;
            }
            escape(b);
        }
    }

    private void escape(StringBuilder b) {
        if (pos >= s.length()) {
            throw error("Unterminated string", pos);
        }
        char e = s.charAt(pos++);
        switch (e) {
            case '"' -> b.append('"');
            case '\\' -> b.append('\\');
            case '/' -> b.append('/');
            case 'b' -> b.append('\b');
            case 'f' -> b.append('\f');
            case 'n' -> b.append('\n');
            case 'r' -> b.append('\r');
            case 't' -> b.append('\t');
            case 'u' -> b.append(unicodeEscape());
            default -> throw error("Invalid \\escape", pos - 2);
        }
    }

    /** One {@code \\uXXXX}, joined with a following low-surrogate escape as CPython's scanner does. */
    private String unicodeEscape() {
        int first = hex4();
        if (first >= 0xD800 && first <= 0xDBFF && s.startsWith("\\u", pos)) {
            int save = pos;
            pos += 2;
            int second = hex4();
            if (second >= 0xDC00 && second <= 0xDFFF) {
                return new String(Character.toChars(0x10000 + ((first - 0xD800) << 10) + (second - 0xDC00)));
            }
            pos = save;
        }
        return String.valueOf((char) first);
    }

    private int hex4() {
        if (pos + 4 > s.length()) {
            throw error("Invalid \\uXXXX escape", pos - 1);
        }
        int v = 0;
        for (int i = 0; i < 4; i++) {
            int d = Character.digit(s.charAt(pos + i), 16);
            if (d < 0 || s.charAt(pos + i) > 0x7f) {
                throw error("Invalid \\uXXXX escape", pos - 1);
            }
            v = v * 16 + d;
        }
        pos += 4;
        return v;
    }

    /** {@code -?(0|[1-9]\d*)(\.\d+)?([eE][-+]?\d+)?} with ASCII digits. */
    private Object number() {
        int start = pos;
        int i = pos;
        if (i < s.length() && s.charAt(i) == '-') {
            i++;
        }
        if (i < s.length() && s.charAt(i) == '0') {
            i++;
        } else if (i < s.length() && s.charAt(i) >= '1' && s.charAt(i) <= '9') {
            i = digits(i);
        } else {
            throw error("Expecting value", start);
        }
        boolean real = false;
        if (i + 1 < s.length() && s.charAt(i) == '.' && isDigit(s.charAt(i + 1))) {
            i = digits(i + 1);
            real = true;
        }
        if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < s.length() && (s.charAt(j) == '+' || s.charAt(j) == '-')) {
                j++;
            }
            if (j < s.length() && isDigit(s.charAt(j))) {
                i = digits(j);
                real = true;
            }
        }
        pos = i;
        String lexeme = s.substring(start, i);
        if (real) {
            return Double.parseDouble(lexeme);
        }
        if (lexeme.length() - (lexeme.startsWith("-") ? 1 : 0) > MAX_INT_DIGITS) {
            throw new PyObjects.PyError("ValueError", "Exceeds the limit (4300 digits) for integer string conversion");
        }
        return new BigInteger(lexeme);
    }

    private int digits(int i) {
        while (i < s.length() && isDigit(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}

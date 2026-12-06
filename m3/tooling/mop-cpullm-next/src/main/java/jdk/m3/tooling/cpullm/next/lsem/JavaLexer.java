// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_java_lsem.py (PositionMap, mask_java, tokenize_java, _brace_map);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.lsem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;

/**
 * Lexical layer of the Java LSEM: comment/literal masking without moving offsets, tokenization and brace
 * pairing. All offsets are Python {@code str} indices (code points), as in the reference.
 */
final class JavaLexer {
    static final Set<String> JAVA_KEYWORDS = Set.of((
            "abstract assert boolean break byte case catch char class const continue default do double else "
            + "enum extends final finally float for goto if implements import instanceof int interface long "
            + "native new package private protected public record return sealed short static strictfp super "
            + "switch synchronized this throw throws transient try var void volatile while yield permits "
            + "non-sealed true false null").split(" "));
    private static final String[] MULTI_SYMBOLS = {
        ">>>=", "<<=", ">>=", "...", "::", "->", "==", "!=", "<=", ">=", "&&", "||", "++", "--",
        "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<", ">>>", ">>", "?.",
    };
    private static final int[][] MULTI_CPS = Arrays.stream(MULTI_SYMBOLS).map(PyStr::cps).toArray(int[][]::new);

    private JavaLexer() { }

    /** A token ({@code Token} dataclass). */
    record Token(String kind, String value, int start, int end, int line) { }

    /** A comment ({@code Comment} dataclass). */
    record Comment(String kind, int start, int end, int line, String text) { }

    /** Masked text, comments and literal records. */
    record Masked(int[] cps, List<Comment> comments, List<Map<String, Object>> literals) { }

    /** {@code PositionMap}: code-point offset to line and UTF-8 byte offset. */
    static final class PositionMap {
        final int length;
        private final int[] lineStarts;
        private final int[] bytePrefix;

        PositionMap(int[] text) {
            length = text.length;
            int lines = 1;
            for (int cp : text) {
                if (cp == '\n') {
                    lines++;
                }
            }
            lineStarts = new int[lines];
            bytePrefix = new int[text.length + 1];
            int k = 1;
            int total = 0;
            for (int i = 0; i < text.length; i++) {
                int cp = text[i];
                if (cp == '\n') {
                    lineStarts[k++] = i + 1;
                }
                total += cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
                bytePrefix[i + 1] = total;
            }
        }

        /** @return {@code bisect_right(line_starts, max(0, offset))} */
        int line(int offset) {
            int x = Math.max(0, offset);
            int lo = 0;
            int hi = lineStarts.length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (x < lineStarts[mid]) {
                    hi = mid;
                } else {
                    lo = mid + 1;
                }
            }
            return lo;
        }

        int bytePos(int offset) {
            return bytePrefix[Math.max(0, Math.min(length, offset))];
        }

        /** {@code span(start, end)} fields appended to {@code out} in reference order. */
        Map<String, Object> span(Map<String, Object> out, int start, int end) {
            int s = Math.max(0, Math.min(length, start));
            int e = Math.max(s, Math.min(length, end));
            out.put("start", s);
            out.put("end", e);
            out.put("start_byte", bytePos(s));
            out.put("end_byte", bytePos(e));
            out.put("start_line", line(s));
            out.put("end_line", line(Math.max(s, e - 1)));
            return out;
        }
    }

    static boolean startsWith(int[] t, int i, String prefix) {
        if (i + prefix.length() > t.length) {
            return false;
        }
        for (int k = 0; k < prefix.length(); k++) {
            if (t[i + k] != prefix.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    static int find(int[] t, String needle, int from) {
        for (int i = Math.max(0, from); i + needle.length() <= t.length; i++) {
            if (startsWith(t, i, needle)) {
                return i;
            }
        }
        return -1;
    }

    /** {@code mask_java(text)}. */
    static Masked mask(int[] text, PositionMap pos) {
        int[] chars = text.clone();
        List<Comment> comments = new ArrayList<>();
        List<Map<String, Object>> literals = new ArrayList<>();
        int n = text.length;
        int i = 0;
        while (i < n) {
            if (startsWith(text, i, "//")) {
                int end = find(text, "\n", i + 2);
                end = end < 0 ? n : end;
                comments.add(new Comment("line_comment", i, end, pos.line(i), PyStr.slice(text, i, end)));
                blank(chars, i, end);
                i = end;
                continue;
            }
            if (startsWith(text, i, "/*")) {
                int close = find(text, "*/", i + 2);
                int end = close < 0 ? n : close + 2;
                String kind = startsWith(text, i, "/**") ? "javadoc" : "block_comment";
                comments.add(new Comment(kind, i, end, pos.line(i), PyStr.slice(text, i, end)));
                blank(chars, i, end);
                i = end;
                continue;
            }
            if (startsWith(text, i, "\"\"\"")) {
                int close = find(text, "\"\"\"", i + 3);
                int end = close < 0 ? n : close + 3;
                literals.add(literal("text_block", text, pos, i, end));
                blank(chars, i, end);
                i = end;
                continue;
            }
            if (text[i] == '"' || text[i] == '\'') {
                int quote = text[i];
                int start = i;
                i++;
                boolean escaped = false;
                while (i < n) {
                    int c = text[i];
                    if (escaped) {
                        escaped = false;
                    } else if (c == '\\') {
                        escaped = true;
                    } else if (c == quote) {
                        i++;
                        break;
                    }
                    i++;
                }
                literals.add(literal(quote == '"' ? "string" : "char", text, pos, start, i));
                blank(chars, start, i);
                continue;
            }
            i++;
        }
        return new Masked(chars, comments, literals);
    }

    private static Map<String, Object> literal(String kind, int[] text, PositionMap pos, int start, int end) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        pos.span(row, start, end);
        row.put("sha256", Sha.text(PyStr.slice(text, start, end)));
        return row;
    }

    private static void blank(int[] chars, int start, int end) {
        for (int j = start; j < end; j++) {
            if (chars[j] != '\n') {
                chars[j] = ' ';
            }
        }
    }

    /** {@code tokenize_java(masked)}. */
    static List<Token> tokenize(int[] masked, PositionMap pos) {
        List<Token> out = new ArrayList<>();
        int n = masked.length;
        int i = 0;
        while (i < n) {
            int c = masked[i];
            if (PyStr.isSpace(c)) {
                i++;
                continue;
            }
            if (isIdentStart(c)) {
                int j = i + 1;
                while (j < n && isIdentPart(masked[j])) {
                    j++;
                }
                String value = PyStr.slice(masked, i, j);
                out.add(new Token(JAVA_KEYWORDS.contains(value) ? "keyword" : "ident", value, i, j, pos.line(i)));
                i = j;
                continue;
            }
            int number = matchNumber(masked, i);
            if (number > i) {
                out.add(new Token("number", PyStr.slice(masked, i, number), i, number, pos.line(i)));
                i = number;
                continue;
            }
            String symbol = null;
            for (int k = 0; k < MULTI_CPS.length; k++) {
                if (regionEquals(masked, i, MULTI_CPS[k])) {
                    symbol = MULTI_SYMBOLS[k];
                    break;
                }
            }
            if (symbol != null) {
                out.add(new Token("symbol", symbol, i, i + symbol.length(), pos.line(i)));
                i += symbol.length();
                continue;
            }
            out.add(new Token("symbol", new String(Character.toChars(c)), i, i + 1, pos.line(i)));
            i++;
        }
        return out;
    }

    private static boolean regionEquals(int[] t, int i, int[] needle) {
        if (i + needle.length > t.length) {
            return false;
        }
        for (int k = 0; k < needle.length; k++) {
            if (t[i + k] != needle[k]) {
                return false;
            }
        }
        return true;
    }

    static boolean isIdentStart(int c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c == '_' || c == '$';
    }

    static boolean isIdentPart(int c) {
        return isIdentStart(c) || c >= '0' && c <= '9';
    }

    private static boolean isHexOrUnderscore(int c) {
        return c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F' || c == '_';
    }

    private static boolean isDigitOrUnderscore(int c) {
        return PyStr.isDecimal(c) || c == '_';
    }

    /** @return the end of a {@code NUMBER_RE} match at {@code i}, or {@code i} when none */
    static int matchNumber(int[] t, int i) {
        int n = t.length;
        int j = -1;
        if (t[i] == '0' && i + 2 < n && (t[i + 1] == 'x' || t[i + 1] == 'X') && isHexOrUnderscore(t[i + 2])) {
            j = i + 3;
            while (j < n && isHexOrUnderscore(t[j])) {
                j++;
            }
        } else if (t[i] == '0' && i + 2 < n && (t[i + 1] == 'b' || t[i + 1] == 'B')
                && (t[i + 2] == '0' || t[i + 2] == '1' || t[i + 2] == '_')) {
            j = i + 3;
            while (j < n && (t[j] == '0' || t[j] == '1' || t[j] == '_')) {
                j++;
            }
        } else if (PyStr.isDecimal(t[i])) {
            j = i + 1;
            while (j < n && isDigitOrUnderscore(t[j])) {
                j++;
            }
            if (j + 1 < n && t[j] == '.' && PyStr.isDecimal(t[j + 1])) {
                j += 2;
                while (j < n && isDigitOrUnderscore(t[j])) {
                    j++;
                }
            }
            if (j < n && (t[j] == 'e' || t[j] == 'E')) {
                int k = j + 1;
                if (k < n && (t[k] == '+' || t[k] == '-')) {
                    k++;
                }
                if (k < n && PyStr.isDecimal(t[k])) {
                    k++;
                    while (k < n && isDigitOrUnderscore(t[k])) {
                        k++;
                    }
                    j = k;
                }
            }
        }
        if (j < 0) {
            return i;
        }
        if (j < n && "fFdDlL".indexOf(t[j]) >= 0) {
            j++;
        }
        return j;
    }

    /** {@code _brace_map(tokens)}: pairs (both directions) and diagnostics. */
    static Map<Integer, Integer> braces(List<Token> tokens, List<String> diagnostics) {
        int[] stack = new int[tokens.size()];
        int top = 0;
        Map<Integer, Integer> pairs = new HashMap<>();
        for (int index = 0; index < tokens.size(); index++) {
            Token token = tokens.get(index);
            if ("{".equals(token.value())) {
                stack[top++] = index;
            } else if ("}".equals(token.value())) {
                if (top == 0) {
                    diagnostics.add("unmatched_close_brace:token=" + index + ":line=" + token.line());
                } else {
                    int opening = stack[--top];
                    pairs.put(opening, index);
                    pairs.put(index, opening);
                }
            }
        }
        for (int k = 0; k < top; k++) {
            diagnostics.add("unmatched_open_brace:token=" + stack[k] + ":line=" + tokens.get(stack[k]).line());
        }
        return pairs;
    }
}

// SPDX-License-Identifier: Apache-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/PyText.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
package jdk.m3.tooling.cpullm.text;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * CPython {@code str} semantics used by the summarizer ports: Unicode whitespace, {@code strip},
 * {@code split}, {@code splitlines}, code-point lengths and code-point ordering.
 *
 * <p>Python strings index code points; Java strings index UTF-16 units. Every method here that
 * takes or returns a length or an offset says which of the two it uses.
 */
public final class PyText {
    /** Python's {@code str} ordering: by code point, not by UTF-16 unit. */
    public static final Comparator<String> CODE_POINT_ORDER = PyText::compareCodePoints;

    private PyText() { }

    /**
     * {@code str.isspace()} for one code point; the same table as
     * {@code jdk.m3.llm.summary.LuhnSummary#isPythonWhitespace}.
     *
     * @param cp code point
     * @return whether CPython treats it as whitespace
     */
    public static boolean isSpace(int cp) {
        return cp >= 0x09 && cp <= 0x0d || cp >= 0x1c && cp <= 0x20
                || cp == 0x85 || cp == 0xa0 || cp == 0x1680
                || cp >= 0x2000 && cp <= 0x200a
                || cp == 0x2028 || cp == 0x2029 || cp == 0x202f
                || cp == 0x205f || cp == 0x3000;
    }

    /** @return {@code not s.strip()} */
    public static boolean isBlank(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!isSpace(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** @return {@code s.strip()} */
    public static String strip(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && isSpace(s.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(start, end);
    }

    /** @return {@code s.lstrip()} */
    public static String lstrip(String s) {
        int start = 0;
        while (start < s.length() && isSpace(s.charAt(start))) {
            start++;
        }
        return s.substring(start);
    }

    /** @return {@code s.strip(chars)} for BMP-only {@code chars} */
    public static String strip(String s, String chars) {
        return rstrip(lstrip(s, chars), chars);
    }

    /** @return {@code s.lstrip(chars)} for BMP-only {@code chars} */
    public static String lstrip(String s, String chars) {
        int start = 0;
        while (start < s.length() && chars.indexOf(s.charAt(start)) >= 0) {
            start++;
        }
        return s.substring(start);
    }

    /** @return {@code s.rstrip(chars)} for BMP-only {@code chars} */
    public static String rstrip(String s, String chars) {
        int end = s.length();
        while (end > 0 && chars.indexOf(s.charAt(end - 1)) >= 0) {
            end--;
        }
        return s.substring(0, end);
    }

    /** @return {@code s.split()}: whitespace runs, no empty items */
    public static List<String> splitWhitespace(String s) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            while (i < s.length() && isSpace(s.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < s.length() && !isSpace(s.charAt(i))) {
                i++;
            }
            if (i > start) {
                out.add(s.substring(start, i));
            }
        }
        return out;
    }

    /** @return {@code s.split(sep)}: every item, empty ones included */
    public static List<String> split(String s, String sep) {
        List<String> out = new ArrayList<>();
        int from = 0;
        int at;
        while ((at = s.indexOf(sep, from)) >= 0) {
            out.add(s.substring(from, at));
            from = at + sep.length();
        }
        out.add(s.substring(from));
        return out;
    }

    /**
     * {@code s.splitlines(keepends)}: breaks at {@code \n \r \r\n \x0b \x0c \x1c \x1d \x1e \x85
     * \u2028 \u2029}.
     */
    public static List<String> splitlines(String s, boolean keepends) {
        List<String> out = new ArrayList<>();
        int start = 0;
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (!isLineBreak(c)) {
                i++;
                continue;
            }
            int eol = i;
            i += c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n' ? 2 : 1;
            out.add(s.substring(start, keepends ? i : eol));
            start = i;
        }
        if (start < s.length()) {
            out.add(s.substring(start));
        }
        return out;
    }

    static boolean isLineBreak(char c) {
        return c == '\n' || c == '\r' || c == 0x0b || c == 0x0c || c == 0x1c || c == 0x1d
                || c == 0x1e || c == 0x85 || c == 0x2028 || c == 0x2029;
    }

    /** @return {@code len(s)} (code points) */
    public static int cpLen(String s) {
        return s.codePointCount(0, s.length());
    }

    /** @return {@code s[:n]} with {@code n} in code points */
    public static String cpPrefix(String s, int n) {
        if (n <= 0) {
            return "";
        }
        if (n >= s.length()) {
            return s;
        }
        int cps = s.codePointCount(0, s.length());
        return n >= cps ? s : s.substring(0, s.offsetByCodePoints(0, n));
    }

    /** @return {@code s[from:to]} with code-point bounds, clamped as Python slicing does */
    public static String cpSlice(String s, int from, int to) {
        int cps = cpLen(s);
        int a = Math.max(0, Math.min(from, cps));
        int b = Math.max(a, Math.min(to, cps));
        return s.substring(s.offsetByCodePoints(0, a), s.offsetByCodePoints(0, b));
    }

    /** @return {@code len(s.encode("utf-8"))} */
    public static int utf8Len(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }

    /** @return {@code s.lower()} */
    public static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** @return {@code s.upper()} */
    public static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }

    /** @return whether any code point of {@code s} satisfies {@code str.isalpha()} */
    public static boolean anyAlpha(String s) {
        return s.codePoints().anyMatch(Character::isLetter);
    }

    /** @return Python universal-newline translation: {@code \r\n} and {@code \r} become {@code \n} */
    public static String universalNewlines(String s) {
        return s.indexOf('\r') < 0 ? s : s.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** @return Python's {@code str} comparison result: code point by code point */
    public static int compareCodePoints(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            int ca = a.codePointAt(i);
            int cb = b.codePointAt(j);
            if (ca != cb) {
                return Integer.compare(ca, cb);
            }
            i += Character.charCount(ca);
            j += Character.charCount(cb);
        }
        return (i < a.length() ? 1 : 0) - (j < b.length() ? 1 : 0);
    }
}

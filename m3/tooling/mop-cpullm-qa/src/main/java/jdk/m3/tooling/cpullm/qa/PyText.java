// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.Comparator;

/**
 * CPython {@code str} semantics over Java strings: code-point lengths, slices and ordering, and
 * {@code strip()} with CPython's whitespace table ({@link PyUnicode#isSpace}).
 *
 * <p>Adapted from {@code jdk.m3.tooling.summary.PyText} (same owner; branch
 * {@code mop/cpu-summary-java-20261206}, commit {@code edbbd81d}); the whitespace predicate now
 * reads the CPython-generated table, and offsets are code points throughout.
 */
public final class PyText {
    /** Python's {@code str} ordering: by code point, not by UTF-16 unit. */
    public static final Comparator<String> CODE_POINT_ORDER = PyText::compareCodePoints;

    private PyText() { }

    /**
     * {@return {@code s.strip()}}
     *
     * @param s the string
     */
    public static String strip(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && PyUnicode.isSpace(s.codePointAt(start))) {
            start += Character.charCount(s.codePointAt(start));
        }
        while (end > start && PyUnicode.isSpace(s.codePointBefore(end))) {
            end -= Character.charCount(s.codePointBefore(end));
        }
        return s.substring(start, end);
    }

    /**
     * {@return {@code not s.strip()}}
     *
     * @param s the string
     */
    public static boolean isBlank(String s) {
        return s.codePoints().allMatch(PyUnicode::isSpace);
    }

    /**
     * {@return {@code len(s)} (code points)}
     *
     * @param s the string
     */
    public static int cpLen(String s) {
        return s.codePointCount(0, s.length());
    }

    /**
     * {@return {@code s} as a code point array (Python indexing)}
     *
     * @param s the string
     */
    public static int[] codePoints(String s) {
        return s.codePoints().toArray();
    }

    /**
     * {@return {@code s[from:to].strip()} over a code point array (Python slice clamping)}
     *
     * @param cps the code points
     * @param from slice start (code points)
     * @param to slice end (code points)
     */
    public static String stripSlice(int[] cps, int from, int to) {
        int a = Math.max(0, Math.min(from, cps.length));
        int b = Math.max(a, Math.min(to, cps.length));
        while (a < b && PyUnicode.isSpace(cps[a])) {
            a++;
        }
        while (b > a && PyUnicode.isSpace(cps[b - 1])) {
            b--;
        }
        return new String(cps, a, b - a);
    }

    /**
     * {@return Python's {@code str} comparison result: code point by code point}
     *
     * @param a the left operand
     * @param b the right operand
     */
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

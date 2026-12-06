// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.Comparator;

/**
 * CPython {@code str} ordering. Subset copied from {@code jdk.m3.tooling.summary.PyText}
 * (branch {@code mop/cpu-summary-java-20261206}, commit {@code edbbd81d}, Lane J3), unchanged.
 */
public final class PyText {
    /** Python's {@code str} ordering: by code point, not by UTF-16 unit. */
    public static final Comparator<String> CODE_POINT_ORDER = PyText::compareCodePoints;

    private PyText() { }

    /**
     * Python's {@code str} comparison: code point by code point.
     *
     * @param a left operand
     * @param b right operand
     * @return negative, zero or positive as {@code a <, ==, > b}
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

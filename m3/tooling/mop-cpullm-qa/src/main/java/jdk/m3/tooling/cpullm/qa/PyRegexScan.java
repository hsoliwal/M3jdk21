// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.ArrayList;
import java.util.List;

/**
 * The {@code re} patterns of the three QA tools, compiled by hand into scanners over code points.
 * Classes follow CPython {@code sre} for {@code str} patterns: {@code \w} = {@code str.isalnum()} or
 * {@code _}, {@code \d} = {@code str.isdecimal()}, {@code \s} = {@code str.isspace()} (tables from
 * {@link PyUnicode}). Each method names the exact pattern it implements and why no backtracking
 * alternative can yield a different match.
 */
public final class PyRegexScan {
    private PyRegexScan() { }

    /**
     * {@code re.findall(r"\w+", s)}: maximal word runs.
     *
     * @param s the string
     * @return the matches, as {@code re.findall} lists them
     */
    public static List<String> words(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            if (!PyUnicode.isWord(cps[i])) {
                i++;
                continue;
            }
            int start = i;
            while (i < cps.length && PyUnicode.isWord(cps[i])) {
                i++;
            }
            out.add(new String(cps, start, i - start));
        }
        return out;
    }

    /**
     * {@code re.findall(r"[^\W_]+(?:[-'][^\W_]+)*|\d+(?:\.\d+)?", s)} (claim-ledger tokens).
     * {@code [^\W_]} is "alphanumeric"; every {@code \d} character is alphanumeric, so the second
     * alternative can never start where the first fails. Runs are maximal, so a joiner is taken
     * only when an alphanumeric follows it.
     *
     * @param s the string
     * @return the matches, as {@code re.findall} lists them
     */
    public static List<String> ledgerTokens(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            if (!PyUnicode.isAlnum(cps[i])) {
                i++;
                continue;
            }
            int start = i;
            i = alnumRun(cps, i);
            while (i + 1 < cps.length && (cps[i] == '-' || cps[i] == '\'') && PyUnicode.isAlnum(cps[i + 1])) {
                i = alnumRun(cps, i + 1);
            }
            out.add(new String(cps, start, i - start));
        }
        return out;
    }

    private static int alnumRun(int[] cps, int i) {
        while (i < cps.length && PyUnicode.isAlnum(cps[i])) {
            i++;
        }
        return i;
    }

    /**
     * {@return {@code re.match(r"^\d+(?:\.\d+)?$", s) is not None} ({@code $}: end or before a final newline)}
     *
     * @param s the string
     */
    public static boolean isNumber(String s) {
        int[] cps = PyText.codePoints(s);
        int i = decimalRun(cps, 0);
        if (i == 0) {
            return false;
        }
        if (i + 1 < cps.length && cps[i] == '.' && PyUnicode.isDecimal(cps[i + 1])) {
            int j = decimalRun(cps, i + 1);
            if (atEnd(cps, j)) {
                return true;
            }
        }
        return atEnd(cps, i);
    }

    private static boolean atEnd(int[] cps, int i) {
        return i == cps.length || i == cps.length - 1 && cps[i] == '\n';
    }

    private static int decimalRun(int[] cps, int i) {
        while (i < cps.length && PyUnicode.isDecimal(cps[i])) {
            i++;
        }
        return i;
    }

    /**
     * {@code re.findall(r"[-+]?\d+(?:\.\d+)?%?", s)} (gate numeric constraints). A sign is kept only
     * when a digit follows it (else the optional sign backtracks and the match fails at the sign).
     *
     * @param s the string
     * @return the matches, as {@code re.findall} lists them
     */
    public static List<String> signedNumbers(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            int start = i;
            int d = (cps[i] == '-' || cps[i] == '+') && i + 1 < cps.length && PyUnicode.isDecimal(cps[i + 1]) ? i + 1 : i;
            if (!PyUnicode.isDecimal(cps[d])) {
                i++;
                continue;
            }
            i = decimalRun(cps, d);
            if (i + 1 < cps.length && cps[i] == '.' && PyUnicode.isDecimal(cps[i + 1])) {
                i = decimalRun(cps, i + 1);
            }
            if (i < cps.length && cps[i] == '%') {
                i++;
            }
            out.add(new String(cps, start, i - start));
        }
        return out;
    }

    /**
     * {@code re.findall(r"\b\d{4}-\d{2}-\d{2}\b", s)}: fixed-width, so one candidate per start.
     *
     * @param s the string
     * @return the matches, as {@code re.findall} lists them
     */
    public static List<String> isoDates(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i + 10 <= cps.length) {
            if (isoDateAt(cps, i)) {
                out.add(new String(cps, i, 10));
                i += 10;
            } else {
                i++;
            }
        }
        return out;
    }

    private static boolean isoDateAt(int[] cps, int i) {
        if (!boundary(cps, i)) {
            return false;
        }
        for (int k = 0; k < 10; k++) {
            boolean ok = k == 4 || k == 7 ? cps[i + k] == '-' : PyUnicode.isDecimal(cps[i + k]);
            if (!ok) {
                return false;
            }
        }
        return boundary(cps, i + 10);
    }

    private static boolean boundary(int[] cps, int i) {
        boolean before = i > 0 && PyUnicode.isWord(cps[i - 1]);
        boolean after = i < cps.length && PyUnicode.isWord(cps[i]);
        return before != after;
    }

    /**
     * {@code re.findall(r"[\"']([^\"']{2,})[\"']", s)}: group 1. The run is maximal up to the next
     * quote; a shorter run cannot be followed by a quote, so the candidate at a quote is unique.
     *
     * @param s the string
     * @return the matches, as {@code re.findall} lists them
     */
    public static List<String> quoted(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < cps.length) {
            if (isQuote(cps[i])) {
                int j = i + 1;
                while (j < cps.length && !isQuote(cps[j])) {
                    j++;
                }
                if (j < cps.length && j - i - 1 >= 2) {
                    out.add(new String(cps, i + 1, j - i - 1));
                    i = j + 1;
                    continue;
                }
            }
            i++;
        }
        return out;
    }

    private static boolean isQuote(int cp) {
        return cp == '"' || cp == '\'';
    }

    /**
     * {@return {@code re.sub(r"\s+", " ", s)}}
     *
     * @param s the string
     */
    public static String collapseSpace(String s) {
        int[] cps = PyText.codePoints(s);
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < cps.length) {
            if (PyUnicode.isSpace(cps[i])) {
                while (i < cps.length && PyUnicode.isSpace(cps[i])) {
                    i++;
                }
                out.append(' ');
            } else {
                out.appendCodePoint(cps[i++]);
            }
        }
        return out.toString();
    }

    /**
     * {@return {@code re.split(r"(?<=[.!?])\s+", s)} (the pattern never matches empty)}
     *
     * @param s the string
     */
    public static List<String> splitSentences(String s) {
        int[] cps = PyText.codePoints(s);
        List<String> out = new ArrayList<>();
        int from = 0;
        int i = 1;
        while (i < cps.length) {
            int p = cps[i - 1];
            if ((p == '.' || p == '!' || p == '?') && PyUnicode.isSpace(cps[i])) {
                int j = i;
                while (j < cps.length && PyUnicode.isSpace(cps[j])) {
                    j++;
                }
                out.add(new String(cps, from, i - from));
                from = j;
                i = j + 1;
            } else {
                i++;
            }
        }
        out.add(new String(cps, from, cps.length - from));
        return out;
    }
}

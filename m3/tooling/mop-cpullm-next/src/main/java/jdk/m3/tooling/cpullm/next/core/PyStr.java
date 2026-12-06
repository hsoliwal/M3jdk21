// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.next.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/**
 * CPython {@code str} semantics not covered by {@link PyText}: code-point views, {@code casefold()},
 * {@code isdigit()} and {@code re.escape}. The casefold and digit tables are generated from CPython 3.15
 * ({@code unicodedata} 17.0) by {@code harness/gen_py_tables.py}, so they are exact for the oracle runtime.
 */
public final class PyStr {
    private static final Map<Integer, String> CASEFOLD = loadCasefold();
    private static final Set<Integer> DIGIT_EXTRA = loadDigits();
    private static final String ESCAPED = "\t\n\u000b\f\r #$&()*+-.?[\\]^{|}~";

    private PyStr() { }

    /** @return the code points of {@code s} */
    public static int[] cps(String s) {
        return s.codePoints().toArray();
    }

    /** @return {@code s[from:to]} of a code-point array */
    public static String slice(int[] cps, int from, int to) {
        return to <= from ? "" : new String(cps, from, to - from);
    }

    /** @return {@code str.isspace()} of one code point */
    public static boolean isSpace(int cp) {
        return PyText.isSpace(cp);
    }

    /** @return {@code str.isdigit()} of one code point */
    public static boolean isDigit(int cp) {
        return Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER || DIGIT_EXTRA.contains(cp);
    }

    /** @return Python {@code \d} (Unicode decimal digit) for one code point */
    public static boolean isDecimal(int cp) {
        return Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER;
    }

    /** @return {@code s.casefold()} */
    public static String casefold(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String mapped = CASEFOLD.get(cp);
            if (mapped == null) {
                out.appendCodePoint(cp);
            } else {
                out.append(mapped);
            }
            i += Character.charCount(cp);
        }
        return out.toString();
    }

    /** @return {@code s.lower()} */
    public static String lower(String s) {
        return PyText.lower(s);
    }

    /** @return {@code s.strip()} */
    public static String strip(String s) {
        return PyText.strip(s);
    }

    /** @return {@code s.lstrip()} */
    public static String lstrip(String s) {
        int i = 0;
        while (i < s.length() && isSpace(s.charAt(i))) {
            i++;
        }
        return s.substring(i);
    }

    /** @return {@code s.rstrip()} */
    public static String rstrip(String s) {
        int i = s.length();
        while (i > 0 && isSpace(s.charAt(i - 1))) {
            i--;
        }
        return s.substring(0, i);
    }

    /** @return {@code s.split()} */
    public static List<String> split(String s) {
        return PyText.splitWhitespace(s);
    }

    /** @return {@code s.splitlines()} */
    public static List<String> splitlines(String s) {
        return PyText.splitlines(s, false);
    }

    /** @return {@code re.escape(s)} (CPython 3.7+ special-character set) */
    public static String reEscape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (ESCAPED.indexOf(c) >= 0) {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }

    /** @return {@code len(s)} */
    public static int len(String s) {
        return s.codePointCount(0, s.length());
    }

    /** @return {@code len(s.encode("utf-8"))} without allocating */
    public static int utf8Len(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x80) {
                n += 1;
            } else if (c < 0x800) {
                n += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                n += 4;
                i++;
            } else {
                n += 3;
            }
        }
        return n;
    }

    /** @return {@code raw.encode()[:maxBytes].decode("utf-8", "ignore")} */
    public static String utf8Prefix(String text, int maxBytes) {
        if (maxBytes <= 0) {
            return "";
        }
        if (utf8Len(text) <= maxBytes) {
            return text;
        }
        int used = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int w = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (used + w > maxBytes) {
                break;
            }
            used += w;
            i += Character.charCount(cp);
        }
        return text.substring(0, i);
    }

    private static Map<Integer, String> loadCasefold() {
        Map<Integer, String> map = new HashMap<>();
        for (String line : resourceLines("py_casefold.tsv")) {
            String[] parts = line.split("\t");
            StringBuilder s = new StringBuilder();
            for (String hex : parts[1].split(" ")) {
                s.appendCodePoint(Integer.parseInt(hex, 16));
            }
            map.put(Integer.parseInt(parts[0], 16), s.toString());
        }
        return map;
    }

    private static Set<Integer> loadDigits() {
        Set<Integer> set = new HashSet<>();
        for (String line : resourceLines("py_isdigit_extra.tsv")) {
            set.add(Integer.parseInt(line.trim(), 16));
        }
        return set;
    }

    static List<String> resourceLines(String name) {
        List<String> lines = new ArrayList<>();
        try (InputStream in = PyStr.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + name);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return lines;
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CPython 3.15 {@code unicodedata} (Unicode 17.0.0) semantics on top of the JDK 21 tables (Unicode 15.0):
 * {@code normalize("NFKC", s)}, {@code str.casefold()} and the major class of {@code unicodedata.category}.
 *
 * <p>The deltas are generated from the oracle (see {@code tools/dump_unicode.py} and
 * {@code tools/GenUnicodeTables.java}); they cover every single code point. Code points assigned after
 * Unicode 15.0 are treated as starters (combining class 0) by {@link Normalizer}; sequences that combine
 * such code points with canonical reordering can still differ (documented caveat).
 */
public final class PyUnicode {
    private static final Map<Integer, int[]> FOLD = new HashMap<>();
    private static final Map<Integer, String> NFKC_DELTA = new HashMap<>();
    private static final List<int[]> CATEGORY_DELTA = new ArrayList<>();
    /** Canonical primary composites added after Unicode 15.0: (first << 21 | second) to composite. */
    private static final Map<Long, Integer> COMPOSE_DELTA = new HashMap<>();

    static {
        for (String[] row : rows("pyunicode-casefold.tsv")) {
            FOLD.put(Integer.parseInt(row[0], 16), codePoints(row[1]));
        }
        for (String[] row : rows("pyunicode-nfkc-delta.tsv")) {
            int[] cps = codePoints(row[1]);
            NFKC_DELTA.put(Integer.parseInt(row[0], 16), new String(cps, 0, cps.length));
        }
        for (String[] row : rows("pyunicode-category-delta.tsv")) {
            CATEGORY_DELTA.add(new int[] {Integer.parseInt(row[0], 16), Integer.parseInt(row[1], 16), row[2].charAt(0)});
        }
        for (String[] row : rows("pyunicode-compose-delta.tsv")) {
            COMPOSE_DELTA.put(((long) Integer.parseInt(row[0], 16) << 21) | Integer.parseInt(row[1], 16),
                Integer.parseInt(row[2], 16));
        }
    }

    private static String composeDelta(String s) {
        int[] cps = s.codePoints().toArray();
        int n = 0;
        boolean changed = false;
        for (int cp : cps) {
            Integer c = n > 0 ? COMPOSE_DELTA.get(((long) cps[n - 1] << 21) | cp) : null;
            if (c != null) {
                cps[n - 1] = c;
                changed = true;
            } else {
                cps[n++] = cp;
            }
        }
        return changed ? new String(cps, 0, n) : s;
    }

    private PyUnicode() { }

    private static List<String[]> rows(String name) {
        List<String[]> out = new ArrayList<>();
        try (InputStream in = PyUnicode.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + name);
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty() && line.charAt(0) != '#') {
                    out.add(line.split("\t"));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static int[] codePoints(String hexList) {
        String[] parts = hexList.split(" ");
        int[] cps = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            cps[i] = Integer.parseInt(parts[i], 16);
        }
        return cps;
    }

    /**
     * {@code unicodedata.normalize("NFKC", s)}.
     *
     * @param s text
     * @return NFKC form with CPython's Unicode 17.0 single-code-point mappings
     */
    public static String nfkc(String s) {
        String in = s;
        if (!NFKC_DELTA.isEmpty() && s.codePoints().anyMatch(NFKC_DELTA::containsKey)) {
            StringBuilder b = new StringBuilder(s.length());
            s.codePoints().forEach(cp -> {
                String m = NFKC_DELTA.get(cp);
                if (m != null) {
                    b.append(m);
                } else {
                    b.appendCodePoint(cp);
                }
            });
            in = b.toString();
        }
        return composeDelta(Normalizer.normalize(in, Normalizer.Form.NFKC));
    }

    /**
     * {@code s.casefold()}: full case folding, context free, one code point at a time.
     *
     * @param s text
     * @return folded text
     */
    public static String casefold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            int[] f = FOLD.get(cp);
            if (f == null) {
                b.appendCodePoint(cp);
            } else {
                for (int x : f) {
                    b.appendCodePoint(x);
                }
            }
        });
        return b.toString();
    }

    /**
     * First letter of {@code unicodedata.category(chr(cp))} reduced to {@code L}, {@code N}, {@code M} or
     * {@code x} (any other class).
     *
     * @param cp code point
     * @return major class
     */
    public static char majorClass(int cp) {
        int lo = 0;
        int hi = CATEGORY_DELTA.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int[] r = CATEGORY_DELTA.get(mid);
            if (cp < r[0]) {
                hi = mid - 1;
            } else if (cp > r[1]) {
                lo = mid + 1;
            } else {
                return (char) r[2];
            }
        }
        return switch (Character.getType(cp)) {
            case Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
                 Character.MODIFIER_LETTER, Character.OTHER_LETTER -> 'L';
            case Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> 'N';
            case Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> 'M';
            default -> 'x';
        };
    }

    /**
     * {@code len(s)} of a Python {@code str}: code points, not UTF-16 units.
     *
     * @param s text
     * @return code point count
     */
    public static int len(String s) {
        return s.codePointCount(0, s.length());
    }

    /** Python {@code str} ordering (code point order, not UTF-16 unit order). */
    public static int compare(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            int x = a.codePointAt(i);
            int y = b.codePointAt(j);
            if (x != y) {
                return Integer.compare(x, y);
            }
            i += Character.charCount(x);
            j += Character.charCount(y);
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
}

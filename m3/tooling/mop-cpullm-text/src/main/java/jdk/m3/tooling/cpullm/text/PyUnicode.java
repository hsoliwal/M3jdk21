// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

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
 * CPython 3.15 (Unicode 17.0) text semantics that Java 21 (Unicode 15.0) cannot reproduce from its own tables:
 * {@code str.casefold()}, {@code str.isalnum()} per code point and {@code unicodedata.normalize("NFKC", s)}.
 *
 * <p>The tables are generated from CPython by {@code gen_unicode_tables.py} and loaded from resources:
 * {@code py-casefold.txt} ({@code cp mapping...}: every code point whose casefold differs from itself),
 * {@code py-alnum-ranges.txt} ({@code first last}: inclusive ranges where {@code isalnum()} holds) and
 * {@code py-nfkc-overrides.txt} ({@code cp mapping...}: code points whose single-code-point NFKC differs
 * between CPython and Java 21's {@link Normalizer}, all unassigned in Unicode 15.0). All values are hex.
 * Caveat: canonical reordering and composition involving characters added after Unicode 15.0 follow Java 21
 * (it treats them as unassigned starters); no parity input contains such characters.
 */
public final class PyUnicode {
    private static final Map<Integer, String> CASEFOLD = loadMap("py-casefold.txt");
    private static final Map<Integer, String> NFKC_OVERRIDES = loadMap("py-nfkc-overrides.txt");
    private static final int[] ALNUM = loadRanges("py-alnum-ranges.txt");

    private PyUnicode() { }

    /** @return {@code s.casefold()} (full case folding, per code point, no context) */
    public static String casefold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String f = CASEFOLD.get(cp);
            if (f == null) {
                b.appendCodePoint(cp);
            } else {
                b.append(f);
            }
            i += Character.charCount(cp);
        }
        return b.toString();
    }

    /** @return {@code unicodedata.normalize("NFKC", s)} */
    public static String nfkc(String s) {
        StringBuilder pre = null;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String o = NFKC_OVERRIDES.get(cp);
            if (o != null && pre == null) {
                pre = new StringBuilder(s.substring(0, i));
            }
            if (pre != null) {
                if (o != null) {
                    pre.append(o);
                } else {
                    pre.appendCodePoint(cp);
                }
            }
            i += Character.charCount(cp);
        }
        return Normalizer.normalize(pre == null ? s : pre.toString(), Normalizer.Form.NFKC);
    }

    /** @return {@code chr(cp).isalnum()} */
    public static boolean isAlnum(int cp) {
        int lo = 0;
        int hi = ALNUM.length / 2 - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cp < ALNUM[2 * mid]) {
                hi = mid - 1;
            } else if (cp > ALNUM[2 * mid + 1]) {
                lo = mid + 1;
            } else {
                return true;
            }
        }
        return false;
    }

    /** @return {@code re.findall(r"[^\W_]+", s)}: maximal runs of alphanumeric code points */
    public static List<String> alnumRuns(String s) {
        List<String> out = new ArrayList<>();
        int start = -1;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            boolean in = isAlnum(cp);
            if (in && start < 0) {
                start = i;
            } else if (!in && start >= 0) {
                out.add(s.substring(start, i));
                start = -1;
            }
            i += Character.charCount(cp);
        }
        if (start >= 0) {
            out.add(s.substring(start));
        }
        return out;
    }

    private static List<String> lines(String name) {
        List<String> out = new ArrayList<>();
        try (InputStream in = PyUnicode.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + name);
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                if (!line.isEmpty() && line.charAt(0) != '#') {
                    out.add(line);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static Map<Integer, String> loadMap(String name) {
        Map<Integer, String> m = new HashMap<>();
        for (String line : lines(name)) {
            String[] p = line.split(" ");
            StringBuilder b = new StringBuilder();
            for (int i = 1; i < p.length; i++) {
                b.appendCodePoint(Integer.parseInt(p[i], 16));
            }
            m.put(Integer.parseInt(p[0], 16), b.toString());
        }
        return Map.copyOf(m);
    }

    private static int[] loadRanges(String name) {
        List<String> ls = lines(name);
        int[] r = new int[ls.size() * 2];
        for (int i = 0; i < ls.size(); i++) {
            String[] p = ls.get(i).split(" ");
            r[2 * i] = Integer.parseInt(p[0], 16);
            r[2 * i + 1] = Integer.parseInt(p[1], 16);
        }
        return r;
    }
}

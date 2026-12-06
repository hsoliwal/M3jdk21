// SPDX-License-Identifier: Apache-2.0
// Translated from CPython 3.15.2 Lib/html/__init__.py (PSF-2.0 original); behaviour port, not a copy.
package jdk.m3.tooling.cpullm.text;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CPython {@code html.unescape}: numeric and named character references resolved by the HTML5 rules,
 * including the {@code _invalid_charrefs} remapping, the {@code _invalid_codepoints} removal and the
 * longest-prefix fallback for named references without a terminating semicolon.
 *
 * <p>The named references come from the resource {@code py-html5-entities.txt}
 * ({@code name<TAB>hex code points}), generated from CPython's {@code html.entities.html5}.
 */
public final class HtmlUnescape {
    /** {@code html.entities.html5}: reference name (with or without {@code ;}) to replacement text. */
    static final Map<String, String> HTML5 = loadEntities();

    /** {@code _charref}: {@code &} followed by a numeric, hex or (up to 32 code points) named reference. */
    private static final Pattern CHARREF = Pattern.compile(
            "&(#[0-9]+;?|#[xX][0-9a-fA-F]+;?|[^\\t\\n\\f <&#;]{1,32};?)");

    private static final Map<Integer, String> INVALID_CHARREFS = invalidCharrefs();

    private static final Set<Integer> INVALID_CODEPOINTS = invalidCodepoints();

    private HtmlUnescape() { }

    /**
     * {@code html.unescape(s)}.
     *
     * @param s text
     * @return text with every character reference replaced
     */
    public static String unescape(String s) {
        if (s.indexOf('&') < 0) {
            return s;
        }
        Matcher m = CHARREF.matcher(s);
        StringBuilder out = new StringBuilder(s.length());
        int last = 0;
        while (m.find()) {
            out.append(s, last, m.start()).append(replaceCharref(m.group(1)));
            last = m.end();
        }
        return out.append(s, last, s.length()).toString();
    }

    /** {@code _replace_charref(match)} on {@code match.group(1)}. */
    private static String replaceCharref(String s) {
        if (s.charAt(0) == '#') {
            boolean hex = s.charAt(1) == 'x' || s.charAt(1) == 'X';
            String digits = PyText.rstrip(s.substring(hex ? 2 : 1), ";");
            BigInteger big = new BigInteger(digits, hex ? 16 : 10);
            if (big.compareTo(BigInteger.valueOf(0x10FFFF)) > 0) {
                return "\uFFFD";
            }
            int num = big.intValue();
            String mapped = INVALID_CHARREFS.get(num);
            if (mapped != null) {
                return mapped;
            }
            if (num >= 0xD800 && num <= 0xDFFF) {
                return "\uFFFD";
            }
            if (INVALID_CODEPOINTS.contains(num)) {
                return "";
            }
            return new String(Character.toChars(num));
        }
        String whole = HTML5.get(s);
        if (whole != null) {
            return whole;
        }
        for (int x = s.length() - 1; x > 1; x--) {
            String hit = HTML5.get(s.substring(0, x));
            if (hit != null) {
                return hit + s.substring(x);
            }
        }
        return "&" + s;
    }

    private static Map<String, String> loadEntities() {
        Map<String, String> m = new HashMap<>();
        try (InputStream in = HtmlUnescape.class.getResourceAsStream("py-html5-entities.txt")) {
            if (in == null) {
                throw new IllegalStateException("missing resource py-html5-entities.txt");
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                if (line.isEmpty() || line.charAt(0) == '#') {
                    continue;
                }
                int tab = line.indexOf('\t');
                StringBuilder v = new StringBuilder();
                for (String hex : line.substring(tab + 1).split(" ")) {
                    v.appendCodePoint(Integer.parseInt(hex, 16));
                }
                m.put(line.substring(0, tab), v.toString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.copyOf(m);
    }

    private static Map<Integer, String> invalidCharrefs() {
        Map<Integer, String> m = new HashMap<>();
        m.put(0x00, "\uFFFD");
        m.put(0x0d, "\r");
        int[] high = {0x20ac, 0x81, 0x201a, 0x0192, 0x201e, 0x2026, 0x2020, 0x2021, 0x02c6, 0x2030, 0x0160, 0x2039,
            0x0152, 0x8d, 0x017d, 0x8f, 0x90, 0x2018, 0x2019, 0x201c, 0x201d, 0x2022, 0x2013, 0x2014, 0x02dc, 0x2122,
            0x0161, 0x203a, 0x0153, 0x9d, 0x017e, 0x0178};
        for (int i = 0; i < high.length; i++) {
            m.put(0x80 + i, String.valueOf((char) high[i]));
        }
        return Map.copyOf(m);
    }

    private static Set<Integer> invalidCodepoints() {
        java.util.HashSet<Integer> s = new java.util.HashSet<>();
        for (int c = 0x1; c <= 0x8; c++) {
            s.add(c);
        }
        for (int c = 0xe; c <= 0x1f; c++) {
            s.add(c);
        }
        for (int c = 0x7f; c <= 0x9f; c++) {
            s.add(c);
        }
        for (int c = 0xfdd0; c <= 0xfdef; c++) {
            s.add(c);
        }
        s.add(0xb);
        for (int plane = 0; plane <= 0x10; plane++) {
            s.add(plane << 16 | 0xfffe);
            s.add(plane << 16 | 0xffff);
        }
        return Set.copyOf(s);
    }
}

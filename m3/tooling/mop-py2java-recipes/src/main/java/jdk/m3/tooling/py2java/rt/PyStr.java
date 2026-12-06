// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CPython {@code str} semantics. Python strings index code points, Java strings UTF-16 units: every
 * length/offset here is in code points. {@code casefold} uses a table extracted from the CPython oracle
 * ({@code casefold.tsv}: every code point whose {@code str.casefold()} differs from itself).
 */
public final class PyStr {
    /** Python's {@code str} ordering: by code point, not by UTF-16 unit. */
    public static final Comparator<String> CODE_POINT_ORDER = PyStr::compare;
    private static final Map<Integer, String> CASEFOLD = loadCasefold();

    private PyStr() { }

    private static Map<Integer, String> loadCasefold() {
        Map<Integer, String> table = new HashMap<>();
        try (InputStream in = PyStr.class.getResourceAsStream("casefold.tsv")) {
            if (in == null) {
                throw new IllegalStateException("casefold.tsv missing");
            }
            String text = new String(in.readAllBytes(), StandardCharsets.US_ASCII);
            for (String line : text.split("\n")) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t");
                StringBuilder b = new StringBuilder();
                for (String cp : f[1].split(" ")) {
                    b.appendCodePoint(Integer.parseInt(cp, 16));
                }
                table.put(Integer.parseInt(f[0], 16), b.toString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return table;
    }

    /** @return {@code s.casefold()} */
    public static String casefold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            String m = CASEFOLD.get(cp);
            if (m == null) {
                b.appendCodePoint(cp);
            } else {
                b.append(m);
            }
        });
        return b.toString();
    }

    /** @return {@code s.lower()} (Java full case mapping, Final_Sigma included) */
    public static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** @return {@code s.upper()} */
    public static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }

    /** {@code str.isspace()} for one code point (CPython's whitespace table). */
    public static boolean isSpace(int cp) {
        return cp >= 0x09 && cp <= 0x0d || cp >= 0x1c && cp <= 0x20
                || cp == 0x85 || cp == 0xa0 || cp == 0x1680
                || cp >= 0x2000 && cp <= 0x200a
                || cp == 0x2028 || cp == 0x2029 || cp == 0x202f
                || cp == 0x205f || cp == 0x3000;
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

    /** @return {@code s.rstrip()} */
    public static String rstrip(String s) {
        int end = s.length();
        while (end > 0 && isSpace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end);
    }

    /** @return {@code s.strip(chars)} (code-point membership) */
    public static String strip(String s, String chars) {
        return rstrip(lstrip(s, chars), chars);
    }

    /** @return {@code s.lstrip(chars)} */
    public static String lstrip(String s, String chars) {
        int i = 0;
        while (i < s.length() && chars.indexOf(s.codePointAt(i)) >= 0) {
            i += Character.charCount(s.codePointAt(i));
        }
        return s.substring(i);
    }

    /** @return {@code s.rstrip(chars)} */
    public static String rstrip(String s, String chars) {
        int end = s.length();
        while (end > 0 && chars.indexOf(s.codePointBefore(end)) >= 0) {
            end -= Character.charCount(s.codePointBefore(end));
        }
        return s.substring(0, end);
    }

    /** @return {@code s.split()}: whitespace runs, no empty items */
    public static List<String> split(String s) {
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
        if (sep.isEmpty()) {
            throw PyError.of("ValueError", "empty separator");
        }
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

    /** @return {@code sep.join(items)} */
    public static String join(String sep, Iterable<?> items) {
        StringBuilder b = new StringBuilder();
        String glue = "";
        for (Object item : items) {
            b.append(glue).append(Py.asStr(item));
            glue = sep;
        }
        return b.toString();
    }

    /** @return {@code len(s)} in code points */
    public static long len(String s) {
        return s.codePointCount(0, s.length());
    }

    /** @return {@code s[i]} with Python index semantics (code points, negative from the end) */
    public static String getitem(String s, long i) {
        int n = s.codePointCount(0, s.length());
        int k = PyColl.index(n, i);
        int at = s.offsetByCodePoints(0, k);
        return new String(Character.toChars(s.codePointAt(at)));
    }

    /** @return {@code s.startswith(prefix)} */
    public static boolean startswith(String s, String prefix) {
        return s.startsWith(prefix);
    }

    /** @return {@code s.endswith(suffix)} */
    public static boolean endswith(String s, String suffix) {
        return s.endsWith(suffix);
    }

    /** @return {@code s.replace(old, new)} */
    public static String replace(String s, String old, String repl) {
        if (old.isEmpty()) {
            return Py.residue("str.replace with empty pattern");
        }
        return s.replace(old, repl);
    }

    /** @return {@code s.encode("utf-8")} (strict: lone surrogates raise UnicodeEncodeError) */
    public static byte[] encode(String s, String encoding) {
        if (!"utf-8".equals(encoding.toLowerCase(Locale.ROOT).replace('_', '-'))
                && !"utf8".equals(encoding.toLowerCase(Locale.ROOT))) {
            return Py.residue("str.encode(" + encoding + ")");
        }
        try {
            ByteBuffer buf = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(s));
            byte[] out = new byte[buf.remaining()];
            buf.get(out);
            return out;
        } catch (CharacterCodingException e) {
            throw PyError.of("UnicodeEncodeError", "'utf-8' codec can't encode: surrogates not allowed");
        }
    }

    /** @return Python's {@code str} comparison: code point by code point */
    public static int compare(String a, String b) {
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

    /** @return {@code repr(s)}: single quotes unless the text has ' and no " */
    public static String repr(String s) {
        char q = s.indexOf('\'') >= 0 && s.indexOf('"') < 0 ? '"' : '\'';
        StringBuilder b = new StringBuilder().append(q);
        s.codePoints().forEach(cp -> {
            if (cp == q || cp == '\\') {
                b.append('\\').appendCodePoint(cp);
            } else if (cp == '\n') {
                b.append("\\n");
            } else if (cp == '\r') {
                b.append("\\r");
            } else if (cp == '\t') {
                b.append("\\t");
            } else if (cp < 0x20 || cp == 0x7f) {
                b.append(String.format("\\x%02x", cp));
            } else {
                b.appendCodePoint(cp);
            }
        });
        return b.append(q).toString();
    }
}

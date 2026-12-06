// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * CPython {@code str} semantics. Python strings index code points, Java strings UTF-16 units: every
 * length/offset here is in code points. Character properties and case mappings come from the CPython
 * tables in {@link PyUnicode} (CPython 3.15.2, unicodedata 17.0.0), not from Java's Unicode 15.0 tables.
 */
public final class PyStr {
    /** Python's {@code str} ordering: by code point, not by UTF-16 unit. */
    public static final Comparator<String> CODE_POINT_ORDER = PyStr::compare;

    private PyStr() { }

    /** @return {@code s.casefold()} */
    public static String casefold(String s) {
        return PyUnicode.casefold(s);
    }

    /** @return {@code s.lower()} (CPython full lowercase mapping, final-sigma rule) */
    public static String lower(String s) {
        return PyUnicode.lower(s);
    }

    /** @return {@code s.upper()} */
    public static String upper(String s) {
        return PyUnicode.upper(s);
    }

    /** {@code str.isspace()} for one code point (CPython's whitespace table). */
    public static boolean isSpace(int cp) {
        return PyUnicode.isSpace(cp);
    }

    private static boolean all(String s, IntPredicate p) {
        return !s.isEmpty() && s.codePoints().allMatch(p);
    }

    /** @return {@code s.isdigit()} */
    public static boolean isdigit(String s) {
        return all(s, PyUnicode::isDigit);
    }

    /** @return {@code s.isdecimal()} */
    public static boolean isdecimal(String s) {
        return all(s, PyUnicode::isDecimal);
    }

    /** @return {@code s.isnumeric()} */
    public static boolean isnumeric(String s) {
        return all(s, PyUnicode::isNumeric);
    }

    /** @return {@code s.isalpha()} */
    public static boolean isalpha(String s) {
        return all(s, PyUnicode::isAlpha);
    }

    /** @return {@code s.isalnum()} */
    public static boolean isalnum(String s) {
        return all(s, PyUnicode::isAlnum);
    }

    /** @return {@code s.isspace()} */
    public static boolean isspace(String s) {
        return all(s, PyUnicode::isSpace);
    }

    /** @return {@code s.isascii()} */
    public static boolean isascii(String s) {
        return s.chars().allMatch(c -> c < 0x80);
    }

    /** @return {@code s.isupper()}: some cased character, none lowercase or titlecase */
    public static boolean isupper(String s) {
        boolean cased = false;
        for (int cp : s.codePoints().toArray()) {
            if (PyUnicode.isLowerCp(cp) || PyUnicode.isTitleCp(cp) && !PyUnicode.isUpperCp(cp)) {
                return false;
            }
            cased |= PyUnicode.isUpperCp(cp);
        }
        return cased;
    }

    /** @return {@code s.islower()}: some cased character, none uppercase or titlecase */
    public static boolean islower(String s) {
        boolean cased = false;
        for (int cp : s.codePoints().toArray()) {
            if (PyUnicode.isUpperCp(cp) || PyUnicode.isTitleCp(cp)) {
                return false;
            }
            cased |= PyUnicode.isLowerCp(cp);
        }
        return cased;
    }

    /** @return {@code s.strip()} */
    public static String strip(String s) {
        return rstrip(lstrip(s));
    }

    /** @return {@code s.lstrip()} */
    public static String lstrip(String s) {
        int i = 0;
        while (i < s.length() && isSpace(s.codePointAt(i))) {
            i += Character.charCount(s.codePointAt(i));
        }
        return s.substring(i);
    }

    /** @return {@code s.rstrip()} */
    public static String rstrip(String s) {
        int end = s.length();
        while (end > 0 && isSpace(s.codePointBefore(end))) {
            end -= Character.charCount(s.codePointBefore(end));
        }
        return s.substring(0, end);
    }

    /** @return {@code s.strip(chars)} ({@code None} chars strip whitespace) */
    public static String strip(String s, String chars) {
        return chars == null ? strip(s) : rstrip(lstrip(s, chars), chars);
    }

    /** @return {@code s.lstrip(chars)} */
    public static String lstrip(String s, String chars) {
        if (chars == null) {
            return lstrip(s);
        }
        int i = 0;
        while (i < s.length() && chars.indexOf(s.codePointAt(i)) >= 0) {
            i += Character.charCount(s.codePointAt(i));
        }
        return s.substring(i);
    }

    /** @return {@code s.rstrip(chars)} */
    public static String rstrip(String s, String chars) {
        if (chars == null) {
            return rstrip(s);
        }
        int end = s.length();
        while (end > 0 && chars.indexOf(s.codePointBefore(end)) >= 0) {
            end -= Character.charCount(s.codePointBefore(end));
        }
        return s.substring(0, end);
    }

    /** @return {@code s.split()}: whitespace runs, no empty items */
    public static List<String> split(String s) {
        return split(s, null, -1L);
    }

    /** @return {@code s.split(sep)} ({@code None} sep splits on whitespace runs) */
    public static List<String> split(String s, String sep) {
        return split(s, sep, -1L);
    }

    /** @return {@code s.split(sep, maxsplit)} */
    public static List<String> split(String s, String sep, long maxsplit) {
        List<String> out = new ArrayList<>();
        if (sep == null) {
            int i = 0;
            long splits = 0;
            while (true) {
                while (i < s.length() && isSpace(s.codePointAt(i))) {
                    i += Character.charCount(s.codePointAt(i));
                }
                if (i >= s.length()) {
                    break;
                }
                if (maxsplit >= 0 && splits >= maxsplit) {
                    out.add(rstrip(s.substring(i)));
                    break;
                }
                int start = i;
                while (i < s.length() && !isSpace(s.codePointAt(i))) {
                    i += Character.charCount(s.codePointAt(i));
                }
                out.add(s.substring(start, i));
                splits++;
            }
            return out;
        }
        if (sep.isEmpty()) {
            throw PyError.of("ValueError", "empty separator");
        }
        int from = 0;
        int at;
        long splits = 0;
        while ((maxsplit < 0 || splits < maxsplit) && (at = s.indexOf(sep, from)) >= 0) {
            out.add(s.substring(from, at));
            from = at + sep.length();
            splits++;
        }
        out.add(s.substring(from));
        return out;
    }

    /** @return {@code s.rsplit(sep, maxsplit)} */
    public static List<String> rsplit(String s, String sep, long maxsplit) {
        if (maxsplit < 0) {
            return split(s, sep, -1L);
        }
        List<String> out = new ArrayList<>();
        if (sep == null) {
            int end = s.length();
            long splits = 0;
            while (true) {
                while (end > 0 && isSpace(s.codePointBefore(end))) {
                    end -= Character.charCount(s.codePointBefore(end));
                }
                if (end <= 0) {
                    break;
                }
                if (splits >= maxsplit) {
                    out.add(0, lstrip(s.substring(0, end)));
                    break;
                }
                int stop = end;
                while (end > 0 && !isSpace(s.codePointBefore(end))) {
                    end -= Character.charCount(s.codePointBefore(end));
                }
                out.add(0, s.substring(end, stop));
                splits++;
            }
            return out;
        }
        if (sep.isEmpty()) {
            throw PyError.of("ValueError", "empty separator");
        }
        int to = s.length();
        long splits = 0;
        while (splits < maxsplit && to - sep.length() >= 0) {
            int at = s.lastIndexOf(sep, to - sep.length());
            if (at < 0) {
                break;
            }
            out.add(0, s.substring(at + sep.length(), to));
            to = at;
            splits++;
        }
        out.add(0, s.substring(0, to));
        return out;
    }

    private static boolean lineBreak(int c) {
        return c == '\n' || c == '\r' || c == 0x0b || c == 0x0c || c == 0x1c || c == 0x1d || c == 0x1e || c == 0x85
                || c == 0x2028 || c == 0x2029;
    }

    /** @return {@code s.splitlines(keepends)} */
    public static List<String> splitlines(String s, boolean keepends) {
        List<String> out = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            int start = i;
            while (i < n && !lineBreak(s.charAt(i))) {
                i++;
            }
            int eol = i;
            if (i < n) {
                i += s.charAt(i) == '\r' && i + 1 < n && s.charAt(i + 1) == '\n' ? 2 : 1;
            }
            out.add(s.substring(start, keepends ? i : eol));
        }
        return out;
    }

    /** @return {@code s.splitlines()} */
    public static List<String> splitlines(String s) {
        return splitlines(s, false);
    }

    /** @return {@code sep.join(items)} */
    public static String join(String sep, Iterable<?> items) {
        StringBuilder b = new StringBuilder();
        String glue = "";
        for (Object item : items) {
            if (!(item instanceof String str)) {
                throw PyError.of("TypeError", "sequence item: expected str instance, " + Py.typeName(item) + " found");
            }
            b.append(glue).append(str);
            glue = sep;
        }
        return b.toString();
    }

    /**
     * Code point index of one long string: whether it is all-BMP (then char offsets are code point offsets), its
     * code point length, and the char offset of every 64th code point. Python's str is O(1) for len and indexing;
     * the last few long strings are cached by identity so loops over a large text stay linear.
     */
    private record CpIndex(String s, boolean bmp, int cpLen, int[] every64) {
        int offset(int cp) {
            if (bmp) {
                return cp;
            }
            int base = every64[cp >> 6];
            return cp % 64 == 0 ? base : s.offsetByCodePoints(base, cp % 64);
        }
    }

    private static final int CACHE = 8;
    private static final CpIndex[] RECENT = new CpIndex[CACHE];
    private static int next;

    private static CpIndex index(String s) {
        synchronized (RECENT) {
            for (CpIndex x : RECENT) {
                if (x != null && x.s == s) {
                    return x;
                }
            }
        }
        boolean bmp = true;
        for (int j = 0; j < s.length() && bmp; j++) {
            bmp = !Character.isSurrogate(s.charAt(j));
        }
        CpIndex idx;
        if (bmp) {
            idx = new CpIndex(s, true, s.length(), null);
        } else {
            int n = s.codePointCount(0, s.length());
            int[] marks = new int[n / 64 + 1];
            int unit = 0;
            for (int cp = 0; cp < n; cp++) {
                if (cp % 64 == 0) {
                    marks[cp / 64] = unit;
                }
                unit += Character.charCount(s.codePointAt(unit));
            }
            if (n % 64 == 0) {
                marks[n / 64] = s.length();
            }
            idx = new CpIndex(s, false, n, marks);
        }
        if (s.length() >= 256) {
            synchronized (RECENT) {
                RECENT[next] = idx;
                next = (next + 1) % CACHE;
            }
        }
        return idx;
    }

    /** @return {@code len(s)} in code points */
    public static long len(String s) {
        return s.length() < 256 ? s.codePointCount(0, s.length()) : index(s).cpLen();
    }

    private static boolean bmp(String s) {
        return index(s).bmp();
    }

    /** @return {@code s[i]} with Python index semantics (code points, negative from the end) */
    public static String getitem(String s, long i) {
        CpIndex idx = index(s);
        int k = PyColl.index(idx.cpLen(), i, "string index out of range");
        if (idx.bmp()) {
            return s.substring(k, k + 1);
        }
        int at = idx.offset(k);
        return new String(Character.toChars(s.codePointAt(at)));
    }

    /** @return {@code s[start:stop]} ({@link Long#MIN_VALUE}/{@link Long#MAX_VALUE} = omitted bound) */
    public static String slice(String s, long start, long stop) {
        CpIndex idx = index(s);
        int n = idx.cpLen();
        int a = PyColl.sliceIndex(start, n, 0);
        int b = PyColl.sliceIndex(stop, n, n);
        if (b <= a) {
            return "";
        }
        return s.substring(idx.offset(a), idx.offset(b));
    }

    /** @return {@code s[start:stop:step]} */
    public static String slice(String s, long start, long stop, long step) {
        if (step == 1) {
            return slice(s, start, stop);
        }
        int[] cps = s.codePoints().toArray();
        StringBuilder b = new StringBuilder();
        for (int i : PyColl.sliceIndices(cps.length, start, stop, step)) {
            b.appendCodePoint(cps[i]);
        }
        return b.toString();
    }

    /** @return {@code s * n} */
    public static String repeat(String s, long n) {
        return n <= 0 ? "" : s.repeat(Math.toIntExact(n));
    }

    /** @return {@code s.find(sub)} in code points */
    public static long find(String s, String sub) {
        int at = s.indexOf(sub);
        return at < 0 ? -1 : s.codePointCount(0, at);
    }

    /** @return {@code s.find(sub, start)} in code points */
    public static long find(String s, String sub, long start) {
        return find(s, sub, start, Long.MAX_VALUE);
    }

    /** @return {@code s.find(sub, start, end)} in code points */
    public static long find(String s, String sub, long start, long end) {
        int n = s.codePointCount(0, s.length());
        int a = PyColl.sliceIndex(start, n, 0);
        int b = PyColl.sliceIndex(end, n, n);
        if (b - a < len(sub)) {
            return -1;
        }
        int ua = s.offsetByCodePoints(0, a);
        int ub = s.offsetByCodePoints(0, b);
        int at = s.substring(0, ub).indexOf(sub, ua);
        return at < 0 ? -1 : s.codePointCount(0, at);
    }

    /** @return {@code s.rfind(sub)} in code points */
    public static long rfind(String s, String sub) {
        int at = s.lastIndexOf(sub);
        return at < 0 ? -1 : s.codePointCount(0, at);
    }

    /** @return {@code s.index(sub)} (ValueError when absent) */
    public static long index(String s, String sub) {
        long at = find(s, sub);
        if (at < 0) {
            throw PyError.of("ValueError", "substring not found");
        }
        return at;
    }

    /** @return {@code s.rindex(sub)} (ValueError when absent) */
    public static long rindex(String s, String sub) {
        long at = rfind(s, sub);
        if (at < 0) {
            throw PyError.of("ValueError", "substring not found");
        }
        return at;
    }

    /** @return {@code s.count(sub)} (non-overlapping) */
    public static long count(String s, String sub) {
        if (sub.isEmpty()) {
            return len(s) + 1;
        }
        long n = 0;
        int from = 0;
        int at;
        while ((at = s.indexOf(sub, from)) >= 0) {
            n++;
            from = at + sub.length();
        }
        return n;
    }

    /** @return {@code s.startswith(prefix)} */
    public static boolean startswith(String s, String prefix) {
        return s.startsWith(prefix);
    }

    /** @return {@code s.startswith(prefixes)} for a tuple of prefixes */
    public static boolean startswith(String s, List<String> prefixes) {
        return prefixes.stream().anyMatch(s::startsWith);
    }

    /** @return {@code s.endswith(suffix)} */
    public static boolean endswith(String s, String suffix) {
        return s.endsWith(suffix);
    }

    /** @return {@code s.endswith(suffixes)} for a tuple of suffixes */
    public static boolean endswith(String s, List<String> suffixes) {
        return suffixes.stream().anyMatch(s::endsWith);
    }

    /** @return {@code s.replace(old, new)} */
    public static String replace(String s, String old, String repl) {
        return replace(s, old, repl, -1L);
    }

    /** @return {@code s.replace(old, new, count)} */
    public static String replace(String s, String old, String repl, long count) {
        if (old.isEmpty()) {
            StringBuilder b = new StringBuilder();
            long done = 0;
            int[] cps = s.codePoints().toArray();
            for (int i = 0; i <= cps.length; i++) {
                if (count < 0 || done < count) {
                    b.append(repl);
                    done++;
                }
                if (i < cps.length) {
                    b.appendCodePoint(cps[i]);
                }
            }
            return b.toString();
        }
        if (count < 0) {
            return s.replace(old, repl);
        }
        StringBuilder b = new StringBuilder();
        int from = 0;
        int at;
        long done = 0;
        while (done < count && (at = s.indexOf(old, from)) >= 0) {
            b.append(s, from, at).append(repl);
            from = at + old.length();
            done++;
        }
        return b.append(s.substring(from)).toString();
    }

    /** @return {@code s.partition(sep)} */
    public static PyTuple.T3<String, String, String> partition(String s, String sep) {
        int at = s.indexOf(sep);
        return at < 0 ? new PyTuple.T3<>(s, "", "") : new PyTuple.T3<>(s.substring(0, at), sep,
                s.substring(at + sep.length()));
    }

    /** @return {@code s.rpartition(sep)} */
    public static PyTuple.T3<String, String, String> rpartition(String s, String sep) {
        int at = s.lastIndexOf(sep);
        return at < 0 ? new PyTuple.T3<>("", "", s) : new PyTuple.T3<>(s.substring(0, at), sep,
                s.substring(at + sep.length()));
    }

    /** @return {@code s.zfill(width)} */
    public static String zfill(String s, long width) {
        long pad = width - len(s);
        if (pad <= 0) {
            return s;
        }
        boolean sign = !s.isEmpty() && (s.charAt(0) == '+' || s.charAt(0) == '-');
        return sign ? s.charAt(0) + "0".repeat((int) pad) + s.substring(1) : "0".repeat((int) pad) + s;
    }

    /** @return {@code s.ljust(width, fill)} */
    public static String ljust(String s, long width, String fill) {
        long pad = width - len(s);
        return pad <= 0 ? s : s + fill.repeat((int) pad);
    }

    /** @return {@code s.rjust(width, fill)} */
    public static String rjust(String s, long width, String fill) {
        long pad = width - len(s);
        return pad <= 0 ? s : fill.repeat((int) pad) + s;
    }

    /** @return {@code s.center(width, fill)} (CPython: the odd extra goes left when width is odd) */
    public static String center(String s, long width, String fill) {
        long pad = width - len(s);
        if (pad <= 0) {
            return s;
        }
        long left = pad / 2 + (pad & width & 1);
        return fill.repeat((int) left) + s + fill.repeat((int) (pad - left));
    }

    /** @return {@code s.capitalize()} */
    public static String capitalize(String s) {
        if (s.isEmpty()) {
            return s;
        }
        int first = s.codePointAt(0);
        return upper(new String(Character.toChars(first))) + lower(s.substring(Character.charCount(first)));
    }

    /** @return {@code s.encode("utf-8")} (strict: lone surrogates raise UnicodeEncodeError) */
    public static byte[] encode(String s, String encoding) {
        String e = encoding.toLowerCase(Locale.ROOT).replace('_', '-');
        if (!"utf-8".equals(e) && !"utf8".equals(e)) {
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
        } catch (CharacterCodingException ex) {
            throw PyError.of("UnicodeEncodeError", "'utf-8' codec can't encode: surrogates not allowed");
        }
    }

    /** @return {@code s.encode(encoding, errors)} for UTF-8 with strict/surrogatepass/surrogateescape/replace/ignore */
    public static byte[] encode(String s, String encoding, String errors) {
        if ("strict".equals(errors)) {
            return encode(s, encoding);
        }
        String e = encoding.toLowerCase(Locale.ROOT).replace('_', '-');
        if (!"utf-8".equals(e) && !"utf8".equals(e)) {
            return Py.residue("str.encode(" + encoding + ")");
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= 0xd800 && cp <= 0xdfff) {
                switch (errors) {
                    case "surrogatepass" -> {
                        out.write(0xe0 | cp >> 12);
                        out.write(0x80 | cp >> 6 & 0x3f);
                        out.write(0x80 | cp & 0x3f);
                    }
                    case "surrogateescape" -> {
                        if (cp < 0xdc80 || cp > 0xdcff) {
                            throw PyError.of("UnicodeEncodeError", "'utf-8' codec can't encode: surrogates not allowed");
                        }
                        out.write(cp - 0xdc00);
                    }
                    case "replace" -> out.write('?');
                    case "ignore" -> { }
                    case "backslashreplace" -> out.writeBytes(String.format("\\u%04x", cp).getBytes(StandardCharsets.US_ASCII));
                    default -> {
                        return Py.residue("str.encode errors=" + errors);
                    }
                }
                continue;
            }
            out.writeBytes(new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    /** @return {@code s.encode()} */
    public static byte[] encode(String s) {
        return encode(s, "utf-8");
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

    /** @return {@code repr(s)}: single quotes unless the text has ' and no "; CPython's printable table */
    public static String repr(String s) {
        char q = s.indexOf('\'') >= 0 && s.indexOf('"') < 0 ? '"' : '\'';
        StringBuilder b = new StringBuilder().append(q);
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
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
            } else if (cp < 0x7f || PyUnicode.isPrintable(cp)) {
                b.appendCodePoint(cp);
            } else if (cp <= 0xff) {
                b.append(String.format("\\x%02x", cp));
            } else if (cp <= 0xffff) {
                b.append(String.format("\\u%04x", cp));
            } else {
                b.append(String.format("\\U%08x", cp));
            }
        }
        return b.append(q).toString();
    }

    /** @return {@code chr(i)} */
    public static String chr(long i) {
        if (i < 0 || i > 0x10ffff) {
            throw PyError.of("ValueError", "chr() arg not in range(0x110000)");
        }
        return new String(Character.toChars((int) i));
    }

    /** @return {@code ord(c)} */
    public static long ord(String c) {
        if (c.codePointCount(0, c.length()) != 1) {
            throw PyError.of("TypeError", "ord() expected a character, but string of length " + len(c) + " found");
        }
        return c.codePointAt(0);
    }
}

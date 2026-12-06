// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Python {@code re} for str patterns on top of {@link java.util.regex}. Pattern text stays Python
 * (strings are data); {@link #translate} rewrites it when the pattern is compiled: {@code \w \W \d \D \s \S
 * \b \B} become explicit code point classes built from CPython's own tables ({@link PyUnicode}: CPython
 * 3.15.2, unicodedata 17.0.0), {@code [} and {@code &&} are literal inside classes, a {@code {} that is not
 * a quantifier is literal, {@code {,n}} gets its 0, named groups become numbered groups (Java names
 * cannot hold {@code _}), {@code \Z}, {@code \v}, {@code \U}. {@link Pattern#UNIX_LINES} gives Python's
 * {@code .} and {@code $}. Compiled patterns are cached like CPython's {@code re} cache.
 */
public final class PyRe {
    /** {@code re.IGNORECASE}. */
    public static final long IGNORECASE = 2;
    /** {@code re.MULTILINE}. */
    public static final long MULTILINE = 8;
    /** {@code re.DOTALL}. */
    public static final long DOTALL = 16;
    /** {@code re.UNICODE} (the default for str patterns). */
    public static final long UNICODE = 32;
    /** {@code re.VERBOSE}. */
    public static final long VERBOSE = 64;
    /** {@code re.ASCII}. */
    public static final long ASCII = 256;

    private static final Map<String, Compiled> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> CLASSES = new ConcurrentHashMap<>();

    /**
     * A compiled Python pattern: the Java pattern plus Python's group-name table.
     *
     * @param pattern Java pattern
     * @param names Python group name to group number
     * @param groups number of capturing groups
     * @param source Python pattern text
     */
    public record Compiled(Pattern pattern, Map<String, Integer> names, int groups, String source) { }

    private PyRe() { }

    /** @return {@code re.compile(pattern)} */
    public static Compiled compile(String pattern) {
        return compile(pattern, 0);
    }

    /** @return {@code re.compile(pattern, flags)} */
    public static Compiled compile(String pattern, long flags) {
        return CACHE.computeIfAbsent(flags + "\u0000" + pattern, k -> build(pattern, flags));
    }

    private static Compiled build(String pattern, long flags) {
        int j = Pattern.UNIX_LINES;
        j |= (flags & IGNORECASE) != 0 ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        j |= (flags & MULTILINE) != 0 ? Pattern.MULTILINE : 0;
        j |= (flags & DOTALL) != 0 ? Pattern.DOTALL : 0;
        j |= (flags & VERBOSE) != 0 ? Pattern.COMMENTS : 0;
        Map<String, Integer> names = new HashMap<>();
        String java = translate(pattern, (flags & ASCII) != 0, names);
        Pattern p = Pattern.compile(java, j);
        return new Compiled(p, Map.copyOf(names), p.matcher("").groupCount(), pattern);
    }

    // ---- character classes from CPython's tables ---------------------------------------------------

    /**
     * The class body (one nested class item) for CPython table {@code name}, or its complement. A set T is
     * written as Java's own Unicode property class B (fast, Unicode 15.0) corrected by the exact differences with
     * CPython's table (unicodedata 17.0.0): {@code [[B add]&&[^rem]]} with add = T - B, rem = B - T; the complement
     * is {@code [[^B] rem&&[^add]]}. Exactness over all code points is checked by harness ClassCheck.
     */
    private static String cls(String name, boolean negate) {
        return CLASSES.computeIfAbsent(name + negate, k -> {
            BitSet t = PyUnicode.set(name);
            BitSet b = new BitSet(PyUnicode.MAX);
            String base;
            if ("decimal".equals(name)) {
                base = "\\p{Nd}";
                for (int cp = 0; cp < PyUnicode.MAX; cp++) {
                    b.set(cp, Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER);
                }
            } else if ("word".equals(name)) {
                base = "\\p{L}\\p{N}_";
                for (int cp = 0; cp < PyUnicode.MAX; cp++) {
                    int ty = Character.getType(cp);
                    b.set(cp, cp == '_' || ty == Character.UPPERCASE_LETTER || ty == Character.LOWERCASE_LETTER
                            || ty == Character.TITLECASE_LETTER || ty == Character.MODIFIER_LETTER
                            || ty == Character.OTHER_LETTER || ty == Character.DECIMAL_DIGIT_NUMBER
                            || ty == Character.LETTER_NUMBER || ty == Character.OTHER_NUMBER);
                }
            } else {
                return "[" + (negate ? "^" : "") + ranges(t) + "]";
            }
            BitSet add = (BitSet) t.clone();
            add.andNot(b);
            BitSet rem = (BitSet) b.clone();
            rem.andNot(t);
            String plus = negate ? ranges(rem) : ranges(add);
            String minus = negate ? ranges(add) : ranges(b.isEmpty() ? rem : rem);
            String head = negate ? "[^" + base + "]" : base;
            String union = "[" + head + (plus.isEmpty() ? "" : "[" + plus + "]") + "]";
            return minus.isEmpty() ? union : "[" + union + "&&[^" + minus + "]]";
        });
    }

    private static String ranges(BitSet set) {
        List<String> ranges = new ArrayList<>();
        int cp = set.nextSetBit(0);
        while (cp >= 0 && cp < PyUnicode.MAX) {
            int end = set.nextClearBit(cp);
            StringBuilder b = new StringBuilder();
            b.append("\\x{").append(Integer.toHexString(cp)).append('}');
            if (end - 1 > cp) {
                b.append("-\\x{").append(Integer.toHexString(end - 1)).append('}');
            }
            ranges.add(b.toString());
            cp = end >= PyUnicode.MAX ? -1 : set.nextSetBit(end);
        }
        return balanced(ranges, 0, ranges.size());
    }

    /**
     * A class body as a balanced tree of nested classes: java.util.regex unions class items as a left-deep chain
     * of predicates (one call per item for every character tested), while nested classes become separate
     * subtrees, so hundreds of CPython ranges cost about 2 log2(n) calls per character instead of n.
     */
    private static String balanced(List<String> ranges, int lo, int hi) {
        if (hi - lo <= 4) {
            return String.join("", ranges.subList(lo, hi));
        }
        int mid = (lo + hi) >>> 1;
        return "[" + balanced(ranges, lo, mid) + "][" + balanced(ranges, mid, hi) + "]";
    }

    /** @return the Java regex for Python regex {@code py} ({@code names}: Python group name -> number) */
    public static String translate(String py, boolean ascii, Map<String, Integer> names) {
        StringBuilder out = new StringBuilder();
        boolean inClass = false;
        int classBody = -1;
        int group = 0;
        int i = 0;
        while (i < py.length()) {
            char c = py.charAt(i);
            if (c == '\\') {
                if (i + 1 >= py.length()) {
                    throw PyError.of("re.error", "bad escape (end of pattern)");
                }
                i = escape(py, i + 1, inClass, ascii, out);
                continue;
            }
            if (inClass) {
                if (c == ']' && i > classBody) {
                    inClass = false;
                    out.append(']');
                } else if (c == '[' || c == '&') {
                    out.append('\\').append(c);
                } else {
                    out.append(c);
                }
                i++;
                continue;
            }
            if (c == '[') {
                out.append('[');
                i++;
                if (i < py.length() && py.charAt(i) == '^') {
                    out.append('^');
                    i++;
                }
                if (i < py.length() && py.charAt(i) == ']') {
                    out.append("\\]");
                    i++;
                }
                inClass = true;
                classBody = i;
                continue;
            }
            if (c == '(' && py.startsWith("(?P<", i)) {
                int close = py.indexOf('>', i);
                names.put(py.substring(i + 4, close), ++group);
                out.append('(');
                i = close + 1;
                continue;
            }
            if (c == '(' && py.startsWith("(?P=", i)) {
                int close = py.indexOf(')', i);
                Integer n = names.get(py.substring(i + 4, close));
                if (n == null) {
                    throw PyError.of("re.error", "unknown group name");
                }
                out.append("(?:\\").append(n).append(')');
                i = close + 1;
                continue;
            }
            if (c == '(' && py.startsWith("(?#", i)) {
                i = py.indexOf(')', i) + 1;
                continue;
            }
            if (c == '(' && (i + 1 >= py.length() || py.charAt(i + 1) != '?')) {
                group++;
            }
            if (c == '{') {
                i = brace(py, i, out);
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static int brace(String py, int i, StringBuilder out) {
        int close = py.indexOf('}', i);
        String body = close < 0 ? null : py.substring(i + 1, close);
        if (body != null && body.matches("\\d+|\\d+,\\d*|,\\d+")) {
            out.append('{').append(body.startsWith(",") ? "0" + body : body).append('}');
            return close + 1;
        }
        out.append("\\{");
        return i + 1;
    }

    private static String wordClass(boolean ascii, boolean negate) {
        if (ascii) {
            return negate ? "\\x00-\\x2f\\x3a-\\x40\\x5b-\\x5e\\x60\\x7b-\\x{10ffff}" : "a-zA-Z0-9_";
        }
        return cls("word", negate);
    }

    private static String digitClass(boolean ascii, boolean negate) {
        if (ascii) {
            return negate ? "\\x00-\\x2f\\x3a-\\x{10ffff}" : "0-9";
        }
        return cls("decimal", negate);
    }

    private static String spaceClass(boolean ascii, boolean negate) {
        if (ascii) {
            return negate ? "\\x00-\\x08\\x0e-\\x1f\\x21-\\x{10ffff}" : " \\t\\n\\r\\f\\x0B";
        }
        return cls("space", negate);
    }

    private static int escape(String py, int i, boolean inClass, boolean ascii, StringBuilder out) {
        char d = py.charAt(i);
        String w = "[" + wordClass(ascii, false) + "]";
        switch (d) {
            case 'w', 'W' -> {
                String body = wordClass(ascii, d == 'W');
                out.append(inClass ? body : "[" + body + "]");
            }
            case 'd', 'D' -> {
                String body = digitClass(ascii, d == 'D');
                out.append(inClass ? body : "[" + body + "]");
            }
            case 's', 'S' -> {
                String body = spaceClass(ascii, d == 'S');
                out.append(inClass ? body : "[" + body + "]");
            }
            case 'b' -> out.append(inClass ? "\\x08" : "(?:(?<=" + w + ")(?!" + w + ")|(?<!" + w + ")(?=" + w + "))");
            case 'B' -> out.append("(?:(?<=" + w + ")(?=" + w + ")|(?<!" + w + ")(?!" + w + "))");
            case 'Z' -> out.append("\\z");
            case 'v' -> out.append("\\x0B");
            case 'a' -> out.append("\\x07");
            case 'U' -> {
                out.append("\\x{").append(py, i + 1, i + 9).append('}');
                return i + 9;
            }
            case 'N' -> throw new UnsupportedOperationException("py2java residue: re \\N{...} escape");
            default -> out.append('\\').append(d);
        }
        return i + 1;
    }

    // ---- matching ----------------------------------------------------------------------------------

    /** A successful match ({@code re.Match}). */
    public static final class Match implements PyObject {
        private final java.util.regex.MatchResult m;
        private final Compiled p;
        private final String subject;

        Match(Matcher m, Compiled p, String subject) {
            this.m = m.toMatchResult();
            this.p = p;
            this.subject = subject;
        }

        private long cp(int unit) {
            return subject.codePointCount(0, unit);
        }

        /** @return {@code m.group()} */
        public String group() {
            return m.group();
        }

        /** @return {@code m.group(i)} ({@code None} when the group did not take part) */
        public String group(long i) {
            if (i < 0 || i > m.groupCount()) {
                throw PyError.of("IndexError", "no such group");
            }
            return m.group((int) i);
        }

        /** @return {@code m.group(name)} */
        public String group(String name) {
            Integer n = p.names().get(name);
            if (n == null) {
                throw PyError.of("IndexError", "no such group");
            }
            return m.group(n);
        }

        /** @return {@code m.groups()} (unmatched groups as {@code None}) */
        public PyTuple.Tup<String> groups() {
            List<String> out = new ArrayList<>();
            for (int g = 1; g <= m.groupCount(); g++) {
                out.add(m.group(g));
            }
            return new PyTuple.Tup<>(out);
        }

        /** @return {@code m.start(g)} in code points */
        public long start(long g) {
            int s = m.start((int) g);
            return s < 0 ? -1 : cp(s);
        }

        /** @return {@code m.end(g)} in code points */
        public long end(long g) {
            int e = m.end((int) g);
            return e < 0 ? -1 : cp(e);
        }

        /** @return {@code m.start()} */
        public long start() {
            return start(0);
        }

        /** @return {@code m.end()} */
        public long end() {
            return end(0);
        }

        /** @return {@code m.span()} */
        public PyTuple.T2<Long, Long> span() {
            return new PyTuple.T2<>(start(), end());
        }

        @Override public String pyRepr() {
            return "<re.Match object; span=(" + start() + ", " + end() + "), match=" + PyStr.repr(group()) + ">";
        }

        @Override public String pyTypeName() {
            return "Match";
        }
    }

    /** @return {@code p.search(s)} or {@code None} */
    public static Match search(Compiled p, String s) {
        Matcher m = p.pattern().matcher(s);
        return m.find() ? new Match(m, p, s) : null;
    }

    /** @return {@code p.match(s)} or {@code None} */
    public static Match match(Compiled p, String s) {
        Matcher m = p.pattern().matcher(s);
        return m.lookingAt() ? new Match(m, p, s) : null;
    }

    /** @return {@code p.fullmatch(s)} or {@code None} */
    public static Match fullmatch(Compiled p, String s) {
        Matcher m = p.pattern().matcher(s);
        return m.matches() ? new Match(m, p, s) : null;
    }

    /** @return {@code p.finditer(s)} (materialized) */
    public static List<Match> finditer(Compiled p, String s) {
        List<Match> out = new ArrayList<>();
        Matcher m = p.pattern().matcher(s);
        while (m.find()) {
            out.add(new Match(m, p, s));
        }
        return out;
    }

    /** @return {@code re.search(p, s) is not None} */
    public static boolean searchTest(Compiled p, String s) {
        return p.pattern().matcher(s).find();
    }

    /** @return {@code re.match(p, s) is not None} */
    public static boolean matchTest(Compiled p, String s) {
        return p.pattern().matcher(s).lookingAt();
    }

    /** @return {@code re.fullmatch(p, s) is not None} */
    public static boolean fullmatchTest(Compiled p, String s) {
        return p.pattern().matcher(s).matches();
    }

    /** @return {@code p.findall(s)} for patterns with at most one group (strings) */
    public static List<String> findall(Compiled p, String s) {
        Matcher m = p.pattern().matcher(s);
        int groups = m.groupCount();
        if (groups > 1) {
            return Py.residue("re.findall with " + groups + " groups typed as str");
        }
        List<String> out = new ArrayList<>();
        while (m.find()) {
            String g = groups == 0 ? m.group() : m.group(1);
            out.add(g == null ? "" : g);
        }
        return out;
    }

    /** @return {@code p.findall(s)} for patterns with two or more groups (tuples; unmatched groups "") */
    public static List<PyTuple> findallTuples(Compiled p, String s) {
        Matcher m = p.pattern().matcher(s);
        int groups = m.groupCount();
        List<PyTuple> out = new ArrayList<>();
        while (m.find()) {
            Object[] g = new Object[groups];
            for (int k = 0; k < groups; k++) {
                g[k] = m.group(k + 1) == null ? "" : m.group(k + 1);
            }
            out.add(tupleOf(g));
        }
        return out;
    }

    static PyTuple tupleOf(Object[] g) {
        return switch (g.length) {
            case 2 -> new PyTuple.T2<>(g[0], g[1]);
            case 3 -> new PyTuple.T3<>(g[0], g[1], g[2]);
            case 4 -> new PyTuple.T4<>(g[0], g[1], g[2], g[3]);
            case 5 -> new PyTuple.T5<>(g[0], g[1], g[2], g[3], g[4]);
            case 6 -> new PyTuple.T6<>(g[0], g[1], g[2], g[3], g[4], g[5]);
            case 7 -> new PyTuple.T7<>(g[0], g[1], g[2], g[3], g[4], g[5], g[6]);
            case 8 -> new PyTuple.T8<>(g[0], g[1], g[2], g[3], g[4], g[5], g[6], g[7]);
            default -> PyTuple.of(g);
        };
    }

    /** @return {@code re.split(p, s, maxsplit)}: captured groups included, unmatched groups as {@code None} */
    public static List<String> split(Compiled p, String s, long maxsplit) {
        List<String> out = new ArrayList<>();
        Matcher m = p.pattern().matcher(s);
        int from = 0;
        long n = 0;
        while ((maxsplit <= 0 || n < maxsplit) && m.find()) {
            out.add(s.substring(from, m.start()));
            for (int g = 1; g <= m.groupCount(); g++) {
                out.add(m.group(g));
            }
            from = m.end();
            n++;
        }
        out.add(s.substring(from));
        return out;
    }

    /** @return {@code re.split(p, s)} */
    public static List<String> split(Compiled p, String s) {
        return split(p, s, 0);
    }

    /** @return {@code re.sub(p, repl, s, count)} with Python's template syntax ({@code \1 \g<n> \g<name> \n}) */
    public static String sub(Compiled p, String repl, String s, long count) {
        if (repl.indexOf('\\') < 0) {
            return subWith(p, m -> repl, s, count);
        }
        List<Object> parts = parseTemplate(repl, p);
        return subWith(p, m -> {
            StringBuilder b = new StringBuilder();
            for (Object part : parts) {
                if (part instanceof String lit) {
                    b.append(lit);
                } else {
                    String g = m.group((long) (Integer) part);
                    b.append(g == null ? "" : g);
                }
            }
            return b.toString();
        }, s, count);
    }

    /** @return {@code re.sub(p, repl, s)} */
    public static String sub(Compiled p, String repl, String s) {
        return sub(p, repl, s, 0);
    }

    /** @return {@code re.sub(p, fn, s, count)} with a callable replacement */
    public static String subWith(Compiled p, Function<Match, String> fn, String s, long count) {
        Matcher m = p.pattern().matcher(s);
        StringBuilder b = new StringBuilder();
        int from = 0;
        long n = 0;
        while ((count <= 0 || n < count) && m.find()) {
            b.append(s, from, m.start());
            b.append(fn.apply(new Match(m, p, s)));
            from = m.end();
            n++;
        }
        return b.append(s.substring(from)).toString();
    }

    /** @return {@code re.sub(p, fn, s)} */
    public static String subWith(Compiled p, Function<Match, String> fn, String s) {
        return subWith(p, fn, s, 0);
    }

    private static List<Object> parseTemplate(String t, Compiled p) {
        List<Object> parts = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c != '\\' || i + 1 >= t.length()) {
                lit.append(c);
                continue;
            }
            char d = t.charAt(++i);
            int group = -1;
            if (d == 'g' && i + 1 < t.length() && t.charAt(i + 1) == '<') {
                int close = t.indexOf('>', i);
                String name = t.substring(i + 2, close);
                group = name.matches("\\d+") ? Integer.parseInt(name) : p.names().getOrDefault(name, -2);
                if (group == -2) {
                    throw PyError.of("IndexError", "unknown group name '" + name + "'");
                }
                i = close;
            } else if (d >= '1' && d <= '9') {
                group = d - '0';
                if (i + 1 < t.length() && Character.isDigit(t.charAt(i + 1))) {
                    group = group * 10 + t.charAt(++i) - '0';
                }
            } else {
                switch (d) {
                    case 'n' -> lit.append('\n');
                    case 't' -> lit.append('\t');
                    case 'r' -> lit.append('\r');
                    case '\\' -> lit.append('\\');
                    case 'f' -> lit.append('\f');
                    case 'v' -> lit.append('\u000b');
                    case 'a' -> lit.append('\u0007');
                    case 'b' -> lit.append('\b');
                    case '0' -> lit.append('\0');
                    default -> {
                        if (Character.isLetter(d)) {
                            throw PyError.of("re.error", "bad escape \\" + d);
                        }
                        lit.append('\\').append(d);
                    }
                }
            }
            if (group >= 0) {
                if (group > p.groups()) {
                    throw PyError.of("re.error", "invalid group reference " + group);
                }
                parts.add(lit.toString());
                lit.setLength(0);
                parts.add(group);
            }
        }
        parts.add(lit.toString());
        return parts;
    }

    /** @return {@code re.escape(s)} */
    public static String escape(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(cp -> {
            if (cp < 128 && "()[]{}?*+-|^$\\.&~# \t\n\r\u000b\f".indexOf(cp) >= 0) {
                b.append('\\');
            }
            b.appendCodePoint(cp);
        });
        return b.toString();
    }
}

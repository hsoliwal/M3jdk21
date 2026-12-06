// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Python {@code re} for str patterns on top of {@link java.util.regex}. Pattern text stays Python
 * (strings are data); {@link #translate} rewrites it at compile time: Unicode {@code \w \d \s \b} (Java's
 * are ASCII), {@code [} and {@code &&} literal inside classes, literal {@code {} that is not a quantifier,
 * {@code {,n}}, {@code (?P<n>)}, {@code (?P=n)}, {@code \Z}, {@code \v}, {@code \U}. {@link Pattern#UNIX_LINES}
 * gives Python's {@code .} and {@code $}. Compiled patterns are cached like CPython's {@code re} cache.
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

    private static final String WS =
            "\\t\\n\\x0B\\f\\r\\x1C-\\x20\\x85\\xA0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000";
    private static final String WORD = "\\p{L}\\p{N}_";
    private static final String ASCII_WS = " \\t\\n\\r\\f\\x0B";
    private static final String ASCII_WORD = "a-zA-Z0-9_";
    private static final Map<String, Pattern> CACHE = new ConcurrentHashMap<>();

    private PyRe() { }

    /** @return {@code re.compile(pattern)} */
    public static Pattern compile(String pattern) {
        return compile(pattern, 0);
    }

    /** @return {@code re.compile(pattern, flags)} */
    public static Pattern compile(String pattern, long flags) {
        return CACHE.computeIfAbsent(flags + "\u0000" + pattern, k -> build(pattern, flags));
    }

    private static Pattern build(String pattern, long flags) {
        int j = Pattern.UNIX_LINES;
        j |= (flags & IGNORECASE) != 0 ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        j |= (flags & MULTILINE) != 0 ? Pattern.MULTILINE : 0;
        j |= (flags & DOTALL) != 0 ? Pattern.DOTALL : 0;
        j |= (flags & VERBOSE) != 0 ? Pattern.COMMENTS : 0;
        return Pattern.compile(translate(pattern, (flags & ASCII) != 0), j);
    }

    /** @return the Java regex for Python regex {@code py} */
    public static String translate(String py, boolean ascii) {
        String word = ascii ? ASCII_WORD : WORD;
        String ws = ascii ? ASCII_WS : WS;
        String digit = ascii ? "0-9" : "\\p{Nd}";
        String w = "[" + word + "]";
        StringBuilder out = new StringBuilder();
        boolean inClass = false;
        int classBody = -1;
        int i = 0;
        while (i < py.length()) {
            char c = py.charAt(i);
            if (c == '\\') {
                if (i + 1 >= py.length()) {
                    throw PyError.of("re.error", "bad escape (end of pattern)");
                }
                i = escape(py, i + 1, inClass, word, ws, digit, w, out);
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
                out.append("(?<");
                i += 4;
                continue;
            }
            if (c == '(' && py.startsWith("(?P=", i)) {
                int close = py.indexOf(')', i);
                out.append("\\k<").append(py, i + 4, close).append('>');
                i = close + 1;
                continue;
            }
            if (c == '(' && py.startsWith("(?#", i)) {
                i = py.indexOf(')', i) + 1;
                continue;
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

    private static int escape(String py, int i, boolean inClass, String word, String ws, String digit, String w,
            StringBuilder out) {
        char d = py.charAt(i);
        switch (d) {
            case 'w' -> out.append(inClass ? word : w);
            case 'W' -> out.append("[^").append(word).append(']');
            case 'd' -> out.append(inClass ? digit : "[" + digit + "]");
            case 'D' -> out.append("[^").append(digit).append(']');
            case 's' -> out.append(inClass ? ws : "[" + ws + "]");
            case 'S' -> out.append("[^").append(ws).append(']');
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

    /** @return {@code re.findall(p, s)} for patterns with at most one group */
    public static List<String> findall(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int groups = m.groupCount();
        if (groups > 1) {
            return Py.residue("re.findall with " + groups + " groups (tuples)");
        }
        List<String> out = new ArrayList<>();
        while (m.find()) {
            String g = groups == 0 ? m.group() : m.group(1);
            out.add(g == null ? "" : g);
        }
        return out;
    }

    /** @return {@code re.findall(pattern, s)} */
    public static List<String> findall(String pattern, String s) {
        return findall(compile(pattern), s);
    }

    /** @return {@code re.split(p, s)}: captured groups included, unmatched groups as {@code None} */
    public static List<String> split(Pattern p, String s) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(s);
        int from = 0;
        while (m.find()) {
            out.add(s.substring(from, m.start()));
            for (int g = 1; g <= m.groupCount(); g++) {
                out.add(m.group(g));
            }
            from = m.end();
        }
        out.add(s.substring(from));
        return out;
    }

    /** @return {@code re.split(pattern, s)} */
    public static List<String> split(String pattern, String s) {
        return split(compile(pattern), s);
    }

    /** @return {@code re.search(p, s) is not None} */
    public static boolean searchTest(Pattern p, String s) {
        return p.matcher(s).find();
    }

    /** @return {@code re.match(p, s) is not None} */
    public static boolean matchTest(Pattern p, String s) {
        return p.matcher(s).lookingAt();
    }

    /** @return {@code re.fullmatch(p, s) is not None} */
    public static boolean fullmatchTest(Pattern p, String s) {
        return p.matcher(s).matches();
    }

    /** @return {@code re.sub(p, repl, s)} for a literal replacement without group references */
    public static String sub(Pattern p, String repl, String s) {
        if (repl.indexOf('\\') >= 0) {
            return Py.residue("re.sub replacement template with escapes/group references");
        }
        return p.matcher(s).replaceAll(Matcher.quoteReplacement(repl));
    }
}

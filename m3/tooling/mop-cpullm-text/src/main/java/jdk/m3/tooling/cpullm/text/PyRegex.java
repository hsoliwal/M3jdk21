// SPDX-License-Identifier: Apache-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/PyRegex.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Python {@code re} (str pattern) semantics expressed with {@link java.util.regex}.
 *
 * <p>Java's {@code \s \d \w \b} are ASCII by default; Python's are Unicode. Patterns are therefore
 * written with the explicit classes below. {@link Pattern#UNIX_LINES} makes {@code .} exclude only
 * {@code \n} and {@code $} match only before a final {@code \n}, as in Python.
 */
public final class PyRegex {
    /** Body of Python's {@code \s} class (the {@code str.isspace()} table). */
    public static final String WS =
            "\\t\\n\\x0B\\f\\r\\x1C-\\x20\\x85\\xA0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000";
    /** Python {@code \s}. */
    public static final String S = "[" + WS + "]";
    /** Python {@code \S}. */
    public static final String NS = "[^" + WS + "]";
    /** Body of Python's {@code \w} class: letters, numerics, underscore. */
    public static final String WORD = "\\p{L}\\p{N}_";
    /** Python {@code \w}. */
    public static final String W = "[" + WORD + "]";
    /** Python {@code \d} (Unicode decimal digits). */
    public static final String D = "\\p{Nd}";
    /** Python {@code \b} (Unicode word boundary). */
    public static final String B = "(?:(?<=" + W + ")(?!" + W + ")|(?<!" + W + ")(?=" + W + "))";

    private PyRegex() { }

    /** @return a pattern with Python line semantics */
    public static Pattern compile(String regex) {
        return Pattern.compile(regex, Pattern.UNIX_LINES);
    }

    /** @return a pattern with Python line semantics and {@code re.IGNORECASE} */
    public static Pattern compileIgnoreCase(String regex) {
        return Pattern.compile(regex, Pattern.UNIX_LINES | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /** @return {@code re.match(p, s) is not None} */
    public static boolean match(Pattern p, String s) {
        return p.matcher(s).lookingAt();
    }

    /** @return {@code re.search(p, s) is not None} */
    public static boolean search(Pattern p, String s) {
        return p.matcher(s).find();
    }

    /** @return {@code re.split(p, s)} for patterns that cannot match the empty string */
    public static List<String> split(Pattern p, String s) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(s);
        int from = 0;
        while (m.find()) {
            out.add(s.substring(from, m.start()));
            from = m.end();
        }
        out.add(s.substring(from));
        return out;
    }

    /** @return {@code re.findall(p, s)} for group-less patterns */
    public static List<String> findAll(Pattern p, String s) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}

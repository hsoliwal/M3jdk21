/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Lexical facts of one source file (regex fallback, no javac attribution): comments and string/char
 * literals are blanked first with offsets and newlines kept; then package, single-type imports, declared
 * type names, identifiers and annotation uses (name, import-resolved qualified name, argument text from
 * the original source, line, column) are extracted.
 */
final class JavaFacts {
    /** One annotation use. */
    record Use(String name, String qualified, String args, int line, int column) {
    }

    private static final Pattern NOISE = Pattern.compile(
            "//[^\\n]*+|/\\*.*?\\*/|\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"|'[^'\\\\\\n]*+(?:\\\\.[^'\\\\\\n]*+)*+'",
            Pattern.DOTALL);
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+([\\w.]+)\\.([A-Za-z_$][\\w$]*)\\s*;");
    private static final Pattern TYPE = Pattern.compile("\\b(?:class|interface|enum|record)\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][\\w$]*");
    private static final Pattern ANNOTATION =
            Pattern.compile("@\\s*([A-Za-z_$][\\w$]*(?:\\s*\\.\\s*[A-Za-z_$][\\w$]*)*)(\\s*\\((?:[^()]++|\\([^()]*+\\))*+\\))?");
    private static final Set<String> LANG = Set.of("Override", "Deprecated", "SuppressWarnings", "FunctionalInterface",
            "SafeVarargs");
    private static final Set<String> KEYWORDS = Set.of("abstract", "assert", "boolean", "break", "byte", "case",
            "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
            "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long",
            "native", "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile",
            "while", "true", "false", "null", "var", "record", "yield", "sealed", "permits");
    private static final int MAX_IDENTS = 20_000;

    final String text;
    final String stripped;
    final String codeOnly;
    final int[] lineStarts;
    final String pkg;
    final List<String> types;
    final Set<String> identifiers;
    final List<Use> annotations;

    JavaFacts(String text, boolean java) {
        this.text = text;
        this.stripped = blank(NOISE, text);
        this.lineStarts = lineStarts(text);
        this.pkg = java ? first(PACKAGE, stripped) : "";
        this.types = java ? TYPE.matcher(stripped).results().map(m -> m.group(1)).distinct().toList() : List.of();
        this.identifiers = IDENT.matcher(stripped).results().map(MatchResult::group).filter(s -> !KEYWORDS.contains(s))
                .limit(MAX_IDENTS * 8L).collect(Collectors.toCollection(TreeSet::new));
        Map<String, String> imports = java ? imports(stripped) : Map.of();
        this.annotations = java ? annotations(imports) : List.of();
        this.codeOnly = java ? blank(ANNOTATION, stripped) : stripped;
    }

    private static String blank(Pattern p, String s) {
        return p.matcher(s).replaceAll(m -> Matcher.quoteReplacement(spaces(m.group())));
    }

    /** Same length (UTF-16 units) as {@code g}, newlines kept, every other unit a space. */
    private static String spaces(String g) {
        int[] units = g.chars().map(c -> c == '\n' ? '\n' : ' ').toArray();
        return new String(units, 0, units.length);
    }

    private static int[] lineStarts(String s) {
        return IntStream.concat(IntStream.of(0), IntStream.range(0, s.length()).filter(i -> s.charAt(i) == '\n')
                .map(i -> i + 1)).toArray();
    }

    /** 1-based line of a char offset. */
    int lineOf(int offset) {
        int i = Arrays.binarySearch(lineStarts, offset);
        return i >= 0 ? i + 1 : -i - 1;
    }

    int lineCount() {
        return lineStarts.length;
    }

    /** Text of 1-based line {@code n} in {@code s} (without the newline); empty out of range. */
    String line(String s, int n) {
        if (n < 1 || n > lineStarts.length) {
            return "";
        }
        int end = n < lineStarts.length ? lineStarts[n] - 1 : s.length();
        return s.substring(lineStarts[n - 1], Math.max(lineStarts[n - 1], end));
    }

    private static String first(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1) : "";
    }

    private static Map<String, String> imports(String s) {
        return IMPORT.matcher(s).results().filter(m -> !m.group(1).startsWith("static "))
                .collect(Collectors.toMap(m -> m.group(2), m -> m.group(1) + "." + m.group(2), (a, b) -> a));
    }

    private List<Use> annotations(Map<String, String> imports) {
        return ANNOTATION.matcher(stripped).results().filter(m -> !"interface".equals(m.group(1)))
                .map(m -> use(m, imports)).toList();
    }

    private Use use(MatchResult m, Map<String, String> imports) {
        String name = m.group(1).replaceAll("\\s+", "");
        String simple = name.substring(name.lastIndexOf('.') + 1);
        String qualified = name.contains(".") ? name : imports.containsKey(name) ? imports.get(name)
                : LANG.contains(name) ? "java.lang." + name : pkg.isEmpty() ? name : pkg + "." + name;
        String args = m.group(2) == null ? "" : text.substring(m.start(2), m.end(2)).strip();
        int line = lineOf(m.start());
        return new Use(simple, qualified, args, line, m.start() - lineStarts[line - 1]);
    }
}

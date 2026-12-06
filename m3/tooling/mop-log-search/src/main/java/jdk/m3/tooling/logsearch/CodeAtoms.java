/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Joins one file's atoms with its lexical facts and census hits: atom names, the annotations written on
 * each atom's declaration (lines from the last code line before the atom to its declaration line, plus
 * those before the atom's name on that line), the innermost atom of each census hit line, and the
 * type-specialization family of each method atom.
 */
final class CodeAtoms {
    private static final int WINDOW = 60;

    private CodeAtoms() {
    }

    /** Simple name: method name (constructor: owner's simple name) or type simple name. */
    static String simpleName(CodeEvidence.Atom a) {
        String head = a.symbol().contains("(") ? a.symbol().substring(0, a.symbol().indexOf('(')) : a.symbol();
        String last = head.substring(head.lastIndexOf('.') + 1);
        return "<init>".equals(last) ? owner(a).substring(owner(a).lastIndexOf('.') + 1) : last;
    }

    /** Enclosing type path of the atom ({@code Outer.Inner}); empty for a top-level type. */
    static String owner(CodeEvidence.Atom a) {
        String head = a.symbol().contains("(") ? a.symbol().substring(0, a.symbol().indexOf('(')) : a.symbol();
        return head.contains(".") ? head.substring(0, head.lastIndexOf('.')) : "";
    }

    static List<JavaFacts.Use> annotations(JavaFacts jf, CodeEvidence.Atom a) {
        int d = IntStream.rangeClosed(a.line(), Math.min(a.line() + WINDOW, jf.lineCount()))
                .filter(n -> !jf.line(jf.codeOnly, n).isBlank()).findFirst().orElse(a.line());
        int b = IntStream.iterate(a.line() - 1, n -> n >= 1 && a.line() - n <= WINDOW, n -> n - 1)
                .filter(n -> !jf.line(jf.codeOnly, n).isBlank()).findFirst().orElse(Math.max(0, a.line() - WINDOW)) + 1;
        int nameCol = column(jf.line(jf.stripped, d), simpleName(a));
        return jf.annotations.stream().filter(u -> (u.line() >= b && u.line() < d)
                || (u.line() == d && nameCol >= 0 && u.column() < nameCol)).toList();
    }

    private static int column(String line, String word) {
        Matcher m = Pattern.compile("\\b" + Pattern.quote(word) + "\\b").matcher(line);
        return m.find() ? m.start() : -1;
    }

    /** Census hits by innermost containing atom (methods before types, then smallest span). */
    static Map<CodeEvidence.Atom, List<CodeEvidence.Hit>> hits(List<CodeEvidence.Atom> atoms, List<CodeEvidence.Hit> hits) {
        return hits.stream().flatMap(h -> innermost(atoms, h.line()).map(a -> Map.entry(a, h)).stream())
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    static Optional<CodeEvidence.Atom> innermost(List<CodeEvidence.Atom> atoms, int line) {
        return atoms.stream().filter(a -> a.line() <= line && line <= a.endLine())
                .min(Comparator.comparing((CodeEvidence.Atom a) -> !"METHOD".equals(a.kind()))
                        .thenComparingInt(a -> a.endLine() - a.line()));
    }

    static Optional<CodeEvidence.Family> family(List<CodeEvidence.Family> families, CodeEvidence.Atom a) {
        if (!a.symbol().contains("(")) {
            return Optional.empty();
        }
        String key = a.symbol().substring(0, a.symbol().indexOf('('));
        int params = CodeEvidence.params(a.symbol());
        return families.stream().filter(f -> f.methodKey().equals(key) && f.params() == params).findFirst();
    }
}

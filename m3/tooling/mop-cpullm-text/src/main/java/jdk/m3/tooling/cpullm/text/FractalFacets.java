// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/FractalFacets.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
// Translated from cpu_summarize_fractal.py (tokenise, sentence_scores, measure, derive_all, crystal_setops,
// summarize_sents, outline, facets_db); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Lexical scoring, measures, term facets and set operations of {@code cpu_summarize_fractal}. */
public final class FractalFacets {
    /** {@code STOP_WORDS} of the fractal tokeniser. */
    public static final Set<String> STOP_WORDS = Set.of("the", "and", "for", "are", "that", "with", "this", "from",
            "have", "had", "was", "were", "been", "their", "there", "about", "which", "while", "into", "your", "them",
            "then", "here", "will", "would", "they", "than", "some", "what", "when", "where", "who", "whom", "why",
            "how", "did", "does", "but", "our", "not", "you", "we", "it", "is", "a", "an", "of", "to", "in", "on",
            "by", "at", "as", "be", "or", "if", "these", "those", "its", "his", "her", "he", "she");
    static final Pattern TOKEN = PyRegex.compile("[a-z0-9']+");
    static final Pattern NON_SPACE = PyRegex.compile(PyRegex.NS + "+");
    static final Pattern LIST_LINE = PyRegex.compile("^(?:[-*]|" + PyRegex.D + "+[.)])" + PyRegex.S);

    /**
     * {@code facets_db} rows, held in memory (the Python version loads them into in-memory SQLite).
     *
     * @param facets {@code facet(path, chars, words, sentences, source_sha256)} rows, insert order
     * @param terms {@code term(path, term, count)} rows, insert order
     */
    public record FacetTables(List<List<Object>> facets, List<List<Object>> terms) { }

    private FractalFacets() { }

    /** @return {@code tokenise(text)} */
    public static List<String> tokenise(String text) {
        return PyRegex.findAll(TOKEN, PyText.lower(text)).stream().map(PyText::lower)
                .filter(t -> !t.isEmpty() && !STOP_WORDS.contains(t)).toList();
    }

    /** @return {@code sentence_scores(sentences)} */
    public static double[] sentenceScores(List<String> sentences) {
        List<String> corpus = tokenise(String.join(" ", sentences));
        double[] out = new double[sentences.size()];
        if (corpus.isEmpty()) {
            java.util.Arrays.fill(out, 1.0);
            return out;
        }
        Map<String, Integer> freq = new HashMap<>();
        corpus.forEach(t -> freq.merge(t, 1, Integer::sum));
        for (int i = 0; i < sentences.size(); i++) {
            List<String> t = tokenise(sentences.get(i));
            if (t.isEmpty()) {
                out[i] = 0.0;
                continue;
            }
            PyFloat.Sum lexical = new PyFloat.Sum();
            t.forEach(tok -> lexical.add((double) freq.getOrDefault(tok, 0) / corpus.size()));
            double position = 1.0 / (1 + i);
            double length = Math.min(3.0, t.size() / 18.0);
            out[i] = lexical.value() + 0.15 * position + 0.05 * length;
        }
        return out;
    }

    /** @return {@code measure(text)} */
    public static Map<String, Object> measure(String text) {
        String normalized = FractalChunker.normalizeText(text);
        List<String> sentences = FractalChunker.splitSentences(normalized);
        List<String> tokens = tokenise(normalized);
        int unique = new LinkedHashSet<>(tokens).size();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source_sha256", PyJson.sha256Hex(normalized));
        m.put("chars", PyText.cpLen(normalized));
        m.put("words", PyRegex.findAll(NON_SPACE, normalized).size());
        m.put("sentences", sentences.size());
        m.put("total_tokens", tokens.size());
        m.put("unique_tokens", unique);
        m.put("lexical_diversity", tokens.isEmpty() ? 0.0 : (double) unique / tokens.size());
        m.put("sentence_buffer", new ArrayList<Object>(sentences));
        return m;
    }

    /** @return {@code derive_all(text, top_terms)} */
    public static Map<String, Object> deriveAll(String text, int topTerms) {
        Map<String, Object> out = measure(text);
        Map<String, Integer> counts = new LinkedHashMap<>();
        tokenise(FractalChunker.normalizeText(text)).forEach(t -> counts.merge(t, 1, Integer::sum));
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(counts.entrySet());
        ranked.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(e -> -e.getValue())
                .thenComparing(Map.Entry::getKey, PyText.CODE_POINT_ORDER));
        List<Object> terms = new ArrayList<>();
        ranked.stream().limit(Math.max(1, topTerms)).forEach(e -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("term", e.getKey());
            row.put("count", e.getValue());
            terms.add(row);
        });
        out.put("top_terms", terms);
        return out;
    }

    /** @return {@code crystal_setops(a, b)} over the {@code top_terms} of two derive_all results */
    public static Map<String, Object> crystalSetops(Map<String, Object> a, Map<String, Object> b) {
        Set<String> aset = termSet(a);
        Set<String> bset = termSet(b);
        TreeSet<String> both = new TreeSet<>(PyText.CODE_POINT_ORDER);
        TreeSet<String> aOnly = new TreeSet<>(PyText.CODE_POINT_ORDER);
        TreeSet<String> bOnly = new TreeSet<>(PyText.CODE_POINT_ORDER);
        aset.forEach(t -> (bset.contains(t) ? both : aOnly).add(t));
        bset.stream().filter(t -> !aset.contains(t)).forEach(bOnly::add);
        Map<String, Object> terms = new LinkedHashMap<>();
        terms.put("intersection", new ArrayList<Object>(both));
        terms.put("a_minus_b", new ArrayList<Object>(aOnly));
        terms.put("b_minus_a", new ArrayList<Object>(bOnly));
        return Map.of("terms", terms);
    }

    private static Set<String> termSet(Map<String, Object> derived) {
        Set<String> out = new LinkedHashSet<>();
        Object rows = derived.getOrDefault("top_terms", List.of());
        for (Object row : (List<?>) rows) {
            if (row instanceof Map<?, ?> m && m.containsKey("term")) {
                out.add(String.valueOf(m.get("term")));
            }
        }
        return out;
    }

    /** @return {@code summarize_sents(sentences, target)} */
    public static List<String> summarizeSents(List<String> sentences, int target) {
        if (sentences.isEmpty() || target < 1) {
            return List.of();
        }
        double[] scores = sentenceScores(sentences);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer>comparingDouble(i -> -scores[i]).thenComparingInt(i -> i));
        Set<Integer> keep = new TreeSet<>(order.subList(0, Math.min(target, order.size())));
        return keep.stream().map(sentences::get).toList();
    }

    /** @return {@code outline(text)} */
    public static Map<String, Object> outline(String text) {
        String normalized = FractalChunker.normalizeText(text);
        List<String> lines = PyText.splitlines(normalized, false).stream().map(PyText::strip)
                .filter(l -> !l.isEmpty()).toList();
        List<String> headings = lines.stream().filter(l -> l.startsWith("#"))
                .map(l -> PyText.strip(PyText.lstrip(l, "# "))).toList();
        if (headings.isEmpty()) {
            headings = lines.stream().filter(l -> PyText.cpLen(l) <= 120 && !PyRegex.match(LIST_LINE, l)).toList();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source_sha256", PyJson.sha256Hex(normalized));
        m.put("headings", new ArrayList<Object>(headings));
        m.put("sections", headings.size());
        m.put("sentences", FractalChunker.splitSentences(normalized).size());
        m.put("lines", lines.size());
        return m;
    }

    /** @return {@code facets_db(records)} rows in insert order (in-memory tables instead of SQLite) */
    public static FacetTables facets(List<Map<String, Object>> records) {
        List<List<Object>> facets = new ArrayList<>();
        List<List<Object>> terms = new ArrayList<>();
        for (Map<String, Object> r : records) {
            String path = String.valueOf(r.getOrDefault("path", ""));
            facets.add(List.of(path, intOf(r.get("chars")), intOf(r.get("words")), intOf(r.get("sentences")),
                    String.valueOf(r.getOrDefault("source_sha256", ""))));
            for (Object row : (List<?>) r.getOrDefault("top_terms", List.of())) {
                if (row instanceof Map<?, ?> m && m.containsKey("term")) {
                    terms.add(List.of(path, String.valueOf(m.get("term")), intOf(m.get("count"))));
                }
            }
        }
        return new FacetTables(facets, terms);
    }

    private static int intOf(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }
}

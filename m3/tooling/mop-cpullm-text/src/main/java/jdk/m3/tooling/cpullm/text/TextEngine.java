// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_text_engine.py (TextEngine, MCP adapters, _self_test, main);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-memory text engine ({@code cpu_text_engine.TextEngine}): one text is loaded once, then every operation
 * runs against the in-memory buffers. Comprehension ({@link #facets()}, {@link #summary(int)},
 * {@link #outline()}), comparison ({@link #cosine(TextEngine)}, {@link #setops(TextEngine)}) and retrieval
 * ({@link #search(String, int)}, {@link #sql(String)}). It analyses text; it never generates text.
 */
public final class TextEngine implements AutoCloseable {
    private final String name;
    private final String text;
    private Map<String, Object> crystal;
    private List<String> buf;
    private Map<String, Integer> vec;

    /**
     * Loads {@code text} once: {@code derive_all(text, top_terms=100000)}, the sentence buffer and the term
     * vector.
     *
     * @param text source text
     * @param name document name (the {@code path} column of {@link #sql(String)})
     */
    @SuppressWarnings("unchecked")
    public TextEngine(String text, String name) {
        this.name = name;
        this.text = text;
        this.crystal = FractalFacets.deriveAll(text, 100000);
        this.buf = List.copyOf((List<String>) (List<?>) FractalFacets.measure(text).get("sentence_buffer"));
        Map<String, Integer> v = new LinkedHashMap<>();
        for (Object row : (List<?>) crystal.get("top_terms")) {
            Map<?, ?> m = (Map<?, ?>) row;
            v.put((String) m.get("term"), (Integer) m.get("count"));
        }
        this.vec = v;
    }

    /** @return the document name */
    public String name() {
        return name;
    }

    /** @return the full facet crystal ({@code derive_all}); the live map, as Python returns it */
    public Map<String, Object> facets() {
        live();
        return crystal;
    }

    /**
     * @param k target sentence count
     * @return {@code summarize_sents(sentence_buffer, target=k)}
     */
    public List<String> summary(int k) {
        live();
        return FractalFacets.summarizeSents(buf, k);
    }

    /** @return {@code outline(text)} */
    public Map<String, Object> outline() {
        live();
        return FractalFacets.outline(text);
    }

    /**
     * TF cosine similarity, rounded as {@code round(x, 4)}.
     *
     * @param other the other engine
     * @return cosine in [0, 1], or 0.0 when either vector is empty
     */
    public double cosine(TextEngine other) {
        live();
        other.live();
        Map<String, Integer> a = vec;
        Map<String, Integer> b = other.vec;
        Set<String> keys = new LinkedHashSet<>(a.keySet());
        keys.addAll(b.keySet());
        long dot = 0;
        for (String k : keys) {
            dot += (long) a.getOrDefault(k, 0) * b.getOrDefault(k, 0);
        }
        double na = Math.sqrt((double) sumSquares(a));
        double nb = Math.sqrt((double) sumSquares(b));
        return na != 0.0 && nb != 0.0 ? PyFloat.round((double) dot / (na * nb), 4) : 0.0;
    }

    private static long sumSquares(Map<String, Integer> v) {
        long s = 0;
        for (int x : v.values()) {
            s += (long) x * x;
        }
        return s;
    }

    /**
     * @param other the other engine
     * @return {@code crystal_setops(self.crystal, other.crystal)}
     */
    public Map<String, Object> setops(TextEngine other) {
        live();
        other.live();
        return FractalFacets.crystalSetops(crystal, other.crystal);
    }

    /**
     * Ranks in-memory sentences by query-term overlap (TF dot product); no index build.
     *
     * @param query query text; {@code null} or empty gives no matches
     * @param k Python slice bound {@code [:k]} (negative values drop from the end, as in Python)
     * @return {@code [{"score", "pos", "text"}, ...]}
     */
    public List<Map<String, Object>> search(String query, int k) {
        live();
        if (query == null || query.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, Integer> q = counts(FractalFacets.tokenise(query));
        List<Object[]> scored = new ArrayList<>();
        for (int i = 0; i < buf.size(); i++) {
            Map<String, Integer> sv = counts(FractalFacets.tokenise(buf.get(i)));
            long score = 0;
            for (Map.Entry<String, Integer> e : q.entrySet()) {
                score += (long) e.getValue() * sv.getOrDefault(e.getKey(), 0);
            }
            if (score != 0) {
                scored.add(new Object[] {score, i, buf.get(i)});
            }
        }
        scored.sort((x, y) -> {
            int c = Long.compare((Long) y[0], (Long) x[0]);
            return c != 0 ? c : Integer.compare((Integer) x[1], (Integer) y[1]);
        });
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object[] row : PySlice.head(scored, k)) {
            Map<String, Object> hit = new LinkedHashMap<>();
            hit.put("score", row[0]);
            hit.put("pos", row[1]);
            hit.put("text", row[2]);
            out.add(hit);
        }
        return out;
    }

    private static Map<String, Integer> counts(List<String> tokens) {
        Map<String, Integer> m = new LinkedHashMap<>();
        tokens.forEach(t -> m.merge(t, 1, Integer::sum));
        return m;
    }

    /**
     * SQL over this document's facets (tables {@code facet} and {@code term}), evaluated in memory by
     * {@link FacetSql} for the supported SQLite subset.
     *
     * @param query SQL text
     * @return {@code {"columns": [...], "rows": [[...], ...]}}
     * @throws FacetSql.SqlException SQLite-equivalent error ({@code sqlite3.Error})
     */
    public Map<String, Object> sql(String query) throws FacetSql.SqlException {
        live();
        Map<String, Object> c = new LinkedHashMap<>(crystal);
        c.put("path", name);
        FacetSql.Result r = FacetSql.execute(FractalFacets.facets(List.of(c)), query);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("columns", new ArrayList<Object>(r.columns()));
        out.put("rows", new ArrayList<Object>(r.rows()));
        return out;
    }

    /** Releases the buffers (use-and-throw); later calls fail. */
    @Override
    public void close() {
        crystal = null;
        buf = null;
        vec = null;
    }

    private void live() {
        if (crystal == null) {
            throw new IllegalStateException("TextEngine closed");
        }
    }

    // ---- MCP entry adapters: stateless construct-use-throw over TextEngine ----

    /** @return {@code text_facets(text)} */
    public static Map<String, Object> textFacets(String text) {
        try (TextEngine e = new TextEngine(text, "mcp")) {
            return e.facets();
        }
    }

    /** @return {@code text_summary(text, k)} */
    public static List<String> textSummary(String text, int k) {
        try (TextEngine e = new TextEngine(text, "mcp")) {
            return e.summary(k);
        }
    }

    /** @return {@code text_outline(text)} */
    public static Map<String, Object> textOutline(String text) {
        try (TextEngine e = new TextEngine(text, "mcp")) {
            return e.outline();
        }
    }

    /** @return {@code text_search(text, query, k)} */
    public static List<Map<String, Object>> textSearch(String text, String query, int k) {
        try (TextEngine e = new TextEngine(text, "mcp")) {
            return e.search(query, k);
        }
    }

    /** @return {@code text_cosine(text_a, text_b)} */
    public static double textCosine(String textA, String textB) {
        try (TextEngine a = new TextEngine(textA, "A"); TextEngine b = new TextEngine(textB, "B")) {
            return a.cosine(b);
        }
    }

    /** @return {@code text_setops(text_a, text_b)} */
    public static Map<String, Object> textSetops(String textA, String textB) {
        try (TextEngine a = new TextEngine(textA, "A"); TextEngine b = new TextEngine(textB, "B")) {
            return a.setops(b);
        }
    }

    /**
     * {@code text_sql(text, query)}: on an SQLite-equivalent error returns
     * {@code {"error", "query", "columns": [], "rows": []}} instead of failing.
     *
     * @param text source text
     * @param query SQL text
     * @return result or error object
     */
    public static Map<String, Object> textSql(String text, String query) {
        try (TextEngine e = new TextEngine(text, "mcp")) {
            return e.sql(query);
        } catch (FacetSql.SqlException err) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("error", err.getMessage());
            out.put("query", query);
            out.put("columns", new ArrayList<Object>());
            out.put("rows", new ArrayList<Object>());
            return out;
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_hybrid_rerank.py (_bm25_ranks); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Okapi BM25 ranks in 50-digit {@code ROUND_HALF_EVEN} decimal arithmetic ({@code _bm25_ranks}). Every
 * operation rounds where Python's {@code decimal} rounds, in the same order; {@code ln} is correctly rounded.
 */
final class Bm25 {
    private static final MathContext MC = HybridReranker.MC;
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private Bm25() { }

    /**
     * @param documents document id to term sequence
     * @param queryTerms query terms (duplicates irrelevant)
     * @param k1 BM25 k1
     * @param b BM25 b
     * @return document id to 1-based rank, for documents scoring above zero; ordered by score desc, id asc
     */
    static Map<String, Integer> ranks(Map<String, List<String>> documents, Set<String> queryTerms, BigDecimal k1,
            BigDecimal b) {
        List<String> ids = new ArrayList<>(new TreeSet<>(documents.keySet()));
        TreeSet<String> terms = new TreeSet<>(PyText.CODE_POINT_ORDER);
        terms.addAll(queryTerms);
        if (ids.isEmpty() || terms.isEmpty()) {
            return Map.of();
        }
        BigDecimal n = PyDecimal.of(ids.size());
        long totalLength = 0;
        Map<String, Integer> df = new HashMap<>();
        for (String id : ids) {
            totalLength += documents.get(id).size();
            new HashSet<>(documents.get(id)).forEach(t -> df.merge(t, 1, Integer::sum));
        }
        BigDecimal average = PyDecimal.of(totalLength).divide(n, MC);
        Map<Integer, BigDecimal> idfCache = new HashMap<>();
        Map<String, BigDecimal> scores = new HashMap<>();
        for (String id : ids) {
            List<String> docTerms = documents.get(id);
            Map<String, Integer> tf = new HashMap<>();
            docTerms.forEach(t -> tf.merge(t, 1, Integer::sum));
            BigDecimal ratio = average.signum() == 0 ? BigDecimal.ZERO
                    : PyDecimal.of(docTerms.size()).divide(average, MC);
            BigDecimal norm = k1.multiply(BigDecimal.ONE.subtract(b, MC).add(b.multiply(ratio, MC), MC), MC);
            BigDecimal score = BigDecimal.ZERO;
            for (String term : terms) {
                int f = tf.getOrDefault(term, 0);
                if (f <= 0) {
                    continue;
                }
                BigDecimal freq = PyDecimal.of(f);
                BigDecimal idf = idfCache.computeIfAbsent(df.get(term), d -> idf(n, PyDecimal.of(d)));
                BigDecimal top = idf.multiply(freq.multiply(k1.add(BigDecimal.ONE, MC), MC), MC);
                score = score.add(top.divide(freq.add(norm, MC), MC), MC);
            }
            if (score.signum() > 0) {
                scores.put(id, score);
            }
        }
        List<String> ordered = new ArrayList<>(scores.keySet());
        ordered.sort((x, y) -> {
            int c = scores.get(y).compareTo(scores.get(x));
            return c != 0 ? c : x.compareTo(y);
        });
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            out.put(ordered.get(i), i + 1);
        }
        return out;
    }

    /** {@code (1 + (N - df + 0.5) / (df + 0.5)).ln()}, each step rounded to 50 digits. */
    private static BigDecimal idf(BigDecimal n, BigDecimal df) {
        BigDecimal num = n.subtract(df, MC).add(HALF, MC);
        BigDecimal arg = BigDecimal.ONE.add(num.divide(df.add(HALF, MC), MC), MC);
        return PyDecimal.ln(arg, MC);
    }
}

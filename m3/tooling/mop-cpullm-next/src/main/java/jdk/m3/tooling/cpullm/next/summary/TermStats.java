// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_tfidf_vectors, _sparse_similarity_graph, _pagerank);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * TF-IDF vectors, corpus/document frequencies and the sparse cosine-similarity graph.
 *
 * @param vectors per-unit TF-IDF vectors (first-occurrence term order)
 * @param idf smoothed inverse document frequency per term
 * @param corpus term counts in first-occurrence order (the Python {@code Counter} order)
 * @param df document frequency per term
 * @param adjacency per-unit neighbour similarity, ascending neighbour index (the Python insertion order)
 * @param edgeCount number of undirected edges
 */
public record TermStats(List<SparseVector> vectors, Map<String, Double> idf, LinkedHashMap<String, Integer> corpus,
        Map<String, Integer> df, List<TreeMap<Integer, Double>> adjacency, int edgeCount) {
    private static final double THRESHOLD = 0.08;
    private static final int POSTING_CAP = 256;

    /** @return {@code _tfidf_vectors(units)} plus {@code _sparse_similarity_graph(vectors)} */
    public static TermStats of(List<Unit> units, Libm libm) {
        int n = units.size();
        LinkedHashMap<String, Integer> corpus = new LinkedHashMap<>();
        Map<String, Integer> df = new HashMap<>();
        List<LinkedHashMap<String, Integer>> counts = new ArrayList<>();
        for (Unit unit : units) {
            LinkedHashMap<String, Integer> c = new LinkedHashMap<>();
            unit.tokens().forEach(t -> c.merge(t, 1, Integer::sum));
            unit.tokens().forEach(t -> corpus.merge(t, 1, Integer::sum));
            c.keySet().forEach(t -> df.merge(t, 1, Integer::sum));
            counts.add(c);
        }
        Map<String, Double> idf = new HashMap<>();
        df.forEach((term, count) -> idf.put(term, libm.pyLog((n + 1.0) / (count + 1.0)) + 1.0));
        List<SparseVector> vectors = new ArrayList<>();
        for (LinkedHashMap<String, Integer> c : counts) {
            int length = Math.max(1, c.values().stream().mapToInt(Integer::intValue).sum());
            LinkedHashMap<String, Double> v = new LinkedHashMap<>();
            c.forEach((term, count) -> v.put(term, ((double) count / length) * idf.get(term)));
            vectors.add(new SparseVector(v));
        }
        return graph(vectors, idf, corpus, df);
    }

    private static TermStats graph(List<SparseVector> vectors, Map<String, Double> idf,
            LinkedHashMap<String, Integer> corpus, Map<String, Integer> df) {
        int n = vectors.size();
        TreeMap<String, List<double[]>> postings = new TreeMap<>(PyText.CODE_POINT_ORDER);
        for (int index = 0; index < n; index++) {
            SparseVector v = vectors.get(index);
            for (int k = 0; k < v.size(); k++) {
                postings.computeIfAbsent(v.term(k), t -> new ArrayList<>()).add(new double[] {index, v.value(k)});
            }
        }
        int dynamicCap = Math.min(POSTING_CAP, Math.max(32, (int) (Math.max(1, n) * 0.10)));
        TreeMap<Long, double[]> dots = new TreeMap<>();
        for (List<double[]> rows : postings.values()) {
            if (rows.size() > dynamicCap) {
                continue;
            }
            for (int l = 0; l < rows.size(); l++) {
                for (int r = l + 1; r < rows.size(); r++) {
                    long key = ((long) rows.get(l)[0] << 32) | (long) rows.get(r)[0];
                    dots.computeIfAbsent(key, k -> new double[1])[0] += rows.get(l)[1] * rows.get(r)[1];
                }
            }
        }
        List<TreeMap<Integer, Double>> adjacency = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            adjacency.add(new TreeMap<>());
        }
        int edges = 0;
        for (Map.Entry<Long, double[]> e : dots.entrySet()) {
            int i = (int) (e.getKey() >>> 32);
            int j = (int) (e.getKey() & 0xffffffffL);
            double denominator = vectors.get(i).norm() * vectors.get(j).norm();
            double similarity = denominator != 0.0 ? e.getValue()[0] / denominator : 0.0;
            if (similarity >= THRESHOLD) {
                adjacency.get(i).put(j, similarity);
                adjacency.get(j).put(i, similarity);
                edges++;
            }
        }
        return new TermStats(List.copyOf(vectors), idf, corpus, df, adjacency, edges);
    }

    /** @return {@code _pagerank(adjacency, weighted)} */
    public double[] pagerank(boolean weighted) {
        int n = adjacency.size();
        if (n == 0) {
            return new double[0];
        }
        double damping = 0.85;
        double[] rank = new double[n];
        java.util.Arrays.fill(rank, 1.0 / n);
        for (int iteration = 0; iteration < 80; iteration++) {
            double[] next = pagerankStep(rank, weighted, damping);
            PyFloat.Sum delta = new PyFloat.Sum();
            for (int k = 0; k < n; k++) {
                delta.add(Math.abs(rank[k] - next[k]));
            }
            rank = next;
            if (delta.value() < 1e-13) {
                break;
            }
        }
        return rank;
    }

    private double[] pagerankStep(double[] rank, boolean weighted, double damping) {
        int n = rank.length;
        double[] next = new double[n];
        java.util.Arrays.fill(next, (1.0 - damping) / n);
        PyFloat.Sum dangling = new PyFloat.Sum();
        for (int k = 0; k < n; k++) {
            if (adjacency.get(k).isEmpty()) {
                dangling.add(rank[k]);
            }
        }
        double danglingMass = dangling.value();
        if (danglingMass != 0.0) {
            double share = damping * danglingMass / n;
            for (int k = 0; k < n; k++) {
                next[k] = next[k] + share;
            }
        }
        for (int source = 0; source < n; source++) {
            TreeMap<Integer, Double> row = adjacency.get(source);
            if (row.isEmpty()) {
                continue;
            }
            double total = weighted ? rowSum(row) : (double) row.size();
            if (total <= 0) {
                continue;
            }
            for (Map.Entry<Integer, Double> e : row.entrySet()) {
                double edge = weighted ? e.getValue() : 1.0;
                next[e.getKey()] += damping * rank[source] * edge / total;
            }
        }
        return next;
    }

    private static double rowSum(TreeMap<Integer, Double> row) {
        PyFloat.Sum s = new PyFloat.Sum();
        row.values().forEach(s::add);
        return s.value();
    }
}

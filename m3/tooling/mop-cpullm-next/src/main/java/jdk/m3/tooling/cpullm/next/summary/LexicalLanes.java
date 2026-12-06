// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_luhn_scores, _edmundson_scores, _sumbasic_scores,
// _centroid_scores, _query_scores); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Luhn, Edmundson, SumBasic, centroid and query lanes. */
public final class LexicalLanes {
    private LexicalLanes() { }

    /** @return {@code _luhn_scores(units, corpus)} */
    public static double[] luhn(List<Unit> units, LinkedHashMap<String, Integer> corpus) {
        double[] out = new double[units.size()];
        if (corpus.isEmpty()) {
            return out;
        }
        List<Integer> counts = new ArrayList<>(corpus.values());
        counts.sort(Comparator.naturalOrder());
        int threshold = Math.max(2, counts.get(counts.size() / 2));
        Set<String> significant = new HashSet<>();
        corpus.forEach((term, count) -> {
            if (count >= threshold) {
                significant.add(term);
            }
        });
        if (significant.isEmpty()) {
            List<Map.Entry<String, Integer>> ranked = new ArrayList<>(corpus.entrySet());
            ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
            ranked.stream().limit(Math.max(1, Math.min(12, corpus.size()))).forEach(e -> significant.add(e.getKey()));
        }
        for (int u = 0; u < units.size(); u++) {
            out[u] = luhnUnit(units.get(u).tokens(), significant);
        }
        return out;
    }

    private static double luhnUnit(List<String> tokens, Set<String> significant) {
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            if (significant.contains(tokens.get(i))) {
                positions.add(i);
            }
        }
        if (positions.isEmpty()) {
            return 0.0;
        }
        double best = 0.0;
        int first = positions.get(0);
        int last = first;
        int size = 1;
        for (int k = 1; k < positions.size(); k++) {
            int position = positions.get(k);
            if (position - last <= 4) {
                last = position;
                size++;
            } else {
                best = pyMax(best, (double) (size * size) / (last - first + 1));
                first = position;
                last = position;
                size = 1;
            }
        }
        return pyMax(best, (double) (size * size) / (last - first + 1));
    }

    static double pyMax(double a, double b) {
        return b > a ? b : a;
    }

    /** @return {@code _edmundson_scores(units, title_tokens)} */
    public static double[] edmundson(List<Unit> units, Set<String> titleTokens) {
        Map<String, Integer> firstBySection = new HashMap<>();
        for (int i = 0; i < units.size(); i++) {
            firstBySection.putIfAbsent(units.get(i).topSection(), i);
        }
        double[] out = new double[units.size()];
        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            Set<String> tokens = new LinkedHashSet<>(unit.tokens());
            long overlap = tokens.stream().filter(titleTokens::contains).count();
            double title = (double) overlap / Math.max(1, titleTokens.size());
            double bonus = tokens.stream().filter(Lexicon.BONUS_CUES::contains).count();
            double stigma = tokens.stream().filter(Lexicon.STIGMA_CUES::contains).count();
            double location = 1.0 / (1.0 + unit.ordinal());
            if (firstBySection.get(unit.topSection()) == i) {
                location += 0.75;
            }
            if ("heading".equals(unit.kind())) {
                location += 1.0;
            }
            out[i] = 1.4 * title + 0.45 * bonus + location - 0.55 * stigma;
        }
        return out;
    }

    /** @return {@code _sumbasic_scores(units, corpus)}: full ordering with probability squaring */
    public static double[] sumbasic(List<Unit> units, LinkedHashMap<String, Integer> corpus, Libm libm) {
        int n = units.size();
        double[] scores = new double[n];
        int total = corpus.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0 || n == 0) {
            return scores;
        }
        Map<String, Double> probability = new HashMap<>();
        corpus.forEach((term, count) -> probability.put(term, (double) count / total));
        TreeSet<Integer> remaining = new TreeSet<>();
        for (int i = 0; i < n; i++) {
            remaining.add(i);
        }
        for (int rank = 0; rank < n && !remaining.isEmpty(); rank++) {
            int selected = -1;
            double bestValue = 0.0;
            for (int index : remaining) {
                double value = meanProbability(units.get(index).tokens(), probability);
                if (selected < 0 || value > bestValue) {
                    selected = index;
                    bestValue = value;
                }
            }
            scores[selected] = ((double) (n - rank) / n) * (1.0 + bestValue);
            remaining.remove(selected);
            for (String term : new LinkedHashSet<>(units.get(selected).tokens())) {
                probability.put(term, libm.pySquare(probability.getOrDefault(term, 0.0)));
            }
        }
        return scores;
    }

    private static double meanProbability(List<String> tokens, Map<String, Double> probability) {
        PyFloat.Sum s = new PyFloat.Sum();
        tokens.forEach(t -> s.add(probability.getOrDefault(t, 0.0)));
        return (tokens.isEmpty() ? 0.0 : s.value()) / Math.max(1, tokens.size());
    }

    /** @return {@code _centroid_scores(vectors)} */
    public static double[] centroid(List<SparseVector> vectors) {
        LinkedHashMap<String, Double> centroid = new LinkedHashMap<>();
        for (SparseVector v : vectors) {
            for (int k = 0; k < v.size(); k++) {
                centroid.put(v.term(k), centroid.getOrDefault(v.term(k), 0.0) + v.value(k));
            }
        }
        if (!vectors.isEmpty()) {
            centroid.replaceAll((term, value) -> value / vectors.size());
        }
        SparseVector c = new SparseVector(centroid);
        return vectors.stream().mapToDouble(v -> SparseVector.cosine(v, c)).toArray();
    }

    /** @return {@code _query_scores(units, vectors, idf, query)} */
    public static double[] query(List<Unit> units, List<SparseVector> vectors, Map<String, Double> idf,
            String query, Libm libm) {
        List<String> queryTokens = Lexicon.tokenize(query);
        if (queryTokens.isEmpty()) {
            return new double[units.size()];
        }
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        queryTokens.forEach(t -> counts.merge(t, 1, Integer::sum));
        int total = Math.max(1, queryTokens.size());
        double fallbackIdf = libm.pyLog(units.size() + 1.0) + 1.0;
        LinkedHashMap<String, Double> q = new LinkedHashMap<>();
        counts.forEach((term, count) -> q.put(term, (double) count / total * idf.getOrDefault(term, fallbackIdf)));
        SparseVector queryVector = new SparseVector(q);
        return vectors.stream().mapToDouble(v -> SparseVector.cosine(v, queryVector)).toArray();
    }
}

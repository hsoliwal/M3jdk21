// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_structure_scores, _rare_anchor_scores, _contradictions);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Structure/invariant, rare-anchor and negation-contradiction rules. */
public final class SignalLanes {
    private static final Set<String> BLOCK_KINDS = Set.of("bullet", "tag", "table", "code");
    private static final Set<String> SIGNATURE_DROP = Set.of("the", "a", "an", "at", "when", "because");

    /**
     * One preserved contradiction pair.
     *
     * @param left lower unit index
     * @param right higher unit index
     * @param score {@code max(similarity, jaccard)}
     */
    public record Contradiction(int left, int right, double score) { }

    private SignalLanes() { }

    /** @return {@code _structure_scores(units)} */
    public static double[] structure(List<Unit> units) {
        double[] out = new double[units.size()];
        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            double score = 0.0;
            if ("heading".equals(unit.kind())) {
                score += 0.75;
            } else if (BLOCK_KINDS.contains(unit.kind())) {
                score += 0.30;
            }
            score = addIf(score, unit.has("normative"), 1.20);
            score = addIf(score, unit.has("failure"), 1.25);
            score = addIf(score, unit.has("exception"), 0.95);
            score = addIf(score, unit.has("correction"), 1.05);
            score = addIf(score, unit.has("hash"), 0.60);
            score = addIf(score, unit.has("path") || unit.has("url"), 0.40);
            score = addIf(score, unit.has("temporal"), 0.25);
            score = addIf(score, unit.has("numeric"), 0.20);
            double anchorBonus = 0.07 * unit.anchors().size();
            score += anchorBonus < 0.55 ? anchorBonus : 0.55;
            out[i] = score;
        }
        return out;
    }

    private static double addIf(double score, boolean condition, double amount) {
        return condition ? score + amount : score;
    }

    /** @return {@code _rare_anchor_scores(units, df)} */
    public static double[] rareAnchor(List<Unit> units, Map<String, Integer> df) {
        Map<String, Integer> anchorDf = new HashMap<>();
        units.forEach(u -> new HashSet<>(u.anchors()).forEach(a -> anchorDf.merge(a, 1, Integer::sum)));
        double[] out = new double[units.size()];
        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            long rareTokens = new HashSet<>(unit.tokens()).stream().filter(t -> df.getOrDefault(t, 0) == 1).count();
            PyFloat.Sum anchorScore = new PyFloat.Sum();
            unit.anchors().forEach(a -> anchorScore.add(1.0 / anchorDf.get(a)));
            double rare = rareTokens * 0.08;
            out[i] = (unit.anchors().isEmpty() ? 0.0 : anchorScore.value()) + (rare < 3.0 ? rare : 3.0);
        }
        return out;
    }

    private static Set<String> signature(Unit unit) {
        Set<String> tokens = new HashSet<>(unit.tokens());
        Lexicon.NEGATION_TOKENS.forEach(t -> tokens.remove(Lexicon.stem(t)));
        tokens.removeAll(Lexicon.AUXILIARY_TOKENS);
        tokens.removeAll(SIGNATURE_DROP);
        return tokens;
    }

    /** @return {@code _contradictions(units, adjacency)} sorted by score, then ordinals */
    public static List<Contradiction> contradictions(List<Unit> units, List<TreeMap<Integer, Double>> adjacency) {
        List<Contradiction> pairs = new ArrayList<>();
        for (int i = 0; i < adjacency.size(); i++) {
            for (Map.Entry<Integer, Double> e : adjacency.get(i).tailMap(i, false).entrySet()) {
                int j = e.getKey();
                if (units.get(i).has("negated") == units.get(j).has("negated")) {
                    continue;
                }
                Set<String> left = signature(units.get(i));
                Set<String> right = signature(units.get(j));
                Set<String> union = new HashSet<>(left);
                union.addAll(right);
                left.retainAll(right);
                double jaccard = (double) left.size() / Math.max(1, union.size());
                double similarity = e.getValue();
                if (left.size() < 3 || similarity < 0.24 && jaccard < 0.45) {
                    continue;
                }
                pairs.add(new Contradiction(i, j, jaccard > similarity ? jaccard : similarity));
            }
        }
        pairs.sort(Comparator.comparingDouble((Contradiction c) -> -c.score())
                .thenComparingInt(c -> units.get(c.left()).ordinal())
                .thenComparingInt(c -> units.get(c.right()).ordinal()));
        return pairs;
    }
}

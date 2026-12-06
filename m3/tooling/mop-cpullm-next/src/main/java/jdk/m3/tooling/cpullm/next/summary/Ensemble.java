// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (summarize_receipt selection phases); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;

/**
 * Bounded selection of {@code summarize_receipt}: contradiction pairs, mandatory units, top-level
 * section coverage, then greedy ensemble utility with KL coverage gain and MMR redundancy penalty.
 */
final class Ensemble {
    private static final Set<String> MANDATORY_FLAGS = Set.of("normative", "failure", "exception", "correction");

    final List<Unit> units;
    final FeatureBundle features;
    final List<SignalLanes.Contradiction> contradictions;
    final Set<Integer> mandatory = new TreeSet<>();
    final Set<Integer> selected = new TreeSet<>();
    final Map<Integer, Map<String, Object>> reasons = new LinkedHashMap<>();
    private final SummaryConfig config;
    private final int maxUnits;
    private final int[] bytes;
    private final double[] ensemble;
    private final KlCoverage kl;
    private final Set<String> coveredSections = new HashSet<>();

    Ensemble(List<Unit> units, FeatureBundle features, SummaryConfig config, int maxUnits, Libm libm) {
        this.units = units;
        this.features = features;
        this.config = config;
        this.maxUnits = maxUnits;
        this.bytes = units.stream().mapToInt(Unit::bytes).toArray();
        this.ensemble = features.normalized().get("ensemble");
        this.contradictions = SignalLanes.contradictions(units, features.stats().adjacency());
        this.kl = new KlCoverage(units, features.stats().corpus(), libm);
        for (int i = 0; i < units.size(); i++) {
            if (units.get(i).flags().stream().anyMatch(MANDATORY_FLAGS::contains)) {
                mandatory.add(i);
            }
        }
        contradictions.forEach(c -> {
            mandatory.add(c.left());
            mandatory.add(c.right());
        });
    }

    void select() {
        contradictionPairs();
        mandatoryUnits();
        sectionCoverage();
        greedy();
    }

    private void commit(int index, String phase, Map<String, Object> details) {
        selected.add(index);
        kl.add(units.get(index));
        coveredSections.add(units.get(index).topSection());
        Map<String, Object> reason = new LinkedHashMap<>();
        reason.put("phase", phase);
        reason.putAll(details);
        reasons.put(index, reason);
    }

    int joinedBytes(Set<Integer> indices) {
        return indices.stream().mapToInt(i -> bytes[i]).sum() + Math.max(0, indices.size() - 1);
    }

    private boolean fits(int candidate) {
        if (selected.contains(candidate) || selected.size() >= maxUnits) {
            return false;
        }
        if (config.sizeBytes().isEmpty()) {
            return true;
        }
        Set<Integer> trial = new HashSet<>(selected);
        trial.add(candidate);
        return joinedBytes(trial) <= config.sizeBytes().getAsInt();
    }

    private void contradictionPairs() {
        for (SignalLanes.Contradiction pair : contradictions) {
            List<Integer> candidates = new ArrayList<>();
            for (int index : new int[] {pair.left(), pair.right()}) {
                if (!selected.contains(index)) {
                    candidates.add(index);
                }
            }
            if (selected.size() + candidates.size() > maxUnits) {
                continue;
            }
            Set<Integer> trial = new HashSet<>(selected);
            trial.addAll(candidates);
            OptionalInt budget = config.sizeBytes();
            if (budget.isPresent() && joinedBytes(trial) > budget.getAsInt()) {
                continue;
            }
            candidates.forEach(index -> commit(index, "contradiction_pair", Map.of("pair_score", pair.score())));
        }
    }

    private static int priority(Unit unit) {
        if (unit.has("correction")) {
            return 0;
        }
        if (unit.has("failure")) {
            return 1;
        }
        if (unit.has("normative")) {
            return 2;
        }
        return unit.has("exception") ? 3 : 4;
    }

    private Comparator<Integer> byEnsembleThenOrdinal() {
        return Comparator.<Integer>comparingDouble(i -> -ensemble[i]).thenComparingInt(i -> units.get(i).ordinal());
    }

    private void mandatoryUnits() {
        List<Integer> order = new ArrayList<>(mandatory);
        order.sort(Comparator.<Integer>comparingInt(i -> priority(units.get(i)))
                .thenComparingInt(i -> units.get(i).ordinal()).thenComparing(byEnsembleThenOrdinal()));
        for (int index : order) {
            if (fits(index)) {
                commit(index, "mandatory", Map.of());
            }
        }
    }

    private void sectionCoverage() {
        Set<String> topSections = new LinkedHashSet<>();
        units.forEach(u -> topSections.add(u.topSection()));
        for (String section : topSections) {
            if (coveredSections.contains(section) || selected.size() >= maxUnits) {
                continue;
            }
            List<Integer> candidates = new ArrayList<>();
            for (int i = 0; i < units.size(); i++) {
                if (units.get(i).topSection().equals(section) && !selected.contains(i)) {
                    candidates.add(i);
                }
            }
            candidates.sort(byEnsembleThenOrdinal());
            for (int index : candidates) {
                if (fits(index)) {
                    commit(index, "section_coverage", Map.of());
                    break;
                }
            }
        }
    }

    private void greedy() {
        while (selected.size() < maxUnits) {
            double beforeKl = kl.current();
            int best = -1;
            double bestUtility = 0.0;
            Map<String, Object> bestDetails = Map.of();
            for (int index = 0; index < units.size(); index++) {
                if (!fits(index)) {
                    continue;
                }
                Map<String, Object> details = utility(index, beforeKl);
                double utility = (Double) details.get("utility");
                if (best < 0 || utility > bestUtility) {
                    best = index;
                    bestUtility = utility;
                    bestDetails = details;
                }
            }
            if (best < 0) {
                break;
            }
            commit(best, "ensemble", bestDetails);
        }
    }

    private Map<String, Object> utility(int index, double beforeKl) {
        Unit unit = units.get(index);
        double afterKl = kl.with(unit);
        double klGainRaw = beforeKl - afterKl > 0.0 ? beforeKl - afterKl : 0.0;
        double klGain = klGainRaw / (1.0 + klGainRaw);
        double redundancy = 0.0;
        boolean first = true;
        for (int other : selected) {
            double sim = features.stats().adjacency().get(index).getOrDefault(other, 0.0);
            if (first || sim > redundancy) {
                redundancy = sim;
                first = false;
            }
        }
        double sectionGain = coveredSections.contains(unit.topSection()) ? 0.0 : 1.0;
        double mandatoryGain = mandatory.contains(index) ? 1.0 : 0.0;
        double utility = ensemble[index] + config.klWeight() * klGain + config.sectionWeight() * sectionGain
                + config.mandatoryWeight() * mandatoryGain - config.mmrPenalty() * redundancy;
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("utility", utility);
        details.put("kl_gain", klGain);
        details.put("redundancy", redundancy);
        details.put("section_gain", sectionGain);
        details.put("mandatory_gain", mandatoryGain);
        return details;
    }
}

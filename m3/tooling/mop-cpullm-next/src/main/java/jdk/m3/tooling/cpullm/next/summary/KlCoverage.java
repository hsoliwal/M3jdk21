// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_source_distribution, _kl_divergence); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** KL divergence of the source term distribution from the (smoothed) selected-term distribution. */
final class KlCoverage {
    private static final double SMOOTHING = 1e-9;

    private final double[] sourceP;
    private final Map<String, Integer> termIds = new HashMap<>();
    private final int[] selectedCounts;
    private final int[][] unitTerms;
    private final Libm libm;
    private int selectedTotal;

    KlCoverage(List<Unit> units, LinkedHashMap<String, Integer> corpus, Libm libm) {
        this.libm = libm;
        int total = corpus.values().stream().mapToInt(Integer::intValue).sum();
        sourceP = new double[total == 0 ? 0 : corpus.size()];
        int id = 0;
        for (Map.Entry<String, Integer> e : corpus.entrySet()) {
            termIds.put(e.getKey(), id);
            if (total != 0) {
                sourceP[id] = (double) e.getValue() / total;
            }
            id++;
        }
        selectedCounts = new int[corpus.size()];
        unitTerms = new int[units.size()][];
        for (int u = 0; u < units.size(); u++) {
            unitTerms[u] = units.get(u).tokens().stream().mapToInt(termIds::get).toArray();
        }
    }

    /** Adds a committed unit's tokens to the selected counts. */
    void add(Unit unit) {
        for (int term : unitTerms[unit.ordinal()]) {
            selectedCounts[term]++;
        }
        selectedTotal += unitTerms[unit.ordinal()].length;
    }

    /** @return {@code _kl_divergence(source_p, selected_counts)} for the current selection */
    double current() {
        return divergence(-1);
    }

    /** @return {@code _kl_divergence(source_p, selected_counts + Counter(candidate.tokens))} */
    double with(Unit candidate) {
        return divergence(candidate.ordinal());
    }

    private double divergence(int candidate) {
        if (sourceP.length == 0) {
            return 0.0;
        }
        int[] extra = new int[0];
        int extraTotal = 0;
        if (candidate >= 0) {
            extra = new int[sourceP.length];
            for (int term : unitTerms[candidate]) {
                extra[term]++;
            }
            extraTotal = unitTerms[candidate].length;
        }
        double total = (double) (selectedTotal + extraTotal) + SMOOTHING * sourceP.length;
        PyFloat.Sum sum = new PyFloat.Sum();
        for (int term = 0; term < sourceP.length; term++) {
            int count = selectedCounts[term] + (extra.length == 0 ? 0 : extra[term]);
            double p = sourceP[term];
            sum.add(p * libm.pyLog(p / ((count + SMOOTHING) / total)));
        }
        return sum.value();
    }
}

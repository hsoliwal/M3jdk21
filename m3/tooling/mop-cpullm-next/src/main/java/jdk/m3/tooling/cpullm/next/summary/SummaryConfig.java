// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (summarize_receipt parameters); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Parameters of {@code summarize_receipt}; defaults equal the Python keyword defaults.
 *
 * @param target maximum selected units ({@code >= 1})
 * @param sizeBytes optional UTF-8 byte budget of the joined summary ({@code >= 1})
 * @param ratio optional unit ratio in {@code (0, 1]}
 * @param query optional query text
 * @param weights lane weights in {@link FeatureBundle#LANES} order
 * @param mmrPenalty MMR redundancy penalty
 * @param klWeight KL coverage-gain weight
 * @param sectionWeight new-section gain weight
 * @param mandatoryWeight mandatory-unit gain weight
 */
public record SummaryConfig(int target, OptionalInt sizeBytes, OptionalDouble ratio, String query,
        Map<String, Double> weights, double mmrPenalty, double klWeight, double sectionWeight,
        double mandatoryWeight) {
    /** {@code DEFAULT_WEIGHTS}. */
    public static final Map<String, Double> DEFAULT_WEIGHTS = defaultWeights();

    /** Validates as {@code summarize_receipt} does. */
    public SummaryConfig {
        Objects.requireNonNull(query, "query");
        if (target < 1) {
            throw new IllegalArgumentException("target must be >= 1");
        }
        if (sizeBytes.isPresent() && sizeBytes.getAsInt() < 1) {
            throw new IllegalArgumentException("size_bytes must be >= 1");
        }
        if (ratio.isPresent() && !(ratio.getAsDouble() > 0.0 && ratio.getAsDouble() <= 1.0)) {
            throw new IllegalArgumentException("ratio must be in (0, 1]");
        }
        if (weights.values().stream().anyMatch(v -> v < 0.0)) {
            throw new IllegalArgumentException("algorithm weights must be non-negative");
        }
        weights = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(weights));
    }

    private static Map<String, Double> defaultWeights() {
        Map<String, Double> w = new LinkedHashMap<>();
        w.put("luhn", 0.10);
        w.put("edmundson", 0.08);
        w.put("sumbasic", 0.07);
        w.put("lexrank", 0.10);
        w.put("textrank", 0.10);
        w.put("lsa", 0.10);
        w.put("centroid", 0.10);
        w.put("query", 0.12);
        w.put("structure", 0.15);
        w.put("rare_anchor", 0.08);
        return java.util.Collections.unmodifiableMap(w);
    }

    /** @return the Python defaults with {@code target}, budgets and {@code query} */
    public static SummaryConfig of(int target, OptionalInt sizeBytes, OptionalDouble ratio, String query) {
        return new SummaryConfig(target, sizeBytes, ratio, query, DEFAULT_WEIGHTS, 0.35, 0.16, 0.12, 0.55);
    }

    /**
     * @param overrides lane weights replacing defaults
     * @return a copy with merged weights
     * @throws IllegalArgumentException for unknown lanes
     */
    public SummaryConfig withWeights(Map<String, Double> overrides) {
        var unknown = overrides.keySet().stream().filter(k -> !DEFAULT_WEIGHTS.containsKey(k)).sorted().toList();
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("unknown algorithm weights: " + unknown);
        }
        Map<String, Double> merged = new LinkedHashMap<>(DEFAULT_WEIGHTS);
        merged.putAll(overrides);
        return new SummaryConfig(target, sizeBytes, ratio, query, merged, mmrPenalty, klWeight, sectionWeight,
                mandatoryWeight);
    }

    /** @return the {@code config} block of the receipt */
    public Map<String, Object> toJson() {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("target", target);
        c.put("size_bytes", sizeBytes.isPresent() ? (Object) sizeBytes.getAsInt() : null);
        c.put("ratio", ratio.isPresent() ? (Object) ratio.getAsDouble() : null);
        c.put("query", query);
        c.put("weights", new LinkedHashMap<String, Object>(weights));
        c.put("mmr_penalty", mmrPenalty);
        c.put("kl_weight", klWeight);
        c.put("section_weight", sectionWeight);
        c.put("mandatory_weight", mandatoryWeight);
        return c;
    }
}

// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (_minmax, _feature_bundle); Copyright (c) 2026 Synexia, Hitesh Soliwal
// and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Every lane's min-max normalised score per unit, the weighted {@code ensemble}, and graph metadata.
 *
 * @param normalized lane name to normalised scores, in lane order, plus {@code ensemble} last
 * @param raw lane name to raw scores, in lane order
 * @param stats TF-IDF statistics and similarity graph
 * @param title the title unit ({@code next(heading)} or the first unit)
 */
public record FeatureBundle(Map<String, double[]> normalized, Map<String, double[]> raw, TermStats stats,
        Optional<Unit> title) {
    /** Lane names in {@code DEFAULT_WEIGHTS} order. */
    public static final List<String> LANES = List.of("luhn", "edmundson", "sumbasic", "lexrank", "textrank", "lsa",
            "centroid", "query", "structure", "rare_anchor");

    /** @return {@code _feature_bundle(units, query, weights)} */
    public static FeatureBundle of(List<Unit> units, String query, Map<String, Double> weights, Libm libm) {
        TermStats stats = TermStats.of(units, libm);
        Optional<Unit> title = units.stream().filter(u -> "heading".equals(u.kind())).findFirst()
                .or(() -> units.stream().findFirst());
        Set<String> titleTokens = title.map(u -> Set.copyOf(u.tokens())).orElse(Set.of());
        Map<String, double[]> raw = new LinkedHashMap<>();
        raw.put("luhn", LexicalLanes.luhn(units, stats.corpus()));
        raw.put("edmundson", LexicalLanes.edmundson(units, titleTokens));
        raw.put("sumbasic", LexicalLanes.sumbasic(units, stats.corpus(), libm));
        raw.put("lexrank", stats.pagerank(false));
        raw.put("textrank", stats.pagerank(true));
        raw.put("lsa", SpectralLanes.lsa(stats.vectors(), libm));
        raw.put("centroid", LexicalLanes.centroid(stats.vectors()));
        raw.put("query", LexicalLanes.query(units, stats.vectors(), stats.idf(), query, libm));
        raw.put("structure", SignalLanes.structure(units));
        raw.put("rare_anchor", SignalLanes.rareAnchor(units, stats.df()));
        Map<String, double[]> normalized = new LinkedHashMap<>();
        raw.forEach((name, values) -> normalized.put(name, minmax(values)));
        double[] ensemble = new double[units.size()];
        for (int index = 0; index < ensemble.length; index++) {
            PyFloat.Sum s = new PyFloat.Sum();
            for (String name : raw.keySet()) {
                s.add(weights.getOrDefault(name, 0.0) * normalized.get(name)[index]);
            }
            ensemble[index] = s.value();
        }
        normalized.put("ensemble", ensemble);
        return new FeatureBundle(normalized, raw, stats, title);
    }

    /** @return {@code _minmax(values)} */
    public static double[] minmax(double[] values) {
        if (values.length == 0) {
            return values;
        }
        double lo = min(values);
        double hi = max(values);
        double[] out = new double[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = Math.abs(hi - lo) < 1e-15 ? (hi > 0 ? 1.0 : 0.0) : (values[i] - lo) / (hi - lo);
        }
        return out;
    }

    /** @return Python {@code min(values)} (first minimal element) */
    static double min(double[] values) {
        double m = values[0];
        for (double v : values) {
            if (v < m) {
                m = v;
            }
        }
        return m;
    }

    /** @return Python {@code max(values)} (first maximal element) */
    static double max(double[] values) {
        double m = values[0];
        for (double v : values) {
            if (v > m) {
                m = v;
            }
        }
        return m;
    }

    /** @return the {@code graph} metadata block of the receipt */
    public Map<String, Object> metadata() {
        Map<String, Object> ranges = new LinkedHashMap<>();
        raw.forEach((name, values) -> {
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("min", values.length == 0 ? 0.0 : min(values));
            range.put("max", values.length == 0 ? 0.0 : max(values));
            ranges.put(name, range);
        });
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("similarity_edges", stats.edgeCount());
        meta.put("vocabulary", stats.corpus().size());
        meta.put("title_unit_id", title.map(Unit::unitId).orElse(null));
        meta.put("raw_feature_ranges", ranges);
        return meta;
    }
}

// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Translated from cpu_summary_mix.py; Copyright (c) 2026 Synexia, Hitesh Soliwal (hsoliwal@gmail.com) and others.
package jdk.m3.tooling.summary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Rank-fusion mixer over the CPU summarizers ({@code cpu_summary_mix}): every view ranks every unit;
 * Reciprocal Rank Fusion {@code sum 1/(k + rank)} in exact rationals combines them; constant views are
 * dropped; the best-fused units (exact duplicate text once) are returned in source order with per-view
 * ranks and a content-addressed receipt. Zero model or network calls.
 */
public final class RankFusionMix {
    /** Receipt schema. */
    public static final String SCHEMA = "synexia.cpu-summary-mix.v1";
    /** Implementation version of the Python reference. */
    public static final String IMPLEMENTATION_VERSION = "1.0.0";
    /** Default RRF constant. */
    public static final int DEFAULT_K = 60;
    /** Name of the fractal sentence-score view. */
    public static final String FRACTAL_VIEW = "fractal";

    /**
     * {@code views(text, query)}.
     *
     * @param canonical canonical text
     * @param units parsed units
     * @param lanes view name to scores, sorted lane names then {@code fractal}
     */
    public record Views(String canonical, List<Unit> units, Map<String, double[]> lanes) { }

    private RankFusionMix() { }

    /** @return {@code ranking(scores)}: 1-based rank, higher score first, ties by position */
    public static int[] ranking(double[] scores) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            order.add(i);
        }
        order.sort((a, b) -> scores[a] == scores[b] ? Integer.compare(a, b) : scores[a] > scores[b] ? -1 : 1);
        int[] ranks = new int[scores.length];
        for (int r = 0; r < order.size(); r++) {
            ranks[order.get(r)] = r + 1;
        }
        return ranks;
    }

    /** @return {@code rrf(rankings, k)}: per position the exact sum over views of {@code 1/(k + rank)} */
    public static List<Rational> rrf(Map<String, int[]> rankings, int k) {
        if (k <= 0) {
            throw new IllegalArgumentException("k must be positive");
        }
        Set<Integer> lengths = new HashSet<>();
        rankings.values().forEach(r -> lengths.add(r.length));
        if (lengths.size() > 1) {
            throw new IllegalArgumentException("every view must rank the same positions");
        }
        int size = lengths.isEmpty() ? 0 : lengths.iterator().next();
        List<Rational> fused = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            Rational sum = Rational.ZERO;
            for (int[] ranks : rankings.values()) {
                sum = sum.add(Rational.of(1, (long) k + ranks[i]));
            }
            fused.add(sum);
        }
        return fused;
    }

    /** @return {@code views(text, query)}: every view's score of every unit, constant views included */
    public static Views views(String text, String query) {
        CpuSummarizer.FeatureScores scores = CpuSummarizer.unitFeatureScores(text, query);
        Map<String, double[]> lanes = new LinkedHashMap<>(new TreeMap<>(scores.scores()));
        if (!scores.units().isEmpty()) {
            lanes.put(FRACTAL_VIEW, FractalFacets.sentenceScores(scores.units().stream().map(Unit::text).toList()));
        }
        return new Views(scores.canonical(), scores.units(), lanes);
    }

    private static boolean varies(double[] values) {
        for (double v : values) {
            if (v != values[0]) {
                return true;
            }
        }
        return false;
    }

    /** @return {@code _select(units, fused, target)}: best-fused indices, duplicates once, source order */
    static List<Integer> select(List<Unit> units, List<Rational> fused, int target) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer, Rational>comparing(fused::get).reversed().thenComparingInt(i -> i));
        TreeSet<Integer> chosen = new TreeSet<>();
        Set<String> seen = new HashSet<>();
        for (int index : order) {
            if (chosen.size() == target) {
                break;
            }
            if (seen.add(units.get(index).text())) {
                chosen.add(index);
            }
        }
        return new ArrayList<>(chosen);
    }

    /** @return {@code mix(text, query, target, k)} as an insertion-ordered JSON value */
    public static Map<String, Object> mix(String text, String query, int target, int k) {
        if (target < 0) {
            throw new IllegalArgumentException("target must be non-negative");
        }
        Views v = views(text, query);
        Map<String, int[]> ranks = new LinkedHashMap<>();
        v.lanes().forEach((name, values) -> {
            if (varies(values)) {
                ranks.put(name, ranking(values));
            }
        });
        List<Rational> fused = ranks.isEmpty() ? v.units().stream().map(u -> Rational.ZERO).toList() : rrf(ranks, k);
        List<Integer> chosen = select(v.units(), fused, target);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schema", SCHEMA);
        result.put("implementation_version", IMPLEMENTATION_VERSION);
        result.put("status", v.units().isEmpty() ? "EMPTY" : "OK");
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("canonical_sha256", PyJson.sha256Hex(v.canonical()));
        source.put("unit_count", v.units().size());
        result.put("source", source);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("query", query);
        config.put("target", target);
        config.put("k", k);
        config.put("views", new ArrayList<Object>(new TreeSet<>(ranks.keySet())));
        result.put("config", config);
        TreeSet<String> dropped = new TreeSet<>(v.lanes().keySet());
        dropped.removeAll(ranks.keySet());
        result.put("dropped_views", new ArrayList<Object>(dropped));
        List<Object> selected = new ArrayList<>();
        chosen.forEach(i -> selected.add(unitRecord(v.units().get(i), fused.get(i), ranks, i)));
        result.put("selected", selected);
        result.put("summary", String.join("\n", chosen.stream().map(i -> v.units().get(i).text()).toList()));
        result.put("cpu_model_calls", 0);
        result.put("receipt_sha256", PyJson.CANONICAL.sha256(result));
        return result;
    }

    private static Map<String, Object> unitRecord(Unit unit, Rational fused, Map<String, int[]> ranks, int index) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ordinal", unit.ordinal());
        r.put("start", unit.start());
        r.put("end", unit.end());
        r.put("unit_id", unit.unitId());
        r.put("text", unit.text());
        r.put("fused", PyFloat.round(fused.toDouble(), 12));
        Map<String, Object> perView = new LinkedHashMap<>();
        new TreeSet<>(ranks.keySet()).forEach(name -> perView.put(name, ranks.get(name)[index]));
        r.put("ranks", perView);
        return r;
    }

    /** @return {@code compress_hits(query, hits, target, k)}: query-focused mix of each hit's text */
    public static List<Map<String, Object>> compressHits(String query, List<Map<String, Object>> hits, int target,
            int k) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> hit : hits) {
            Object original = hit.getOrDefault("text", "");
            Map<String, Object> receipt = mix(String.valueOf(original), query, target, k);
            Map<String, Object> record = new LinkedHashMap<>(hit);
            record.put("source_text", original);
            record.put("text", receipt.get("summary"));
            List<Object> spans = new ArrayList<>();
            for (Object row : (List<?>) receipt.get("selected")) {
                Map<?, ?> unit = (Map<?, ?>) row;
                spans.add(List.of(unit.get("start"), unit.get("end")));
            }
            Map<String, Object> mixInfo = new LinkedHashMap<>();
            mixInfo.put("receipt_sha256", receipt.get("receipt_sha256"));
            mixInfo.put("spans", spans);
            record.put("mix", mixInfo);
            out.add(record);
        }
        return out;
    }

    /** Runs {@code _self_test()}; returns {@code {"status": "PASS", "receipt_sha256": ...}}. */
    public static Map<String, Object> selfTest() {
        String text = SelfTestFixtures.MIX_SAMPLE;
        Map<String, Object> first = mix(text, "rename Strng", 2, DEFAULT_K);
        Map<String, Object> second = mix(text, "rename Strng", 2, DEFAULT_K);
        CpuSummarizer.check(PyJson.CANONICAL.dumps(first).equals(PyJson.CANONICAL.dumps(second))
                && "OK".equals(first.get("status")), "replay");
        String canonical = views(text, "").canonical();
        for (Object row : (List<?>) first.get("selected")) {
            Map<?, ?> u = (Map<?, ?>) row;
            CpuSummarizer.check(PyText.cpSlice(canonical, (Integer) u.get("start"), (Integer) u.get("end"))
                    .equals(u.get("text")), "span");
        }
        Map<String, int[]> probe = new LinkedHashMap<>();
        probe.put("a", new int[] {1, 2});
        probe.put("b", new int[] {2, 1});
        Rational expected = Rational.of(1, 61).add(Rational.of(1, 62));
        CpuSummarizer.check(rrf(probe, DEFAULT_K).equals(List.of(expected, expected)), "rrf");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "PASS");
        out.put("receipt_sha256", first.get("receipt_sha256"));
        return out;
    }
}

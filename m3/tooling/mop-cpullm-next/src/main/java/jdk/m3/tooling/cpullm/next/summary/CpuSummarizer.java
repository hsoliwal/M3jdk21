// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (summarize_receipt, unit_feature_scores, summarize*);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Canonical deterministic CPU summarizer ({@code cpu_summarizer_final}): ten classical lanes, their
 * weighted ensemble, bounded budgets, contradiction pairs and a content-addressed receipt. Extractive,
 * source-bound, zero model or network calls. Static entry points, as {@code jdk.m3.llm.summary.LuhnSummary}.
 */
public final class CpuSummarizer {
    /** Receipt schema. */
    public static final String SCHEMA = "synexia.cpu-summarizer-final.v1";
    /** Implementation version of the Python reference. */
    public static final String IMPLEMENTATION_VERSION = "1.0.0";
    private static final List<String> DYNAMIC_LANES = List.of("mandatory_preservation", "contradiction_pairing",
            "section_coverage", "kl_coverage_gain", "mmr_redundancy");

    /**
     * {@code unit_feature_scores}: canonical text, units, and per-lane normalised scores plus ensemble.
     *
     * @param canonical canonical text
     * @param units parsed units
     * @param scores lane name to scores (empty when there are no units)
     */
    public record FeatureScores(String canonical, List<Unit> units, Map<String, double[]> scores) { }

    private CpuSummarizer() { }

    /** @return {@code unit_feature_scores(text, query=query)} */
    public static FeatureScores unitFeatureScores(String text, String query) {
        String canonical = UnitParser.canonicalize(text);
        List<Unit> units = UnitParser.parse(canonical);
        if (units.isEmpty()) {
            return new FeatureScores(canonical, units, Map.of());
        }
        FeatureBundle bundle = FeatureBundle.of(units, query, SummaryConfig.DEFAULT_WEIGHTS, Libm.platform());
        return new FeatureScores(canonical, units, bundle.normalized());
    }

    /** @return {@code summarize_receipt(text, ...)} as an insertion-ordered JSON value */
    public static Map<String, Object> summarizeReceipt(String text, SummaryConfig config) {
        String raw = text == null ? "" : text;
        String canonical = UnitParser.canonicalize(raw);
        List<Unit> units = UnitParser.parse(canonical);
        Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("schema", SCHEMA);
        packet.put("implementation_version", IMPLEMENTATION_VERSION);
        packet.put("status", "EMPTY");
        packet.put("source", source(raw, canonical, units.size()));
        packet.put("config", config.toJson());
        if (units.isEmpty()) {
            return emptyPacket(packet, config);
        }
        int maxUnits = config.target();
        if (config.ratio().isPresent()) {
            maxUnits = Math.min(maxUnits, Math.max(1, (int) Math.ceil(units.size() * config.ratio().getAsDouble())));
        }
        FeatureBundle features = FeatureBundle.of(units, config.query(), config.weights(), Libm.platform());
        Ensemble selection = new Ensemble(units, features, config, maxUnits, Libm.platform());
        selection.select();
        return ReceiptRows.complete(packet, selection, config);
    }

    private static Map<String, Object> source(String raw, String canonical, int unitCount) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("raw_sha256", PyJson.sha256Hex(raw));
        source.put("canonical_sha256", PyJson.sha256Hex(canonical));
        source.put("raw_chars", PyText.cpLen(raw));
        source.put("canonical_chars", PyText.cpLen(canonical));
        source.put("canonical_bytes", canonical.getBytes(StandardCharsets.UTF_8).length);
        source.put("unit_count", unitCount);
        return source;
    }

    static Map<String, Object> algorithms(SummaryConfig config) {
        Map<String, Object> algorithms = new LinkedHashMap<>();
        algorithms.put("static_lanes", new ArrayList<Object>(config.weights().keySet()));
        algorithms.put("dynamic_lanes", new ArrayList<Object>(DYNAMIC_LANES));
        algorithms.put("excluded_from_core", List.of());
        return algorithms;
    }

    private static Map<String, Object> emptyPacket(Map<String, Object> packet, SummaryConfig config) {
        packet.put("summary", "");
        packet.put("summary_bytes", 0);
        packet.put("summary_sha256", PyJson.sha256Hex(""));
        packet.put("selected_count", 0);
        packet.put("selected", List.of());
        packet.put("omitted_mandatory", List.of());
        packet.put("contradictions", List.of());
        packet.put("algorithms", algorithms(config));
        packet.put("cpu_model_calls", 0);
        packet.put("receipt_sha256", PyJson.CANONICAL.sha256(packet));
        return packet;
    }

    /** @return {@code summarize(text, target=..., size_bytes=..., ratio=..., query=...)}: the summary text */
    public static String summarize(String text, int target, OptionalInt sizeBytes, OptionalDouble ratio,
            String query) {
        return (String) summarizeReceipt(text, SummaryConfig.of(target, sizeBytes, ratio, query)).get("summary");
    }

    /** @return {@code summarize_text(text)} with Python defaults ({@code target=9}) */
    public static String summarizeText(String text) {
        return summarize(text, 9, OptionalInt.empty(), OptionalDouble.empty(), "");
    }

    /** @return {@code summarize_to_size(text, size_bytes)} */
    public static String summarizeToSize(String text, int sizeBytes) {
        return summarize(text, 9, OptionalInt.of(sizeBytes), OptionalDouble.empty(), "");
    }

    /** @return {@code _self_test()} result, in Python key order before canonical sorting */
    public static Map<String, Object> selfTest() {
        String sample = SelfTestFixtures.FINAL_SAMPLE;
        SummaryConfig config = SummaryConfig.of(8, OptionalInt.empty(), OptionalDouble.empty(),
                "publication verification failure");
        Map<String, Object> first = summarizeReceipt(sample, config);
        Map<String, Object> second = summarizeReceipt(sample, config);
        check(PyJson.CANONICAL.dumps(first).equals(PyJson.CANONICAL.dumps(second)), "same-process replay drift");
        check(Integer.valueOf(0).equals(first.get("cpu_model_calls")), "cpu_model_calls");
        Map<String, Object> withoutReceipt = new LinkedHashMap<>(first);
        withoutReceipt.remove("receipt_sha256");
        check(first.get("receipt_sha256").equals(PyJson.CANONICAL.sha256(withoutReceipt)), "receipt");
        String summary = (String) first.get("summary");
        check(summary.contains("MUST verify") && summary.contains("MUST NOT publish")
                && summary.contains("FAILED at 14:32"), "mandatory units");
        check(!((List<?>) first.get("contradictions")).isEmpty(), "negation contradiction was not preserved");
        String canonical = UnitParser.canonicalize(sample);
        for (Object row : (List<?>) first.get("selected")) {
            Map<?, ?> r = (Map<?, ?>) row;
            check(Boolean.TRUE.equals(r.get("partial_unit")) || PyText.cpSlice(canonical, (Integer) r.get("start"),
                    (Integer) r.get("end")).equals(r.get("text")), "span");
        }
        Map<String, Object> bounded = summarizeReceipt(sample, SummaryConfig.of(20, OptionalInt.of(180),
                OptionalDouble.empty(), ""));
        check((Integer) bounded.get("summary_bytes") <= 180, "bounded bytes");
        check(List.of("OK", "BUDGET_CONFLICT", "PARTIAL_BYTE_PREFIX").contains(bounded.get("status")), "status");
        Map<String, Object> empty = summarizeReceipt("", SummaryConfig.of(3, OptionalInt.empty(),
                OptionalDouble.empty(), ""));
        check("EMPTY".equals(empty.get("status")) && "".equals(empty.get("summary")), "empty");
        structuralSelfTest();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("selected", first.get("selected_count"));
        out.put("contradictions", ((List<?>) first.get("contradictions")).size());
        out.put("bounded_status", bounded.get("status"));
        out.put("bounded_bytes", bounded.get("summary_bytes"));
        out.put("receipt_sha256", first.get("receipt_sha256"));
        return out;
    }

    private static void structuralSelfTest() {
        List<Unit> structural = UnitParser.parse(
                "0) ROLE\n====\nRole prose.\n\n1. First list item.\n2. Second list item.\n\n0.1 Detail\nDetail prose.\n");
        check(structural.stream().anyMatch(u -> "heading".equals(u.kind()) && "0)".equals(u.marker())), "0)");
        check(structural.stream().filter(u -> "bullet".equals(u.kind())).count() == 2, "bullets");
        check(structural.stream().anyMatch(u -> "heading".equals(u.kind()) && "0.1".equals(u.marker())), "0.1");
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

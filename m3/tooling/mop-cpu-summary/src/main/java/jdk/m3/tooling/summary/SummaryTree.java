// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Translated from cpu_summarize_fractal.py (LevelSummary, build_summary_tree, run_self_test);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.summary;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bounded fan-in tree of extractive summaries ({@code build_summary_tree}).
 *
 * @param summary final summary
 * @param levels per-level records ({@code LevelSummary.to_json})
 * @param leaves leaf records
 */
public record SummaryTree(String summary, List<Object> levels, List<Object> leaves) {

    /** @return {@code build_summary_tree(chunks, target_ratio, min_chunk_chars, max_depth, max_leaves)} */
    public static SummaryTree build(List<String> chunks, double targetRatio, int minChunkChars, int maxDepth,
            int maxLeaves) {
        if (chunks.isEmpty()) {
            return new SummaryTree("", List.of(), List.of());
        }
        List<Object> leaves = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Object> leaf = new LinkedHashMap<>();
            leaf.put("index", i);
            leaf.put("text", chunks.get(i));
            leaf.put("chars", PyText.cpLen(chunks.get(i)));
            leaf.put("hash", PyJson.sha256Hex(chunks.get(i)));
            leaves.add(leaf);
        }
        List<String> current = new ArrayList<>(chunks);
        List<Object> levels = new ArrayList<>();
        for (int depth = 0; ; depth++) {
            if (current.size() <= maxLeaves || depth >= maxDepth) {
                String summary = FractalSummarizer.extractiveSummary(String.join("\n", current), targetRatio,
                        minChunkChars);
                return new SummaryTree(summary, levels, leaves);
            }
            int groupSize = Math.max(1, (int) Math.ceil((double) current.size() / maxLeaves));
            List<String> next = new ArrayList<>();
            double parentRatio = targetRatio * 1.6 < 0.72 ? targetRatio * 1.6 : 0.72;
            for (int g = 0; g < current.size(); g += groupSize) {
                String joined = String.join("\n\n", current.subList(g, Math.min(current.size(), g + groupSize)));
                String parent = FractalSummarizer.extractiveSummary(joined, parentRatio, minChunkChars);
                next.add(parent.isEmpty() ? PyText.cpPrefix(joined, minChunkChars) : parent);
            }
            levels.add(level(depth, current, next));
            current = next;
        }
    }

    private static Map<String, Object> level(int depth, List<String> current, List<String> next) {
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("depth", depth);
        level.put("chunks_in", current.size());
        level.put("chunks_out", next.size());
        level.put("chars_in", current.stream().mapToInt(PyText::cpLen).sum());
        level.put("chars_out", next.stream().mapToInt(PyText::cpLen).sum());
        level.put("summary", String.join(" | ", next));
        level.put("summary_hash", PyJson.sha256Hex(String.join("\n", next)));
        return level;
    }

    /** Runs {@code run_self_test()}; returns its printed JSON object (insertion order). */
    public static Map<String, Object> selfTest() {
        String sample = SelfTestFixtures.FRACTAL_SAMPLE;
        Map<String, Object> a = FractalSummarizer.runSummarize(sample, options("heading"));
        Map<String, Object> b = FractalSummarizer.runSummarize(sample, options("heading"));
        Map<String, Object> c = FractalSummarizer.runSummarize(sample, options("sentence,numbered"));
        Map<String, Object> d = FractalSummarizer.runSummarize(sample, options("tag"));
        CpuSummarizer.check(a.get("summary").equals(b.get("summary")), "self-test failed: non-deterministic output");
        CpuSummarizer.check(!"".equals(c.get("summary")), "self-test failed: composite boundary produced empty summary");
        CpuSummarizer.check(!"".equals(d.get("summary")), "self-test failed: tag boundary produced empty output");
        List<String> longChunks = FractalSummarizer.chunkByMode("x".repeat(5000), "sentence", null, 200, 800);
        CpuSummarizer.check(longChunks.stream().noneMatch(ch -> PyText.cpLen(ch) > 800),
                "self-test failed: long token overflowed max chunk size");
        CpuSummarizer.check(!((List<?>) a.get("levels")).isEmpty()
                || PyText.cpLen(FractalChunker.normalizeText(sample)) <= 800,
                "self-test failed: fan-in path should emit levels on longer text");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("self_test", "ok");
        out.put("summary_chars", a.get("summary_chars"));
        return out;
    }

    private static FractalSummarizer.Options options(String boundary) {
        return new FractalSummarizer.Options(0.35, boundary, null, 5, 6, 120, 500, true);
    }
}

// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/SummaryTree.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
// Translated from cpu_summarize_fractal.py (LevelSummary, build_summary_tree, run_self_test);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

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
}

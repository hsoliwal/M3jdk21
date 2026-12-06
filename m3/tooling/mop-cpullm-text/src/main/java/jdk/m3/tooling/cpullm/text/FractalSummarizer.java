// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/FractalSummarizer.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
// Translated from cpu_summarize_fractal.py (chunk_by_mode, extractive_summary, build_summary_tree,
// run_summarize, summarize*); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Fractal (chunk-tree) CPU summarizer: boundary-driven leaves, bounded fan-in levels of extractive
 * parent summaries, and a final extractive pass ({@code cpu_summarize_fractal}).
 */
public final class FractalSummarizer {
    private FractalSummarizer() { }

    /**
     * {@code run_summarize} parameters.
     *
     * @param targetRatio target ratio
     * @param boundary boundary mode text as given
     * @param separator separator token or {@code null}
     * @param maxDepth maximum fan-in depth
     * @param maxLeaves maximum leaves per level
     * @param minChunkChars minimum chunk characters
     * @param maxChunkChars maximum chunk characters
     * @param dedupe deduplicate identical chunks
     */
    public record Options(double targetRatio, String boundary, String separator, int maxDepth, int maxLeaves,
            int minChunkChars, int maxChunkChars, boolean dedupe) {
        /** @return the CLI defaults ({@code --ratio 0.28 --boundary auto ...}) */
        public static Options defaults() {
            return new Options(0.28, "auto", null, 6, 12, 240, 2200, true);
        }
    }

    /** @return {@code chunk_by_mode(text, mode, separator, min_chunk_chars, max_chunk_chars)} */
    public static List<String> chunkByMode(String text, String mode, String separator, int minChars, int maxChars) {
        String normalized = FractalChunker.normalizeText(text);
        if (normalized.isEmpty()) {
            return List.of();
        }
        String nm = FractalChunker.normalizeBoundaryModes(mode);
        if (nm.contains(",")) {
            if (PyText.split(nm, ",").contains("separator")) {
                nm = "separator";
            } else {
                return viaBoundaries(normalized, nm, minChars, maxChars);
            }
        }
        if ("all".equals(nm)) {
            return viaBoundaries(normalized, "heading,numbered,bullet,paragraph,sentence,tag", minChars, maxChars);
        }
        if ("sentence".equals(nm) || "tag".equals(nm)) {
            return viaBoundaries(normalized, nm, minChars, maxChars);
        }
        if ("none".equals(nm)) {
            throw new IllegalStateException("cannot access local variable 'index' where it is not associated with a"
                    + " value (Python UnboundLocalError reproduced for boundary 'none')");
        }
        List<Integer> index;
        if ("auto".equals(nm)) {
            index = autoIndex(normalized, maxChars);
        } else {
            index = FractalChunker.boundaryIndices(normalized, nm, separator);
        }
        List<String> lines = PyText.splitlines(normalized, false);
        List<String> parts = new ArrayList<>();
        for (int k = 0; k + 1 < index.size(); k++) {
            int from = Math.min(index.get(k), lines.size());
            int to = Math.max(from, Math.min(index.get(k + 1), lines.size()));
            String part = PyText.strip(String.join("\n", lines.subList(from, to)));
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        List<String> seed = parts.isEmpty() ? List.of(normalized) : parts;
        List<String> merged = FractalChunker.chunkFromUnits(seed, minChars, maxChars);
        return merged.isEmpty() ? List.of(normalized) : merged;
    }

    private static List<Integer> autoIndex(String normalized, int maxChars) {
        List<Integer> index = FractalChunker.boundaryIndices(normalized, "heading", null);
        for (String mode : List.of("numbered", "bullet", "blankline")) {
            if (index.size() > 2) {
                break;
            }
            index = FractalChunker.boundaryIndices(normalized, mode, null);
        }
        if (index.size() <= 2 && PyText.cpLen(normalized) > maxChars) {
            index = List.of(0, PyText.cpLen(normalized));
        }
        return index;
    }

    private static List<String> viaBoundaries(String normalized, String modes, int minChars, int maxChars) {
        List<String> units = TextUnits.splitByBoundaries(normalized, modes, false, false).units().stream()
                .map(PyText::strip).filter(u -> !u.isEmpty()).toList();
        return FractalChunker.chunkFromUnits(units.isEmpty() ? List.of(normalized) : units, minChars, maxChars);
    }

    /** @return {@code dedupe_chunks(chunks, enabled)} */
    public static List<String> dedupeChunks(List<String> chunks, boolean enabled) {
        if (!enabled) {
            return List.copyOf(chunks);
        }
        Set<String> seen = new LinkedHashSet<>();
        chunks.stream().filter(c -> !c.isEmpty()).forEach(seen::add);
        return List.copyOf(seen);
    }

    /** @return {@code extractive_summary(text, target_ratio, min_chars=...)} */
    public static String extractiveSummary(String text, double targetRatio, int minChars) {
        String normalized = FractalChunker.normalizeText(text);
        if (normalized.isEmpty()) {
            return "";
        }
        List<String> sentences = FractalChunker.splitSentences(normalized);
        int length = PyText.cpLen(normalized);
        int target = Math.max(minChars, (int) (length * targetRatio));
        if (sentences.size() == 1) {
            return length > target ? PyText.cpPrefix(normalized, Math.max(1, target)) : normalized;
        }
        double[] scores = FractalFacets.sentenceScores(sentences);
        List<Integer> indexed = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            indexed.add(i);
        }
        indexed.sort(Comparator.<Integer>comparingDouble(i -> -scores[i]).thenComparingInt(i -> i));
        TreeSet<Integer> selected = new TreeSet<>();
        int used = 0;
        for (int i : indexed) {
            if (used >= target && !selected.isEmpty()) {
                break;
            }
            if (scores[i] <= 0.0) {
                continue;
            }
            selected.add(i);
            used = selected.stream().mapToInt(j -> PyText.cpLen(sentences.get(j))).sum();
        }
        if (selected.isEmpty()) {
            selected.add(0);
        }
        return PyText.strip(String.join(" ", selected.stream().map(sentences::get).toList()));
    }

    /** @return {@code run_summarize(source_text, ...)} as an insertion-ordered JSON value */
    public static Map<String, Object> runSummarize(String sourceText, Options o) {
        List<String> chunks = dedupeChunks(chunkByMode(sourceText, o.boundary(), o.separator(), o.minChunkChars(),
                o.maxChunkChars()), o.dedupe());
        if (chunks.isEmpty()) {
            chunks = List.of(FractalChunker.normalizeText(sourceText));
        }
        int maxLeaves = Math.max(1, o.maxLeaves());
        int maxDepth = Math.max(1, o.maxDepth());
        SummaryTree tree = SummaryTree.build(chunks, o.targetRatio(), o.minChunkChars(), maxDepth, maxLeaves);
        int sourceChars = PyText.cpLen(FractalChunker.normalizeText(sourceText));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", tree.summary());
        result.put("summary_chars", PyText.cpLen(tree.summary()));
        result.put("source_chars", sourceChars);
        result.put("summary_ratio", (double) PyText.cpLen(tree.summary()) / Math.max(1, sourceChars));
        result.put("configured_ratio", o.targetRatio());
        result.put("boundary", o.boundary());
        result.put("separator", o.separator());
        result.put("max_depth", maxDepth);
        result.put("max_leaves", maxLeaves);
        result.put("min_chunk_chars", o.minChunkChars());
        result.put("max_chunk_chars", o.maxChunkChars());
        result.put("dedupe", o.dedupe());
        result.put("leaves", tree.leaves());
        result.put("levels", tree.levels());
        return result;
    }

    /** @return {@code summarize(text, target=9, chunk=2200, ...)} with Python defaults */
    public static String summarize(String text, int target) {
        return summarize(text, target, 2200, "auto");
    }

    /**
     * {@code summarize(text, target=target, chunk=chunk, boundary=boundary)} with the remaining Python
     * defaults ({@code separator=None, dedupe=True, max_depth=6, max_leaves=12, min_chunk_chars=240,
     * max_chunk_chars=None}). Added in this copy: the original port fixed {@code chunk} and {@code boundary}.
     *
     * @param text source text
     * @param target target sentence count
     * @param chunk chunk size
     * @param boundary boundary mode text
     * @return the summary
     */
    public static String summarize(String text, int target, int chunk, String boundary) {
        String normalized = FractalChunker.normalizeText(text);
        if (normalized.isEmpty()) {
            return "";
        }
        int t = Math.max(1, target);
        int c = chunk < 1 ? 2200 : chunk;
        int minChunkChars = 240;
        int maxChunkChars = Math.max(c, minChunkChars);
        int sentenceCount = Math.max(1, FractalChunker.splitSentences(normalized).size());
        double ratio = Math.max(0.05, Math.min(0.95, (double) t / sentenceCount));
        Options o = new Options(ratio, boundary, null, 6, 12, minChunkChars, maxChunkChars, true);
        return (String) runSummarize(normalized, o).get("summary");
    }

    /** @return {@code summarize_to_size(text, size_bytes)} with Python defaults */
    public static String summarizeToSize(String text, int sizeBytes) {
        return summarizeToSize(text, sizeBytes, "auto", null);
    }

    /**
     * {@code summarize_to_size(text, size_bytes, boundary=boundary, max_chunk_chars=maxChunkChars)} with the
     * remaining Python defaults. Added in this copy: the original port fixed {@code boundary} and
     * {@code max_chunk_chars}.
     *
     * @param text source text
     * @param sizeBytes UTF-8 byte budget
     * @param boundary boundary mode text
     * @param maxChunkChars {@code max_chunk_chars}, or {@code null} for Python's {@code None}
     * @return the summary
     */
    public static String summarizeToSize(String text, int sizeBytes, String boundary, Integer maxChunkChars) {
        String normalized = FractalChunker.normalizeText(text);
        if (normalized.isEmpty() || sizeBytes <= 0) {
            return "";
        }
        int sourceBytes = normalized.getBytes(StandardCharsets.UTF_8).length;
        if (sourceBytes <= sizeBytes) {
            return normalized;
        }
        int minChunkChars = 240;
        int maxChars = maxChunkChars == null || maxChunkChars < minChunkChars ? Math.max(2200, minChunkChars)
                : maxChunkChars;
        double ratio = Math.max(0.01, Math.min(0.95, (double) sizeBytes / Math.max(1, sourceBytes)));
        String out = (String) runSummarize(normalized, new Options(ratio, boundary, null, 6, 12, minChunkChars,
                maxChars, true)).get("summary");
        if (out.getBytes(StandardCharsets.UTF_8).length <= sizeBytes) {
            return out;
        }
        return PyText.strip(utf8Prefix(out, sizeBytes));
    }

    /** {@code text.encode("utf-8")[:maxBytes].decode("utf-8", "ignore")} (copied from ReceiptRows). */
    static String utf8Prefix(String text, int maxBytes) {
        if (maxBytes <= 0) {
            return "";
        }
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length <= maxBytes) {
            return text;
        }
        int end = maxBytes;
        while (end > 0 && (raw[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(raw, 0, end, StandardCharsets.UTF_8);
    }
}

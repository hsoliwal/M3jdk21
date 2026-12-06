// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from branch mop/cpu-summary-java-20261206 (edbbd81d0b4), m3/tooling/mop-cpu-summary/.../summary/FractalChunker.java;
// package renamed for this self-contained tool; behaviour unchanged unless noted below.
// Translated from cpu_summarize_fractal.py (boundary modes and chunking); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import static jdk.m3.tooling.cpullm.text.PyRegex.D;
import static jdk.m3.tooling.cpullm.text.PyRegex.S;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Boundary-mode chunking of {@code cpu_summarize_fractal} ({@code chunk_by_mode} and helpers). */
public final class FractalChunker {
    static final Set<String> KNOWN_BOUNDARIES = Set.of("auto", "heading", "numbered", "bullet", "paragraph",
            "sentence", "tag", "separator", "blankline", "none", "all");
    static final Map<String, String> ALIASES = Map.ofEntries(Map.entry("sentences", "sentence"),
            Map.entry("paras", "paragraph"), Map.entry("sentence", "sentence"), Map.entry("paragraphs", "paragraph"),
            Map.entry("para", "paragraph"), Map.entry("bullets", "bullet"), Map.entry("numberedlist", "numbered"),
            Map.entry("headings", "heading"), Map.entry("auto", "auto"), Map.entry("all", "all"),
            Map.entry("none", "none"), Map.entry("separator", "separator"), Map.entry("blankline", "blankline"),
            Map.entry("tag", "tag"));
    static final Pattern SENTENCE_SPLIT = PyRegex.compile("(?<=[.!?])" + S + "+|\\n+");
    static final Pattern HEADING_LINE = Pattern.compile("^" + S + "{0,8}(?:#{1,6}" + S
            + "+|[A-Z][A-Za-z0-9 .,'\"()\\-_:;]{3,})$", Pattern.UNIX_LINES | Pattern.MULTILINE);
    static final Pattern NUMBERED_LINE = PyRegex.compile("^" + S + "*" + D + "+[\\.\\)]" + S + "+");
    static final Pattern BULLET_LINE = PyRegex.compile("^" + S + "*[-*+]" + S + "+");

    private FractalChunker() { }

    /** @return {@code _normalize_text(text)}: CR/CRLF to LF, stripped */
    public static String normalizeText(String text) {
        return PyText.strip(text.replace("\r\n", "\n").replace('\r', '\n'));
    }

    /** @return {@code split_sentences(text)} */
    public static List<String> splitSentences(String text) {
        return PyRegex.split(SENTENCE_SPLIT, text).stream().map(PyText::strip).filter(s -> !s.isEmpty()).toList();
    }

    /** @return {@code _normalize_boundary_modes(raw, allow_multi=True)} */
    public static String normalizeBoundaryModes(String raw) {
        String value = raw == null ? "" : PyText.lower(PyText.strip(raw));
        if (value.isEmpty()) {
            return "auto";
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (String piece : PyText.split(value.replace(";", ","), ",")) {
            String p = PyText.strip(piece);
            if (p.isEmpty()) {
                continue;
            }
            p = PyText.strip(p).replace(" ", "");
            String token = ALIASES.getOrDefault(p, p);
            if ("all".equals(token) || "none".equals(token) || "auto".equals(token)) {
                return token;
            }
            if (KNOWN_BOUNDARIES.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens.isEmpty() ? "auto" : String.join(",", tokens);
    }

    /** @return {@code _hard_wrap_unit(text, max_len)} (lengths in code points) */
    public static List<String> hardWrap(String text, int maxLen) {
        String clean = PyText.strip(text);
        List<String> words = PyText.splitWhitespace(clean);
        if (clean.isEmpty() || maxLen <= 0 || words.isEmpty()) {
            return List.of(clean);
        }
        List<String> out = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int curLen = 0;
        for (String word : words) {
            int len = PyText.cpLen(word);
            if (!current.isEmpty() && curLen + 1 + len <= maxLen) {
                current.add(word);
                curLen += 1 + len;
                continue;
            }
            if (!current.isEmpty()) {
                out.add(String.join(" ", current));
            }
            current = new ArrayList<>(List.of(word));
            curLen = len;
            if (len > maxLen) {
                for (int i = 0; i < len; i += maxLen) {
                    out.add(PyText.cpSlice(word, i, i + maxLen));
                }
                current = new ArrayList<>();
                curLen = 0;
            }
        }
        if (!current.isEmpty()) {
            out.add(String.join(" ", current));
        }
        return out.isEmpty() ? List.of(clean) : out;
    }

    /** @return {@code _chunk_text_blocks(blocks, min, max)} */
    static List<String> chunkTextBlocks(List<String> blocks, int maxChars) {
        List<String> chunks = new ArrayList<>();
        for (String raw : blocks) {
            String block = PyText.strip(raw);
            if (block.isEmpty()) {
                continue;
            }
            if (PyText.cpLen(block) <= maxChars) {
                chunks.add(block);
                continue;
            }
            List<String> current = new ArrayList<>();
            int curLen = 0;
            for (String sentence : splitSentences(block)) {
                int len = PyText.cpLen(sentence);
                if (len > maxChars) {
                    flushJoined(chunks, current);
                    curLen = 0;
                    chunks.addAll(hardWrap(sentence, maxChars));
                    continue;
                }
                int add = len + (current.isEmpty() ? 0 : 1);
                if (curLen + add > maxChars && !current.isEmpty()) {
                    flushJoined(chunks, current);
                    current.add(sentence);
                    curLen = len;
                } else {
                    current.add(sentence);
                    curLen += add;
                }
            }
            flushJoined(chunks, current);
        }
        return chunks;
    }

    private static void flushJoined(List<String> chunks, List<String> current) {
        if (!current.isEmpty()) {
            String chunk = PyText.strip(String.join(" ", current));
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            current.clear();
        }
    }

    /** @return {@code _chunk_from_units(units, min, max)} */
    public static List<String> chunkFromUnits(List<String> units, int minChars, int maxChars) {
        List<String> merged = new ArrayList<>();
        for (String chunk : chunkTextBlocks(units, maxChars)) {
            int last = merged.size() - 1;
            if (last >= 0 && PyText.cpLen(merged.get(last)) + PyText.cpLen(chunk) <= maxChars
                    && PyText.cpLen(chunk) < minChars) {
                merged.set(last, PyText.strip(merged.get(last) + " " + chunk));
                continue;
            }
            merged.add(chunk);
        }
        return merged;
    }

    /** @return {@code _boundary_indices(text, mode, separator)} (line indices) */
    public static List<Integer> boundaryIndices(String text, String mode, String separator) {
        List<String> lines = PyText.splitlines(text, false);
        List<Integer> idx = new ArrayList<>(List.of(0));
        Pattern pat = switch (mode) {
            case "heading" -> HEADING_LINE;
            case "numbered" -> NUMBERED_LINE;
            case "bullet" -> BULLET_LINE;
            default -> null;
        };
        if ("separator".equals(mode)) {
            String sep = separator == null || separator.isEmpty() ? "==========" : separator;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains(sep) && i > idx.get(idx.size() - 1)) {
                    idx.add(i);
                }
            }
        } else if ("blankline".equals(mode) || "paragraph".equals(mode)) {
            blankPass(lines, idx);
        } else if (pat == null) {
            return idx;
        }
        if (pat != null) {
            for (int i = 1; i < lines.size(); i++) {
                if (pat.matcher(lines.get(i)).find()) {
                    idx.add(i);
                }
            }
        }
        if ("blankline".equals(mode) || "paragraph".equals(mode)) {
            blankPass(lines, idx);
        }
        idx.add(lines.size());
        return List.copyOf(new LinkedHashSet<>(idx));
    }

    private static void blankPass(List<String> lines, List<Integer> idx) {
        for (int i = 0; i < lines.size(); i++) {
            if (PyText.isBlank(lines.get(i)) && i > idx.get(idx.size() - 1)) {
                idx.add(i + 1);
            }
        }
    }
}

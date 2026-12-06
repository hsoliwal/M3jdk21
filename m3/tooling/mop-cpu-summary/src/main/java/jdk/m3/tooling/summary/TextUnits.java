// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Translated from cpu_summary_boundaries.py; Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.summary;

import static jdk.m3.tooling.summary.PyRegex.D;
import static jdk.m3.tooling.summary.PyRegex.S;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Deterministic boundary-driven text units ({@code cpu_summary_boundaries}). */
public final class TextUnits {
    static final Pattern TITLE_HEADER = PyRegex.compile("^" + S + "{0,3}(?<hashes>#{1,6})" + S + "+(?<title>.*)");
    static final Pattern NUMBERED_ITEM = PyRegex.compile("^" + S + "*(?<marker>(?:" + D + "+[.)]|" + D
            + "+\\)|[A-Za-z]\\.|[ivxIVX]+\\.)" + S + "+)(?<text>.+)");
    static final Pattern BULLET_ITEM = PyRegex.compile("^" + S + "*(?<marker>[-*+\u2022])" + S + "+(?<text>.+)");
    static final Pattern LIST_MARKER = PyRegex.compile("^" + S + "*(?<marker>(?:\\[[^\\]]+\\]|[0-9]+[.)]|" + D
            + "+\\)|[a-zA-Z]\\.|[-*+\u2022])" + S + "+)(?<text>.+)");
    static final Pattern TAG_START = PyRegex.compile("\\[(?<name>[^\\]\\r\\n]+)\\]");
    static final Pattern SENTENCE = PyRegex.compile("(?<=[.!?])" + S + "+(?=[A-Z0-9])");
    static final Pattern WS_RUN = PyRegex.compile(S + "+");
    /** {@code BOUNDARY_ORDER}. */
    public static final List<String> BOUNDARY_ORDER = List.of("heading", "numbered", "bullet", "paragraph",
            "sentence", "tag");

    /**
     * Result of {@code split_by_boundaries}.
     *
     * @param units normalized unit texts
     * @param records per-unit records when requested, else empty
     * @param plan the plan dictionary
     */
    public record Split(List<String> units, List<Map<String, Object>> records, Map<String, Object> plan) {
        /** @return {@code units} or {@code records}, as {@code split_by_boundaries} returns them */
        public List<?> unitsOrRecords(boolean returnRecords) {
            return returnRecords ? records : units;
        }
    }

    /**
     * One {@code [Name] tail} entry.
     *
     * @param name tag name
     * @param tail text after the tag
     * @param full {@code [name] tail}
     */
    public record TagEntry(String name, String tail, String full) { }

    private record Spec(String raw, String boundary, String marker) { }

    private TextUnits() { }

    /** @return {@code _norm(text)}: stripped, whitespace runs collapsed to one space */
    public static String norm(String text) {
        return WS_RUN.matcher(PyText.strip(text == null ? "" : text)).replaceAll(" ");
    }

    /** @return {@code parse_boundaries(raw)} */
    public static List<String> parseBoundaries(String raw) {
        Set<String> modes = new LinkedHashSet<>();
        if (raw != null && !raw.isEmpty()) {
            for (String piece : PyText.split(raw, ",")) {
                String item = PyText.lower(PyText.strip(piece));
                if (piece.isEmpty() || item.isEmpty()) {
                    continue;
                }
                if ("all".equals(item)) {
                    modes.addAll(BOUNDARY_ORDER);
                } else if (BOUNDARY_ORDER.contains(item)) {
                    modes.add(item);
                }
            }
        }
        if (modes.isEmpty() || modes.equals(Set.of("sentence"))) {
            return List.of("sentence");
        }
        return BOUNDARY_ORDER.stream().filter(modes::contains).toList();
    }

    /** @return {@code split_tagged_line(line)} */
    public static List<TagEntry> splitTaggedLine(String line) {
        String s = line == null ? "" : line;
        List<int[]> matches = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Matcher m = TAG_START.matcher(s);
        while (m.find()) {
            matches.add(new int[] {m.start(), m.end()});
            names.add(m.group("name"));
        }
        if (matches.isEmpty() || !PyText.isBlank(s.substring(0, matches.get(0)[0]))) {
            return List.of();
        }
        List<TagEntry> entries = new ArrayList<>();
        for (int i = 0; i < matches.size(); i++) {
            int end = i + 1 < matches.size() ? matches.get(i + 1)[0] : s.length();
            String name = PyText.strip(names.get(i));
            String tail = PyText.strip(s.substring(matches.get(i)[1], end));
            entries.add(new TagEntry(name, tail, "[" + name + "]" + (tail.isEmpty() ? "" : " " + tail)));
        }
        return entries;
    }

    /** @return {@code split_by_boundaries(text, raw_boundaries, preserve_markers, return_records)} */
    public static Split splitByBoundaries(String text, String rawBoundaries, boolean preserveMarkers,
            boolean returnRecords) {
        String source = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n');
        Set<String> modes = new LinkedHashSet<>(parseBoundaries(rawBoundaries));
        List<Spec> specs = new ArrayList<>();
        if (modes.equals(Set.of("sentence"))) {
            if (!source.isEmpty()) {
                PyRegex.split(SENTENCE, source).stream().filter(u -> !norm(u).isEmpty())
                        .forEach(u -> specs.add(new Spec(u, "sentence", null)));
            }
            return finalizeUnits(source, specs, rawBoundaries, preserveMarkers, returnRecords);
        }
        List<String> block = new ArrayList<>();
        for (String rawLine : PyText.split(source, "\n")) {
            lineSpecs(PyText.strip(rawLine), modes, preserveMarkers, specs, block);
        }
        flush(specs, block);
        if (specs.isEmpty() && !PyText.isBlank(source)) {
            specs.add(new Spec(source, "raw", null));
        }
        return finalizeUnits(source, specs, rawBoundaries, preserveMarkers, returnRecords);
    }

    private static void flush(List<Spec> specs, List<String> block) {
        if (!block.isEmpty()) {
            specs.add(new Spec(String.join(" ", block), "paragraph", null));
            block.clear();
        }
    }

    private static void lineSpecs(String line, Set<String> modes, boolean preserve, List<Spec> specs,
            List<String> block) {
        if (line.isEmpty()) {
            if (modes.contains("paragraph")) {
                flush(specs, block);
            }
            return;
        }
        List<TagEntry> tagged = modes.contains("tag") ? splitTaggedLine(line) : List.of();
        if (!tagged.isEmpty()) {
            if (modes.contains("paragraph")) {
                flush(specs, block);
            }
            for (TagEntry e : tagged) {
                String unit = preserve ? e.full() : "Tag: " + e.name() + (e.tail().isEmpty() ? "" : " - " + e.tail());
                specs.add(new Spec(unit, "tag", e.name()));
            }
            return;
        }
        if (structural(line, modes, preserve, specs, block)) {
            return;
        }
        if (modes.contains("sentence")) {
            for (String sent : PyRegex.split(SENTENCE, line)) {
                String value = norm(sent);
                if (!value.isEmpty()) {
                    specs.add(new Spec(value, "sentence", null));
                }
            }
        } else {
            block.add(line);
        }
    }

    private static boolean structural(String line, Set<String> modes, boolean preserve, List<Spec> specs,
            List<String> block) {
        Matcher header = TITLE_HEADER.matcher(line);
        if (header.lookingAt() && modes.contains("heading")) {
            flush(specs, block);
            String title = PyText.strip(header.group("title"));
            String marker = PyText.strip(header.group("hashes"));
            if (!title.isEmpty()) {
                specs.add(new Spec(preserve ? marker + " " + title : "Heading: " + title, "heading", null));
            }
            return true;
        }
        Matcher numbered = NUMBERED_ITEM.matcher(line);
        boolean isNumbered = numbered.lookingAt();
        if (isNumbered && modes.contains("numbered")) {
            return item(numbered, "numbered", preserve, specs, block);
        }
        Matcher bullet = BULLET_ITEM.matcher(line);
        boolean isBullet = bullet.lookingAt();
        if (isBullet && modes.contains("bullet")) {
            return item(bullet, "bullet", preserve, specs, block);
        }
        Matcher list = LIST_MARKER.matcher(line);
        if (list.lookingAt() && modes.contains("bullet") && !isNumbered && !isBullet) {
            return item(list, "bullet", preserve, specs, block);
        }
        return false;
    }

    private static boolean item(Matcher m, String boundary, boolean preserve, List<Spec> specs, List<String> block) {
        flush(specs, block);
        String marker = PyText.strip(m.group("marker"));
        String item = PyText.strip(m.group("text"));
        if (!item.isEmpty()) {
            specs.add(new Spec(preserve ? marker + " " + item : item, boundary, marker));
        }
        return true;
    }

    private static Split finalizeUnits(String source, List<Spec> specs, String rawBoundaries, boolean preserve,
            boolean returnRecords) {
        List<String> textUnits = new ArrayList<>();
        List<Map<String, Object>> records = new ArrayList<>();
        Map<String, Object> counts = new LinkedHashMap<>();
        for (int idx = 0; idx < specs.size(); idx++) {
            Spec spec = specs.get(idx);
            String value = norm(spec.raw());
            if (value.isEmpty()) {
                continue;
            }
            textUnits.add(value);
            counts.merge(spec.boundary(), 1, (a, b) -> (Integer) a + (Integer) b);
            if (returnRecords) {
                records.add(record(idx, spec.boundary(), value, spec.marker(), preserve));
            }
        }
        if (textUnits.isEmpty()) {
            String fallback = norm(source);
            if (fallback.isEmpty()) {
                return new Split(List.of(), List.of(), plan(source, rawBoundaries, preserve, counts, null, 0));
            }
            String boundary = specs.isEmpty() ? "raw" : specs.get(0).boundary();
            textUnits.add(fallback);
            if (returnRecords) {
                records = new ArrayList<>(List.of(record(0, boundary, fallback, null, preserve)));
            }
            counts = new LinkedHashMap<>(Map.of(boundary, 1));
        }
        int cursor = 0;
        for (int idx = 0; idx < records.size(); idx++) {
            Map<String, Object> r = records.get(idx);
            String t = (String) r.get("text");
            r.put("index", idx);
            r.put("char_start", cursor);
            r.put("char_end", cursor + PyText.cpLen(t));
            r.put("char_len", PyText.cpLen(t));
            r.put("byte_len", PyText.utf8Len(t));
            cursor = cursor + PyText.cpLen(t) + (idx + 1 < records.size() ? 1 : 0);
        }
        int normalizedBytes = PyText.utf8Len(String.join("\n", textUnits));
        return new Split(List.copyOf(textUnits), records,
                plan(source, rawBoundaries, preserve, counts, textUnits.size(), normalizedBytes));
    }

    private static Map<String, Object> record(int idx, String boundary, String text, String marker, boolean preserve) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("index", idx);
        r.put("boundary", boundary);
        r.put("text", text);
        r.put("marker", marker);
        r.put("preserve_markers", preserve);
        return r;
    }

    private static Map<String, Object> plan(String source, String rawBoundaries, boolean preserve,
            Map<String, Object> counts, Integer unitCount, int normalizedBytes) {
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("boundary_modes", new ArrayList<Object>(parseBoundaries(rawBoundaries)));
        plan.put("unit_count", unitCount);
        plan.put("preserve_markers", preserve);
        plan.put("units_by_boundary", counts);
        plan.put("raw_boundaries", rawBoundaries);
        plan.put("input_bytes", PyText.utf8Len(source));
        plan.put("normalized_bytes", normalizedBytes);
        return plan;
    }

    /** Runs {@code _self_test()}; returns its one-line report. */
    public static String selfTest() {
        String line = SelfTestFixtures.BOUNDARY_LINE;
        List<TagEntry> entries = splitTaggedLine(line);
        CpuSummarizer.check(entries.equals(List.of(
                new TagEntry("Alpha", "- first definition", "[Alpha] - first definition"),
                new TagEntry("Beta", "- second definition", "[Beta] - second definition"),
                new TagEntry("Gamma", "", "[Gamma]"))), "tag entries");
        Split marked = splitByBoundaries(line, "tag", true, false);
        CpuSummarizer.check(marked.units().equals(entries.stream().map(TagEntry::full).toList())
                && Integer.valueOf(3).equals(marked.plan().get("unit_count")), "marked");
        Split plain = splitByBoundaries(line, "tag", false, false);
        CpuSummarizer.check(plain.units().get(0).startsWith("Tag: Alpha") && plain.units().size() == 3, "plain");
        Split records = splitByBoundaries(line, "heading,bullet,tag", false, true);
        CpuSummarizer.check(!records.records().isEmpty(), "records");
        CpuSummarizer.check(Integer.valueOf(3).equals(((Map<?, ?>) records.plan().get("units_by_boundary")).get("tag")),
                "units_by_boundary");
        CpuSummarizer.check(records.records().stream().allMatch(r -> r.get("char_start") instanceof Integer
                && r.get("byte_len") instanceof Integer), "record ints");
        CpuSummarizer.check(Integer.valueOf(3).equals(records.plan().get("unit_count")), "unit_count");
        CpuSummarizer.check(Integer.valueOf(1).equals(splitByBoundaries("One sentence.", "sentence", false, false)
                .plan().get("unit_count")), "sentence");
        CpuSummarizer.check(splitTaggedLine("prose [Alpha] reference").isEmpty(), "prose tag");
        return "cpu_summary_boundaries SELF-TEST OK | adjacent/tag-only chains split atomically, records enabled";
    }
}

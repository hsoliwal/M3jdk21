// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (summarize_receipt receipt assembly); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/** Receipt assembly of {@code summarize_receipt}: rows, partial byte prefix, omissions, status, hash. */
final class ReceiptRows {
    private ReceiptRows() { }

    static Map<String, Object> complete(Map<String, Object> packet, Ensemble sel, SummaryConfig config) {
        List<Unit> units = sel.units;
        Optional<Map<String, Object>> partial = partial(sel, config);
        List<Integer> ordered = new ArrayList<>(sel.selected);
        List<String> texts = ordered.stream().map(i -> units.get(i).text()).toList();
        String summary = partial.map(p -> (String) p.get("text")).orElse(String.join("\n", texts));
        int summaryBytes = summary.getBytes(StandardCharsets.UTF_8).length;
        if (config.sizeBytes().isPresent() && summaryBytes > config.sizeBytes().getAsInt()) {
            throw new AssertionError("byte budget violated");
        }
        List<Object> rows = new ArrayList<>();
        ordered.forEach(i -> rows.add(row(sel, i)));
        partial.ifPresent(p -> rows.add(partialRow(sel, p)));
        TreeSet<Integer> omitted = new TreeSet<>(sel.mandatory);
        omitted.removeAll(sel.selected);
        List<Object> omittedRows = new ArrayList<>();
        omitted.forEach(i -> omittedRows.add(omittedRow(units.get(i))));
        String status = !omittedRows.isEmpty() ? "BUDGET_CONFLICT" : partial.isPresent() ? "PARTIAL_BYTE_PREFIX" : "OK";
        packet.put("status", status);
        packet.put("summary", summary);
        packet.put("summary_bytes", summaryBytes);
        packet.put("summary_sha256", PyJson.sha256Hex(summary));
        packet.put("selected_count", rows.size());
        packet.put("selected", rows);
        packet.put("mandatory_count", sel.mandatory.size());
        packet.put("omitted_mandatory", omittedRows);
        packet.put("contradictions", contradictionRows(sel));
        packet.put("algorithms", CpuSummarizer.algorithms(config));
        packet.put("graph", sel.features.metadata());
        packet.put("cpu_model_calls", 0);
        packet.put("receipt_sha256", PyJson.CANONICAL.sha256(packet));
        return packet;
    }

    private static Optional<Map<String, Object>> partial(Ensemble sel, SummaryConfig config) {
        if (!sel.selected.isEmpty() || config.sizeBytes().isEmpty()) {
            return Optional.empty();
        }
        double[] ensemble = sel.features.normalized().get("ensemble");
        int best = 0;
        for (int i = 1; i < ensemble.length; i++) {
            if (ensemble[i] > ensemble[best]) {
                best = i;
            }
        }
        Unit unit = sel.units.get(best);
        String clipped = PyText.strip(utf8Prefix(unit.text(), config.sizeBytes().getAsInt()));
        if (clipped.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("source_index", best);
        p.put("start", unit.start());
        p.put("end", unit.start() + PyText.cpLen(clipped));
        p.put("text", clipped);
        p.put("text_sha256", PyJson.sha256Hex(clipped));
        p.put("partial_unit", true);
        return Optional.of(p);
    }

    /** @return {@code _utf8_prefix(text, max_bytes)}: at most {@code maxBytes} bytes, partial characters dropped */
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

    private static Map<String, Object> scores(Ensemble sel, int index) {
        Map<String, Object> scores = new LinkedHashMap<>();
        sel.features.normalized().forEach((name, values) -> scores.put(name, PyFloat.round(values[index], 12)));
        return scores;
    }

    private static Map<String, Object> identity(Unit unit) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("unit_id", unit.unitId());
        row.put("ordinal", unit.ordinal());
        row.put("start", unit.start());
        row.put("end", unit.end());
        row.put("kind", unit.kind());
        return row;
    }

    private static Map<String, Object> row(Ensemble sel, int index) {
        Unit unit = sel.units.get(index);
        Map<String, Object> row = identity(unit);
        row.put("section_path", new ArrayList<Object>(unit.sectionPath()));
        row.put("marker", unit.marker());
        row.put("text", unit.text());
        row.put("text_sha256", PyJson.sha256Hex(unit.text()));
        row.put("flags", new ArrayList<Object>(unit.flags()));
        row.put("anchors", new ArrayList<Object>(unit.anchors()));
        row.put("scores", scores(sel, index));
        row.put("selection", sel.reasons.getOrDefault(index, Map.of("phase", "unknown")));
        row.put("partial_unit", false);
        return row;
    }

    private static Map<String, Object> partialRow(Ensemble sel, Map<String, Object> partial) {
        Map<String, Object> p = new LinkedHashMap<>(partial);
        int sourceIndex = (Integer) p.remove("source_index");
        Unit unit = sel.units.get(sourceIndex);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("unit_id", unit.unitId());
        row.put("ordinal", unit.ordinal());
        row.put("kind", unit.kind());
        row.put("section_path", new ArrayList<Object>(unit.sectionPath()));
        row.put("marker", unit.marker());
        row.put("flags", new ArrayList<Object>(unit.flags()));
        row.put("anchors", new ArrayList<Object>(unit.anchors()));
        row.put("scores", scores(sel, sourceIndex));
        row.put("selection", Map.of("phase", "partial_byte_prefix"));
        row.putAll(p);
        return row;
    }

    private static Map<String, Object> omittedRow(Unit unit) {
        Map<String, Object> row = identity(unit);
        row.put("flags", new ArrayList<Object>(unit.flags()));
        row.put("text", unit.text());
        row.put("text_sha256", PyJson.sha256Hex(unit.text()));
        return row;
    }

    private static List<Object> contradictionRows(Ensemble sel) {
        List<Object> rows = new ArrayList<>();
        for (SignalLanes.Contradiction c : sel.contradictions) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("left_unit_id", sel.units.get(c.left()).unitId());
            row.put("right_unit_id", sel.units.get(c.right()).unitId());
            row.put("left_ordinal", sel.units.get(c.left()).ordinal());
            row.put("right_ordinal", sel.units.get(c.right()).ordinal());
            row.put("similarity", PyFloat.round(c.score(), 12));
            row.put("left_text", sel.units.get(c.left()).text());
            row.put("right_text", sel.units.get(c.right()).text());
            rows.add(row);
        }
        return rows;
    }
}

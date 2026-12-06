// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_next.py (_create_index row construction and content identity);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.build;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/**
 * The {@code units} rows of the reference SQLite index: {@code (unit_id, path, kind, byte_start, byte_end,
 * start_line, end_line, source_sha256, text, derived, node_id)}, literal-text spans tightened to the stripped
 * text, derived tree nodes appended, sorted by {@code (derived, path, byte_start or -1, unit_id)}.
 */
public final class IndexRows {
    private static final Set<String> LITERAL = Set.of("paragraph", "heading", "list", "code");

    private IndexRows() { }

    /** @return the sorted rows; each row is an {@code Object[11]} (a Python tuple) */
    @SuppressWarnings("unchecked")
    public static List<Object[]> rows(List<Map<String, Object>> records, Map<String, Object> tree) {
        List<Object[]> rows = new ArrayList<>(records.size() + 1024);
        for (Map<String, Object> record : records) {
            String text = str(record.getOrDefault("text", ""));
            Object byteStart = record.containsKey("byte_start") ? record.get("byte_start") : record.get("start_byte");
            Object byteEnd = record.containsKey("byte_end") ? record.get("byte_end") : record.get("end_byte");
            if (LITERAL.contains(record.get("kind"))) {
                Object rawObj = record.get("raw_text");
                if (!(rawObj instanceof String raw) || !PyStr.strip(raw).equals(text)
                        || !(byteStart instanceof Number bs) || !(byteEnd instanceof Number be) || bs.longValue() < 0
                        || be.longValue() - bs.longValue() != PyStr.utf8Len(raw)) {
                    throw new IllegalArgumentException("literal text record has inconsistent source byte bounds");
                }
                String leading = raw.substring(0, raw.length() - PyStr.lstrip(raw).length());
                long start = bs.longValue() + PyStr.utf8Len(leading);
                byteStart = start;
                byteEnd = start + PyStr.utf8Len(text);
            }
            Object source = RecordProjection.truthy(record.get("source_sha256")) ? record.get("source_sha256")
                    : RecordProjection.truthy(record.get("raw_sha256")) ? record.get("raw_sha256") : "";
            Object kind = RecordProjection.truthy(record.get("kind")) ? record.get("kind") : "record";
            Object path = RecordProjection.truthy(record.get("path")) ? record.get("path") : "";
            rows.add(new Object[] {str(record.get("unit_id")), str(path), str(kind), byteStart, byteEnd,
                record.get("start_line"), record.get("end_line"), str(source), text, 0, str(record.get("unit_id"))});
        }
        Object nodesObj = tree.get("nodes");
        String treeSource = str(((Map<String, Object>) tree.getOrDefault("source", Map.of())).getOrDefault("sha256", ""));
        if (nodesObj instanceof Map<?, ?> nodes) {
            for (Map.Entry<?, ?> e : nodes.entrySet()) {
                Map<String, Object> node = (Map<String, Object>) e.getValue();
                if ("leaf".equals(node.get("kind"))) {
                    continue;
                }
                List<Object> spans = (List<Object>) node.getOrDefault("source_spans", List.of());
                Set<Object> paths = new HashSet<>();
                for (Object s : spans) {
                    paths.add(((Map<String, Object>) s).get("path"));
                }
                Object pathValue = paths.size() == 1 && !spans.isEmpty()
                        ? ((Map<String, Object>) spans.get(0)).get("path") : "<multiple>";
                String path = RecordProjection.truthy(pathValue) ? str(pathValue) : "<multiple>";
                rows.add(new Object[] {str(e.getKey()), path, str(node.getOrDefault("kind", "derived")), null, null,
                    null, null, treeSource, str(node.getOrDefault("capsule", "")), 1, str(e.getKey())});
            }
        }
        rows.sort((a, b) -> {
            int c = Integer.compare((Integer) a[9], (Integer) b[9]);
            if (c == 0) {
                c = PyText.compareCodePoints((String) a[1], (String) b[1]);
            }
            if (c == 0) {
                c = Long.compare(a[3] == null ? -1 : ((Number) a[3]).longValue(),
                        b[3] == null ? -1 : ((Number) b[3]).longValue());
            }
            return c != 0 ? c : PyText.compareCodePoints((String) a[0], (String) b[0]);
        });
        return rows;
    }

    /** @return the first {@code unit_id} that repeats in insertion order (the reference's PK violation), or null */
    public static String firstDuplicateId(List<Object[]> rows) {
        Set<String> seen = new HashSet<>(rows.size() * 2);
        for (Object[] row : rows) {
            if (!seen.add((String) row[0])) {
                return (String) row[0];
            }
        }
        return null;
    }

    /** @return {@code rows} without repeated {@code unit_id}s, first occurrence kept */
    public static List<Object[]> keepFirst(List<Object[]> rows) {
        Set<String> seen = new HashSet<>(rows.size() * 2);
        List<Object[]> out = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            if (seen.add((String) row[0])) {
                out.add(row);
            }
        }
        return out;
    }

    private static String str(Object o) {
        return o == null ? "None" : o.toString();
    }
}

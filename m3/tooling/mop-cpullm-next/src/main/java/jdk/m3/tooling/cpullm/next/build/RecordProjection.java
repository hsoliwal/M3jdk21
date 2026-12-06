// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_next.py (_java_records, _aggregate_tree_records, record ordering);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.build;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.core.SourceTree;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Projection of LSEM payloads into typed records and bounded per-file tree leaves. */
public final class RecordProjection {
    /** {@code records.sort(key=(path, byte_start, byte_end, unit_id))}. */
    public static final Comparator<Map<String, Object>> RECORD_ORDER = (a, b) -> {
        int c = PyText.compareCodePoints(str(a.get("path")), str(b.get("path")));
        if (c == 0) {
            c = Long.compare(startOf(a), startOf(b));
        }
        if (c == 0) {
            c = Long.compare(endOf(a), endOf(b));
        }
        return c != 0 ? c : PyText.compareCodePoints(str(a.get("unit_id")), str(b.get("unit_id")));
    };

    private RecordProjection() { }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    /** @return {@code int(row.get("byte_start", row.get("start_byte", 0)) or 0)} */
    static long startOf(Map<String, Object> row) {
        Object v = row.containsKey("byte_start") ? row.get("byte_start") : row.getOrDefault("start_byte", 0);
        return v == null ? 0 : ((Number) v).longValue();
    }

    /** @return {@code int(row.get("byte_end", row.get("end_byte", 0)) or 0)} */
    static long endOf(Map<String, Object> row) {
        Object v = row.containsKey("byte_end") ? row.get("byte_end") : row.getOrDefault("end_byte", 0);
        return v == null ? 0 : ((Number) v).longValue();
    }

    /** {@code _java_records(repository)}. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> javaRecords(Map<String, Object> repository) {
        List<Map<String, Object>> files = new ArrayList<>();
        for (Object f : (List<Object>) repository.get("files")) {
            files.add((Map<String, Object>) f);
        }
        files.sort((a, b) -> PyText.compareCodePoints((String) a.get("path"), (String) b.get("path")));
        List<Map<String, Object>> records = new ArrayList<>();
        for (Map<String, Object> file : files) {
            String path = (String) file.get("path");
            String sourceHash = (String) file.get("source_sha256");
            for (Object t : (List<Object>) file.get("types")) {
                Map<String, Object> type = (Map<String, Object>) t;
                String typeId = type.get("node_id") != null ? (String) type.get("node_id") : Sha.json(type);
                List<String> parts = new ArrayList<>();
                parts.add(str(type.getOrDefault("kind", "type")));
                parts.add(str(type.getOrDefault("name", "<anonymous>")));
                for (String key : List.of("extends", "implements", "permits")) {
                    List<Object> values = (List<Object>) type.get(key);
                    if (values != null && !values.isEmpty()) {
                        parts.add(key + "=" + join(values, ","));
                    }
                }
                String mods = join((List<Object>) type.getOrDefault("modifiers", List.of()), ",");
                parts.add("modifiers=" + (mods.isEmpty() ? "-" : mods));
                String text = String.join(" ", parts);
                String typeName = str(type.getOrDefault("name", ""));
                records.add(record(typeId, path, "java_type", List.of(typeName), text, type.get("start_byte"),
                        type.get("end_byte"), type.get("start_line"), type.get("end_line"), sourceHash));
                for (Object m : (List<Object>) type.getOrDefault("members", List.of())) {
                    Map<String, Object> member = (Map<String, Object>) m;
                    String memberId = member.get("node_id") != null ? (String) member.get("node_id") : Sha.json(member);
                    String kind = str(member.get("kind"));
                    String memberText;
                    if ("method".equals(kind) || "constructor".equals(kind)) {
                        List<Object> calls = (List<Object>) member.getOrDefault("calls", List.of());
                        List<Object> names = new ArrayList<>();
                        for (Object call : calls.subList(0, Math.min(16, calls.size()))) {
                            names.add(((Map<String, Object>) call).getOrDefault("name", ""));
                        }
                        String callText = join(names, ",");
                        memberText = kind + " " + typeName0(type) + "." + member.get("name") + "("
                                + str(member.getOrDefault("parameters", "")) + ") returns="
                                + orDash(member.get("return_type")) + " throws=" + orDash(member.get("throws"))
                                + " calls=" + (callText.isEmpty() ? "-" : callText);
                    } else {
                        List<Object> names = (List<Object>) member.get("names");
                        if (names == null || names.isEmpty()) {
                            names = new ArrayList<>();
                            names.add(member.getOrDefault("name", ""));
                        }
                        memberText = kind + " " + typeName0(type) + "." + join(names, ",") + " declaration="
                                + str(member.getOrDefault("declaration", ""));
                    }
                    records.add(record(memberId, path, "java_" + kind,
                            List.of(typeName, str(member.getOrDefault("name", ""))), memberText,
                            member.get("start_byte"), member.get("end_byte"), member.get("start_line"),
                            member.get("end_line"), sourceHash));
                }
            }
        }
        return records;
    }

    private static String typeName0(Map<String, Object> type) {
        return String.valueOf(type.get("name"));
    }

    private static String orDash(Object v) {
        return v == null || "".equals(v) ? "-" : v.toString();
    }

    private static String join(List<Object> values, String sep) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.append(sep);
            }
            out.append(values.get(i));
        }
        return out.toString();
    }

    private static Map<String, Object> record(String id, String path, String kind, List<String> symbolPath, String text,
            Object byteStart, Object byteEnd, Object startLine, Object endLine, String sourceHash) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("unit_id", id);
        r.put("path", path);
        r.put("boundary", kind);
        r.put("kind", kind);
        r.put("section_path", new ArrayList<Object>(List.of(path)));
        r.put("symbol_path", new ArrayList<Object>(symbolPath));
        r.put("text", text);
        r.put("raw_text", text);
        r.put("byte_start", byteStart);
        r.put("byte_end", byteEnd);
        r.put("start_line", startLine);
        r.put("end_line", endLine);
        r.put("raw_sha256", sourceHash);
        r.put("source_sha256", sourceHash);
        r.put("chunk_weight_bytes", PyStr.utf8Len(text));
        return r;
    }

    /** {@code _aggregate_tree_records(records, max_bytes=maxBytes)}. */
    public static List<Map<String, Object>> aggregate(List<Map<String, Object>> records, int maxBytes) {
        if (maxBytes < 256) {
            throw new IllegalArgumentException("lsem_leaf_bytes must be >= 256");
        }
        Map<String, List<Map<String, Object>>> byPath = new java.util.TreeMap<>(PyText.CODE_POINT_ORDER);
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> textRecords = new ArrayList<>();
        for (Map<String, Object> record : records) {
            String path = str(record.getOrDefault("path", ""));
            String suffix = PyText.lower(SourceTree.suffix(lastName(path)));
            if (".py".equals(suffix) || ".java".equals(suffix)) {
                byPath.computeIfAbsent(path, k -> new ArrayList<>()).add(record);
            } else {
                textRecords.add(new LinkedHashMap<>(record));
            }
        }
        for (Map.Entry<String, List<Map<String, Object>>> entry : byPath.entrySet()) {
            String path = entry.getKey();
            List<Map<String, Object>> rows = new ArrayList<>(entry.getValue());
            rows.sort(Comparator.comparingLong((Map<String, Object> row) -> startOf(row))
                    .thenComparingLong(RecordProjection::endOf)
                    .thenComparing((Map<String, Object> row) -> str(row.get("unit_id")), PyText.CODE_POINT_ORDER));
            List<List<Map<String, Object>>> groups = new ArrayList<>();
            List<Map<String, Object>> current = new ArrayList<>();
            long used = 0;
            for (Map<String, Object> row : rows) {
                long size = PyStr.utf8Len(str(row.getOrDefault("text", ""))) + (current.isEmpty() ? 0 : 1);
                if (!current.isEmpty() && used + size > maxBytes) {
                    groups.add(current);
                    current = new ArrayList<>();
                    used = 0;
                }
                current.add(row);
                used += size;
            }
            if (!current.isEmpty()) {
                groups.add(current);
            }
            for (int ordinal = 0; ordinal < groups.size(); ordinal++) {
                out.add(chunk(path, ordinal, groups.get(ordinal)));
            }
        }
        out.addAll(textRecords);
        out.sort(Comparator.comparing((Map<String, Object> row) -> str(row.getOrDefault("path", "")),
                PyText.CODE_POINT_ORDER).thenComparingLong(row -> {
                    Object v = row.get("byte_start");
                    return v == null ? 0 : ((Number) v).longValue();
                }).thenComparing(row -> str(row.getOrDefault("unit_id", "")), PyText.CODE_POINT_ORDER));
        return out;
    }

    private static String lastName(String path) {
        String p = path.replace('\\', '/');
        int slash = p.lastIndexOf('/');
        return slash < 0 ? p : p.substring(slash + 1);
    }

    private static Map<String, Object> chunk(String path, int ordinal, List<Map<String, Object>> group) {
        List<String> texts = new ArrayList<>();
        List<Object> ids = new ArrayList<>();
        long minStart = Long.MAX_VALUE;
        long maxEnd = Long.MIN_VALUE;
        long minLine = Long.MAX_VALUE;
        long maxLine = Long.MIN_VALUE;
        TreeSet<String> hashes = new TreeSet<>(PyText.CODE_POINT_ORDER);
        for (Map<String, Object> row : group) {
            String text = str(row.getOrDefault("text", ""));
            if (!PyText.isBlank(text)) {
                texts.add(text);
            }
            ids.add(str(row.get("unit_id")));
            minStart = Math.min(minStart, startOf(row));
            maxEnd = Math.max(maxEnd, endOf(row));
            minLine = Math.min(minLine, truthyLong(row.get("start_line"), 1));
            Object end = truthy(row.get("end_line")) ? row.get("end_line") : row.get("start_line");
            maxLine = Math.max(maxLine, truthyLong(end, 1));
            Object h = truthy(row.get("source_sha256")) ? row.get("source_sha256") : row.get("raw_sha256");
            hashes.add(truthy(h) ? h.toString() : "");
        }
        String text = String.join("\n", texts);
        Map<String, Object> idPayload = new LinkedHashMap<>();
        idPayload.put("path", path);
        idPayload.put("ordinal", ordinal);
        idPayload.put("member_ids", ids);
        String kind = path.endsWith(".py") ? "python_lsem_chunk" : "java_lsem_chunk";
        Object sourceHash = hashes.size() == 1 ? hashes.first() : Sha.json(new ArrayList<Object>(hashes));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("unit_id", Sha.json(idPayload));
        r.put("path", path);
        r.put("boundary", kind);
        r.put("kind", kind);
        r.put("section_path", new ArrayList<Object>(List.of(path)));
        r.put("symbol_path", new ArrayList<Object>());
        r.put("text", text);
        r.put("raw_text", text);
        r.put("byte_start", group.isEmpty() ? 0 : minStart);
        r.put("byte_end", group.isEmpty() ? 0 : maxEnd);
        r.put("start_line", minLine);
        r.put("end_line", maxLine);
        r.put("raw_sha256", sourceHash);
        r.put("source_sha256", sourceHash);
        r.put("chunk_weight_bytes", PyStr.utf8Len(text));
        r.put("member_count", group.size());
        r.put("member_root_sha256", Sha.json(ids));
        return r;
    }

    static boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Number n) {
            return n.longValue() != 0;
        }
        if (v instanceof String s) {
            return !s.isEmpty();
        }
        return true;
    }

    private static long truthyLong(Object v, long fallback) {
        return truthy(v) ? ((Number) v).longValue() : fallback;
    }
}

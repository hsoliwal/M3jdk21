// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_flldcim_tree.py (build_tree record sort key, choose_projection render key);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.tree;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Sort keys of the FLLDCIM tree. */
final class TreeOrder {
    /** {@code (str(path), int(byte_start|start_byte or 0), int(byte_end|end_byte or 0), str(unit_id|node_id))}. */
    static final Comparator<Map<String, Object>> BOUNDARY_ORDER = (a, b) -> {
        int c = PyText.compareCodePoints(pyStr(a.getOrDefault("path", "")), pyStr(b.getOrDefault("path", "")));
        if (c == 0) {
            c = Long.compare(num(a, "byte_start", "start_byte"), num(b, "byte_start", "start_byte"));
        }
        if (c == 0) {
            c = Long.compare(num(a, "byte_end", "end_byte"), num(b, "byte_end", "end_byte"));
        }
        if (c == 0) {
            c = PyText.compareCodePoints(id(a), id(b));
        }
        return c;
    };

    /** {@code (min(span.byte_start or 0), int(ordinal), str(node_id))}. */
    static final Comparator<Map<String, Object>> RENDER_ORDER = (a, b) -> {
        int c = Long.compare(minStart(a), minStart(b));
        if (c == 0) {
            c = Long.compare(((Number) a.getOrDefault("ordinal", 0)).longValue(),
                    ((Number) b.getOrDefault("ordinal", 0)).longValue());
        }
        return c != 0 ? c : PyText.compareCodePoints(pyStr(a.getOrDefault("node_id", "")),
                pyStr(b.getOrDefault("node_id", "")));
    };

    private TreeOrder() { }

    static String pyStr(Object o) {
        return o == null ? "None" : o.toString();
    }

    private static String id(Map<String, Object> row) {
        return pyStr(row.containsKey("unit_id") ? row.get("unit_id") : row.getOrDefault("node_id", ""));
    }

    private static long num(Map<String, Object> row, String key, String alt) {
        Object v = row.containsKey(key) ? row.get(key) : row.getOrDefault(alt, 0);
        return TreeNodes.truthy(v) ? ((Number) v).longValue() : 0;
    }

    private static long minStart(Map<String, Object> node) {
        List<Object> spans = TreeNodes.list(node, "source_spans");
        long best = 0;
        boolean any = false;
        for (Object s : spans) {
            Object v = ((Map<?, ?>) s).get("byte_start");
            long x = TreeNodes.truthy(v) ? ((Number) v).longValue() : 0;
            best = any ? Math.min(best, x) : x;
            any = true;
        }
        return any ? best : 0;
    }
}

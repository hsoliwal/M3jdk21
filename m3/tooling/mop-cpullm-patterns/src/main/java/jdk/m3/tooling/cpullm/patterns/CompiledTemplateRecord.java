// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code cpu_pattern_template_compile.CompiledTemplateRecord} (a frozen dataclass).
 *
 * @param patternId {@code str(template["pattern_id"])}
 * @param version {@code str(template["version"])}
 * @param planHash plan root content address
 * @param topoOrder Kahn order, smallest id first
 * @param nodeKeys node id to content address, in topological order
 */
public record CompiledTemplateRecord(String patternId, String version, String planHash, List<String> topoOrder,
        Map<String, String> nodeKeys) {
    /**
     * Freezes the components.
     *
     * @param patternId pattern id
     * @param version version
     * @param planHash plan hash
     * @param topoOrder topological order
     * @param nodeKeys node keys (iteration order kept)
     */
    public CompiledTemplateRecord {
        topoOrder = List.copyOf(topoOrder);
        nodeKeys = Collections.unmodifiableMap(new LinkedHashMap<>(nodeKeys));
    }

    /**
     * {@code dataclasses.asdict(record)}.
     *
     * @return the fields in declaration order
     */
    public Map<String, Object> asDict() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pattern_id", patternId);
        m.put("version", version);
        m.put("plan_hash", planHash);
        m.put("topo_order", topoOrder);
        m.put("node_keys", nodeKeys);
        return m;
    }

    /**
     * {@code repr(record)}: the dataclass-generated repr.
     *
     * @return the text
     */
    public String pyRepr() {
        return "CompiledTemplateRecord(pattern_id=" + PyValue.repr(patternId) + ", version=" + PyValue.repr(version)
                + ", plan_hash=" + PyValue.repr(planHash) + ", topo_order=" + PyValue.reprList(topoOrder, "(", ")")
                + ", node_keys=" + PyValue.repr(nodeKeys) + ")";
    }
}

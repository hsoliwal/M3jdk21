// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One parity job, the Java side of the harness's {@code oracle_patterns.py}: a job document
 * {@code {"id", "tool": "template"|"synthesis", ...}} becomes the same output lines, LF-joined.
 * <ul>
 * <li>template: {@code json(asdict(record))}, then {@code repr(record)}</li>
 * <li>synthesis: {@code json(plan)}, then {@code json({"leaf_atoms", "min_cover_all"})}</li>
 * <li>any Python exception: {@code ERROR<TAB>type<TAB>str(e)}</li>
 * </ul>
 * {@code json} is {@code json.dumps(v, ensure_ascii=False, separators=(",", ":"))}.
 */
public final class JobRunner {
    private JobRunner() { }

    /**
     * Runs one job.
     *
     * @param job parsed job document
     * @return output text (LF-terminated lines)
     */
    public static String run(Object job) {
        List<String> lines;
        try {
            lines = "template".equals(PyValue.getItem(job, "tool")) ? template(job) : synthesis(job);
        } catch (PyError e) {
            lines = List.of("ERROR\t" + e.pythonType() + "\t" + e.getMessage());
        }
        return String.join("\n", lines) + "\n";
    }

    private static List<String> template(Object job) {
        CompiledTemplateRecord rec = PatternTemplateCompiler.compile(PyValue.getItem(job, "template"),
                PyValue.getItem(job, "bindings"), PyValue.getItem(job, "config"));
        return List.of(PyJson.COMPACT.dumps(rec.asDict()), rec.pyRepr());
    }

    private static List<String> synthesis(Object job) {
        Object catalog = PyValue.getItem(job, "catalog");
        Map<String, Object> plan = PatternSynthesisCompiler.synthesize(PyValue.getItem(job, "spec"), catalog);
        Map<String, Set<String>> leafAtoms = PatternSynthesisCompiler.leafAtomMap(catalog);
        Map<String, Object> sortedAtoms = new LinkedHashMap<>();
        leafAtoms.forEach((k, v) -> sortedAtoms.put(k, new ArrayList<>(v)));
        Set<String> provided = new HashSet<>();
        leafAtoms.values().forEach(provided::addAll);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("leaf_atoms", sortedAtoms);
        extra.put("min_cover_all", PatternSynthesisCompiler.minCover(provided, leafAtoms));
        return List.of(PyJson.COMPACT.dumps(plan), PyJson.COMPACT.dumps(extra));
    }
}

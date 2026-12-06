// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Laws of {@code cpu_pattern_synthesis_compile.py}. */
class PatternSynthesisCompilerTest {
    private static Map<String, Object> module(String name, String... patterns) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("module", name);
        m.put("patterns", List.of((Object[]) patterns));
        return m;
    }

    @Test
    void minCoverBreaksTiesOnSmallestLeafTuple() {
        Map<String, Set<String>> leaves = new LinkedHashMap<>();
        leaves.put("d", Set.of("FAN_OUT", "TRANSFORM"));
        leaves.put("c", Set.of("CAS", "LEDGER"));
        leaves.put("b", Set.of("FAN_OUT", "CAS"));
        leaves.put("a", Set.of("TRANSFORM", "LEDGER"));
        assertEquals(List.of("a", "b"), PatternSynthesisCompiler.minCover(
                List.of("FAN_OUT", "TRANSFORM", "CAS", "LEDGER"), leaves));
        assertEquals(List.of(), PatternSynthesisCompiler.minCover(List.of("CAS", "NOVEL"), leaves));
        assertEquals(List.of(), PatternSynthesisCompiler.minCover(List.of(), leaves));
    }

    @Test
    void uncoveredAtomsBecomeMissingLeafContracts() {
        Map<String, Object> catalog = Map.of("modules", List.of(module("cpu_a", "memoization"),
                module("cpu_pattern_catalog", "fan_out")));
        Map<String, Object> spec = Map.of("atoms", List.of("SOURCE", "CAS", "FAN_OUT", "CAS"));
        Map<String, Object> plan = PatternSynthesisCompiler.synthesize(spec, catalog);
        assertEquals(List.of("cpu_a"), plan.get("reuse"));
        assertEquals(List.of("FAN_OUT", "SOURCE"), plan.get("gaps"));
        assertEquals(Boolean.FALSE, plan.get("complete"));
        assertEquals(List.of("spec_hash", "nodes", "reuse", "gaps", "complete", "all_standard", "plan_hash"),
                List.copyOf(plan.keySet()));
    }

    @Test
    void missingAtomsIsKeyError() {
        PyError e = assertThrows(PyError.class, () -> PatternSynthesisCompiler.synthesize(Map.of("goal", 1),
                Map.of("modules", List.of())));
        assertEquals("KeyError", e.pythonType());
        assertEquals("'atoms'", e.getMessage());
    }

    @Test
    void shaIsUtf8Sha256() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", PatternSynthesisCompiler.sha(""));
    }
}

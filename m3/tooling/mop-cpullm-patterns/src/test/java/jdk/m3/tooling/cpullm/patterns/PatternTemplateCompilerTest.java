// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Laws of {@code cpu_pattern_template_compile.py}, with CPython-produced expected values. */
class PatternTemplateCompilerTest {
    /** {@code compile_template(...)} of the self-test fixture, from CPython 3.15.2. */
    private static final String BASE_PLAN = "35730bbd0bf71c2d854adddb98825f06c72212ba6a46593fd8e8ecc34e314064";

    @Test
    void selfTestLineEqualsPython() {
        assertEquals("cpu_pattern_template_compile OK | idempotent | permutation-invariant (1 plan_hash over 6 "
                + "shuffles) | unbound-slot rejected | leaf-swap re-keys only node+descendants ({n2,n3,n4,n5}) | "
                + "dup-id/unknown-op/cycle/non-assoc-FOLD/undeclared-EFFECT rejected | plan_hash=35730bbd0bf7",
                TemplateSelfTest.run());
    }

    @Test
    void basePlanHash() {
        CompiledTemplateRecord rec = PatternTemplateCompiler.compile(TemplateSelfTest.template(),
                TemplateSelfTest.bindings(), TemplateSelfTest.config());
        assertEquals(BASE_PLAN, rec.planHash());
        assertEquals(List.of("n1", "n2", "n3", "n4", "n5"), rec.topoOrder());
    }

    @Test
    @SuppressWarnings("unchecked")
    void permutationInvariantOverManySeeds() {
        for (int seed = 0; seed < 50; seed++) {
            Map<String, Object> t = TemplateSelfTest.template();
            Random rnd = new Random(seed);
            Collections.shuffle((List<Object>) t.get("graph"), rnd);
            Collections.shuffle((List<Object>) t.get("slots"), rnd);
            Collections.shuffle((List<Object>) t.get("laws"), rnd);
            List<Map.Entry<String, Object>> e = new ArrayList<>(TemplateSelfTest.bindings().entrySet());
            Collections.shuffle(e, rnd);
            Map<String, Object> b = new LinkedHashMap<>();
            e.forEach(x -> b.put(x.getKey(), x.getValue()));
            assertEquals(BASE_PLAN, PatternTemplateCompiler.compile(t, b, TemplateSelfTest.config()).planHash());
        }
    }

    @Test
    void configChangeReKeysOnlyNodeAndDescendants() {
        Map<String, Object> t = TemplateSelfTest.template();
        @SuppressWarnings("unchecked")
        Map<String, Object> n3 = (Map<String, Object>) ((List<Object>) t.get("graph")).get(2);
        n3.put("config", new LinkedHashMap<>(Map.of("k", "v")));
        CompiledTemplateRecord base = PatternTemplateCompiler.compile(TemplateSelfTest.template(),
                TemplateSelfTest.bindings(), TemplateSelfTest.config());
        CompiledTemplateRecord rec = PatternTemplateCompiler.compile(t, TemplateSelfTest.bindings(),
                TemplateSelfTest.config());
        for (String id : List.of("n1", "n2")) {
            assertEquals(base.nodeKeys().get(id), rec.nodeKeys().get(id), id);
        }
        for (String id : List.of("n3", "n4", "n5")) {
            assertNotEquals(base.nodeKeys().get(id), rec.nodeKeys().get(id), id);
        }
    }

    @Test
    void rejectionMessagesArePythonFStrings() {
        Map<String, Object> t = TemplateSelfTest.template();
        t.remove("graph");
        TemplateError e = assertThrows(TemplateError.class, () -> PatternTemplateCompiler.compile(t,
                TemplateSelfTest.bindings(), TemplateSelfTest.config()));
        assertEquals("template missing 'graph'", e.getMessage());
        Map<String, Object> b = TemplateSelfTest.bindings();
        b.remove("src");
        b.put("it's", b.get("out"));
        TemplateError m = assertThrows(TemplateError.class, () -> PatternTemplateCompiler.compile(
                TemplateSelfTest.template(), b, TemplateSelfTest.config()));
        assertEquals("binding mismatch: unbound=['src'] extra=[\"it's\"]", m.getMessage());
    }

    @Test
    void hashHelpersEqualCPython() {
        // expected values: CPython 3.15.2, cpu_pattern_template_compile._h/_map_hash/_list_hash
        assertEquals("c33439928a8db234b87eb756972ff695808a9df53feee8e9ab85cb4380be8e9a",
                PatternTemplateCompiler.hash("D"));
        assertEquals("e16fd7631fcf9e7acfe2cd9a30303c322c98b064be3b114a10e05028f46f9ff4",
                PatternTemplateCompiler.hash("D", "ab", "c"));
        assertEquals("64746942b00905a60e06fd1dac45e7afb96de8e1dfb1f7720139f804210358f8",
                PatternTemplateCompiler.hash("D", "a", "bc"));
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("b", 1.5);
        cfg.put("a", null);
        assertEquals("c8628b19d8521d13b409fc112ade9536a1c9929257cf1ecaac6f87696bceb06f",
                PatternTemplateCompiler.mapHash("PTCFG1", cfg));
        assertEquals("08fc60cfedbd3f352ff29b87a1d601eb5ffc0a355bad1be5ad283a0cd5964ca7",
                PatternTemplateCompiler.listHash("PTLIST1", List.of("b", 2L, true)));
    }
}

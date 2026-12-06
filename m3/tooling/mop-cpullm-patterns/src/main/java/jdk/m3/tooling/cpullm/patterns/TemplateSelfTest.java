// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The {@code __main__} self-test of {@code cpu_pattern_template_compile.py}: idempotence,
 * permutation invariance over 6 shuffles, unbound-slot rejection, leaf-swap re-keying of exactly
 * {@code {n2, n3, n4, n5}}, and the structural rejections. Prints the same OK line. The shuffles use
 * {@link Random}, not CPython's Mersenne Twister; only their invariance is asserted, so the line is
 * unaffected.
 */
public final class TemplateSelfTest {
    private TemplateSelfTest() { }

    private static Map<String, Object> leaf(String h, boolean assoc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("interface", "fn(inputs,config)->record");
        m.put("logic_hash", h);
        m.put("associative", assoc);
        return m;
    }

    private static Map<String, Object> node(String id, String op, String slot, List<String> parents) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("op", op);
        m.put("slot", slot);
        m.put("parents", new ArrayList<Object>(parents));
        return m;
    }

    /** @return the self-test template (a fresh mutable copy) */
    static Map<String, Object> template() {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("pattern_id", "circuit_breaker");
        t.put("version", "1");
        t.put("ports", new ArrayList<Object>(List.of("request", "result")));
        t.put("slots", new ArrayList<Object>(List.of("src", "invoke", "allow", "agg", "out")));
        List<Object> graph = new ArrayList<>();
        graph.add(node("n1", "SOURCE", "src", List.of()));
        graph.add(node("n2", "MAP", "invoke", List.of("n1")));
        graph.add(node("n3", "FILTER", "allow", List.of("n2")));
        graph.add(node("n4", "FOLD", "agg", List.of("n3")));
        Map<String, Object> n5 = node("n5", "EFFECT", "out", List.of("n4"));
        n5.put("config", new LinkedHashMap<>(Map.of("effect", "emit")));
        graph.add(n5);
        t.put("graph", graph);
        t.put("laws", new ArrayList<Object>(List.of("denied requests never invoke", "state transition deterministic")));
        return t;
    }

    /** @return the self-test bindings */
    static Map<String, Object> bindings() {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("src", leaf("aaa", false));
        b.put("invoke", leaf("bbb", false));
        b.put("allow", leaf("ccc", false));
        b.put("agg", leaf("ddd", true));
        b.put("out", leaf("eee", false));
        return b;
    }

    /** @return the self-test config */
    static Map<String, Object> config() {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("threshold", 5L);
        c.put("window", "PT30S");
        return c;
    }

    /**
     * Runs the self-test.
     *
     * @return the Python OK line
     * @throws IllegalStateException with the Python {@code SystemExit} text when a law fails
     */
    public static String run() {
        CompiledTemplateRecord base = PatternTemplateCompiler.compile(template(), bindings(), config());
        CompiledTemplateRecord again = PatternTemplateCompiler.compile(template(), bindings(), config());
        check(again.equals(base), "not idempotent");
        Set<String> hashes = new HashSet<>();
        for (int seed = 0; seed < 6; seed++) {
            hashes.add(shuffled(seed).planHash());
        }
        check(hashes.equals(Set.of(base.planHash())), "not permutation-invariant");
        Map<String, Object> unbound = bindings();
        unbound.remove("invoke");
        check(rejects(template(), unbound), "unbound slot not rejected");
        Map<String, Object> swapped = bindings();
        swapped.put("invoke", leaf("ZZZ", false));
        CompiledTemplateRecord rec2 = PatternTemplateCompiler.compile(template(), swapped, config());
        Set<String> changed = new HashSet<>();
        base.nodeKeys().forEach((k, v) -> {
            if (!v.equals(rec2.nodeKeys().get(k))) {
                changed.add(k);
            }
        });
        check(changed.equals(Set.of("n2", "n3", "n4", "n5")), "re-key set wrong: " + changed);
        check(!rec2.planHash().equals(base.planHash()), "plan_hash not re-keyed");
        structuralRejections();
        return "cpu_pattern_template_compile OK | idempotent | permutation-invariant (1 plan_hash over 6 "
                + "shuffles) | unbound-slot rejected | leaf-swap re-keys only node+descendants "
                + "({n2,n3,n4,n5}) | dup-id/unknown-op/cycle/non-assoc-FOLD/undeclared-EFFECT rejected | "
                + "plan_hash=" + base.planHash().substring(0, 12);
    }

    @SuppressWarnings("unchecked")
    private static CompiledTemplateRecord shuffled(int seed) {
        Map<String, Object> t = template();
        Random rnd = new Random(seed);
        Collections.shuffle((List<Object>) t.get("graph"), rnd);
        Collections.shuffle((List<Object>) t.get("ports"), rnd);
        Collections.shuffle((List<Object>) t.get("slots"), rnd);
        List<Map.Entry<String, Object>> entries = new ArrayList<>(bindings().entrySet());
        Collections.shuffle(entries, rnd);
        Map<String, Object> b = new LinkedHashMap<>();
        entries.forEach(e -> b.put(e.getKey(), e.getValue()));
        return PatternTemplateCompiler.compile(t, b, config());
    }

    @SuppressWarnings("unchecked")
    private static void structuralRejections() {
        List<Consumer<Map<String, Object>>> mutations = List.of(
            t -> ((List<Object>) t.get("graph")).add(node("n2", "MAP", "invoke", List.of())),
            t -> ((Map<String, Object>) ((List<Object>) t.get("graph")).get(1)).put("op", "BESPOKE"),
            t -> ((List<Object>) ((Map<String, Object>) ((List<Object>) t.get("graph")).get(0)).get("parents")).add("n5"));
        List<String> labels = List.of("dup id", "unknown op", "cycle");
        for (int i = 0; i < mutations.size(); i++) {
            Map<String, Object> t = template();
            mutations.get(i).accept(t);
            check(rejects(t, bindings()), labels.get(i) + " not rejected");
        }
        Map<String, Object> nonAssoc = bindings();
        nonAssoc.put("agg", leaf("ddd", false));
        check(rejects(template(), nonAssoc), "non-associative FOLD not rejected");
        Map<String, Object> t = template();
        ((Map<String, Object>) ((List<Object>) t.get("graph")).get(4)).put("config", new LinkedHashMap<>());
        check(rejects(t, bindings()), "undeclared effect not rejected");
    }

    private static boolean rejects(Map<String, Object> t, Map<String, Object> b) {
        try {
            PatternTemplateCompiler.compile(t, b, config());
            return false;
        } catch (TemplateError e) {
            return true;
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalStateException(message);
        }
    }
}

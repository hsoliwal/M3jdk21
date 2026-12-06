// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Port of the owner's {@code cpu_pattern_synthesis_compile.py}: the reverse compiler from INTENT to
 * KNOWN STRUCTURE. A goal spec's semantic atoms are covered by the deterministic minimum set of
 * catalog-classified leaves (branch and bound, ties broken by the lexicographically smallest leaf
 * tuple); covered atoms become a hash-chained pattern DAG in {@link #SKELETON} order, uncovered
 * atoms become explicit {@code MISSING_LEAF} contracts. Nothing is invented.
 *
 * <p>The Python obtains the catalog from {@code cpu_pattern_catalog.catalog(roots)} (an AST
 * classifier, not part of this port); here the catalog record ({@code {"modules": [{"module",
 * "patterns"}, ...]}}) is an argument. Module names and atoms must be strings ({@code DomainError}).
 */
public final class PatternSynthesisCompiler {
    /** Known pattern to the semantic atom it provides (Python dict order). */
    public static final Map<String, String> PATTERN_ATOM = patternAtoms();
    /** Canonical DAG order of the atoms. */
    public static final List<String> SKELETON = List.of("SOURCE", "CHUNK", "FAN_OUT", "TRANSFORM", "FILTER",
            "FAN_IN", "RETRIEVE", "EXPAND", "CAS", "RETRY", "LEDGER", "CIRCUIT_BREAKER", "TOPOLOGICAL_ORDER",
            "VERIFY");
    /** The compiler's own tooling, excluded from composable leaves (it self-classifies as everything). */
    public static final Set<String> META_MODULES = Set.of("cpu_pattern_catalog", "cpu_pattern_synthesis_compile",
            "cpu_leaf_registry_sync", "cpu_flldcim_compose");

    private PatternSynthesisCompiler() { }

    private static Map<String, String> patternAtoms() {
        String[] pairs = {"fan_out", "FAN_OUT", "filter_specification", "FILTER", "reduce_collector_monoid",
            "FAN_IN", "map_transform", "TRANSFORM", "strategy", "TRANSFORM", "content_addressed_store", "CAS",
            "memoization", "CAS", "event_log_merkle", "LEDGER", "circuit_breaker_gate", "CIRCUIT_BREAKER",
            "topological_pipeline", "TOPOLOGICAL_ORDER", "design_by_contract", "VERIFY", "bm25_retrieval",
            "RETRIEVE", "graph_traversal", "EXPAND", "transaction_saga", "RETRY"};
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(m);
    }

    /**
     * {@code _sha(x)}: SHA-256 hex of {@code x.encode("utf-8")} (strict).
     *
     * @param text text
     * @return lowercase hex digest
     */
    public static String sha(String text) {
        return HexFormat.of().formatHex(PatternTemplateCompiler.sha256().digest(PyValue.utf8Strict(text)));
    }

    /**
     * {@code canonical(o)}: {@code json.dumps(o, sort_keys=True, separators=(",", ":"),
     * ensure_ascii=False, allow_nan=False)}.
     *
     * @param o JSON value
     * @return the canonical text
     */
    public static String canonical(Object o) {
        return PyJson.CANONICAL.dumps(o);
    }

    /**
     * {@code leaf_atom_map}: {@code {module: atoms}} for every non-meta catalog module that provides
     * at least one atom; a repeated module keeps its first position and its last non-empty atoms.
     *
     * @param catalog the catalog record
     * @return module to its atoms (sorted), in catalog order
     */
    public static Map<String, Set<String>> leafAtomMap(Object catalog) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (Object m : PyValue.iterate(PyValue.getItem(catalog, "modules"))) {
            Object module = PyValue.hashable(PyValue.getItem(m, "module"), "set element");
            if (module instanceof String s && META_MODULES.contains(s)) {
                continue;
            }
            Set<String> atoms = new TreeSet<>(PyText.CODE_POINT_ORDER);
            for (Object p : PyValue.iterate(PyValue.getItem(m, "patterns"))) {
                if (PyValue.hashable(p, "dict key") instanceof String ps && PATTERN_ATOM.containsKey(ps)) {
                    atoms.add(PATTERN_ATOM.get(ps));
                }
            }
            if (!atoms.isEmpty()) {
                if (!(module instanceof String name)) {
                    throw PyError.domain("module names must be strings, got " + PyValue.typeName(module));
                }
                out.put(name, atoms);
            }
        }
        return out;
    }

    /**
     * {@code _min_cover(target, leaf_atoms)}: deterministic minimum exact cover by branch and bound;
     * tie-break on the lexicographically smallest leaf tuple. An atom no leaf provides makes the
     * target uncoverable: the result is then empty, as in the Python.
     *
     * @param target atoms to cover
     * @param leafAtoms leaf to atoms
     * @return the chosen leaves, ascending
     */
    public static List<String> minCover(Collection<String> target, Map<String, ? extends Collection<String>> leafAtoms) {
        return MinCover.solve(target, leafAtoms);
    }

    /**
     * {@code synthesize(spec, roots)} with the catalog record given directly.
     *
     * @param spec goal spec, a dict with {@code "atoms"} (other keys only feed {@code spec_hash})
     * @param catalog catalog record
     * @return the plan: {@code spec_hash, nodes, reuse, gaps, complete, all_standard, plan_hash}
     */
    public static Map<String, Object> synthesize(Object spec, Object catalog) {
        List<String> required = orderedUnique(PyValue.getItem(spec, "atoms"));
        String specHash = sha(canonical(spec));
        Map<String, Set<String>> leafAtoms = leafAtomMap(catalog);
        Set<String> provided = new LinkedHashSet<>();
        leafAtoms.values().forEach(provided::addAll);
        Set<String> coverable = new LinkedHashSet<>(required);
        coverable.retainAll(provided);
        List<String> uncovered = new ArrayList<>(required.stream().filter(a -> !provided.contains(a)).toList());
        List<String> chosen = minCover(coverable, leafAtoms);
        Map<String, String> nodeByAtom = new LinkedHashMap<>();
        chosen.forEach(leaf -> leafAtoms.get(leaf).stream().filter(coverable::contains)
                .forEach(atom -> nodeByAtom.putIfAbsent(atom, leaf)));
        List<Object> nodes = new ArrayList<>();
        List<Object> prevKeys = new ArrayList<>();
        for (String atom : SKELETON) {
            if (nodeByAtom.containsKey(atom)) {
                String leaf = nodeByAtom.get(atom);
                String nk = sha(atom + "\0" + leaf + "\0" + canonical(prevKeys));
                nodes.add(node(atom, leaf, nk, "REUSE"));
                prevKeys.add(nk);
            }
        }
        uncovered.forEach(atom -> nodes.add(node(atom, null, sha("MISSING\0" + atom), "MISSING_LEAF")));
        return plan(specHash, nodes, uncovered);
    }

    private static List<String> orderedUnique(Object atoms) {
        List<Object> items = PyValue.iterate(atoms);
        items.forEach(a -> PyValue.hashable(a, "dict key"));
        Set<String> out = new LinkedHashSet<>();
        for (Object a : items) {
            if (!(a instanceof String s)) {
                throw PyError.domain("atoms must be strings, got " + PyValue.typeName(a));
            }
            out.add(s);
        }
        return new ArrayList<>(out);
    }

    private static Map<String, Object> node(String atom, String leaf, String key, String status) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("atom", atom);
        n.put("leaf", leaf);
        n.put("node_key", key);
        n.put("status", status);
        return n;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> plan(String specHash, List<Object> nodes, List<String> uncovered) {
        Set<String> reuse = new TreeSet<>(PyText.CODE_POINT_ORDER);
        nodes.forEach(n -> {
            Object leaf = ((Map<String, Object>) n).get("leaf");
            if (PyValue.truthy(leaf)) {
                reuse.add((String) leaf);
            }
        });
        List<String> gaps = new ArrayList<>(uncovered);
        gaps.sort(PyText.CODE_POINT_ORDER);
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("spec_hash", specHash);
        plan.put("nodes", nodes);
        plan.put("reuse", new ArrayList<>(reuse));
        plan.put("gaps", gaps);
        plan.put("complete", uncovered.isEmpty());
        plan.put("all_standard", Boolean.TRUE);   // every chosen leaf is catalog-classified
        plan.put("plan_hash", sha(canonical(new LinkedHashMap<>(plan))));
        return plan;
    }
}

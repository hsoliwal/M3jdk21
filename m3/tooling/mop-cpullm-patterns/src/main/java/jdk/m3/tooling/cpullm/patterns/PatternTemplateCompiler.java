// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.patterns;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Port of the owner's {@code cpu_pattern_template_compile.py}: the versioned PatternTemplate IR
 * compiler, {@code compile_template(template, bindings, config) -> CompiledTemplateRecord}.
 *
 * <p>Only the finite kernel {@link #KERNEL} is accepted. Rejected with {@link TemplateError}:
 * a missing template key, duplicate slots, unbound or extra bindings, duplicate node ids, unknown
 * ops, parents that are not nodes, nodes binding undeclared slots, FOLD over a non-associative
 * collector, EFFECT without a declared effect, FIXPOINT without {@code max_iterations > 0}, and
 * any cycle (the code rejects every cycle, FIXPOINT included; the module text says "except a
 * bounded FIXPOINT", the code does not). Node keys are content addresses:
 * {@code H("PTNODE1", pattern_id, version, op, H(config), bound logic_hash, *sorted parent keys)},
 * so a changed op/config/version/leaf hash re-keys that node, its descendants and the plan, and
 * nothing else. {@link #hash(String, Object...)} frames each part as a little-endian u64 length
 * plus UTF-8 bytes ({@code struct.pack('<Q', len)}).
 *
 * <p>Inputs are {@link PyJsonLoads} values. Python exceptions other than {@link TemplateError}
 * (KeyError, TypeError, AttributeError, UnicodeEncodeError) are reproduced as {@link PyError} with
 * CPython's type and message. Node ids, slot names and parent references must be strings
 * (others: {@code DomainError}).
 */
public final class PatternTemplateCompiler {
    /** The finite op kernel, in the Python tuple's order. */
    public static final List<String> KERNEL = List.of("SOURCE", "PARTITION", "MAP", "FILTER", "FLATMAP",
            "JOIN", "FOLD", "STATE", "FIXPOINT", "EFFECT", "CHECKPOINT");
    private static final List<String> REQUIRED = List.of("pattern_id", "version", "ports", "slots", "graph");
    private static final String CFG = "PTCFG1";
    private static final String LIST = "PTLIST1";

    private PatternTemplateCompiler() { }

    /** One parsed graph node ({@code nodes[nid]} in the Python). */
    private record Node(String id, String op, Object slot, List<Object> parents, Object config) { }

    /**
     * {@code compile_template(template, bindings, config)}.
     *
     * @param template the template dict
     * @param bindings {@code {slot: {"interface", "logic_hash", "associative"?}}}
     * @param config global config (a dict)
     * @return the compiled record
     * @throws TemplateError when the template is rejected
     */
    public static CompiledTemplateRecord compile(Object template, Object bindings, Object config) {
        Map<?, ?> t = dict(template, "template");
        Map<?, ?> b = dict(bindings, "bindings");
        for (String k : REQUIRED) {
            if (!t.containsKey(k)) {
                throw new TemplateError("template missing " + PyValue.repr(k));
            }
        }
        String pid = PyValue.str(t.get("pattern_id"));
        String ver = PyValue.str(t.get("version"));
        List<String> slots = slots(t.get("slots"));
        checkBindings(slots, b);
        Map<String, Node> nodes = parseGraph(t.get("graph"));
        validate(nodes, slots, b);
        List<String> order = topo(nodes);
        Map<String, String> nodeKeys = nodeKeys(order, nodes, b, pid, ver);
        String templateHash = templateHash(t, pid, ver, slots, nodes);
        List<Object> planParts = new ArrayList<>(List.of(templateHash, ver, bindingsHash(b), mapHash(CFG, config)));
        sortedIds(nodes).forEach(nid -> planParts.add(nodeKeys.get(nid)));
        String planHash = hash("PTPLAN1", planParts.toArray());
        return new CompiledTemplateRecord(pid, ver, planHash, List.copyOf(order), nodeKeys);
    }

    private static Map<?, ?> dict(Object v, String what) {
        if (v instanceof Map<?, ?> m) {
            return m;
        }
        throw PyError.domain(what + " must be a dict, got " + PyValue.typeName(v));
    }

    private static List<String> slots(Object raw) {
        List<Object> items = PyValue.iterate(raw);
        items.forEach(s -> PyValue.hashable(s, "set element"));
        List<String> slots = new ArrayList<>();
        for (Object s : items) {
            if (!(s instanceof String str)) {
                throw PyError.domain("slot names must be strings, got " + PyValue.typeName(s));
            }
            slots.add(str);
        }
        if (new HashSet<>(slots).size() != slots.size()) {
            throw new TemplateError("duplicate slot");
        }
        return slots;
    }

    /** Slots must be bound EXACTLY (no unbound, no extra): no implicit default binding. */
    private static void checkBindings(List<String> slots, Map<?, ?> bindings) {
        Set<String> slotSet = new HashSet<>(slots);
        Set<Object> bound = new HashSet<>(bindings.keySet());
        if (!slotSet.equals(bound)) {
            List<Object> missing = new ArrayList<>(slotSet);
            missing.removeAll(bound);
            List<Object> extra = new ArrayList<>(bound);
            extra.removeAll(slotSet);
            throw new TemplateError("binding mismatch: unbound=" + sortedRepr(missing) + " extra=" + sortedRepr(extra));
        }
    }

    private static String sortedRepr(List<Object> keys) {
        List<String> sorted = new ArrayList<>(keys.stream().map(String.class::cast).toList());
        sorted.sort(PyText.CODE_POINT_ORDER);
        return PyValue.reprList(sorted, "[", "]");
    }

    private static Map<String, Node> parseGraph(Object graph) {
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (Object raw : PyValue.iterate(graph)) {
            Object id = PyValue.hashable(PyValue.getItem(raw, "id"), "dict key");
            if (!(id instanceof String nid)) {
                throw PyError.domain("node ids must be strings, got " + PyValue.typeName(id));
            }
            if (nodes.containsKey(nid)) {
                throw new TemplateError("duplicate node id " + PyValue.repr(nid));
            }
            Object op = PyValue.getItem(raw, "op");
            if (!(op instanceof String o && KERNEL.contains(o))) {
                throw new TemplateError("unknown op " + PyValue.repr(op) + " (kernel only)");
            }
            Object slot = PyValue.get(raw, "slot", null);
            List<Object> parents = PyValue.iterate(PyValue.get(raw, "parents", List.of()));
            Object config = PyValue.get(raw, "config", new LinkedHashMap<String, Object>());
            nodes.put(nid, new Node(nid, o, slot, parents, config));
        }
        return nodes;
    }

    private static void validate(Map<String, Node> nodes, List<String> slots, Map<?, ?> bindings) {
        for (Node n : nodes.values()) {
            String nid = PyValue.repr(n.id());
            for (Object p : n.parents()) {
                if (!(PyValue.hashable(p, "dict key") instanceof String ps && nodes.containsKey(ps))) {
                    throw new TemplateError("node " + nid + " references missing parent " + PyValue.repr(p));
                }
            }
            if (n.slot() != null && !(n.slot() instanceof String s && slots.contains(s))) {
                throw new TemplateError("node " + nid + " binds undeclared slot " + PyValue.repr(n.slot()));
            }
            validateOp(n, nid, bindings);
        }
    }

    private static void validateOp(Node n, String nid, Map<?, ?> bindings) {
        if ("FOLD".equals(n.op())) {                      // FOLD demands a proven-associative collector
            Object b = bindings.get(PyValue.truthy(n.slot()) ? n.slot() : "");
            if (!PyValue.truthy(b) || !PyValue.truthy(PyValue.get(b, "associative", Boolean.FALSE))) {
                throw new TemplateError("FOLD node " + nid + " bound to non-associative collector");
            }
        }
        if ("EFFECT".equals(n.op()) && !PyValue.truthy(PyValue.get(n.config(), "effect", null))) {
            throw new TemplateError("EFFECT node " + nid + " has undeclared effect");
        }
        if ("FIXPOINT".equals(n.op()) && !PyValue.isPositiveInt(PyValue.get(n.config(), "max_iterations", null))) {
            throw new TemplateError("FIXPOINT node " + nid + " not bounded (need max_iterations>0)");
        }
    }

    /**
     * {@code _topo}: Kahn over forward {@code parents}, smallest-id (code point order) tie-break.
     *
     * @param nodes parsed nodes, validated (every parent is a node id)
     * @return the order
     */
    private static List<String> topo(Map<String, Node> nodes) {
        Map<String, Integer> indeg = new HashMap<>();
        Map<String, List<String>> children = new HashMap<>();
        nodes.keySet().forEach(nid -> {
            indeg.put(nid, 0);
            children.put(nid, new ArrayList<>());
        });
        nodes.values().forEach(n -> n.parents().forEach(p -> {
            children.get((String) p).add(n.id());
            indeg.merge(n.id(), 1, Integer::sum);
        }));
        TreeSet<String> ready = new TreeSet<>(PyText.CODE_POINT_ORDER);
        indeg.forEach((nid, d) -> {
            if (d == 0) {
                ready.add(nid);
            }
        });
        List<String> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            String nid = ready.pollFirst();
            order.add(nid);
            List<String> kids = new ArrayList<>(children.get(nid));
            kids.sort(PyText.CODE_POINT_ORDER);
            for (String c : kids) {
                if (indeg.merge(c, -1, Integer::sum) == 0) {
                    ready.add(c);
                }
            }
        }
        if (order.size() != nodes.size()) {
            throw new TemplateError("CYCLE: graph is not acyclic (declare a bounded FIXPOINT to loop)");
        }
        return order;
    }

    private static Map<String, String> nodeKeys(List<String> order, Map<String, Node> nodes, Map<?, ?> bindings,
            String pid, String ver) {
        Map<String, String> keys = new LinkedHashMap<>();
        for (String nid : order) {                        // topo order => parent keys exist first
            Node n = nodes.get(nid);
            Object leafHash = n.slot() != null ? PyValue.getItem(bindings.get(n.slot()), "logic_hash") : "";
            List<String> parents = sortedStrings(n.parents());
            List<Object> parts = new ArrayList<>(List.of(pid, ver, n.op(), mapHash(CFG, n.config())));
            parts.add(leafHash);
            parents.forEach(p -> parts.add(keys.get(p)));
            keys.put(nid, hash("PTNODE1", parts.toArray()));
        }
        return keys;
    }

    /** Template identity via nested sub-hashes (order-independent). */
    private static String templateHash(Map<?, ?> t, String pid, String ver, List<String> slots,
            Map<String, Node> nodes) {
        List<Object> structs = new ArrayList<>();
        for (String nid : sortedIds(nodes)) {
            Node n = nodes.get(nid);
            Object slot = PyValue.truthy(n.slot()) ? n.slot() : "";
            structs.add(hash("PTNODES1", nid, n.op(), slot, listHash(LIST, n.parents()), mapHash(CFG, n.config())));
        }
        String graphHash = hash("PTGRAPH1", structs.toArray());
        String ports = listHash(LIST, t.get("ports"));
        String slotHash = listHash(LIST, slots);
        String laws = listHash(LIST, t.containsKey("laws") ? t.get("laws") : List.of());
        return hash("PTTMPL1", pid, ver, ports, slotHash, graphHash, laws);
    }

    private static String bindingsHash(Map<?, ?> bindings) {
        List<Object> parts = new ArrayList<>();
        for (String s : sortedStrings(new ArrayList<>(bindings.keySet()))) {
            Object b = bindings.get(s);
            Object iface = PyValue.get(b, "interface", "");
            Object logic = PyValue.getItem(b, "logic_hash");
            String assoc = PyValue.truthy(PyValue.get(b, "associative", Boolean.FALSE)) ? "1" : "0";
            parts.add(hash("PTBIND1", s, iface, logic, assoc));
        }
        return hash("PTBINDS1", parts.toArray());
    }

    private static List<String> sortedIds(Map<String, Node> nodes) {
        List<String> ids = new ArrayList<>(nodes.keySet());
        ids.sort(PyText.CODE_POINT_ORDER);
        return ids;
    }

    private static List<String> sortedStrings(List<?> items) {
        List<String> out = new ArrayList<>(items.stream().map(String.class::cast).toList());
        out.sort(PyText.CODE_POINT_ORDER);
        return out;
    }

    /**
     * {@code _map_hash(domain, m)}: {@code for k in sorted(m): parts += [str(k), str(m[k])]}.
     *
     * @param domain domain tag
     * @param m a dict (other shapes fail as CPython does, or with {@code DomainError})
     * @return the hash
     */
    public static String mapHash(String domain, Object m) {
        if (m instanceof Map<?, ?> map) {
            List<Object> parts = new ArrayList<>();
            sortedStrings(new ArrayList<>(map.keySet())).forEach(k -> {
                parts.add(k);
                parts.add(PyValue.str(map.get(k)));
            });
            return hash(domain, parts.toArray());
        }
        List<Object> items = PyValue.iterate(m);
        if (items.isEmpty()) {
            return hash(domain);
        }
        if (m instanceof String) {
            throw PyError.typeError("string indices must be integers, not 'str'");
        }
        if (items.stream().allMatch(String.class::isInstance)) {
            throw PyError.typeError("list indices must be integers or slices, not str");
        }
        throw PyError.domain("config list with non-string items");
    }

    /**
     * {@code _list_hash(domain, xs)}: {@code _h(domain, *sorted(str(x) for x in xs))}.
     *
     * @param domain domain tag
     * @param xs an iterable value
     * @return the hash
     */
    public static String listHash(String domain, Object xs) {
        List<String> items = new ArrayList<>(PyValue.iterate(xs).stream().map(PyValue::str).toList());
        items.sort(PyText.CODE_POINT_ORDER);
        return hash(domain, items.toArray());
    }

    /**
     * {@code _h(domain, *parts)}: SHA-256 over {@code u64le(len) || bytes} for the domain and each
     * {@code str(part)}, encoded strictly as UTF-8.
     *
     * @param domain domain tag
     * @param parts parts ({@code str()} is applied)
     * @return lowercase hex digest
     */
    public static String hash(String domain, Object... parts) {
        MessageDigest d = sha256();
        update(d, PyValue.utf8Strict(domain));
        for (Object p : parts) {
            update(d, PyValue.utf8Strict(PyValue.str(p)));
        }
        return HexFormat.of().formatHex(d.digest());
    }

    private static void update(MessageDigest d, byte[] b) {
        d.update(ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN).putLong(b.length).array());
        d.update(b);
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

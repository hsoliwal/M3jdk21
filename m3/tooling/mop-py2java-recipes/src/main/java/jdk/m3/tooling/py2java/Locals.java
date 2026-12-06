// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Python function-scope analysis for Java declarations. A name assigned anywhere in the function is
 * local (Python rule). Each local is declared AT_FIRST (its first assignment dominates every later
 * site lexically and by block nesting), in a FOR_HEADER (a loop target only used in the body), or
 * HOISTED to the top of the method. effFinal tells whether a lambda may capture it directly. Nested
 * {@code def}s are lifted: a call of one counts as a use of every enclosing local it reads.
 */
final class Locals {
    enum Mode { PARAM, AT_FIRST, FOR_HEADER, HOISTED }

    /** Declaration decision for one local. */
    record Decl(Mode mode, boolean effFinal, Node firstStmt, PyType hint) { }

    private record Site(int pos, List<Integer> path, Node stmt, String kind) { }

    private final Map<String, List<Site>> assigns = new LinkedHashMap<>();
    private final Map<String, List<Site>> uses = new HashMap<>();
    private final Map<Node, Integer> bodyBlock = new HashMap<>();
    private final Map<String, Set<String>> nestedFree = new HashMap<>();
    final Map<String, Decl> decls = new LinkedHashMap<>();
    final Set<String> globalsDeclared = new HashSet<>();
    final Set<String> nonlocals = new HashSet<>();
    final Set<String> cells = new HashSet<>();
    final Map<String, Node> nestedDefs = new LinkedHashMap<>();
    private int pos;
    private int blocks;

    Locals(Node def, List<String> params) {
        collectNested(def.nodes("body"));
        walkBlock(def.nodes("body"), new ArrayList<>());
        for (String p : params) {
            decls.put(p, new Decl(Mode.PARAM, !assigns.containsKey(p), null, null));
        }
        for (Map.Entry<String, List<Site>> e : assigns.entrySet()) {
            if (!decls.containsKey(e.getKey()) && !globalsDeclared.contains(e.getKey())
                    && !nestedDefs.containsKey(e.getKey())) {
                decls.put(e.getKey(), decide(e.getKey(), e.getValue()));
            }
        }
        for (Node inner : nestedDefs.values()) {
            for (String n : nonlocalNames(inner)) {
                Decl d = decls.get(n);
                if (d != null && d.mode() != Mode.PARAM) {
                    cells.add(n);
                    decls.put(n, new Decl(Mode.HOISTED, true, d.firstStmt(), null));
                }
            }
        }
    }

    boolean isLocal(String name) {
        return decls.containsKey(name);
    }

    private void collectNested(List<Node> body) {
        for (Node s : body) {
            if (s.is("FunctionDef")) {
                nestedDefs.put(s.str("name"), s);
            }
        }
        for (Map.Entry<String, Node> e : nestedDefs.entrySet()) {
            nestedFree.put(e.getKey(), freeNames(e.getValue()));
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, Set<String>> e : nestedFree.entrySet()) {
                for (String callee : new ArrayList<>(e.getValue())) {
                    Set<String> more = nestedFree.get(callee);
                    if (more != null && !callee.equals(e.getKey()) && e.getValue().addAll(more)) {
                        grew = true;
                    }
                }
            }
        }
    }

    /** @return names read by nested function {@code def} that it does not bind itself (free variables) */
    static Set<String> freeNames(Node def) {
        Set<String> bound = new HashSet<>();
        Node args = def.node("args");
        for (String f : List.of("posonlyargs", "args", "kwonlyargs")) {
            args.nodes(f).forEach(a -> bound.add(a.str("arg")));
        }
        if (args.node("vararg") != null) {
            bound.add(args.node("vararg").str("arg"));
        }
        Set<String> loads = new LinkedHashSet<>();
        scanNames(def.nodes("body"), bound, loads);
        Set<String> nonlocal = nonlocalNames(def);
        bound.removeAll(nonlocal);
        loads.addAll(nonlocal);
        loads.removeAll(bound);
        return loads;
    }

    private static void scanNames(List<Node> body, Set<String> bound, Set<String> loads) {
        for (Node s : body) {
            scanNode(s, bound, loads);
        }
    }

    private static void scanNode(Node n, Set<String> bound, Set<String> loads) {
        if (n == null) {
            return;
        }
        if (n.is("Name")) {
            Node ctx = n.node("ctx");
            if (ctx != null && ctx.is("Store")) {
                bound.add(n.name());
            } else {
                loads.add(n.name());
            }
            return;
        }
        if (n.is("FunctionDef")) {
            bound.add(n.str("name"));
            Set<String> inner = freeNames(n);
            loads.addAll(inner);
            return;
        }
        for (Json v : n.obj().fields().values()) {
            if (v instanceof Json.Obj o && o.fields().containsKey("_t")) {
                scanNode(new Node(o), bound, loads);
            } else if (v instanceof Json.Arr a) {
                for (Json j : a.items()) {
                    if (j instanceof Json.Obj o && o.fields().containsKey("_t")) {
                        scanNode(new Node(o), bound, loads);
                    }
                }
            }
        }
    }

    /** @return names declared {@code nonlocal} anywhere inside nested function {@code def} */
    static Set<String> nonlocalNames(Node def) {
        Set<String> out = new HashSet<>();
        collectNonlocal(def.nodes("body"), out);
        return out;
    }

    private static void collectNonlocal(List<Node> body, Set<String> out) {
        for (Node s : body) {
            if (s.is("Nonlocal") && s.raw("names") instanceof Json.Arr a) {
                a.items().forEach(j -> out.add(((Json.Str) j).value()));
            }
            for (String f : List.of("body", "orelse", "finalbody")) {
                collectNonlocal(s.nodes(f), out);
            }
            for (Node h : s.nodes("handlers")) {
                collectNonlocal(h.nodes("body"), out);
            }
        }
    }

    /** @return free names of nested function {@code name} (including those of nested functions it calls) */
    Set<String> nestedFreeNames(String name) {
        return nestedFree.getOrDefault(name, Set.of());
    }

    private Decl decide(String name, List<Site> sites) {
        Site first = sites.get(0);
        List<Site> others = new ArrayList<>(sites.subList(1, sites.size()));
        others.addAll(uses.getOrDefault(name, List.of()));
        if ("FOR".equals(first.kind)) {
            int body = bodyBlock.get(first.stmt);
            boolean inside = sites.size() == 1 && others.stream().allMatch(s -> s.path.contains(body));
            return inside ? new Decl(Mode.FOR_HEADER, true, first.stmt, null)
                    : new Decl(Mode.HOISTED, false, first.stmt, null);
        }
        boolean dominates = ("ASSIGN".equals(first.kind) || "UNPACK".equals(first.kind))
                && others.stream().allMatch(s -> s.pos > first.pos && startsWith(s.path, first.path));
        if (dominates) {
            return new Decl(Mode.AT_FIRST, sites.size() == 1, first.stmt, null);
        }
        return new Decl(Mode.HOISTED, false, first.stmt, null);
    }

    private static boolean startsWith(List<Integer> path, List<Integer> prefix) {
        return path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
    }

    private void walkBlock(List<Node> stmts, List<Integer> path) {
        for (Node s : stmts) {
            walkStmt(s, path);
        }
    }

    private List<Integer> child(List<Integer> path) {
        List<Integer> p = new ArrayList<>(path);
        p.add(++blocks);
        return p;
    }

    private void walkStmt(Node s, List<Integer> path) {
        int here = ++pos;
        switch (s.type()) {
            case "Assign" -> {
                uses(s.node("value"), here, path);
                for (Node t : s.nodes("targets")) {
                    target(t, here, path, s, "ASSIGN");
                }
            }
            case "AnnAssign" -> {
                uses(s.node("value"), here, path);
                if (s.node("value") != null) {
                    target(s.node("target"), here, path, s, "ASSIGN");
                }
            }
            case "AugAssign" -> {
                uses(s.node("value"), here, path);
                uses(s.node("target"), here, path);
                target(s.node("target"), here, path, s, "AUG");
            }
            case "For" -> {
                uses(s.node("iter"), here, path);
                List<Integer> body = child(path);
                bodyBlock.put(s, body.get(body.size() - 1));
                target(s.node("target"), here, path, s, "FOR");
                walkBlock(s.nodes("body"), body);
                walkBlock(s.nodes("orelse"), child(path));
            }
            case "While", "If" -> {
                uses(s.node("test"), here, path);
                walkBlock(s.nodes("body"), child(path));
                walkBlock(s.nodes("orelse"), child(path));
            }
            case "Try" -> {
                walkBlock(s.nodes("body"), child(path));
                for (Node h : s.nodes("handlers")) {
                    List<Integer> hp = child(path);
                    if (h.str("name") != null) {
                        site(assigns, h.str("name"), new Site(here, hp, h, "EXCEPT"));
                    }
                    walkBlock(h.nodes("body"), hp);
                }
                walkBlock(s.nodes("orelse"), child(path));
                walkBlock(s.nodes("finalbody"), child(path));
            }
            case "With" -> {
                for (Node item : s.nodes("items")) {
                    uses(item.node("context_expr"), here, path);
                    target(item.node("optional_vars"), here, path, s, "ASSIGN");
                }
                walkBlock(s.nodes("body"), path);
            }
            case "FunctionDef", "ClassDef" -> { }
            case "Global", "Nonlocal" -> { }
            case "Delete" -> s.nodes("targets").forEach(t -> uses(t, here, path));
            default -> {
                for (String f : List.of("value", "test", "msg", "exc")) {
                    uses(s.node(f), here, path);
                }
            }
        }
        if ((s.is("Global") || s.is("Nonlocal")) && s.raw("names") instanceof Json.Arr a) {
            a.items().forEach(j -> globalsDeclared.add(((Json.Str) j).value()));
            if (s.is("Nonlocal")) {
                a.items().forEach(j -> nonlocals.add(((Json.Str) j).value()));
            }
        }
    }

    private void target(Node t, int here, List<Integer> path, Node stmt, String kind) {
        if (t == null) {
            return;
        }
        if (t.is("Name")) {
            site(assigns, t.name(), new Site(here, path, stmt, kind));
        } else if (t.is("Tuple") || t.is("List")) {
            for (Node e : t.nodes("elts")) {
                target(e, here, path, stmt, "FOR".equals(kind) ? "FOR" : "UNPACK");
            }
        } else if (t.is("Starred")) {
            target(t.node("value"), here, path, stmt, kind);
        } else {
            uses(t, here, path);
        }
    }

    private static void site(Map<String, List<Site>> m, String name, Site s) {
        m.computeIfAbsent(name, k -> new ArrayList<>()).add(s);
    }

    private void uses(Node e, int here, List<Integer> path) {
        uses(e, here, path, Set.of());
    }

    private void uses(Node e, int here, List<Integer> path, Set<String> shadow) {
        if (e == null) {
            return;
        }
        Set<String> inner = shadow;
        if (e.is("ListComp") || e.is("SetComp") || e.is("GeneratorExp") || e.is("DictComp") || e.is("Lambda")) {
            inner = new HashSet<>(shadow);
            if (e.is("Lambda")) {
                for (Node a : e.node("args").nodes("args")) {
                    inner.add(a.str("arg"));
                }
            } else {
                for (Node g : e.nodes("generators")) {
                    uses(g.node("iter"), here, path, inner);
                    names(g.node("target"), inner);
                }
            }
        }
        if (e.is("Name") && !inner.contains(e.name())
                && !"Store".equals(e.node("ctx") == null ? "" : e.node("ctx").type())) {
            site(uses, e.name(), new Site(here, path, null, "USE"));
            for (String free : nestedFree.getOrDefault(e.name(), Set.of())) {
                site(uses, free, new Site(here, path, null, "USE"));
            }
        }
        for (Json v : e.obj().fields().values()) {
            if (v instanceof Json.Obj o && o.fields().containsKey("_t")) {
                uses(new Node(o), here, path, inner);
            } else if (v instanceof Json.Arr a) {
                for (Json j : a.items()) {
                    if (j instanceof Json.Obj o && o.fields().containsKey("_t")) {
                        uses(new Node(o), here, path, inner);
                    }
                }
            }
        }
    }

    private static void names(Node t, Set<String> out) {
        if (t == null) {
            return;
        }
        if (t.is("Name")) {
            out.add(t.name());
        }
        for (Node e : t.nodes("elts")) {
            names(e, out);
        }
    }

    /** @return whether {@code name} is assigned anywhere in {@code stmts} (for narrowing safety) */
    static boolean assignedIn(List<Node> stmts, String name) {
        Set<String> bound = new HashSet<>();
        Set<String> loads = new HashSet<>();
        scanNames(stmts, bound, loads);
        return bound.contains(name);
    }
}

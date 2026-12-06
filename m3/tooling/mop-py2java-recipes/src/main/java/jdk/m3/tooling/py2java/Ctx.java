// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Emission state for one function (or the module level). In {@code dry} mode only types are collected;
 * the inference loop re-runs dry passes until every local, parameter and return type is stable.
 */
final class Ctx {
    final Model model;
    final Model.Fn fn;
    final Report report;
    final boolean dry;
    final TreeSet<String> imports;
    private final Deque<Map<String, Code>> scopes = new ArrayDeque<>();
    private final Map<String, String> snapshots = new LinkedHashMap<>();
    private final Map<String, Integer> counters = new HashMap<>();
    final Deque<String> caught = new ArrayDeque<>();
    int lambdaDepth;
    boolean changed;

    Ctx(Model model, Model.Fn fn, Report report, boolean dry, TreeSet<String> imports) {
        this.model = model;
        this.fn = fn;
        this.report = report;
        this.dry = dry;
        this.imports = imports;
    }

    void hit(Rule r) {
        if (!dry) {
            report.hit(r);
        }
    }

    void use(String javaImport) {
        imports.add(javaImport);
    }

    /** @return a residue expression of type {@code t}, recorded as a typed residue row */
    Code residue(String kind, Node n, String detail, PyType t) {
        if (!dry) {
            report.residue(kind, n, detail);
        }
        use("jdk.m3.tooling.py2java.rt.Py");
        String java = t.is(PyType.Kind.BOTTOM) || t.is(PyType.Kind.NONE) || t.is(PyType.Kind.OBJ) ? null : t.java(true);
        PyType rtype = dry && t.is(PyType.Kind.OBJ) ? PyType.BOTTOM : t;
        String text = "Py." + (java == null ? "" : "<" + java + ">") + "residue(\"" + kind + " "
                + (n == null ? "" : n.line() + ":" + n.col()) + " " + Emit.escapeJava(detail) + "\")";
        return new Code(text, !dry && rtype.is(PyType.Kind.BOTTOM) ? PyType.OBJ : rtype, t.primitive(), Code.ATOM, true);
    }

    String fresh(String base) {
        int n = counters.merge(base, 1, Integer::sum);
        return base + "$" + n;
    }

    void push(Map<String, Code> scope) {
        scopes.push(scope);
    }

    void pop() {
        scopes.pop();
    }

    Code scoped(String name) {
        for (Map<String, Code> s : scopes) {
            Code c = s.get(name);
            if (c != null) {
                return c;
            }
        }
        return null;
    }

    /** @return the snapshot local for a non-effectively-final local read inside a lambda */
    String snapshot(String javaName) {
        return snapshots.computeIfAbsent(javaName, k -> fresh(k.replace("$", "") + "$s"));
    }

    /** @return and clear pending snapshot declarations as Java statements */
    List<String> takeSnapshots() {
        List<String> out = new ArrayList<>();
        snapshots.forEach((local, snap) -> out.add("final " + localType(local) + " " + snap + " = " + local + ";"));
        snapshots.clear();
        return out;
    }

    private String localType(String javaName) {
        String py = javaName.endsWith("_") && Emit.KEYWORDS.contains(javaName.substring(0, javaName.length() - 1))
                ? javaName.substring(0, javaName.length() - 1) : javaName;
        PyType t = fn.locals.get(py);
        if (t == null && fn.param(py) != null) {
            t = fn.param(py).type();
        }
        if (t == null && fn.captured.contains(py)) {
            t = fn.capturedType(py);
        }
        return t == null ? "Object" : t.java(false);
    }

    /** Joins {@code t} into local {@code name}; flags a change for the inference fixpoint. */
    void assign(String name, PyType t) {
        PyType old = fn.locals.getOrDefault(name, PyType.BOTTOM);
        PyType j = PyType.join(old, t);
        if (!j.equals(old)) {
            fn.locals.put(name, j);
            changed = true;
        }
    }

    /** Joins {@code t} into parameter {@code name} (a parameter rebound in the body). */
    void assignParam(Model.Param p, PyType t) {
        if (p.accept(t)) {
            changed = true;
        }
    }

    PyType local(String name) {
        return fn == null ? null : fn.locals.get(name);
    }

    void ret(PyType t) {
        PyType j = PyType.join(fn.ret, t);
        if (!j.equals(fn.ret)) {
            fn.ret = j;
            changed = true;
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Statement rules: Python ast statement -> Java statements (4-space indented lines). */
final class Stmts {
    private static final Set<String> EXCEPTIONS = Set.of("ValueError", "KeyError", "TypeError", "RuntimeError",
            "IndexError", "AssertionError", "SystemExit", "NotImplementedError", "OSError", "ZeroDivisionError",
            "Exception", "LookupError", "AttributeError", "StopIteration", "FileNotFoundError", "OverflowError",
            "UnicodeError", "ArithmeticError");

    private final Emit em;
    private final Ctx ctx;
    private final Deque<String> loopFlags = new ArrayDeque<>();

    Stmts(Emit em) {
        this.em = em;
        this.ctx = em.ctx;
    }

    private static String pad(int depth) {
        return "    ".repeat(depth);
    }

    List<String> block(List<Node> stmts, int depth) {
        List<String> out = new ArrayList<>();
        for (Node s : stmts) {
            out.addAll(stmt(s, depth));
        }
        return out;
    }

    private List<String> withSnapshots(List<String> lines, int depth) {
        List<String> out = new ArrayList<>();
        for (String snap : ctx.takeSnapshots()) {
            out.add(pad(depth) + snap);
        }
        out.addAll(lines);
        return out;
    }

    private List<String> one(int depth, String line) {
        return withSnapshots(new ArrayList<>(List.of(pad(depth) + line)), depth);
    }

    private List<String> residueStmt(Node s, int depth, String kind, String detail) {
        Code r = ctx.residue(kind, s, detail, PyType.NONE);
        return one(depth, r.js() + ";");
    }

    List<String> stmt(Node s, int depth) {
        return switch (s.type()) {
            case "Expr" -> exprStmt(s, depth);
            case "Assign" -> assign(s, depth);
            case "AnnAssign" -> s.node("value") == null ? List.of() : assignTo(s, s.node("target"), s.node("value"), depth);
            case "AugAssign" -> augAssign(s, depth);
            case "Return" -> ret(s, depth);
            case "If" -> ifStmt(s, depth);
            case "For" -> forStmt(s, depth);
            case "While" -> whileStmt(s, depth);
            case "Break" -> brk(depth);
            case "Continue" -> hit(Rule.BREAK_CONTINUE_PASS, one(depth, "continue;"));
            case "Pass" -> hit(Rule.BREAK_CONTINUE_PASS, List.of());
            case "Assert" -> assertStmt(s, depth);
            case "Try" -> tryStmt(s, depth);
            case "Raise" -> raise(s, depth);
            case "Import", "ImportFrom" -> importStmt(s, depth);
            case "FunctionDef" -> hit(Rule.CLOSURE_LIFT, List.of());
            case "Global", "Nonlocal" -> List.of();
            case "Delete" -> delete(s, depth);
            case "With" -> with(s, depth);
            default -> residueStmt(s, depth, "UNSUPPORTED_STMT", s.type());
        };
    }

    private List<String> hit(Rule r, List<String> lines) {
        ctx.hit(r);
        return lines;
    }

    private List<String> importStmt(Node s, int depth) {
        for (Node a : s.nodes("names")) {
            String n = s.is("ImportFrom") ? s.str("module") : a.str("name");
            if (n == null || !Model.MODULES.contains(n.split("\\.")[0])) {
                return residueStmt(s, depth, "LOCAL_IMPORT", String.valueOf(n));
            }
        }
        ctx.hit(Rule.IMPORT_STDLIB);
        return List.of();
    }

    private List<String> brk(int depth) {
        ctx.hit(Rule.BREAK_CONTINUE_PASS);
        String flag = loopFlags.isEmpty() ? null : loopFlags.peek();
        return one(depth, flag == null || flag.isEmpty() ? "break;" : flag + " = true; break;");
    }

    private List<String> exprStmt(Node s, int depth) {
        Node v = s.node("value");
        if (v.strConst() != null) {
            return hit(Rule.FUNC_DOCSTRING, List.of());
        }
        Code c = em.expr(v);
        if (!c.call()) {
            if (c.js().startsWith("Py.") && c.js().contains("residue(")) {
                return one(depth, c.js() + ";");
            }
            return residueStmt(s, depth, "EXPR_STMT_VALUE", v.type());
        }
        ctx.hit(Rule.EXPR_STMT);
        if (c.js().contains("; ") && c.type().is(PyType.Kind.NONE) && !c.js().contains("->")) {
            List<String> lines = new ArrayList<>();
            for (String part : c.js().split("; ")) {
                lines.add(pad(depth) + part + ";");
            }
            return withSnapshots(lines, depth);
        }
        return one(depth, c.js() + ";");
    }

    private List<String> assign(Node s, int depth) {
        List<Node> targets = s.nodes("targets");
        if (targets.size() == 1) {
            return assignTo(s, targets.get(0), s.node("value"), depth);
        }
        if (targets.stream().allMatch(t -> t.is("Name"))) {
            List<String> out = new ArrayList<>(assignTo(s, targets.get(targets.size() - 1), s.node("value"), depth));
            for (int i = targets.size() - 2; i >= 0; i--) {
                out.addAll(assignTo(s, targets.get(i), targets.get(targets.size() - 1), depth));
            }
            ctx.hit(Rule.CHAINED_ASSIGN);
            return out;
        }
        return residueStmt(s, depth, "CHAINED_ASSIGN", targets.size() + " targets");
    }

    /** @return {@code name.v = value;} for a nonlocal cell, joining the type into the owning function */
    private String cellStore(String name, Code v) {
        Model.Fn owner = ctx.fn.scope.isLocal(name) ? ctx.fn : ctx.fn.owner(name);
        PyType old = owner.locals.getOrDefault(name, PyType.BOTTOM);
        PyType j = PyType.join(old, v.type());
        if (!j.equals(old)) {
            owner.locals.put(name, j);
            ctx.changed = true;
        }
        ctx.hit(Rule.NONLOCAL_CELL);
        return Emit.javaName(name) + ".v = " + em.to(v, j).js() + ";";
    }

    private String declare(Node s, String name, Code v) {
        if (ctx.fn.scope.cells.contains(name)) {
            return cellStore(name, v);
        }
        Locals.Decl d = ctx.fn.scope.decls.get(name);
        String jn = Emit.javaName(name);
        if (d != null && d.mode() == Locals.Mode.PARAM) {
            Model.Param p = ctx.fn.param(name);
            ctx.assignParam(p, v.type());
            ctx.hit(Rule.LOCAL_DECL);
            return jn + " = " + em.to(v, p.type()).js() + ";";
        }
        ctx.assign(name, v.type());
        PyType t = ctx.fn.locals.getOrDefault(name, v.type());
        Code cv = em.to(v, t);
        if (d != null && d.mode() == Locals.Mode.AT_FIRST && d.firstStmt().equals(s)) {
            ctx.hit(Rule.LOCAL_DECL);
            return t.java(false) + " " + jn + " = " + cv.js() + ";";
        }
        ctx.hit(d != null && d.mode() == Locals.Mode.HOISTED ? Rule.LOCAL_HOIST : Rule.LOCAL_DECL);
        return jn + " = " + cv.js() + ";";
    }

    private List<String> assignTo(Node s, Node t, Node value, int depth) {
        if (t.is("Name")) {
            if (ctx.fn == null) {
                return residueStmt(s, depth, "MODULE_STATEMENT", "assignment outside a function");
            }
            if (ctx.fn.captured.contains(t.name()) && !ctx.fn.scope.isLocal(t.name())) {
                if (!ctx.fn.scope.nonlocals.contains(t.name()) || !ctx.fn.isCell(t.name())) {
                    return residueStmt(s, depth, "NONLOCAL_ASSIGN", t.name());
                }
                Code v = em.expr(value);
                return one(depth, cellStore(t.name(), v));
            }
            Code v = em.expr(value);
            return one(depth, declare(s, t.name(), v));
        }
        if (t.is("Tuple") || t.is("List")) {
            Code v = em.exprTupleRecord(value);
            List<Node> elts = t.nodes("elts");
            if (v.type().is(PyType.Kind.OPT) && !v.type().arg(0).primitive()) {
                v = v.withType(v.type().arg(0));
            }
            PyType vt = v.type();
            boolean record = vt.is(PyType.Kind.TUPLE) && vt.args().size() == elts.size() && vt.record();
            boolean seq = vt.is(PyType.Kind.LIST) || vt.is(PyType.Kind.OBJ);
            if (!(record || seq) || elts.stream().anyMatch(x -> !x.is("Name"))) {
                return residueStmt(s, depth, "UNPACK", vt + " -> " + elts.size() + " targets");
            }
            ctx.hit(Rule.TUPLE_UNPACK);
            String tmp = ctx.fresh("t");
            List<String> lines = new ArrayList<>();
            if (record) {
                lines.add(pad(depth) + "var " + tmp + " = " + v.js() + ";");
            } else {
                lines.add(pad(depth) + "var " + tmp + " = " + em.rt("PyColl") + ".unpack(" + v.js() + ", " + elts.size()
                        + ");");
            }
            for (int i = 0; i < elts.size(); i++) {
                PyType ti = record ? vt.arg(i) : vt.is(PyType.Kind.LIST) ? vt.arg(0) : PyType.OBJ;
                String acc = record ? tmp + "." + (char) ('a' + i) + "()" : tmp + ".get(" + i + ")";
                Code part = new Code(acc, ti, ti.primitive(), Code.ATOM, true);
                lines.add(pad(depth) + declare(s, elts.get(i).name(), part));
            }
            return withSnapshots(lines, depth);
        }
        if (t.is("Subscript") && !t.node("slice").is("Slice")) {
            Code container = em.expr(t.node("value"));
            Code key = em.expr(t.node("slice"));
            Code v = em.expr(value);
            return one(depth, setItem(em, s, container, t.node("value"), key, v).js() + ";");
        }
        if (t.is("Attribute") && t.node("value").is("Name") && "self".equals(t.node("value").name()) && ctx.fn != null
                && ctx.fn.owner != null) {
            Code v = em.expr(value);
            Model.Cls cls = ctx.fn.owner;
            cls.field(t.str("attr"), v.type(), ctx);
            ctx.hit(Rule.CLASS_FIELD);
            PyType ft = cls.fieldType(t.str("attr"));
            return one(depth, "this." + Emit.javaName(t.str("attr")) + " = " + em.to(v, ft == null ? v.type() : ft).js()
                    + ";");
        }
        if (t.is("Attribute")) {
            Code obj = em.expr(t.node("value"));
            if (obj.type().is(PyType.Kind.CLASS)) {
                Model.Cls cls = (Model.Cls) obj.type().ref();
                if (cls.kind == Model.ClsKind.PLAIN) {
                    Code v = em.expr(value);
                    cls.field(t.str("attr"), v.type(), ctx);
                    ctx.hit(Rule.CLASS_FIELD);
                    PyType ft = cls.fieldType(t.str("attr"));
                    return one(depth, obj.at(Code.ATOM) + "." + Emit.javaName(t.str("attr")) + " = "
                            + em.to(v, ft == null ? v.type() : ft).js() + ";");
                }
            }
        }
        return residueStmt(s, depth, "ASSIGN_TARGET", t.type());
    }

    /** @return the Java statement expression for {@code container[key] = v} (refining the container type) */
    static Code setItem(Emit em, Node at, Code container, Node containerNode, Code key, Code v) {
        Ctx ctx = em.ctx;
        PyType ct = container.type();
        if (ct.is(PyType.Kind.OPT)) {
            ct = ct.arg(0);
        }
        if (ct.is(PyType.Kind.DICT)) {
            PyType nk = PyType.join(ct.arg(0), key.type());
            PyType nv = PyType.join(ct.arg(1), v.type());
            em.calls.methods.refine(containerNode, PyType.dict(nk, nv));
            ctx.hit(Rule.SUBSCRIPT_STORE);
            PyType kt = ct.arg(0).is(PyType.Kind.BOTTOM) ? nk : ct.arg(0);
            PyType vt = ct.arg(1).is(PyType.Kind.BOTTOM) ? nv : ct.arg(1);
            String kj = em.to(key, kt).js();
            if (key.type().is(PyType.Kind.OBJ) || key.type().is(PyType.Kind.BOTTOM)) {
                kj = em.rt("Py") + ".hashable(" + key.js() + ")";
                kj = kt.is(PyType.Kind.OBJ) || kt.is(PyType.Kind.BOTTOM) ? kj : em.rt("Py") + ".<" + kt.java(true) + ">cast("
                        + kj + ")";
            }
            return Code.call(container.at(Code.ATOM) + ".put(" + kj + ", " + em.to(v, vt).js() + ")", PyType.NONE);
        }
        if (ct.is(PyType.Kind.LIST) && (key.type().is(PyType.Kind.INT) || Emit.narrow(key).type().is(PyType.Kind.INT))) {
            em.calls.methods.refine(containerNode, PyType.list(v.type()));
            ctx.hit(Rule.SUBSCRIPT_STORE);
            PyType et = ct.arg(0).is(PyType.Kind.BOTTOM) ? v.type() : PyType.join(ct.arg(0), v.type());
            return Code.call(em.rt("PyColl") + ".setitem(" + container.js() + ", " + Emit.narrow(key).unboxed() + ", "
                    + em.to(v, et.equals(ct.arg(0)) ? et : ct.arg(0).is(PyType.Kind.BOTTOM) ? PyType.OBJ : ct.arg(0)).js()
                    + ")", PyType.NONE);
        }
        if (ct.is(PyType.Kind.OBJ) || ct.is(PyType.Kind.BOTTOM)) {
            ctx.hit(Rule.SUBSCRIPT_DYN);
            String kj = key.type().primitive() && !key.boxed() ? "(Object) " + key.at(Code.UNARY) : key.js();
            String vj = v.type().primitive() && !v.boxed() ? "(Object) " + v.at(Code.UNARY) : v.js();
            return Code.call(em.rt("Py") + ".setitem(" + container.js() + ", " + kj + ", " + vj + ")", PyType.NONE);
        }
        return ctx.residue("SUBSCRIPT_STORE", at, ct.toString(), PyType.NONE);
    }

    private List<String> augAssign(Node s, int depth) {
        Node t = s.node("target");
        String op = s.node("op").type();
        if (ctx.fn == null) {
            return residueStmt(s, depth, "AUG_ASSIGN_TARGET", "module level");
        }
        if (t.is("Subscript") && !t.node("slice").is("Slice") && Emit.pure(t.node("value")) && Emit.pure(t.node("slice"))) {
            Code container = em.expr(t.node("value"));
            Code key = em.expr(t.node("slice"));
            Code cur = em.expr(t);
            Code v = em.expr(s.node("value"));
            Code sum = em.binop(s, op, Emit.narrow(cur), Emit.narrow(v));
            ctx.hit(Rule.AUG_ASSIGN);
            return one(depth, setItem(em, s, container, t.node("value"), key, sum).js() + ";");
        }
        if (t.is("Attribute") && Emit.pure(t.node("value"))) {
            Code cur = em.expr(t);
            Code v = em.expr(s.node("value"));
            Code sum = em.binop(s, op, Emit.narrow(cur), Emit.narrow(v));
            ctx.hit(Rule.AUG_ASSIGN);
            Node assign = s;
            return assignToCode(assign, t, sum, depth);
        }
        if (!t.is("Name")) {
            return residueStmt(s, depth, "AUG_ASSIGN_TARGET", t.type());
        }
        Code cur = em.name(t);
        Code v = em.expr(s.node("value"));
        String jn = cur.js();
        PyType ct = cur.type();
        PyType vt = v.type();
        if (op.equals("Add") && ct.is(PyType.Kind.LIST)) {
            Code it = em.iterable(v, s);
            ctx.assign(t.name(), PyType.list(it.type()));
            ctx.hit(Rule.AUG_ASSIGN);
            return one(depth, jn + ".addAll(" + em.rt("PyColl") + ".<" + PyType.join(ct.arg(0), it.type()).java(true)
                    + ">listOf(" + it.js() + "));");
        }
        if ((op.equals("BitOr") || op.equals("BitAnd") || op.equals("Sub")) && ct.is(PyType.Kind.SET)) {
            Code it = em.iterable(v, s);
            ctx.assign(t.name(), op.equals("BitOr") ? PyType.set(it.type()) : ct);
            ctx.hit(Rule.SET_OPS);
            String m = op.equals("BitOr") ? "addAll" : op.equals("BitAnd") ? "retainAll" : "removeAll";
            return one(depth, jn + "." + m + "(" + em.rt("PyColl") + ".listOf(" + it.js() + "));");
        }
        if (ct.is(PyType.Kind.BOTTOM)) {
            if (ctx.fn.scope.cells.contains(t.name()) || ctx.fn.captured.contains(t.name())) {
                Code sum0 = em.binop(s, op, Emit.narrow(cur), Emit.narrow(v));
                return one(depth, cellStore(t.name(), sum0));
            }
            ctx.assign(t.name(), vt);
            return List.of();
        }
        Code sum = em.binop(s, op, Emit.narrow(cur), Emit.narrow(v));
        if (ctx.fn.scope.cells.contains(t.name()) || ctx.fn.captured.contains(t.name()) && ctx.fn.isCell(t.name())) {
            return one(depth, cellStore(t.name(), sum));
        }
        ctx.hit(Rule.AUG_ASSIGN);
        Locals.Decl d = ctx.fn.scope.decls.get(t.name());
        if (d != null && d.mode() == Locals.Mode.PARAM) {
            ctx.assignParam(ctx.fn.param(t.name()), sum.type());
            return one(depth, jn + " = " + em.to(sum, ctx.fn.param(t.name()).type()).js() + ";");
        }
        ctx.assign(t.name(), sum.type());
        PyType decl = ctx.fn.locals.getOrDefault(t.name(), sum.type());
        String target = Emit.javaName(t.name());
        return one(depth, target + " = " + em.to(sum, decl).js() + ";");
    }

    private List<String> assignToCode(Node s, Node t, Code v, int depth) {
        Code obj = em.expr(t.node("value"));
        PyType ot = obj.type();
        if (ot.is(PyType.Kind.CLASS)) {
            Model.Cls cls = (Model.Cls) ot.ref();
            cls.field(t.str("attr"), v.type(), ctx);
            PyType ft = cls.fieldType(t.str("attr"));
            return one(depth, obj.at(Code.ATOM) + "." + Emit.javaName(t.str("attr")) + " = "
                    + em.to(v, ft == null ? v.type() : ft).js() + ";");
        }
        return residueStmt(s, depth, "AUG_ASSIGN_TARGET", "attribute of " + ot);
    }

    private List<String> ret(Node s, int depth) {
        Node v = s.node("value");
        ctx.hit(Rule.RETURN);
        if (v == null) {
            ctx.ret(PyType.NONE);
            return one(depth, ctx.fn.returnType().is(PyType.Kind.NONE) ? "return;" : "return null;");
        }
        if (v.strConst() != null || !(v.is("Constant") && v.raw("value") instanceof Json.Null)) {
            ctx.fn.valueReturn = true;
        }
        Code c = em.exprTupleRecord(v);
        ctx.ret(c.type());
        if (ctx.fn.returnType().is(PyType.Kind.NONE)) {
            return c.call() ? one(depth, c.js() + "; return;") : one(depth, "return;");
        }
        PyType rt = ctx.fn.returnType();
        if (c.type().is(PyType.Kind.NONE) && rt.primitive()) {
            return one(depth, "return null;");
        }
        return one(depth, "return " + em.to(c, rt).js() + ";");
    }

    private List<String> ifStmt(Node s, int depth) {
        Boolean folded = em.calls.staticIsinstance(s.node("test"));
        if (folded != null) {
            ctx.hit(Rule.ISINSTANCE);
            return block(folded ? s.nodes("body") : s.nodes("orelse"), depth);
        }
        List<String> lines = new ArrayList<>();
        List<String> headSnaps = new ArrayList<>();
        Node cur = s;
        String kw = "if (";
        while (true) {
            Code test = em.test(cur.node("test"));
            for (String snap : ctx.takeSnapshots()) {
                headSnaps.add(pad(depth) + snap);
            }
            ctx.hit(Rule.IF);
            Map<String, Code> narrowing = em.calls.narrowing(cur.node("test"));
            if (narrowing != null && narrowing.keySet().stream().anyMatch(n -> Locals.assignedIn(s.nodes("body"), n))) {
                narrowing = null;
            }
            if (narrowing != null) {
                ctx.push(narrowing);
            }
            List<String> body = block(cur.nodes("body"), depth + 1);
            if (narrowing != null) {
                ctx.pop();
            }
            lines.add(pad(depth) + kw + test.js() + ") {");
            lines.addAll(body);
            List<Node> orelse = cur.nodes("orelse");
            if (orelse.size() == 1 && orelse.get(0).is("If") && em.calls.staticIsinstance(orelse.get(0).node("test"))
                    == null) {
                cur = orelse.get(0);
                kw = "} else if (";
                continue;
            }
            if (!orelse.isEmpty()) {
                lines.add(pad(depth) + "} else {");
                lines.addAll(block(orelse, depth + 1));
            }
            lines.add(pad(depth) + "}");
            break;
        }
        headSnaps.addAll(lines);
        return headSnaps;
    }

    private List<String> forStmt(Node s, int depth) {
        Code it = em.iterable(em.expr(s.node("iter")), s);
        List<String> snaps = new ArrayList<>();
        for (String snap : ctx.takeSnapshots()) {
            snaps.add(pad(depth) + snap);
        }
        Node t = s.node("target");
        List<String> lines = new ArrayList<>(snaps);
        boolean hasElse = !s.nodes("orelse").isEmpty();
        String flag = hasElse ? ctx.fresh("broke") : "";
        if (hasElse) {
            ctx.hit(Rule.LOOP_ELSE);
            lines.add(pad(depth) + "boolean " + flag + " = false;");
        }
        PyType elem = it.type();
        if (t.is("Name")) {
            Locals.Decl d = ctx.fn.scope.decls.get(t.name());
            String jn = Emit.javaName(t.name());
            ctx.hit(Rule.FOR_EACH);
            if (d != null && d.mode() == Locals.Mode.PARAM) {
                ctx.assignParam(ctx.fn.param(t.name()), elem);
                String tmp = ctx.fresh(jn);
                lines.add(pad(depth) + "for (" + elemJava(elem) + " " + tmp + " : " + it.js() + ") {");
                lines.add(pad(depth + 1) + jn + " = " + em.to(Code.atom(tmp, elem), ctx.fn.param(t.name()).type()).js()
                        + ";");
            } else {
                ctx.assign(t.name(), elem);
                PyType declared = ctx.fn.locals.getOrDefault(t.name(), elem);
                if (d != null && d.mode() == Locals.Mode.FOR_HEADER && declared.equals(elem)) {
                    lines.add(pad(depth) + "for (" + declared.java(false) + " " + jn + " : " + it.js() + ") {");
                } else {
                    String tmp = ctx.fresh(jn);
                    lines.add(pad(depth) + "for (" + elemJava(elem) + " " + tmp + " : " + it.js() + ") {");
                    String decl = d != null && d.mode() == Locals.Mode.FOR_HEADER ? declared.java(false) + " " : "";
                    lines.add(pad(depth + 1) + decl + jn + " = " + em.to(new Code(tmp, elem, elem.primitive() && false,
                            Code.ATOM, false), declared).js() + ";");
                }
            }
        } else if ((t.is("Tuple") || t.is("List")) && unpackable(t, elem)) {
            ctx.hit(Rule.FOR_TUPLE);
            String tmp = ctx.fresh("e");
            lines.add(pad(depth) + "for (" + elemJava(elem) + " " + tmp + " : " + it.js() + ") {");
            Map<String, Code> parts = new java.util.LinkedHashMap<>();
            em.unpackInto(t, Code.atom(tmp, elem), parts);
            for (Map.Entry<String, Code> p : parts.entrySet()) {
                String name = p.getKey();
                Code part = p.getValue();
                Locals.Decl d = ctx.fn.scope.decls.get(name);
                String jn = Emit.javaName(name);
                if (d != null && d.mode() == Locals.Mode.PARAM) {
                    ctx.assignParam(ctx.fn.param(name), part.type());
                    lines.add(pad(depth + 1) + jn + " = " + em.to(part, ctx.fn.param(name).type()).js() + ";");
                    continue;
                }
                ctx.assign(name, part.type());
                PyType declared = ctx.fn.locals.getOrDefault(name, part.type());
                lines.add(pad(depth + 1) + (d != null && d.mode() == Locals.Mode.FOR_HEADER
                        ? declared.java(false) + " " + jn : jn) + " = " + em.to(part, declared).js() + ";");
            }
        } else {
            return residueStmt(s, depth, "FOR_TARGET", t.type() + " over " + elem);
        }
        loopFlags.push(flag);
        lines.addAll(block(s.nodes("body"), depth + 1));
        loopFlags.pop();
        lines.add(pad(depth) + "}");
        if (hasElse) {
            lines.add(pad(depth) + "if (!" + flag + ") {");
            lines.addAll(block(s.nodes("orelse"), depth + 1));
            lines.add(pad(depth) + "}");
        }
        return lines;
    }

    private static String elemJava(PyType elem) {
        return elem.is(PyType.Kind.BOTTOM) ? "Object" : elem.java(true);
    }

    private boolean unpackable(Node t, PyType elem) {
        Map<String, Code> probe = new HashMap<>();
        if (!em.unpackInto(t, Code.atom("x", elem), probe)) {
            return false;
        }
        return t.nodes("elts").stream().allMatch(x -> x.is("Name") || x.is("Tuple") || x.is("List"));
    }

    private List<String> whileStmt(Node s, int depth) {
        boolean hasElse = !s.nodes("orelse").isEmpty();
        String flag = hasElse ? ctx.fresh("broke") : "";
        Code test = em.test(s.node("test"));
        List<String> snaps = ctx.takeSnapshots();
        ctx.hit(Rule.WHILE);
        List<String> lines = new ArrayList<>();
        if (hasElse) {
            ctx.hit(Rule.LOOP_ELSE);
            lines.add(pad(depth) + "boolean " + flag + " = false;");
        }
        if (snaps.isEmpty()) {
            lines.add(pad(depth) + "while (" + test.js() + ") {");
        } else {
            lines.add(pad(depth) + "while (true) {");
            for (String snap : snaps) {
                lines.add(pad(depth + 1) + snap);
            }
            lines.add(pad(depth + 1) + "if (!" + test.at(Code.UNARY) + ") {");
            lines.add(pad(depth + 2) + "break;");
            lines.add(pad(depth + 1) + "}");
        }
        loopFlags.push(flag);
        lines.addAll(block(s.nodes("body"), depth + 1));
        loopFlags.pop();
        lines.add(pad(depth) + "}");
        if (hasElse) {
            lines.add(pad(depth) + "if (!" + flag + ") {");
            lines.addAll(block(s.nodes("orelse"), depth + 1));
            lines.add(pad(depth) + "}");
        }
        return lines;
    }

    private List<String> assertStmt(Node s, int depth) {
        Code test = em.test(s.node("test"));
        String msg = "";
        if (s.node("msg") != null) {
            Code m = em.expr(s.node("msg"));
            msg = em.strOf(m);
        }
        ctx.hit(Rule.ASSERT);
        List<String> lines = new ArrayList<>();
        lines.add(pad(depth) + "if (!" + test.at(Code.UNARY) + ") {");
        lines.add(pad(depth + 1) + "throw " + em.rt("PyError") + ".of(\"AssertionError\", " + (msg.isEmpty() ? "\"\"" : msg)
                + ");");
        lines.add(pad(depth) + "}");
        return withSnapshots(lines, depth);
    }

    private List<String> tryStmt(Node s, int depth) {
        List<String> lines = new ArrayList<>();
        boolean hasElse = !s.nodes("orelse").isEmpty();
        String ok = hasElse ? ctx.fresh("ok") : null;
        if (hasElse) {
            lines.add(pad(depth) + "boolean " + ok + " = true;");
        }
        lines.add(pad(depth) + "try {");
        lines.addAll(block(s.nodes("body"), depth + 1));
        List<Node> handlers = s.nodes("handlers");
        if (!handlers.isEmpty()) {
            String var = ctx.fresh("ex");
            lines.add(pad(depth) + "} catch (RuntimeException " + var + ") {");
            if (hasElse) {
                lines.add(pad(depth + 1) + ok + " = false;");
            }
            String kw = "if (";
            boolean catchAll = false;
            for (Node h : handlers) {
                Node type = h.node("type");
                List<String> names = new ArrayList<>();
                if (type == null) {
                    names.add("BaseException");
                } else if (type.is("Name")) {
                    names.add(type.name());
                } else if (type.is("Tuple") && type.nodes("elts").stream().allMatch(x -> x.is("Name"))) {
                    type.nodes("elts").forEach(x -> names.add(x.name()));
                } else {
                    return residueStmt(s, depth, "EXCEPT_TYPE", type.type());
                }
                for (String nm : names) {
                    if (!EXCEPTIONS.contains(nm) && !"BaseException".equals(nm) && ctx.model.cls(nm) == null) {
                        return residueStmt(s, depth, "EXCEPT_TYPE", nm);
                    }
                }
                ctx.hit(names.equals(List.of("Exception")) ? Rule.TRY_EXCEPT_ALL : Rule.EXCEPT_TYPED);
                List<String> conds = new ArrayList<>();
                names.forEach(nm -> conds.add(em.rt("PyError") + ".matches(" + var + ", " + Emit.lit(nm) + ")"));
                boolean all = names.contains("BaseException");
                lines.add(pad(depth + 1) + (all ? (kw.equals("if (") ? "{" : "} else {") : kw + String.join(" || ", conds)
                        + ") {"));
                if (h.str("name") != null) {
                    String hn = Emit.javaName(h.str("name"));
                    ctx.assign(h.str("name"), PyType.EXC);
                    Locals.Decl d = ctx.fn.scope.decls.get(h.str("name"));
                    String decl = d != null && d.mode() == Locals.Mode.HOISTED ? "" : "PyError ";
                    lines.add(pad(depth + 2) + decl + hn + " = " + em.rt("PyError") + ".wrap(" + var + ");");
                }
                ctx.caught.push(var);
                lines.addAll(block(h.nodes("body"), depth + 2));
                ctx.caught.pop();
                kw = "} else if (";
                if (all) {
                    catchAll = true;
                    break;
                }
            }
            if (!catchAll) {
                lines.add(pad(depth + 1) + "} else {");
                lines.add(pad(depth + 2) + "throw " + var + ";");
            }
            lines.add(pad(depth + 1) + "}");
        }
        if (!s.nodes("finalbody").isEmpty()) {
            lines.add(pad(depth) + "} finally {");
            lines.addAll(block(s.nodes("finalbody"), depth + 1));
        }
        lines.add(pad(depth) + "}");
        if (hasElse) {
            lines.add(pad(depth) + "if (" + ok + ") {");
            lines.addAll(block(s.nodes("orelse"), depth + 1));
            lines.add(pad(depth) + "}");
        }
        return lines;
    }

    private List<String> raise(Node s, int depth) {
        Node exc = s.node("exc");
        if (exc == null) {
            if (ctx.caught.isEmpty()) {
                return residueStmt(s, depth, "RERAISE", "bare raise outside except");
            }
            ctx.hit(Rule.RAISE);
            return one(depth, "throw " + ctx.caught.peek() + ";");
        }
        String name = exc.is("Call") ? exc.node("func").name() : exc.name();
        Model.Cls cls = name == null ? null : ctx.model.cls(name);
        if (cls != null && cls.kind == Model.ClsKind.EXCEPTION) {
            String msg = "\"\"";
            if (exc.is("Call") && !exc.nodes("args").isEmpty()) {
                msg = em.strOf(em.expr(exc.nodes("args").get(0)));
            }
            ctx.hit(Rule.EXCEPT_TYPED);
            return one(depth, "throw " + em.rt("PyError") + ".of(" + Emit.lit(name) + ", " + msg
                    + Calls.exceptionBases(cls) + ");");
        }
        if (name != null && EXCEPTIONS.contains(name)) {
            String msg = "\"\"";
            if (exc.is("Call") && !exc.nodes("args").isEmpty()) {
                Code m = em.expr(exc.nodes("args").get(0));
                msg = name.equals("KeyError") ? em.rt("Py") + ".repr(" + (m.type().primitive() && !m.boxed()
                        ? "(Object) " + m.at(Code.UNARY) : m.js()) + ")" : name.equals("SystemExit")
                        && m.type().is(PyType.Kind.NONE) ? "\"\"" : em.strOf(m);
            }
            ctx.hit(Rule.RAISE);
            return one(depth, "throw " + em.rt("PyError") + ".of(" + Emit.lit(name) + ", " + msg + ");");
        }
        if (exc.is("Name") && ctx.fn != null && ctx.fn.scope.isLocal(exc.name())) {
            Code e = em.name(exc);
            if (e.type().is(PyType.Kind.EXC)) {
                ctx.hit(Rule.RAISE);
                return one(depth, "throw " + e.js() + ";");
            }
        }
        return residueStmt(s, depth, "RAISE", exc.type() + (name == null ? "" : " " + name));
    }

    /** {@code with open(...) as f:} (eagerly read files need no close); other context managers are residue. */
    private List<String> with(Node s, int depth) {
        List<String> out = new ArrayList<>();
        for (Node item : s.nodes("items")) {
            Code v = em.expr(item.node("context_expr"));
            Node target = item.node("optional_vars");
            if (!v.type().is(PyType.Kind.FILE) && !v.type().is(PyType.Kind.BYTES) && !v.type().is(PyType.Kind.BINFILE)
                    || target != null && !target.is("Name")) {
                return residueStmt(s, depth, "WITH", v.type().toString());
            }
            ctx.hit(Rule.FILE_IO);
            if (target != null) {
                out.addAll(one(depth, declare(s, target.name(), v)));
            } else {
                out.addAll(one(depth, v.js() + ";"));
            }
        }
        out.addAll(block(s.nodes("body"), depth));
        return out;
    }

    private List<String> delete(Node s, int depth) {
        List<String> out = new ArrayList<>();
        if (s.nodes("targets").stream().allMatch(t -> t.is("Name"))) {
            ctx.hit(Rule.DEL_NAME);
            return out;
        }
        for (Node t : s.nodes("targets")) {
            if (!t.is("Subscript") || t.node("slice").is("Slice")) {
                return residueStmt(s, depth, "DELETE", t.type());
            }
            Code c = em.expr(t.node("value"));
            Code k = em.expr(t.node("slice"));
            if (c.type().is(PyType.Kind.DICT) || c.type().is(PyType.Kind.LIST) && k.type().is(PyType.Kind.INT)) {
                ctx.hit(Rule.SUBSCRIPT_STORE);
                String kj = c.type().is(PyType.Kind.LIST) ? k.unboxed() : k.type().primitive() && !k.boxed()
                        ? "(Object) " + k.at(Code.UNARY) : k.js();
                out.addAll(one(depth, em.rt("PyColl") + ".delitem(" + c.js() + ", " + kj + ");"));
            } else {
                return residueStmt(s, depth, "DELETE", c.type().toString());
            }
        }
        return out;
    }
}

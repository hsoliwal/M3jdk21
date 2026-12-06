// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Statement rules: Python ast statement -> Java statements (4-space indented lines). */
final class Stmts {
    private static final Set<String> EXCEPTIONS = Set.of("ValueError", "KeyError", "TypeError", "RuntimeError",
            "IndexError", "AssertionError", "SystemExit", "NotImplementedError", "OSError", "ZeroDivisionError");

    private final Emit em;
    private final Ctx ctx;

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
            case "Break" -> hit(Rule.BREAK_CONTINUE_PASS, one(depth, "break;"));
            case "Continue" -> hit(Rule.BREAK_CONTINUE_PASS, one(depth, "continue;"));
            case "Pass" -> hit(Rule.BREAK_CONTINUE_PASS, List.of());
            case "Assert" -> assertStmt(s, depth);
            case "Try" -> tryStmt(s, depth);
            case "Raise" -> raise(s, depth);
            case "Import" -> hit(Rule.IMPORT_STDLIB, List.of());
            default -> residueStmt(s, depth, "UNSUPPORTED_STMT", s.type());
        };
    }

    private List<String> hit(Rule r, List<String> lines) {
        ctx.hit(r);
        return lines;
    }

    private List<String> exprStmt(Node s, int depth) {
        Node v = s.node("value");
        if (v.strConst() != null) {
            return hit(Rule.FUNC_DOCSTRING, List.of());
        }
        Code c = em.expr(v);
        if (!c.call()) {
            return residueStmt(s, depth, "EXPR_STMT_VALUE", v.type());
        }
        ctx.hit(Rule.EXPR_STMT);
        return one(depth, c.js() + ";");
    }

    private List<String> assign(Node s, int depth) {
        List<Node> targets = s.nodes("targets");
        if (targets.size() != 1) {
            return residueStmt(s, depth, "CHAINED_ASSIGN", targets.size() + " targets");
        }
        return assignTo(s, targets.get(0), s.node("value"), depth);
    }

    private String declare(Node s, String name, Code v) {
        Locals.Decl d = ctx.fn.scope.decls.get(name);
        ctx.assign(name, v.type());
        String jn = Emit.javaName(name);
        if (d != null && d.mode() == Locals.Mode.AT_FIRST && d.firstStmt().equals(s)) {
            ctx.hit(Rule.LOCAL_DECL);
            PyType t = ctx.fn.locals.getOrDefault(name, v.type());
            return t.java(false) + " " + jn + " = " + v.js() + ";";
        }
        ctx.hit(d != null && d.mode() == Locals.Mode.HOISTED ? Rule.LOCAL_HOIST : Rule.LOCAL_DECL);
        return jn + " = " + v.js() + ";";
    }

    private List<String> assignTo(Node s, Node t, Node value, int depth) {
        if (t.is("Name")) {
            if (ctx.fn == null) {
                return residueStmt(s, depth, "MODULE_STATEMENT", "assignment outside a function");
            }
            Code v = em.expr(value);
            return one(depth, declare(s, t.name(), v));
        }
        if (t.is("Tuple") || t.is("List")) {
            Code v = em.exprTupleRecord(value);
            List<Node> elts = t.nodes("elts");
            if (!v.type().is(PyType.Kind.TUPLE) || v.type().args().size() != elts.size() || elts.size() > 4
                    || elts.stream().anyMatch(x -> !x.is("Name"))) {
                return residueStmt(s, depth, "UNPACK", v.type() + " -> " + elts.size() + " targets");
            }
            ctx.hit(Rule.TUPLE_UNPACK);
            String tmp = ctx.fresh("t");
            List<String> lines = new ArrayList<>();
            lines.add(pad(depth) + "var " + tmp + " = " + v.js() + ";");
            for (int i = 0; i < elts.size(); i++) {
                Code part = new Code(tmp + "." + (char) ('a' + i) + "()", v.type().arg(i), v.type().arg(i).primitive(),
                        Code.ATOM, true);
                lines.add(pad(depth) + declare(s, elts.get(i).name(), part));
            }
            return withSnapshots(lines, depth);
        }
        if (t.is("Subscript") && !t.node("slice").is("Slice")) {
            Code container = em.expr(t.node("value"));
            Code key = em.expr(t.node("slice"));
            Code v = em.expr(value);
            PyType ct = container.type();
            if (ct.is(PyType.Kind.DICT)) {
                if (t.node("value").is("Name") && ctx.fn != null && ctx.fn.scope.isLocal(t.node("value").name())) {
                    ctx.assign(t.node("value").name(), PyType.dict(key.type(), v.type()));
                }
                ctx.hit(Rule.SUBSCRIPT_STORE);
                return one(depth, container.at(Code.ATOM) + ".put(" + key.js() + ", " + v.js() + ");");
            }
            if (ct.is(PyType.Kind.LIST) && key.type().is(PyType.Kind.INT)) {
                ctx.hit(Rule.SUBSCRIPT_STORE);
                String l = container.at(Code.ATOM);
                return one(depth, l + ".set(" + em.rt("PyColl") + ".index(" + l + ".size(), " + key.unboxed() + "), "
                        + v.js() + ");");
            }
            return residueStmt(s, depth, "SUBSCRIPT_STORE", ct.toString());
        }
        return residueStmt(s, depth, "ASSIGN_TARGET", t.type());
    }

    private List<String> augAssign(Node s, int depth) {
        Node t = s.node("target");
        String op = s.node("op").type();
        if (!t.is("Name") || ctx.fn == null) {
            return residueStmt(s, depth, "AUG_ASSIGN_TARGET", t.type());
        }
        Code cur = em.name(t);
        Code v = em.expr(s.node("value"));
        String jn = cur.js();
        PyType ct = cur.type();
        PyType vt = v.type();
        String sym = switch (op) {
            case "Add" -> "+=";
            case "Sub" -> "-=";
            case "Mult" -> "*=";
            default -> null;
        };
        boolean nums = (ct.is(PyType.Kind.INT) && vt.is(PyType.Kind.INT))
                || (ct.is(PyType.Kind.FLOAT) && (vt.is(PyType.Kind.INT) || vt.is(PyType.Kind.FLOAT)));
        if (sym != null && (nums || op.equals("Add") && ct.is(PyType.Kind.STR) && vt.is(PyType.Kind.STR))) {
            ctx.assign(t.name(), ct);
            ctx.hit(Rule.AUG_ASSIGN);
            return one(depth, jn + " " + sym + " " + v.js() + ";");
        }
        if (op.equals("Add") && ct.is(PyType.Kind.LIST)) {
            Code it = em.iterable(v, s);
            ctx.assign(t.name(), PyType.list(it.type()));
            ctx.hit(Rule.AUG_ASSIGN);
            return one(depth, jn + ".addAll(" + em.rt("PyColl") + ".listOf(" + it.js() + "));");
        }
        if (ct.is(PyType.Kind.BOTTOM)) {
            ctx.assign(t.name(), vt);
            return List.of();
        }
        return residueStmt(s, depth, "AUG_ASSIGN", op + "(" + ct + ", " + vt + ")");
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
        return one(depth, "return " + c.js() + ";");
    }

    private List<String> ifStmt(Node s, int depth) {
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
            List<String> body = block(cur.nodes("body"), depth + 1);
            lines.add(pad(depth) + kw + test.js() + ") {");
            lines.addAll(body);
            List<Node> orelse = cur.nodes("orelse");
            if (orelse.size() == 1 && orelse.get(0).is("If")) {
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
        if (!s.nodes("orelse").isEmpty()) {
            return residueStmt(s, depth, "FOR_ELSE", "for/else");
        }
        Code it = em.iterable(em.expr(s.node("iter")), s);
        List<String> snaps = new ArrayList<>();
        for (String snap : ctx.takeSnapshots()) {
            snaps.add(pad(depth) + snap);
        }
        Node t = s.node("target");
        List<String> lines = new ArrayList<>(snaps);
        PyType elem = it.type();
        if (t.is("Name")) {
            ctx.assign(t.name(), elem);
            Locals.Decl d = ctx.fn.scope.decls.get(t.name());
            String jn = Emit.javaName(t.name());
            PyType declared = ctx.fn.locals.getOrDefault(t.name(), elem);
            ctx.hit(Rule.FOR_EACH);
            if (d != null && d.mode() == Locals.Mode.FOR_HEADER) {
                lines.add(pad(depth) + "for (" + declared.java(false) + " " + jn + " : " + it.js() + ") {");
            } else {
                String tmp = ctx.fresh(jn);
                lines.add(pad(depth) + "for (" + declared.java(false) + " " + tmp + " : " + it.js() + ") {");
                lines.add(pad(depth + 1) + jn + " = " + tmp + ";");
            }
        } else if (t.is("Tuple") && elem.is(PyType.Kind.TUPLE) && elem.args().size() == t.nodes("elts").size()
                && t.nodes("elts").stream().allMatch(x -> x.is("Name"))) {
            ctx.hit(Rule.FOR_TUPLE);
            String tmp = ctx.fresh("e");
            lines.add(pad(depth) + "for (" + elem.java(false) + " " + tmp + " : " + it.js() + ") {");
            List<Node> elts = t.nodes("elts");
            for (int i = 0; i < elts.size(); i++) {
                String name = elts.get(i).name();
                ctx.assign(name, elem.arg(i));
                Locals.Decl d = ctx.fn.scope.decls.get(name);
                String acc = tmp + "." + (char) ('a' + i) + "()";
                String jn = Emit.javaName(name);
                lines.add(pad(depth + 1) + (d != null && d.mode() == Locals.Mode.FOR_HEADER
                        ? ctx.fn.locals.getOrDefault(name, elem.arg(i)).java(false) + " " + jn : jn) + " = " + acc + ";");
            }
        } else {
            return residueStmt(s, depth, "FOR_TARGET", t.type() + " over " + elem);
        }
        lines.addAll(block(s.nodes("body"), depth + 1));
        lines.add(pad(depth) + "}");
        return lines;
    }

    private List<String> whileStmt(Node s, int depth) {
        if (!s.nodes("orelse").isEmpty()) {
            return residueStmt(s, depth, "WHILE_ELSE", "while/else");
        }
        Code test = em.test(s.node("test"));
        List<String> snaps = ctx.takeSnapshots();
        ctx.hit(Rule.WHILE);
        List<String> lines = new ArrayList<>();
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
        lines.addAll(block(s.nodes("body"), depth + 1));
        lines.add(pad(depth) + "}");
        return lines;
    }

    private List<String> assertStmt(Node s, int depth) {
        Code test = em.test(s.node("test"));
        String msg = "";
        if (s.node("msg") != null) {
            Code m = em.expr(s.node("msg"));
            msg = m.type().is(PyType.Kind.STR) ? m.js() : em.rt("Py") + ".str(" + m.js() + ")";
        }
        ctx.hit(Rule.ASSERT);
        List<String> lines = new ArrayList<>();
        lines.add(pad(depth) + "if (!" + test.at(Code.UNARY) + ") {");
        lines.add(pad(depth + 1) + "throw new AssertionError(" + msg + ");");
        lines.add(pad(depth) + "}");
        return withSnapshots(lines, depth);
    }

    private List<String> tryStmt(Node s, int depth) {
        if (!s.nodes("orelse").isEmpty()) {
            return residueStmt(s, depth, "TRY_ELSE", "try/else");
        }
        List<String> lines = new ArrayList<>();
        lines.add(pad(depth) + "try {");
        lines.addAll(block(s.nodes("body"), depth + 1));
        for (Node h : s.nodes("handlers")) {
            Node type = h.node("type");
            String tn = type == null ? "BaseException" : type.name();
            if (!"Exception".equals(tn) && !"BaseException".equals(tn)) {
                return residueStmt(s, depth, "EXCEPT_TYPE", tn == null ? type.type() : tn);
            }
            String var = h.str("name") == null ? ctx.fresh("e") : Emit.javaName(h.str("name"));
            ctx.hit(Rule.TRY_EXCEPT_ALL);
            lines.add(pad(depth) + "} catch (RuntimeException " + var + ") {");
            lines.addAll(block(h.nodes("body"), depth + 1));
        }
        if (!s.nodes("finalbody").isEmpty()) {
            lines.add(pad(depth) + "} finally {");
            lines.addAll(block(s.nodes("finalbody"), depth + 1));
        }
        lines.add(pad(depth) + "}");
        return lines;
    }

    private List<String> raise(Node s, int depth) {
        Node exc = s.node("exc");
        if (exc == null) {
            return residueStmt(s, depth, "RERAISE", "bare raise");
        }
        String name = exc.is("Call") ? exc.node("func").name() : exc.name();
        if (name == null || !EXCEPTIONS.contains(name)) {
            return residueStmt(s, depth, "RAISE", exc.type());
        }
        String msg = "\"\"";
        if (exc.is("Call") && !exc.nodes("args").isEmpty()) {
            Code m = em.expr(exc.nodes("args").get(0));
            msg = m.type().is(PyType.Kind.STR) ? m.js() : em.rt("Py") + ".str(" + m.js() + ")";
        }
        ctx.hit(Rule.RAISE);
        return one(depth, "throw " + em.rt("PyError") + ".of(" + Emit.lit(name) + ", " + msg + ");");
    }
}

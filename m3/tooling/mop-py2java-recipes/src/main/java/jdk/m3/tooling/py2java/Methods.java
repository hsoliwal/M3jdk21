// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Method-call rules by receiver type: str, list, set, dict, pattern, match, hasher, random, user classes. */
final class Methods {
    static final Set<String> STR_METHODS = Set.of("strip", "lstrip", "rstrip", "lower", "upper", "casefold", "split",
            "rsplit", "splitlines", "startswith", "endswith", "replace", "join", "encode", "find", "rfind", "index",
            "rindex", "count", "isdigit", "isalpha", "isalnum", "isspace", "isdecimal", "isnumeric", "isupper",
            "islower", "isascii", "zfill", "ljust", "rjust", "center", "partition", "rpartition", "format",
            "capitalize", "removeprefix", "removesuffix");
    static final Set<String> DICT_METHODS = Set.of("get", "items", "keys", "values", "setdefault", "update");
    static final Set<String> LIST_METHODS = Set.of("append", "extend", "insert", "sort", "reverse", "remove");
    private final Emit em;
    private final Calls calls;
    private final Ctx ctx;

    Methods(Emit em, Calls calls) {
        this.em = em;
        this.calls = calls;
        this.ctx = em.ctx;
    }

    private String rt(String s) {
        return em.rt(s);
    }

    Code method(Node c, Code r, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        PyType t = r.type();
        if (t.is(PyType.Kind.OPT) && !t.arg(0).primitive()) {
            r = r.withType(t.arg(0));
            t = t.arg(0);
        }
        if ("__setitem__".equals(attr) && args.size() == 2) {
            return Stmts.setItem(em, c, r, recv, em.expr(args.get(0)), em.expr(args.get(1)));
        }
        if (t.is(PyType.Kind.BOTTOM) && ctx.dry) {
            em.all(args);
            return Code.call(r.js() + "." + attr + "()", PyType.BOTTOM);
        }
        return switch (t.kind()) {
            case STR -> strMethod(c, r, attr, args, kw);
            case LIST -> listMethod(c, r, recv, attr, args, kw);
            case SET -> setMethod(c, r, recv, attr, args, kw);
            case DICT -> dictMethod(c, r, recv, attr, args, kw);
            case PATTERN -> patternMethod(c, r, attr, args, kw);
            case MATCH -> matchMethod(c, r, attr, args);
            case HASHER -> hasherMethod(c, r, attr, args);
            case RANDOM -> randomMethod(c, r, attr, args);
            case BYTES -> bytesMethod(c, r, attr, args);
            case FILE -> fileMethod(c, r, attr, args);
            case BINFILE -> {
                if (attr.equals("read") && args.size() <= 1) {
                    ctx.hit(Rule.FILE_IO);
                    String n = args.isEmpty() ? "-1L" : em.to(em.expr(args.get(0)), PyType.INT).unboxed();
                    yield Code.call(r.at(Code.ATOM) + ".read(" + n + ")", PyType.BYTES);
                }
                yield ctx.residue("METHOD", c, "binary file." + attr, PyType.OBJ);
            }
            case ARGPARSER -> argparseMethod(c, r, attr, args, kw);
            case PATH -> pathMethod(c, r, attr, args, kw);
            case CLASS -> classMethod(c, r, attr, args, kw);
            case OBJ, BOTTOM, NONE -> dynMethod(c, r, recv, attr, args, kw);
            default -> ctx.residue("METHOD", c, t + "." + attr, PyType.OBJ);
        };
    }

    private Code dynMethod(Node c, Code r, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        if (STR_METHODS.contains(attr) && !DICT_METHODS.contains(attr) && !attr.equals("index")
                && !attr.equals("count")) {
            Code s = Code.call(rt("Py") + ".strRecv(" + r.js() + ", " + Emit.lit(attr) + ")", PyType.STR);
            ctx.hit(Rule.DYN_METHOD);
            return strMethod(c, s, attr, args, kw);
        }
        if (DICT_METHODS.contains(attr)) {
            Code d = Code.call(rt("Py") + ".dictRecv(" + r.js() + ", " + Emit.lit(attr) + ")",
                    PyType.dict(PyType.OBJ, PyType.OBJ));
            ctx.hit(Rule.DYN_METHOD);
            return dictMethod(c, d, null, attr, args, kw);
        }
        if (LIST_METHODS.contains(attr)) {
            Code l = Code.call(rt("Py") + ".listRecv(" + r.js() + ", " + Emit.lit(attr) + ")", PyType.list(PyType.OBJ));
            ctx.hit(Rule.DYN_METHOD);
            return listMethod(c, l, null, attr, args, kw);
        }
        return ctx.residue("METHOD", c, "OBJ." + attr, PyType.OBJ);
    }

    // ---- str ---------------------------------------------------------------------------------------

    private Code strMethod(Node c, Code s, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        String recv = s.js();
        switch (attr) {
            case "strip", "lstrip", "rstrip" -> {
                if (n <= 1 && kw.isEmpty()) {
                    ctx.hit(Rule.STR_METHOD);
                    String extra = n == 1 ? ", " + em.to(em.expr(args.get(0)), PyType.opt(PyType.STR)).js() : "";
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + extra + ")", PyType.STR);
                }
            }
            case "lower", "upper", "casefold", "capitalize", "isdigit", "isalpha", "isalnum", "isspace", "isdecimal",
                    "isnumeric", "isupper", "islower", "isascii", "splitlines" -> {
                if (n == 0 && kw.isEmpty() || attr.equals("splitlines") && n + kw.size() == 1) {
                    ctx.hit(Rule.STR_METHOD);
                    PyType rtp = attr.startsWith("is") ? PyType.BOOL : attr.equals("splitlines")
                            ? PyType.list(PyType.STR) : PyType.STR;
                    Node ke = n == 1 ? args.get(0) : kw.get("keepends");
                    String extra = ke == null ? "" : ", " + em.test(ke).js();
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + extra + ")", rtp);
                }
            }
            case "split", "rsplit" -> {
                Node sep = n >= 1 ? args.get(0) : kw.get("sep");
                Node max = n >= 2 ? args.get(1) : kw.get("maxsplit");
                if (n <= 2 && kw.keySet().stream().allMatch(k -> k.equals("sep") || k.equals("maxsplit"))) {
                    ctx.hit(Rule.STR_METHOD);
                    String sj = sep == null ? (max == null ? "" : ", null") : ", "
                            + em.to(em.expr(sep), PyType.opt(PyType.STR)).js();
                    String mj = max == null ? (attr.equals("rsplit") ? ", -1L" : "") : ", "
                            + em.to(em.expr(max), PyType.INT).unboxed();
                    if (attr.equals("rsplit") && sep == null) {
                        sj = ", null";
                    }
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + sj + mj + ")", PyType.list(PyType.STR));
                }
            }
            case "startswith", "endswith" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.STR_METHOD);
                    if (x.type().is(PyType.Kind.STR)) {
                        return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", " + x.js() + ")", PyType.BOOL);
                    }
                    if (x.type().is(PyType.Kind.LIST) || x.type().is(PyType.Kind.TUPLE)) {
                        return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", "
                                + em.to(x, PyType.list(PyType.STR)).js() + ")", PyType.BOOL);
                    }
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", " + em.to(x, PyType.STR).js() + ")",
                            PyType.BOOL);
                }
            }
            case "replace" -> {
                if ((n == 2 || n == 3) && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    ctx.hit(Rule.STR_METHOD);
                    String cnt = n == 3 ? ", " + em.to(xs.get(2), PyType.INT).unboxed() : "";
                    return Code.call(rt("PyStr") + ".replace(" + recv + ", " + em.to(xs.get(0), PyType.STR).js() + ", "
                            + em.to(xs.get(1), PyType.STR).js() + cnt + ")", PyType.STR);
                }
            }
            case "removeprefix", "removesuffix" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.to(em.expr(args.get(0)), PyType.STR);
                    ctx.hit(Rule.STR_METHOD);
                    boolean pre = attr.equals("removeprefix");
                    String tmp = s.at(Code.ATOM);
                    return Code.call(rt("PyStr") + "." + (pre ? "startswith" : "endswith") + "(" + tmp + ", " + x.js()
                            + ") ? " + tmp + ".substring(" + (pre ? x.at(Code.ATOM) + ".length()" : "0, " + tmp
                            + ".length() - " + x.at(Code.ATOM) + ".length()") + ") : " + tmp, PyType.STR)
                            .withPrec(Code.COND);
                }
            }
            case "join" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code src = Builtins.of(em, calls).genOrIterable(c, args.get(0));
                    if (src != null) {
                        ctx.hit(Rule.STR_METHOD);
                        return Code.call(rt("PyStr") + ".join(" + recv + ", " + src.js() + ")", PyType.STR);
                    }
                }
            }
            case "encode" -> {
                Node encNode = n >= 1 ? args.get(0) : kw.get("encoding");
                Node errNode = n >= 2 ? args.get(1) : kw.get("errors");
                if (n <= 2 && kw.keySet().stream().allMatch(k -> k.equals("encoding") || k.equals("errors"))) {
                    ctx.hit(Rule.STR_METHOD);
                    String enc = encNode == null ? "\"utf-8\"" : em.to(em.expr(encNode), PyType.STR).js();
                    if (errNode == null) {
                        return Code.call(rt("PyStr") + ".encode(" + recv + (encNode == null ? "" : ", " + enc) + ")",
                                PyType.BYTES);
                    }
                    return Code.call(rt("PyStr") + ".encode(" + recv + ", " + enc + ", "
                            + em.to(em.expr(errNode), PyType.STR).js() + ")", PyType.BYTES);
                }
            }
            case "find", "rfind", "index", "rindex", "count" -> {
                if (n >= 1 && n <= 3 && kw.isEmpty()) {
                    List<String> xs = new ArrayList<>();
                    xs.add(em.to(em.expr(args.get(0)), PyType.STR).js());
                    for (int i = 1; i < n; i++) {
                        xs.add(em.to(em.expr(args.get(i)), PyType.INT).unboxed());
                    }
                    if (n == 1 || attr.equals("find")) {
                        ctx.hit(Rule.STR_METHOD);
                        return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", " + String.join(", ", xs) + ")",
                                PyType.INT);
                    }
                }
            }
            case "zfill" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.STR_METHOD);
                    return Code.call(rt("PyStr") + ".zfill(" + recv + ", " + em.to(em.expr(args.get(0)), PyType.INT)
                            .unboxed() + ")", PyType.STR);
                }
            }
            case "ljust", "rjust", "center" -> {
                if ((n == 1 || n == 2) && kw.isEmpty()) {
                    ctx.hit(Rule.STR_METHOD);
                    String fill = n == 2 ? em.to(em.expr(args.get(1)), PyType.STR).js() : "\" \"";
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", " + em.to(em.expr(args.get(0)), PyType.INT)
                            .unboxed() + ", " + fill + ")", PyType.STR);
                }
            }
            case "partition", "rpartition" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.STR_METHOD);
                    return Code.call(rt("PyStr") + "." + attr + "(" + recv + ", " + em.to(em.expr(args.get(0)),
                            PyType.STR).js() + ")", PyType.tuple(List.of(PyType.STR, PyType.STR, PyType.STR)));
                }
            }
            case "format" -> {
                List<String> xs = new ArrayList<>();
                for (Code x : em.all(args)) {
                    xs.add(x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js());
                }
                StringBuilder named = new StringBuilder(rt("PyColl") + ".<String, Object>dict()");
                for (Map.Entry<String, Node> e : kw.entrySet()) {
                    Code v = em.expr(e.getValue());
                    named.append(".with(").append(Emit.lit(e.getKey())).append(", ")
                            .append(v.type().primitive() && !v.boxed() ? "(Object) " + v.at(Code.UNARY) : v.js())
                            .append(')');
                }
                ctx.hit(Rule.FORMAT_SPEC);
                return Code.call(rt("PyFormat") + ".strFormat(" + recv + ", " + named + (xs.isEmpty() ? "" : ", "
                        + String.join(", ", xs)) + ")", PyType.STR);
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "str." + attr + "/" + n + (kw.isEmpty() ? "" : " kw=" + kw.keySet()),
                PyType.OBJ);
    }

    // ---- list --------------------------------------------------------------------------------------

    /** Joins {@code t} into the collection held by the receiver expression (local, field, dict value). */
    void refine(Node recv, PyType t) {
        if (recv == null) {
            return;
        }
        if (recv.is("Name") && ctx.scoped(recv.name()) == null && (ctx.fn == null || !ctx.fn.scope.isLocal(recv.name()))
                && ctx.model.globals.containsKey(recv.name())) {
            Model.Global g = ctx.model.globals.get(recv.name());
            PyType j = PyType.join(g.type, t);
            if (!j.equals(g.type)) {
                g.type = j;
                ctx.changed = true;
            }
            return;
        }
        if (recv.is("Name") && ctx.fn != null && ctx.scoped(recv.name()) == null && !ctx.fn.scope.isLocal(recv.name())
                && ctx.fn.captured.contains(recv.name())) {
            for (Model.Fn o = ctx.fn.outer; o != null; o = o.outer) {
                if (o.scope.isLocal(recv.name())) {
                    Model.Param p = o.param(recv.name());
                    PyType old = p != null ? p.type() : o.locals.getOrDefault(recv.name(), PyType.BOTTOM);
                    PyType j = PyType.join(old, t);
                    if (!j.equals(old)) {
                        if (p != null) {
                            p.accept(t);
                        } else {
                            o.locals.put(recv.name(), j);
                        }
                        ctx.changed = true;
                    }
                    return;
                }
            }
            return;
        }
        if (recv.is("Name") && ctx.fn != null && ctx.scoped(recv.name()) == null) {
            if (ctx.fn.scope.isLocal(recv.name())) {
                Locals.Decl d = ctx.fn.scope.decls.get(recv.name());
                if (d.mode() == Locals.Mode.PARAM) {
                    ctx.assignParam(ctx.fn.param(recv.name()), t);
                } else {
                    ctx.assign(recv.name(), t);
                }
            }
            return;
        }
        if (recv.is("Attribute") && recv.node("value").is("Name") && "self".equals(recv.node("value").name())
                && ctx.fn != null && ctx.fn.owner != null) {
            ctx.fn.owner.field(recv.str("attr"), t, ctx);
            return;
        }
        if (recv.is("Subscript") && !recv.node("slice").is("Slice")) {
            Code container = em.expr(recv.node("value"));
            PyType ct = container.type();
            if (ct.is(PyType.Kind.DICT)) {
                refine(recv.node("value"), PyType.dict(ct.arg(0), t));
            } else if (ct.is(PyType.Kind.LIST)) {
                refine(recv.node("value"), PyType.list(t));
            }
            return;
        }
        if (recv.is("Call") && recv.node("func").is("Attribute") && "setdefault".equals(recv.node("func").str("attr"))
                && recv.nodes("args").size() == 2) {
            Node d = recv.node("func").node("value");
            Code dc = em.expr(d);
            if (dc.type().is(PyType.Kind.DICT)) {
                refine(d, PyType.dict(dc.type().arg(0), t));
            }
        }
    }

    private Code listMethod(Node c, Code l, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        PyType et = l.type().arg(0);
        String lj = l.at(Code.ATOM);
        if (kw.isEmpty() && n == 1 && (attr.equals("append") || attr.equals("extend"))) {
            Code x = em.expr(args.get(0));
            PyType e = attr.equals("append") ? x.type() : em.iterable(x, c).type();
            refine(recv, PyType.list(e));
            PyType want = PyType.join(et, e);
            ctx.hit(Rule.LIST_METHOD);
            if (attr.equals("append")) {
                return Code.call(lj + ".add(" + em.to(x, want).js() + ")", PyType.NONE);
            }
            return Code.call(lj + ".addAll(" + rt("PyColl") + ".<" + want.java(true) + ">listOf(" + em.iterable(x, c).js()
                    + "))", PyType.NONE);
        }
        if (kw.isEmpty() && n <= 1 && attr.equals("pop")) {
            ctx.hit(Rule.LIST_METHOD);
            String idx = n == 1 ? ", " + em.to(em.expr(args.get(0)), PyType.INT).unboxed() : "";
            return Code.boxedCall(rt("PyColl") + ".pop(" + l.js() + idx + ")", et);
        }
        if (kw.isEmpty() && n == 2 && attr.equals("insert")) {
            Code x = em.expr(args.get(1));
            refine(recv, PyType.list(x.type()));
            ctx.hit(Rule.LIST_METHOD);
            return Code.call(rt("PyColl") + ".insert(" + l.js() + ", " + em.to(em.expr(args.get(0)), PyType.INT).unboxed()
                    + ", " + em.to(x, PyType.join(et, x.type())).js() + ")", PyType.NONE);
        }
        if (kw.isEmpty() && n == 1 && (attr.equals("index") || attr.equals("count") || attr.equals("remove"))) {
            Code x = em.expr(args.get(0));
            ctx.hit(Rule.LIST_METHOD);
            String fnName = attr.equals("index") ? "indexOf" : attr.equals("count") ? "count" : "removeValue";
            String xj = x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js();
            return Code.call(rt("PyColl") + "." + fnName + "(" + l.js() + ", " + xj + ")",
                    attr.equals("remove") ? PyType.NONE : PyType.INT);
        }
        if (n == 0 && attr.equals("sort")) {
            ctx.hit(Rule.LIST_METHOD);
            Node key = kw.get("key");
            Node rev = kw.get("reverse");
            String revJs = rev == null ? "false" : em.test(rev).js();
            if (key == null) {
                return Code.call(rt("PyColl") + ".sortInPlace(" + l.js() + (rev == null ? "" : ", " + revJs) + ")",
                        PyType.NONE);
            }
            String k = Builtins.of(em, calls).keyLambda(key, et);
            if (k == null) {
                return ctx.residue("METHOD", c, "list.sort(key=" + key.type() + ")", PyType.NONE);
            }
            return Code.call(rt("PyColl") + ".sortInPlace(" + l.js() + ", " + k + ", " + revJs + ")", PyType.NONE);
        }
        if (kw.isEmpty() && n == 0 && (attr.equals("reverse") || attr.equals("clear") || attr.equals("copy"))) {
            ctx.hit(Rule.LIST_METHOD);
            return switch (attr) {
                case "reverse" -> Code.call("java.util.Collections.reverse(" + l.js() + ")", PyType.NONE);
                case "clear" -> Code.call(lj + ".clear()", PyType.NONE);
                default -> Code.call(rt("PyColl") + ".listOf(" + l.js() + ")", l.type());
            };
        }
        return ctx.residue("METHOD", c, "list." + attr + "/" + n, PyType.OBJ);
    }

    // ---- set ---------------------------------------------------------------------------------------

    private Code setMethod(Node c, Code s, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        PyType et = s.type().arg(0);
        String sj = s.at(Code.ATOM);
        if (!kw.isEmpty()) {
            return ctx.residue("METHOD", c, "set." + attr + " keywords", PyType.OBJ);
        }
        switch (attr) {
            case "add", "discard", "remove" -> {
                if (n == 1) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.SET_METHOD);
                    String xj = x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js();
                    if (attr.equals("discard")) {
                        return Code.call(sj + ".remove(" + xj + ")", PyType.NONE);
                    }
                    if (attr.equals("remove")) {
                        return Code.call(rt("PyColl") + ".removeFromSet(" + s.js() + ", " + xj + ")", PyType.NONE);
                    }
                    refine(recv, PyType.set(x.type()));
                    return Code.call(sj + ".add(" + em.to(x, PyType.join(et, x.type())).js() + ")", PyType.NONE);
                }
            }
            case "update" -> {
                List<String> parts = new ArrayList<>();
                PyType e = et;
                for (Node a : args) {
                    Code it = em.iterable(em.expr(a.is("Starred") ? a.node("value") : a), c);
                    if (a.is("Starred")) {
                        return ctx.residue("METHOD", c, "set.update(*iterables)", PyType.NONE);
                    }
                    e = PyType.join(e, it.type());
                    parts.add(it.js());
                }
                refine(recv, PyType.set(e));
                ctx.hit(Rule.SET_METHOD);
                List<String> stmts = new ArrayList<>();
                for (String p : parts) {
                    stmts.add(sj + ".addAll(" + rt("PyColl") + ".<" + e.java(true) + ">listOf(" + p + "))");
                }
                return Code.call(String.join("; ", stmts), PyType.NONE);
            }
            case "union", "intersection", "difference" -> {
                if (n == 1 && args.get(0).is("Starred")) {
                    if (!attr.equals("union")) {
                        return ctx.residue("METHOD", c, "set." + attr + "(*iterables)", PyType.OBJ);
                    }
                    Code src = em.iterable(em.expr(args.get(0).node("value")), c);
                    PyType inner = src.type().is(PyType.Kind.SET) || src.type().is(PyType.Kind.LIST)
                            ? src.type().arg(0) : em.unknownOr(src.type());
                    PyType t = PyType.set(PyType.join(et, inner));
                    ctx.hit(Rule.STAR_UNION);
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">unionAll(" + s.js() + ", "
                            + em.to(src, PyType.gen(PyType.set(t.arg(0)))).js() + ")", t);
                }
                if (n == 1) {
                    Code x = em.expr(args.get(0));
                    Code it = x.type().is(PyType.Kind.SET) ? x : Code.call(rt("PyColl") + ".setOf("
                            + em.iterable(x, c).js() + ")", PyType.set(em.iterable(x, c).type()));
                    ctx.hit(Rule.SET_OPS);
                    PyType t = attr.equals("union") ? PyType.join(s.type(), it.type()) : s.type();
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">" + attr + "(" + s.js() + ", "
                            + it.js() + ")", t);
                }
            }
            case "issubset", "issuperset", "isdisjoint" -> {
                if (n == 1) {
                    Code x = em.expr(args.get(0));
                    Code it = x.type().is(PyType.Kind.SET) ? x : Code.call(rt("PyColl") + ".setOf("
                            + em.iterable(x, c).js() + ")", PyType.set(PyType.OBJ));
                    ctx.hit(Rule.SET_OPS);
                    return switch (attr) {
                        case "issubset" -> Code.call(rt("PyColl") + ".issubset(" + s.js() + ", " + it.js() + ")",
                                PyType.BOOL);
                        case "issuperset" -> Code.call(rt("PyColl") + ".issubset(" + it.js() + ", " + s.js() + ")",
                                PyType.BOOL);
                        default -> Code.call("java.util.Collections.disjoint(" + s.js() + ", " + it.js() + ")",
                                PyType.BOOL);
                    };
                }
            }
            case "copy" -> {
                ctx.hit(Rule.SET_METHOD);
                return Code.call(rt("PyColl") + ".setOf(" + s.js() + ")", s.type());
            }
            case "pop" -> {
                if (n == 0) {
                    ctx.hit(Rule.SET_METHOD);
                    return Code.boxedCall(rt("PyColl") + ".popSet(" + s.js() + ")", et);
                }
            }
            case "clear" -> {
                ctx.hit(Rule.SET_METHOD);
                return Code.call(sj + ".clear()", PyType.NONE);
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "set." + attr, PyType.OBJ);
    }

    // ---- dict --------------------------------------------------------------------------------------

    private Code dictMethod(Node c, Code d, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        PyType kt = d.type().arg(0);
        PyType vt = d.type().arg(1);
        String dj = d.at(Code.ATOM);
        if (!kw.isEmpty() && !attr.equals("update")) {
            return ctx.residue("METHOD", c, "dict." + attr + " keywords", PyType.OBJ);
        }
        switch (attr) {
            case "get" -> {
                if (n == 1 || n == 2) {
                    Code k = em.expr(args.get(0));
                    String kj = k.type().primitive() && !k.boxed() ? "(Object) " + k.at(Code.UNARY) : k.js();
                    ctx.hit(Rule.DICT_METHOD);
                    if (n == 1) {
                        return new Code(rt("PyColl") + ".get(" + d.js() + ", " + kj + ")", PyType.opt(vt), true, Code.ATOM,
                                true);
                    }
                    Code dv = em.expr(args.get(1));
                    PyType t = PyType.join(vt, dv.type());
                    if (vt.is(PyType.Kind.BOTTOM) || t.java(true).equals(vt.java(true))) {
                        String dvj = dv.type().is(PyType.Kind.NONE) ? "null" : em.to(dv, vt.is(PyType.Kind.BOTTOM) ? t : vt).js();
                        return new Code(rt("PyColl") + ".get(" + d.js() + ", " + kj + ", " + dvj + ")", t,
                                t.primitive() || t.is(PyType.Kind.OPT), Code.ATOM, true);
                    }
                    String dvj = dv.type().primitive() && !dv.boxed() ? "(Object) " + dv.at(Code.UNARY) : dv.js();
                    return Code.call(rt("PyColl") + ".<" + kt.java(true) + ", Object>get(" + rt("Py") + ".<Map<"
                            + kt.java(true) + ", Object>>cast(" + d.js() + "), " + kj + ", " + dvj + ")", PyType.OBJ);
                }
            }
            case "items" -> {
                if (n == 0) {
                    ctx.hit(Rule.DICT_METHOD);
                    return Code.call(rt("PyComp") + ".items(" + d.js() + ")", PyType.gen(PyType.tuple(List.of(kt, vt))));
                }
            }
            case "keys", "values" -> {
                if (n == 0) {
                    ctx.hit(Rule.DICT_METHOD);
                    return Code.call(dj + (attr.equals("keys") ? ".keySet()" : ".values()"),
                            PyType.gen(attr.equals("keys") ? kt : vt));
                }
            }
            case "setdefault" -> {
                if (n == 2) {
                    Code k = em.expr(args.get(0));
                    Code v = em.expr(args.get(1));
                    PyType nk = PyType.join(kt, k.type());
                    PyType nv = PyType.join(vt, v.type());
                    refine(recv, PyType.dict(nk, nv));
                    ctx.hit(Rule.DICT_METHOD);
                    return Code.boxedCall(rt("PyColl") + ".setdefault(" + d.js() + ", " + em.to(k, kt.is(PyType.Kind.BOTTOM)
                            ? nk : kt).js() + ", " + em.to(v, vt.is(PyType.Kind.BOTTOM) ? nv : vt).js() + ")",
                            vt.is(PyType.Kind.BOTTOM) ? nv : vt);
                }
            }
            case "pop" -> {
                if (n == 1 || n == 2) {
                    Code k = em.expr(args.get(0));
                    String kj = k.type().primitive() && !k.boxed() ? "(Object) " + k.at(Code.UNARY) : k.js();
                    ctx.hit(Rule.DICT_METHOD);
                    if (n == 1) {
                        return Code.boxedCall(rt("PyColl") + ".pop(" + d.js() + ", " + kj + ")", vt);
                    }
                    Code dv = em.expr(args.get(1));
                    PyType t = PyType.join(vt, dv.type());
                    return new Code(rt("PyColl") + ".pop(" + d.js() + ", " + kj + ", " + em.to(dv, vt).js() + ")", t,
                            t.primitive() || t.is(PyType.Kind.OPT), Code.ATOM, true);
                }
            }
            case "update" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code m = em.expr(args.get(0));
                    if (m.type().is(PyType.Kind.DICT)) {
                        refine(recv, PyType.join(d.type(), m.type()));
                        ctx.hit(Rule.DICT_METHOD);
                        return Code.call(rt("PyColl") + ".update(" + d.js() + ", " + em.to(m, d.type()).js() + ")",
                                PyType.NONE);
                    }
                    Code it = em.iterable(m, c);
                    refine(recv, PyType.dict(it.type(), vt));
                    ctx.hit(Rule.COUNTER);
                    return Code.call(rt("PyColl") + ".updateFrom(" + rt("Py") + ".<Map<Object, Object>>cast(" + d.js()
                            + "), " + it.js() + ")", PyType.NONE);
                }
            }
            case "copy" -> {
                ctx.hit(Rule.DICT_METHOD);
                return Code.call(rt("PyColl") + ".dictOf(" + d.js() + ")", d.type());
            }
            case "clear" -> {
                ctx.hit(Rule.DICT_METHOD);
                return Code.call(dj + ".clear()", PyType.NONE);
            }
            case "most_common" -> {
                if (n <= 1 && vt.is(PyType.Kind.INT)) {
                    ctx.hit(Rule.COUNTER);
                    String lim = n == 1 ? em.to(em.expr(args.get(0)), PyType.INT).unboxed() : "-1L";
                    return Code.call("((" + rt("PyColl") + ".Counter<" + kt.java(true) + ">) " + d.at(Code.UNARY)
                            + ").mostCommon(" + lim + ")", PyType.list(PyType.tuple(List.of(kt, PyType.INT))));
                }
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "dict." + attr + "/" + n, PyType.OBJ);
    }

    // ---- re ----------------------------------------------------------------------------------------

    Code patternMethod(Node c, Code p, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        String pj = p.js();
        switch (attr) {
            case "findall", "finditer", "search", "match", "fullmatch" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code s = em.to(em.expr(args.get(0)), PyType.STR);
                    ctx.hit(Rule.RE_CALL);
                    if (attr.equals("findall")) {
                        int groups = groupsOf(p);
                        if (groups > 1) {
                            List<PyType> ts = new ArrayList<>();
                            for (int i = 0; i < groups; i++) {
                                ts.add(PyType.STR);
                            }
                            PyType tt = PyType.tuple(ts);
                            return Code.call(rt("Py") + ".<" + PyType.list(tt).java(true) + ">cast(" + rt("PyRe")
                                    + ".findallTuples(" + pj + ", " + s.js() + "))", PyType.list(tt));
                        }
                        if (groups < 0) {
                            return Code.call(rt("PyRe") + ".findall(" + pj + ", " + s.js() + ")", PyType.list(PyType.STR));
                        }
                        return Code.call(rt("PyRe") + ".findall(" + pj + ", " + s.js() + ")", PyType.list(PyType.STR));
                    }
                    if (attr.equals("finditer")) {
                        return Code.call(rt("PyRe") + ".finditer(" + pj + ", " + s.js() + ")", PyType.list(PyType.MATCH));
                    }
                    return new Code(rt("PyRe") + "." + attr + "(" + pj + ", " + s.js() + ")", PyType.opt(PyType.MATCH),
                            false, Code.ATOM, true);
                }
            }
            case "sub" -> {
                Node cnt = n == 3 ? args.get(2) : kw.get("count");
                if ((n == 2 || n == 3) && kw.keySet().stream().allMatch(k -> k.equals("count"))) {
                    Code s = em.to(em.expr(args.get(1)), PyType.STR);
                    String cj = cnt == null ? "" : ", " + em.to(em.expr(cnt), PyType.INT).unboxed();
                    Node repl = args.get(0);
                    ctx.hit(Rule.RE_CALL);
                    if (repl.is("Lambda") || repl.is("Name") && ctx.model.function(repl.name()) != null) {
                        String fn = replFunction(repl);
                        if (fn == null) {
                            return ctx.residue("RE_SUB_CALLABLE", c, repl.type(), PyType.STR);
                        }
                        return Code.call(rt("PyRe") + ".subWith(" + pj + ", " + fn + ", " + s.js() + cj + ")", PyType.STR);
                    }
                    Code r = em.to(em.expr(repl), PyType.STR);
                    return Code.call(rt("PyRe") + ".sub(" + pj + ", " + r.js() + ", " + s.js() + cj + ")", PyType.STR);
                }
            }
            case "split" -> {
                Node max = n == 2 ? args.get(1) : kw.get("maxsplit");
                if ((n == 1 || n == 2) && kw.keySet().stream().allMatch(k -> k.equals("maxsplit"))) {
                    Code s = em.to(em.expr(args.get(0)), PyType.STR);
                    ctx.hit(Rule.RE_CALL);
                    String mj = max == null ? "" : ", " + em.to(em.expr(max), PyType.INT).unboxed();
                    return Code.call(rt("PyRe") + ".split(" + pj + ", " + s.js() + mj + ")",
                            PyType.list(PyType.opt(PyType.STR)).equals(PyType.list(PyType.STR)) ? PyType.list(PyType.STR)
                                    : PyType.list(PyType.STR));
                }
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "pattern." + attr, PyType.OBJ);
    }

    private String replFunction(Node repl) {
        if (repl.is("Lambda") && repl.node("args").nodes("args").size() == 1) {
            String pn = repl.node("args").nodes("args").get(0).str("arg");
            String p = ctx.fresh(Emit.javaName(pn));
            ctx.push(Map.of(pn, new Code(p, PyType.MATCH, false, Code.ATOM, false)));
            ctx.lambdaDepth++;
            Code body = em.expr(repl.node("body"));
            ctx.lambdaDepth--;
            ctx.pop();
            return p + " -> " + em.to(body, PyType.STR).at(Code.LAMBDA);
        }
        if (repl.is("Name")) {
            Model.Fn fn = ctx.model.function(repl.name());
            if (fn.params.size() != 1) {
                return null;
            }
            if (fn.params.get(0).acceptCall(PyType.MATCH)) {
                ctx.changed = true;
            }
            String p = ctx.fresh("m");
            String prefix = fn.module == ctx.model ? "" : fn.module.className + ".";
            return p + " -> " + em.to(Code.call(prefix + fn.javaName + "(" + p + ")", fn.returnType()), PyType.STR).js();
        }
        return null;
    }

    /** @return the number of groups of a pattern code (-1 when unknown) */
    private int groupsOf(Code p) {
        String js = p.js();
        for (Model.Global g : ctx.model.globals.values()) {
            if (g.regex != null && js.equals(Emit.javaName(g.name))) {
                return Regex.groups(g.regex);
            }
        }
        if (js.startsWith("PyRe.compile(\"")) {
            return -1;
        }
        return -1;
    }

    private Code matchMethod(Node c, Code m, String attr, List<Node> args) {
        int n = args.size();
        String mj = m.at(Code.ATOM);
        ctx.hit(Rule.RE_CALL);
        switch (attr) {
            case "group" -> {
                if (n == 0) {
                    return Code.call(mj + ".group()", PyType.STR);
                }
                if (n == 1) {
                    Code g = em.expr(args.get(0));
                    Integer gi = Emit.intConst(args.get(0));
                    PyType t = gi != null && gi == 0 ? PyType.STR : PyType.opt(PyType.STR);
                    return Code.call(mj + ".group(" + (g.type().is(PyType.Kind.INT) ? g.unboxed() : em.to(g, PyType.STR)
                            .js()) + ")", t);
                }
            }
            case "groups" -> {
                return Code.call(mj + ".groups()", PyType.list(PyType.opt(PyType.STR)));
            }
            case "start", "end" -> {
                String g = n == 1 ? em.to(em.expr(args.get(0)), PyType.INT).unboxed() : "";
                return Code.call(mj + "." + attr + "(" + g + ")", PyType.INT);
            }
            case "span" -> {
                return Code.call(mj + ".span()", PyType.tuple(List.of(PyType.INT, PyType.INT)));
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "match." + attr, PyType.OBJ);
    }

    // ---- other receivers ---------------------------------------------------------------------------

    private Code hasherMethod(Node c, Code h, String attr, List<Node> args) {
        String hj = h.at(Code.ATOM);
        if (attr.equals("update") && args.size() == 1) {
            ctx.hit(Rule.HASHLIB_SHA256);
            return Code.call(hj + ".update(" + em.to(em.expr(args.get(0)), PyType.BYTES).js() + ")", PyType.NONE);
        }
        if (attr.equals("hexdigest") && args.isEmpty()) {
            ctx.hit(Rule.HASHLIB_SHA256);
            return Code.call(hj + ".hexdigest()", PyType.STR);
        }
        if (attr.equals("digest") && args.isEmpty()) {
            ctx.hit(Rule.HASHLIB_SHA256);
            return Code.call(hj + ".digest()", PyType.BYTES);
        }
        return ctx.residue("METHOD", c, "hash." + attr, PyType.OBJ);
    }

    private Code randomMethod(Node c, Code r, String attr, List<Node> args) {
        String rj = r.at(Code.ATOM);
        ctx.hit(Rule.RANDOM);
        switch (attr) {
            case "random" -> {
                if (args.isEmpty()) {
                    return Code.call(rj + ".random()", PyType.FLOAT);
                }
            }
            case "shuffle" -> {
                if (args.size() == 1) {
                    Code l = em.expr(args.get(0));
                    String lj = l.type().is(PyType.Kind.LIST) ? l.js() : rt("Py") + ".listRecv(" + l.js() + ", \"shuffle\")";
                    return Code.call(rj + ".shuffle(" + lj + ")", PyType.NONE);
                }
            }
            case "randint", "randrange" -> {
                if (args.size() == 2) {
                    List<Code> xs = em.all(args);
                    return Code.call(rj + "." + attr + "(" + em.to(xs.get(0), PyType.INT).unboxed() + ", "
                            + em.to(xs.get(1), PyType.INT).unboxed() + ")", PyType.INT);
                }
            }
            case "choice" -> {
                if (args.size() == 1) {
                    Code s = em.expr(args.get(0));
                    if (s.type().is(PyType.Kind.LIST)) {
                        return Code.boxedCall(rj + ".choice(" + s.js() + ")", s.type().arg(0));
                    }
                }
            }
            case "uniform" -> {
                if (args.size() == 2) {
                    List<Code> xs = em.all(args);
                    return Code.call(rj + ".uniform(" + em.to(xs.get(0), PyType.FLOAT).unboxed() + ", "
                            + em.to(xs.get(1), PyType.FLOAT).unboxed() + ")", PyType.FLOAT);
                }
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "random." + attr, PyType.OBJ);
    }

    private Code argparseMethod(Node c, Code p, String attr, List<Node> args, Map<String, Node> kw) {
        Model.ParserSpec spec = (Model.ParserSpec) p.type().ref();
        if (attr.equals("add_argument") && !args.isEmpty() && args.stream().allMatch(a -> a.strConst() != null)) {
            List<String> names = new ArrayList<>();
            args.forEach(a -> names.add(a.strConst()));
            StringBuilder opts = new StringBuilder(rt("PyColl") + ".<String, Object>dict()");
            String type = "str";
            for (Map.Entry<String, Node> e : kw.entrySet()) {
                Node v = e.getValue();
                switch (e.getKey()) {
                    case "help", "metavar" -> { }
                    case "type" -> {
                        if (!v.is("Name") || !List.of("int", "float", "str", "Path").contains(v.name())) {
                            return ctx.residue("ARGPARSE", c, "type=" + v.type(), PyType.NONE);
                        }
                        type = v.name();
                        opts.append(".with(\"type\", ").append(Emit.lit(type)).append(')');
                    }
                    case "choices" -> {
                        Code ch = em.expr(v);
                        opts.append(".with(\"choices\", ").append(rt("PyColl")).append(".listOf(")
                                .append(em.iterable(ch, c).js()).append("))");
                    }
                    case "default", "const", "action", "nargs", "dest", "required" -> {
                        Code x = em.expr(v);
                        String xj = x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js();
                        opts.append(".with(").append(Emit.lit(e.getKey())).append(", ").append(xj).append(')');
                    }
                    default -> {
                        return ctx.residue("ARGPARSE", c, "add_argument(" + e.getKey() + "=)", PyType.NONE);
                    }
                }
            }
            String action = kw.containsKey("action") ? kw.get("action").strConst() : "store";
            String nargs = kw.containsKey("nargs") ? kw.get("nargs").strConst() : null;
            String dest = kw.containsKey("dest") ? kw.get("dest").strConst() : null;
            if (dest == null) {
                String best = names.get(0);
                for (String nm : names) {
                    if (nm.startsWith("--")) {
                        best = nm;
                        break;
                    }
                }
                dest = best.replaceFirst("^-+", "").replace('-', '_');
            }
            PyType base = switch (type) {
                case "int" -> PyType.INT;
                case "float" -> PyType.FLOAT;
                case "Path" -> PyType.PATH;
                default -> PyType.STR;
            };
            PyType t;
            if ("store_true".equals(action) || "store_false".equals(action)) {
                t = PyType.BOOL;
            } else if ("append".equals(action) || "*".equals(nargs) || "+".equals(nargs)) {
                t = PyType.opt(PyType.list(base));
            } else if ("store".equals(action)) {
                Node d = kw.get("default");
                boolean hasDefault = d != null && !(d.is("Constant") && d.raw("value") instanceof Json.Null);
                boolean required = !names.get(0).startsWith("-") && nargs == null;
                t = hasDefault || required ? base : PyType.opt(base);
            } else {
                t = PyType.OBJ;
            }
            PyType old = spec.dests.get(dest);
            if (!t.equals(old)) {
                spec.dests.put(dest, old == null ? t : PyType.join(old, t));
                ctx.changed = true;
            }
            ctx.hit(Rule.ARGPARSE);
            StringBuilder nl = new StringBuilder("java.util.List.of(");
            for (int i = 0; i < names.size(); i++) {
                nl.append(i == 0 ? "" : ", ").append(Emit.lit(names.get(i)));
            }
            return Code.call(p.at(Code.ATOM) + ".add(" + nl + "), " + opts + ")", PyType.NONE);
        }
        if (attr.equals("parse_args") && args.size() <= 1 && kw.isEmpty()) {
            ctx.hit(Rule.ARGPARSE);
            String argv = args.isEmpty() ? "null" : em.to(em.expr(args.get(0)), PyType.list(PyType.STR)).js();
            if (!args.isEmpty() && args.get(0).is("Constant")) {
                argv = "null";
            }
            return Code.call(p.at(Code.ATOM) + ".parse(" + argv + ")", new PyType(PyType.Kind.NAMESPACE, List.of(), spec));
        }
        return ctx.residue("METHOD", c, "ArgumentParser." + attr, PyType.OBJ);
    }

    private Code pathMethod(Node c, Code p, String attr, List<Node> args, Map<String, Node> kw) {
        ctx.hit(Rule.FILE_IO);
        String pj = p.js();
        switch (attr) {
            case "read_text" -> {
                if (args.isEmpty() && kw.keySet().stream().allMatch(k -> k.equals("encoding") || k.equals("errors"))) {
                    String enc = kw.containsKey("encoding") ? em.to(em.expr(kw.get("encoding")), PyType.STR).js() : "null";
                    String err = kw.containsKey("errors") ? em.to(em.expr(kw.get("errors")), PyType.STR).js() : "null";
                    return Code.call(rt("PyIO") + ".open(" + pj + ", " + enc + ", " + err + ").read()", PyType.STR);
                }
            }
            case "read_bytes" -> {
                return Code.call(rt("PyIO") + ".readBytes(" + pj + ")", PyType.BYTES);
            }
            case "open" -> {
                String mode = args.isEmpty() ? (kw.containsKey("mode") ? kw.get("mode").strConst() : "r")
                        : args.get(0).strConst();
                if ("rb".equals(mode)) {
                    return Code.call(rt("PyIO") + ".openBinary(" + pj + ")", PyType.BINFILE);
                }
                if (("r".equals(mode) || "rt".equals(mode)) && kw.keySet().stream().allMatch(k -> k.equals("encoding")
                        || k.equals("errors") || k.equals("mode"))) {
                    String enc = kw.containsKey("encoding") ? em.to(em.expr(kw.get("encoding")), PyType.STR).js() : "null";
                    String err = kw.containsKey("errors") ? em.to(em.expr(kw.get("errors")), PyType.STR).js() : "null";
                    return Code.call(rt("PyIO") + ".open(" + pj + ", " + enc + ", " + err + ")", PyType.FILE);
                }
            }
            case "exists", "is_file", "is_dir", "is_symlink" -> {
                return Code.call(rt("PyIO") + "." + attr.replace("_f", "F").replace("_d", "D").replace("_s", "S") + "(" + pj
                        + ")", PyType.BOOL);
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "Path." + attr, PyType.OBJ);
    }

    private Code fileMethod(Node c, Code f, String attr, List<Node> args) {
        ctx.hit(Rule.FILE_IO);
        if (attr.equals("read") && args.isEmpty()) {
            return Code.call(f.at(Code.ATOM) + ".read()", PyType.STR);
        }
        if (attr.equals("readlines") && args.isEmpty()) {
            return Code.call(f.at(Code.ATOM) + ".lines()", PyType.list(PyType.STR));
        }
        return ctx.residue("METHOD", c, "file." + attr, PyType.OBJ);
    }

    private Code bytesMethod(Node c, Code b, String attr, List<Node> args) {
        if (attr.equals("read") && args.isEmpty()) {
            ctx.hit(Rule.FILE_IO);
            return b;
        }
        if (attr.equals("decode") && args.size() <= 2) {
            ctx.hit(Rule.STR_METHOD);
            String errors = args.size() == 2 ? em.to(em.expr(args.get(1)), PyType.STR).js() : "\"strict\"";
            return Code.call(rt("PyIO") + ".decode(" + b.js() + ", " + errors + ")", PyType.STR);
        }
        if (attr.equals("hex") && args.isEmpty()) {
            ctx.hit(Rule.STR_METHOD);
            return Code.call("java.util.HexFormat.of().formatHex(" + b.js() + ")", PyType.STR);
        }
        return ctx.residue("METHOD", c, "bytes." + attr, PyType.OBJ);
    }

    private Code classMethod(Node c, Code r, String attr, List<Node> args, Map<String, Node> kw) {
        Model.Cls cls = (Model.Cls) r.type().ref();
        Model.Fn m = cls.methods.get(attr);
        if (m == null) {
            return ctx.residue("METHOD", c, cls.name + "." + attr, PyType.OBJ);
        }
        return calls.userCall(c, m, args, kw, "", r);
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Builtin function rules ({@code len}, {@code sorted}, {@code min}, {@code int}, {@code print}, ...). */
final class Builtins {
    private final Emit em;
    private final Calls calls;
    private final Ctx ctx;

    /** @return builtin rules bound to {@code em} */
    static Builtins of(Emit em, Calls calls) {
        return new Builtins(em, calls);
    }

    private Builtins(Emit em, Calls calls) {
        this.em = em;
        this.calls = calls;
        this.ctx = em.ctx;
    }

    private String rt(String s) {
        return em.rt(s);
    }

    /** @return the translation of builtin call {@code id(args, **kw)}, or null when no rule applies */
    static Code call(Emit em, Calls calls, Node c, String id, List<Node> args, Map<String, Node> kw) {
        return new Builtins(em, calls).dispatch(c, id, args, kw);
    }

    private Code dispatch(Node c, String id, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        switch (id) {
            case "len" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.BUILTIN_LEN);
                    if (x.type().record()) {
                        return Code.atom(x.type().args().size() + "L", PyType.INT);
                    }
                    String fnName = switch (x.type().kind()) {
                        case STR -> rt("PyStr") + ".len";
                        case LIST, SET, DICT -> rt("PyColl") + ".len";
                        default -> rt("Py") + ".len";
                    };
                    return Code.call(fnName + "(" + x.js() + ")", PyType.INT);
                }
            }
            case "str", "repr", "ascii" -> {
                if (n == 1 && kw.isEmpty() && !id.equals("ascii")) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    if (id.equals("str") && x.type().is(PyType.Kind.STR)) {
                        return x;
                    }
                    if (id.equals("str") && x.type().is(PyType.Kind.EXC)) {
                        return Code.call(x.at(Code.ATOM) + ".str()", PyType.STR);
                    }
                    return Code.call(rt("Py") + "." + id + "(" + (id.equals("repr") ? boxed(x) : x.unboxed()) + ")",
                            PyType.STR);
                }
                if (n == 0 && id.equals("str")) {
                    return Code.atom("\"\"", PyType.STR);
                }
            }
            case "int" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = Emit.narrow(em.expr(args.get(0)));
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    return switch (x.type().kind()) {
                        case INT -> x;
                        case BOOL -> Code.op("(" + x.unboxed() + " ? 1L : 0L)", PyType.INT, Code.ATOM);
                        case FLOAT -> Code.call(rt("PyMath") + ".trunc(" + x.unboxed() + ")", PyType.INT);
                        case STR -> Code.call(rt("PyNum") + ".parseInt(" + x.js() + ")", PyType.INT);
                        default -> Code.call(rt("PyNum") + ".toInt(" + x.js() + ")", PyType.INT);
                    };
                }
            }
            case "float" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = Emit.narrow(em.expr(args.get(0)));
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    return switch (x.type().kind()) {
                        case INT -> Code.op("(double) " + x.at(Code.UNARY), PyType.FLOAT, Code.UNARY);
                        case FLOAT -> x;
                        case STR -> Code.call(rt("PyNum") + ".parseFloat(" + x.js() + ")", PyType.FLOAT);
                        case FRACTION -> Code.call(x.at(Code.ATOM) + ".doubleValue()", PyType.FLOAT);
                        default -> Code.call(rt("PyNum") + ".toFloat(" + x.js() + ")", PyType.FLOAT);
                    };
                }
            }
            case "bool" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    return em.test(args.get(0));
                }
            }
            case "abs" -> {
                if (n == 1) {
                    Code x = Emit.narrow(em.expr(args.get(0)));
                    ctx.hit(Rule.BUILTIN_ABS);
                    if (x.type().is(PyType.Kind.INT) || x.type().is(PyType.Kind.FLOAT)) {
                        return Code.call(rt("PyMath") + ".abs(" + x.unboxed() + ")", x.type());
                    }
                    return Code.call(rt("Py") + ".abs(" + boxed(x) + ")", em.unknownOr(x.type()));
                }
            }
            case "round" -> {
                return round(c, args, kw);
            }
            case "min", "max" -> {
                return minMax(c, id, args, kw);
            }
            case "sum" -> {
                if (n == 1 && kw.isEmpty()) {
                    return sum(c, args.get(0));
                }
                if (n == 2 && kw.isEmpty()) {
                    Code start = em.expr(args.get(1));
                    Code it = genOrIterable(c, args.get(0));
                    if (it != null && !start.type().is(PyType.Kind.INT)) {
                        ctx.hit(Rule.BUILTIN_SUM);
                        PyType t = PyType.join(start.type(), it.type());
                        Code raw = Code.call(rt("Py") + ".sumStart(" + it.js() + ", " + boxed(start) + ")", PyType.OBJ);
                        return t.is(PyType.Kind.FRACTION) ? Code.call(rt("Py") + ".<PyFraction>cast(" + raw.js() + ")",
                                PyType.FRACTION) : raw;
                    }
                }
            }
            case "any", "all" -> {
                if (n == 1 && kw.isEmpty()) {
                    return anyAll(c, id, args.get(0));
                }
            }
            case "next" -> {
                if ((n == 1 || n == 2) && kw.isEmpty() && args.get(0).is("GeneratorExp")) {
                    return next(c, args);
                }
            }
            case "set", "list", "tuple", "sorted", "frozenset", "reversed" -> {
                return collection(c, id, args, kw);
            }
            case "dict" -> {
                return dict(c, args, kw);
            }
            case "enumerate" -> {
                if ((n == 1 || n == 2) && (kw.isEmpty() || kw.size() == 1 && kw.containsKey("start") && n == 1)) {
                    Code it = em.iterable(em.expr(args.get(0)), c);
                    ctx.hit(Rule.ENUMERATE);
                    Node start = n == 2 ? args.get(1) : kw.get("start");
                    String st = start == null ? "" : ", " + em.to(em.expr(start), PyType.INT).js();
                    return Code.call(rt("PyComp") + ".enumerate(" + it.js() + st + ")",
                            PyType.gen(PyType.tuple(List.of(PyType.INT, it.type()))));
                }
            }
            case "range" -> {
                if (n >= 1 && n <= 3 && kw.isEmpty()) {
                    List<Code> xs = new ArrayList<>();
                    em.all(args).forEach(x -> xs.add(Emit.narrow(x)));
                    if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.INT) || x.type().is(PyType.Kind.OBJ))) {
                        ctx.hit(Rule.RANGE_ZIP);
                        List<String> js = new ArrayList<>();
                        xs.forEach(x -> js.add(em.to(x, PyType.INT).unboxed()));
                        String a = n == 1 ? "0L" : js.get(0);
                        String b = n == 1 ? js.get(0) : js.get(1);
                        String s = n == 3 ? js.get(2) : "1L";
                        return Code.call(rt("PyComp") + ".range(" + a + ", " + b + ", " + s + ")", PyType.gen(PyType.INT));
                    }
                }
            }
            case "zip" -> {
                if ((n == 2 || n == 3) && kw.isEmpty()) {
                    List<Code> its = new ArrayList<>();
                    for (Node a : args) {
                        its.add(em.iterable(em.expr(a), c));
                    }
                    ctx.hit(Rule.RANGE_ZIP);
                    List<PyType> ts = new ArrayList<>();
                    its.forEach(x -> ts.add(x.type()));
                    return Code.call(rt("PyComp") + ".zip(" + Emit.args(its) + ")", PyType.gen(PyType.tuple(ts)));
                }
            }
            case "print" -> {
                return print(c, args, kw);
            }
            case "isinstance" -> {
                if (n == 2 && kw.isEmpty()) {
                    return isinstance(c, args);
                }
            }
            case "chr" -> {
                if (n == 1) {
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    return Code.call(rt("PyStr") + ".chr(" + em.to(em.expr(args.get(0)), PyType.INT).unboxed() + ")",
                            PyType.STR);
                }
            }
            case "ord" -> {
                if (n == 1) {
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    return Code.call(rt("PyStr") + ".ord(" + em.to(em.expr(args.get(0)), PyType.STR).js() + ")",
                            PyType.INT);
                }
            }
            case "format" -> {
                if ((n == 1 || n == 2) && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    Code spec = n == 2 ? em.expr(args.get(1)) : Code.atom("\"\"", PyType.STR);
                    ctx.hit(Rule.FORMAT_SPEC);
                    return Code.call(rt("PyFormat") + ".format(" + boxed(x) + ", " + spec.js() + ")", PyType.STR);
                }
            }
            case "divmod" -> {
                if (n == 2) {
                    List<Code> xs = em.all(args);
                    if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.INT))) {
                        ctx.hit(Rule.FLOOR_DIV_MOD);
                        String a = xs.get(0).unboxed();
                        String b = xs.get(1).unboxed();
                        return Code.call("new " + rt("PyTuple") + ".T2<>(" + rt("PyMath") + ".floordiv(" + a + ", " + b
                                + "), " + rt("PyMath") + ".mod(" + a + ", " + b + "))",
                                PyType.tuple(List.of(PyType.INT, PyType.INT)));
                    }
                }
            }
            case "hex" -> {
                if (n == 1) {
                    Code x = em.expr(args.get(0));
                    if (x.type().is(PyType.Kind.INT)) {
                        ctx.hit(Rule.BUILTIN_CONVERT);
                        return Code.call(rt("PyFormat") + ".format(" + x.js() + ", \"#x\")", PyType.STR);
                    }
                }
            }
            case "open" -> {
                return open(c, args, kw);
            }
            case "map" -> {
                if (n == 2 && kw.isEmpty() && args.get(0).is("Name")) {
                    return mapBuiltin(c, args);
                }
            }
            default -> { }
        }
        return null;
    }

    private Code open(Node c, List<Node> args, Map<String, Node> kw) {
        if (args.isEmpty() || args.size() > 2 || kw.keySet().stream().anyMatch(k -> !k.equals("encoding")
                && !k.equals("errors") && !k.equals("mode") && !k.equals("newline"))) {
            return null;
        }
        Node modeNode = args.size() == 2 ? args.get(1) : kw.get("mode");
        String mode = modeNode == null ? "r" : modeNode.strConst();
        if (mode == null || kw.containsKey("newline")) {
            return ctx.residue("FILE_IO", c, "open mode/newline", PyType.OBJ);
        }
        Code path = em.to(em.expr(args.get(0)), PyType.STR);
        ctx.hit(Rule.FILE_IO);
        if (mode.equals("rb")) {
            return Code.call(rt("PyIO") + ".readBytes(" + path.js() + ")", PyType.BYTES);
        }
        if (!mode.equals("r") && !mode.equals("rt")) {
            return ctx.residue("FILE_IO", c, "open mode " + mode, PyType.OBJ);
        }
        String enc = kw.containsKey("encoding") ? em.to(em.expr(kw.get("encoding")), PyType.STR).js() : "null";
        String err = kw.containsKey("errors") ? em.to(em.expr(kw.get("errors")), PyType.STR).js() : "null";
        return Code.call(rt("PyIO") + ".open(" + path.js() + ", " + enc + ", " + err + ")", PyType.FILE);
    }

    private static String boxed(Code x) {
        return x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js();
    }

    private Code mapBuiltin(Node c, List<Node> args) {
        String f = args.get(0).name();
        Code it = em.iterable(em.expr(args.get(1)), c);
        String p = ctx.fresh("v");
        Code v = new Code(p, it.type(), it.type().primitive(), Code.ATOM, false);
        Code r = switch (f) {
            case "str" -> Code.call(it.type().is(PyType.Kind.STR) ? p : rt("Py") + ".str(" + p + ")", PyType.STR);
            case "int" -> Code.call(rt("PyNum") + ".toInt(" + p + ")", PyType.INT);
            case "float" -> Code.call(rt("PyNum") + ".toFloat(" + p + ")", PyType.FLOAT);
            case "len" -> Code.call(rt("Py") + ".len(" + p + ")", PyType.INT);
            default -> null;
        };
        if (r == null) {
            return null;
        }
        ctx.hit(Rule.GEN_CONSUMER);
        return Code.call(rt("PyComp") + ".map(" + it.js() + ", " + p + " -> true, " + v.js() + " -> " + r.js() + ")",
                PyType.gen(r.type()));
    }

    private Code isinstance(Node c, List<Node> args) {
        Boolean st = calls.staticIsinstance(c);
        ctx.hit(Rule.ISINSTANCE);
        if (st != null) {
            return Code.atom(st.toString(), PyType.BOOL);
        }
        Code x = em.expr(args.get(0));
        Node t = args.get(1);
        List<Node> names = t.is("Tuple") ? t.nodes("elts") : List.of(t);
        List<String> parts = new ArrayList<>();
        for (Node nm : names) {
            if (!nm.is("Name")) {
                return ctx.residue("ISINSTANCE", c, "non-name type", PyType.BOOL);
            }
            parts.add(rt("Py") + ".isinstance(" + boxed(x) + ", " + Emit.lit(nm.name()) + ")");
        }
        return parts.size() == 1 ? Code.call(parts.get(0), PyType.BOOL)
                : Code.op(String.join(" || ", parts), PyType.BOOL, Code.OR);
    }

    private Code round(Node c, List<Node> args, Map<String, Node> kw) {
        if (!kw.isEmpty() || args.isEmpty() || args.size() > 2) {
            return null;
        }
        Code x = Emit.narrow(em.expr(args.get(0)));
        if (args.size() == 1 && x.type().is(PyType.Kind.FLOAT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyMath") + ".round(" + x.unboxed() + ")", PyType.INT);
        }
        if (args.size() == 1 && x.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return x;
        }
        if (args.size() == 1) {
            return null;
        }
        Code nd = Emit.narrow(em.expr(args.get(1)));
        if (x.type().is(PyType.Kind.FLOAT) && nd.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyFloat") + ".round(" + x.unboxed() + ", " + nd.unboxed() + ")", PyType.FLOAT);
        }
        if (x.type().is(PyType.Kind.INT) && nd.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyNum") + ".roundInt(" + x.unboxed() + ", " + nd.unboxed() + ")", PyType.INT);
        }
        if ((x.type().is(PyType.Kind.OBJ) || x.type().is(PyType.Kind.BOTTOM)) && nd.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyNum") + ".round(" + x.js() + ", " + nd.unboxed() + ")", em.unknownOr(x.type()));
        }
        return null;
    }

    private Code minMax(Node c, String id, List<Node> args, Map<String, Node> kw) {
        if (args.isEmpty() || kw.keySet().stream().anyMatch(k -> !k.equals("key") && !k.equals("default"))) {
            return null;
        }
        Node key = kw.get("key");
        Node dflt = kw.get("default");
        if (args.size() == 1) {
            Code src = genOrIterable(c, args.get(0));
            if (src == null) {
                return null;
            }
            ctx.hit(Rule.BUILTIN_MINMAX);
            String keyJs = "";
            if (key != null) {
                String k = keyLambda(key, src.type());
                if (k == null) {
                    return null;
                }
                keyJs = ", " + k;
            }
            if (dflt != null) {
                Code d = em.expr(dflt);
                PyType t = PyType.join(src.type(), d.type());
                return new Code(rt("PyColl") + "." + id + "Default(" + src.js() + keyJs + ", " + em.to(d, t).js() + ")",
                        t, true, Code.ATOM, true);
            }
            return Code.boxedCall(rt("PyColl") + "." + id + "(" + src.js() + keyJs + ")", src.type());
        }
        if (key != null || dflt != null) {
            return null;
        }
        List<Code> xs = new ArrayList<>();
        em.all(args).forEach(x -> xs.add(Emit.narrow(x)));
        PyType t = Emit.joinAll(xs);
        ctx.hit(Rule.BUILTIN_MINMAX);
        if (t.is(PyType.Kind.INT) || t.is(PyType.Kind.FLOAT)) {
            String acc = xs.get(0).unboxed();
            for (int i = 1; i < xs.size(); i++) {
                acc = rt("PyMath") + "." + id + "(" + acc + ", " + xs.get(i).unboxed() + ")";
            }
            return Code.call(acc, t);
        }
        String acc = boxed(xs.get(0));
        for (int i = 1; i < xs.size(); i++) {
            acc = rt("Py") + "." + id + "(" + acc + ", " + boxed(xs.get(i)) + ")";
        }
        if (t.is(PyType.Kind.STR)) {
            return Code.call("(String) " + acc, PyType.STR).withPrec(Code.UNARY);
        }
        return Code.call(acc, em.unknownOr(t));
    }

    /** @return a Java key function for {@code key=...} over elements of type {@code elem}, or null */
    String keyLambda(Node key, PyType elem) {
        if (key.is("Lambda") && key.node("args").nodes("args").size() == 1) {
            String pn = key.node("args").nodes("args").get(0).str("arg");
            String p = ctx.fresh(Emit.javaName(pn));
            ctx.push(Map.of(pn, new Code(p, elem, elem.primitive(), Code.ATOM, false)));
            ctx.lambdaDepth++;
            Code body = em.expr(key.node("body"));
            ctx.lambdaDepth--;
            ctx.pop();
            ctx.hit(Rule.SORT_KEY);
            return p + " -> " + (body.type().primitive() && !body.boxed() ? "(Object) " + body.at(Code.UNARY)
                    : body.at(Code.LAMBDA));
        }
        if (key.is("Name")) {
            String p = ctx.fresh("k");
            String body = switch (key.name()) {
                case "len" -> rt("Py") + ".len(" + p + ")";
                case "str" -> rt("Py") + ".str(" + p + ")";
                case "abs" -> rt("Py") + ".abs(" + p + ")";
                default -> null;
            };
            if (body == null) {
                Model.Fn fn = ctx.model.function(key.name());
                if (fn == null || fn.params.isEmpty()) {
                    return null;
                }
                if (fn.params.get(0).acceptCall(elem)) {
                    ctx.changed = true;
                }
                String prefix = fn.module == ctx.model ? "" : fn.module.className + ".";
                Code arg = em.to(new Code(p, elem, elem.primitive(), Code.ATOM, false), fn.params.get(0).type());
                body = prefix + fn.javaName + "(" + arg.js() + ")";
            }
            ctx.hit(Rule.SORT_KEY);
            return p + " -> " + body;
        }
        return null;
    }

    /** @return a Java Iterable for a generator expression (materialized list) or an iterable value */
    Code genOrIterable(Node c, Node arg) {
        if (arg.is("GeneratorExp")) {
            Code g = em.generator(arg, arg.node("elt"), false);
            if (g == null) {
                return null;
            }
            ctx.hit(Rule.GEN_CONSUMER);
            return g;
        }
        return em.iterable(em.expr(arg), c);
    }

    private Code sum(Node c, Node arg) {
        Emit.Clause cl;
        Code elt;
        if (arg.is("GeneratorExp") && arg.nodes("generators").size() == 1) {
            cl = em.clause(arg);
            if (cl == null) {
                return null;
            }
            elt = em.inClause(cl, arg.node("elt"), false);
        } else {
            Code it = genOrIterable(c, arg);
            if (it == null) {
                return null;
            }
            String p = ctx.fresh("v");
            cl = new Emit.Clause(it.js(), p, Map.of(), p + " -> true");
            elt = new Code(p, it.type(), it.type().primitive(), Code.ATOM, false);
        }
        PyType t = Emit.narrow(elt).type();
        if (t.is(PyType.Kind.INT) || t.is(PyType.Kind.FLOAT) || t.is(PyType.Kind.BOOL)) {
            ctx.hit(arg.is("GeneratorExp") ? Rule.GEN_CONSUMER : Rule.BUILTIN_SUM);
            boolean f = t.is(PyType.Kind.FLOAT);
            String body = t.is(PyType.Kind.BOOL) ? "(" + elt.unboxed() + " ? 1L : 0L)" : elt.at(Code.LAMBDA);
            return Code.call(rt("PyComp") + ".sum" + (f ? "Float" : "Int") + "(" + cl.source() + ", " + cl.cond() + ", "
                    + cl.param() + " -> " + body + ")", f ? PyType.FLOAT : PyType.INT);
        }
        ctx.hit(Rule.BUILTIN_SUM);
        return Code.call(rt("Py") + ".sum(" + rt("PyComp") + ".map(" + cl.source() + ", " + cl.cond() + ", " + cl.param()
                + " -> " + boxed(elt) + "))", em.unknownOr(t));
    }

    private Code anyAll(Node c, String id, Node arg) {
        Emit.Clause cl;
        Code elt;
        if (arg.is("GeneratorExp") && arg.nodes("generators").size() == 1) {
            cl = em.clause(arg);
            if (cl == null) {
                return null;
            }
            elt = em.inClause(cl, arg.node("elt"), true);
            ctx.hit(Rule.GEN_CONSUMER);
        } else {
            Code it = genOrIterable(c, arg);
            if (it == null) {
                return null;
            }
            String p = ctx.fresh("v");
            cl = new Emit.Clause(it.js(), p, Map.of(), p + " -> true");
            elt = em.truthy(new Code(p, it.type(), it.type().primitive(), Code.ATOM, false));
            ctx.hit(Rule.BUILTIN_COLLECTION);
        }
        return Code.call(rt("PyComp") + "." + id + "(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + elt.at(Code.LAMBDA) + ")", PyType.BOOL);
    }

    private Code next(Node c, List<Node> args) {
        if (args.get(0).nodes("generators").size() != 1) {
            return null;
        }
        Emit.Clause cl = em.clause(args.get(0));
        if (cl == null) {
            return null;
        }
        Code elt = em.inClause(cl, args.get(0).node("elt"), false);
        ctx.hit(Rule.GEN_CONSUMER);
        String head = rt("PyComp") + ".next(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + boxed(elt);
        if (args.size() == 1) {
            return Code.boxedCall(head + ")", elt.type());
        }
        Code d = em.expr(args.get(1));
        PyType t = PyType.join(elt.type(), d.type());
        String dj = d.type().is(PyType.Kind.NONE) ? "(" + t.java(true) + ") null" : em.to(d, t).js();
        return new Code(head + ", " + dj + ")", t, true, Code.ATOM, true);
    }

    private Code collection(Node c, String id, List<Node> args, Map<String, Node> kw) {
        if (args.isEmpty() && kw.isEmpty() && (id.equals("set") || id.equals("list") || id.equals("frozenset")
                || id.equals("tuple"))) {
            ctx.hit(Rule.BUILTIN_COLLECTION);
            return switch (id) {
                case "set", "frozenset" -> Code.call(rt("PyColl") + ".set()", PyType.set(PyType.BOTTOM));
                case "tuple" -> Code.call(rt("PyColl") + ".tuple()", PyType.list(PyType.BOTTOM));
                default -> Code.call(rt("PyColl") + ".list()", PyType.list(PyType.BOTTOM));
            };
        }
        if (args.size() != 1 || !id.equals("sorted") && !kw.isEmpty()) {
            return null;
        }
        Code src = genOrIterable(c, args.get(0));
        if (src == null) {
            return null;
        }
        ctx.hit(Rule.BUILTIN_COLLECTION);
        PyType e = src.type();
        return switch (id) {
            case "set", "frozenset" -> Code.call(rt("PyColl") + ".setOf(" + src.js() + ")", PyType.set(e));
            case "list" -> Code.call(rt("PyColl") + ".listOf(" + src.js() + ")", PyType.list(e));
            case "tuple" -> Code.call(rt("PyColl") + ".tupleOf(" + src.js() + ")", PyType.list(e));
            case "reversed" -> Code.call(rt("PyColl") + ".reversed(" + src.js() + ")", PyType.list(e));
            default -> sorted(c, src, kw);
        };
    }

    private Code sorted(Node c, Code src, Map<String, Node> kw) {
        Node key = kw.get("key");
        Node rev = kw.get("reverse");
        if (kw.keySet().stream().anyMatch(k -> !k.equals("key") && !k.equals("reverse"))) {
            return null;
        }
        if (key == null && rev == null) {
            return Code.call(rt("PyColl") + ".sorted(" + src.js() + ")", PyType.list(src.type()));
        }
        String revJs = rev == null ? "false" : em.test(rev).js();
        String keyJs = key == null || key.is("Constant") ? "null" : keyLambda(key, src.type());
        if (keyJs == null) {
            return ctx.residue("BUILTIN", c, "sorted(key=" + key.type() + ")", PyType.list(src.type()));
        }
        return Code.call(rt("PyColl") + ".sorted(" + src.js() + ", " + keyJs + ", " + revJs + ")",
                PyType.list(src.type()));
    }

    private Code dict(Node c, List<Node> args, Map<String, Node> kw) {
        if (args.isEmpty()) {
            ctx.hit(Rule.BUILTIN_COLLECTION);
            if (kw.isEmpty()) {
                return Code.call(rt("PyColl") + ".dict()", PyType.dict(PyType.BOTTOM, PyType.BOTTOM));
            }
            PyType vt = PyType.BOTTOM;
            List<Code> vs = new ArrayList<>();
            for (Node v : kw.values()) {
                Code x = em.expr(v);
                vs.add(x);
                vt = PyType.join(vt, x.type());
            }
            StringBuilder b = new StringBuilder(rt("PyColl") + ".<String, " + vt.java(true) + ">dict()");
            int i = 0;
            for (String k : kw.keySet()) {
                b.append(".with(").append(Emit.lit(k)).append(", ").append(em.to(vs.get(i++), vt).js()).append(')');
            }
            return Code.call(b.toString(), PyType.dict(PyType.STR, vt));
        }
        if (args.size() == 1 && kw.isEmpty()) {
            Code x = em.expr(args.get(0));
            ctx.hit(Rule.BUILTIN_COLLECTION);
            if (x.type().is(PyType.Kind.DICT)) {
                return Code.call(rt("PyColl") + ".dictOf(" + x.js() + ")", x.type());
            }
            if (x.type().is(PyType.Kind.OBJ) || x.type().is(PyType.Kind.BOTTOM)) {
                return Code.call(rt("PyColl") + ".dictFrom(" + x.js() + ")", PyType.dict(PyType.OBJ, PyType.OBJ));
            }
            Code it = em.iterable(x, c);
            if (it.type().is(PyType.Kind.TUPLE) && it.type().args().size() == 2) {
                return Code.call(rt("PyColl") + ".dictOfPairs(" + it.js() + ")",
                        PyType.dict(it.type().arg(0), it.type().arg(1)));
            }
        }
        return null;
    }

    private Code print(Node c, List<Node> args, Map<String, Node> kw) {
        String stream = null;
        if (kw.containsKey("file")) {
            Node f = kw.get("file");
            if (f.is("Attribute") && "sys".equals(calls.moduleOf(f.node("value"))) && "stderr".equals(f.str("attr"))) {
                stream = "System.err";
            } else if (f.is("Attribute") && "sys".equals(calls.moduleOf(f.node("value")))
                    && "stdout".equals(f.str("attr"))) {
                stream = null;
            } else {
                return ctx.residue("PRINT_FILE", c, "file=" + f.type(), PyType.NONE);
            }
        }
        if (kw.keySet().stream().anyMatch(k -> !k.equals("file") && !k.equals("sep") && !k.equals("end")
                && !k.equals("flush"))) {
            return ctx.residue("PRINT_KWARGS", c, kw.keySet().toString(), PyType.NONE);
        }
        String sep = kw.containsKey("sep") ? em.to(em.expr(kw.get("sep")), PyType.STR).js() : "\" \"";
        List<String> parts = new ArrayList<>();
        if (starred(args)) {
            Code it = em.iterable(em.expr(args.get(0).node("value")), c);
            if (args.size() != 1) {
                return ctx.residue("PRINT_STAR", c, "mixed *args", PyType.NONE);
            }
            String p = ctx.fresh("v");
            parts.add(rt("PyStr") + ".join(" + sep + ", " + rt("PyComp") + ".map(" + it.js() + ", " + p + " -> true, "
                    + p + " -> " + rt("Py") + ".str(" + p + ")))");
        } else {
            for (Code x : em.all(args)) {
                parts.add(em.strOf(x));
            }
        }
        String glue = sep.equals("\" \"") ? " + \" \" + " : " + " + sep + " + ";
        String text = parts.isEmpty() ? "\"\"" : String.join(glue, parts);
        ctx.hit(Rule.PRINT);
        String end = kw.containsKey("end") ? ", " + em.to(em.expr(kw.get("end")), PyType.STR).js() : "";
        return Code.call(rt("PySys") + ".print(" + (stream == null ? "" : stream + ", ") + text + end + ")"
                .replace("print(System.err, ", "print(System.err, "), PyType.NONE);
    }

    private static boolean starred(List<Node> args) {
        return args.stream().anyMatch(a -> a.is("Starred"));
    }
}

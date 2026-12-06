// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Call rules: builtins, stdlib module functions, str/list/set/dict/pattern methods, user functions. */
final class Calls {
    private final Emit em;
    private final Ctx ctx;

    Calls(Emit em) {
        this.em = em;
        this.ctx = em.ctx;
    }

    private String rt(String s) {
        return em.rt(s);
    }

    /** @return keyword arguments by name (null key = **kwargs) */
    private static Map<String, Node> kwargs(Node call) {
        Map<String, Node> out = new LinkedHashMap<>();
        for (Node k : call.nodes("keywords")) {
            out.put(k.str("arg"), k.node("value"));
        }
        return out;
    }

    private static boolean starred(List<Node> args) {
        return args.stream().anyMatch(a -> a.is("Starred"));
    }

    Code call(Node c) {
        Node f = c.node("func");
        List<Node> args = c.nodes("args");
        Map<String, Node> kw = kwargs(c);
        if (starred(args) || kw.containsKey(null)) {
            return ctx.residue("STAR_ARGS", c, "*args/**kwargs", PyType.OBJ);
        }
        if (f.is("Name")) {
            String id = f.name();
            Code local = ctx.scoped(id);
            boolean isLocal = local != null || ctx.fn != null && ctx.fn.scope.isLocal(id);
            if (isLocal) {
                Code target = em.name(f);
                if (target.type().is(PyType.Kind.FUNC)) {
                    return lambdaCall(c, target, args);
                }
                return ctx.residue("CALL_LOCAL_VALUE", c, id + " : " + target.type(), PyType.OBJ);
            }
            Model.Fn fn = ctx.model.functions.get(id);
            if (fn != null) {
                return userCall(c, fn, args, kw);
            }
            return builtin(c, id, args, kw);
        }
        if (f.is("Attribute")) {
            Node recv = f.node("value");
            String attr = f.str("attr");
            String mod = moduleOf(recv);
            if (mod != null) {
                return moduleCall(c, mod, attr, args, kw);
            }
            if (recv.is("Attribute") && "sys".equals(moduleOf(recv.node("value")))) {
                return sysStream(c, recv.str("attr"), attr, kw);
            }
            Code r = em.expr(recv);
            return method(c, r, recv, attr, args, kw);
        }
        return ctx.residue("CALL_TARGET", c, f.type(), PyType.OBJ);
    }

    /** @return the imported stdlib module a Name refers to, or null */
    String moduleOf(Node n) {
        if (n == null || !n.is("Name")) {
            return null;
        }
        String id = n.name();
        if (ctx.scoped(id) != null || ctx.fn != null && ctx.fn.scope.isLocal(id)) {
            return null;
        }
        return ctx.model.imports.get(id);
    }

    /** Module attribute loads: {@code sys.argv}, {@code re.UNICODE}, {@code math.pi}. */
    Code attribute(Node e) {
        String mod = moduleOf(e.node("value"));
        String attr = e.str("attr");
        if ("sys".equals(mod) && "argv".equals(attr)) {
            ctx.hit(Rule.SYS_ARGV_EXIT);
            return Code.call(rt("PySys") + ".argv()", PyType.list(PyType.STR));
        }
        if ("re".equals(mod) && List.of("IGNORECASE", "I", "MULTILINE", "M", "DOTALL", "S", "UNICODE", "U", "VERBOSE",
                "X", "ASCII", "A").contains(attr)) {
            ctx.hit(Rule.RE_COMPILE);
            String full = switch (attr) {
                case "I" -> "IGNORECASE";
                case "M" -> "MULTILINE";
                case "S" -> "DOTALL";
                case "U" -> "UNICODE";
                case "X" -> "VERBOSE";
                case "A" -> "ASCII";
                default -> attr;
            };
            return Code.atom(rt("PyRe") + "." + full, PyType.INT);
        }
        if ("math".equals(mod) && ("pi".equals(attr) || "e".equals(attr) || "inf".equals(attr))) {
            ctx.hit(Rule.MATH_FN);
            return Code.atom(switch (attr) {
                case "pi" -> "Math.PI";
                case "e" -> "Math.E";
                default -> "Double.POSITIVE_INFINITY";
            }, PyType.FLOAT);
        }
        return ctx.residue("ATTRIBUTE", e, (mod == null ? "<value>" : mod) + "." + attr, PyType.OBJ);
    }

    // ---- user functions and lambdas ----------------------------------------------------------------

    private Code userCall(Node c, Model.Fn fn, List<Node> args, Map<String, Node> kw) {
        List<Node> bound = new ArrayList<>();
        for (int i = 0; i < fn.params.size(); i++) {
            Model.Param p = fn.params.get(i);
            Node a = i < args.size() ? args.get(i) : kw.get(p.name);
            bound.add(a);
        }
        if (args.size() > fn.params.size() || kw.keySet().stream().anyMatch(k -> fn.param(k) == null)) {
            return ctx.residue("CALL_ARITY", c, fn.name, PyType.OBJ);
        }
        int last = bound.size();
        while (last > 0 && bound.get(last - 1) == null) {
            last--;
        }
        List<String> js = new ArrayList<>();
        for (int i = 0; i < last; i++) {
            Model.Param p = fn.params.get(i);
            Node a = bound.get(i);
            if (a == null && p.dflt == null) {
                return ctx.residue("CALL_MISSING_ARG", c, fn.name + "." + p.name, PyType.OBJ);
            }
            Code v = em.expr(a == null ? p.dflt : a);
            if (p.accept(v.type())) {
                ctx.changed = true;
            }
            js.add(coerce(v, p.type(), c).js());
        }
        for (int i = last; i < fn.params.size(); i++) {
            if (fn.params.get(i).dflt == null) {
                return ctx.residue("CALL_MISSING_ARG", c, fn.name + "." + fn.params.get(i).name, PyType.OBJ);
            }
        }
        ctx.hit(Rule.USER_CALL);
        PyType r = fn.returnType();
        return new Code(Emit.javaName(fn.name) + "(" + String.join(", ", js) + ")", r, r.is(PyType.Kind.OPT),
                Code.ATOM, true);
    }

    private Code lambdaCall(Node c, Code target, List<Node> args) {
        Model.Lambda holder = (Model.Lambda) target.type().ref();
        if (args.size() != holder.params.size()) {
            return ctx.residue("CALL_ARITY", c, "lambda", PyType.OBJ);
        }
        List<String> js = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            Code v = em.expr(args.get(i));
            if (holder.params.get(i).accept(v.type())) {
                ctx.changed = true;
            }
            js.add(coerce(v, holder.params.get(i).type(), c).js());
        }
        ctx.hit(Rule.LAMBDA);
        PyType r = holder.ret.is(PyType.Kind.BOTTOM) ? PyType.OBJ : holder.ret;
        return new Code(target.at(Code.ATOM) + "." + holder.applyName() + "(" + String.join(", ", js) + ")", r,
                r.primitive() || r.is(PyType.Kind.OPT), Code.ATOM, true);
    }

    /** @return {@code v} converted for a parameter of static type {@code want} */
    Code coerce(Code v, PyType want, Node at) {
        if (!v.type().is(PyType.Kind.OBJ) || want.is(PyType.Kind.OBJ)) {
            return v;
        }
        ctx.hit(Rule.DYN_CAST);
        return switch (want.kind()) {
            case STR -> Code.call(rt("Py") + ".asStr(" + v.js() + ")", PyType.STR);
            case INT -> Code.call(rt("Py") + ".asInt(" + v.js() + ")", PyType.INT);
            case FLOAT -> Code.call(rt("Py") + ".asFloat(" + v.js() + ")", PyType.FLOAT);
            default -> ctx.residue("DYN_CAST", at, "Object -> " + want, want);
        };
    }

    // ---- builtins ----------------------------------------------------------------------------------

    private Code builtin(Node c, String id, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        switch (id) {
            case "len" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.BUILTIN_LEN);
                    String fnName = switch (x.type().kind()) {
                        case STR -> rt("PyStr") + ".len";
                        case LIST, SET, DICT -> rt("PyColl") + ".len";
                        default -> rt("Py") + ".len";
                    };
                    return Code.call(fnName + "(" + x.js() + ")", PyType.INT);
                }
            }
            case "str", "repr" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.BUILTIN_CONVERT);
                    if (id.equals("str") && x.type().is(PyType.Kind.STR)) {
                        return x;
                    }
                    return Code.call(rt("Py") + "." + id + "(" + x.js() + ")", PyType.STR);
                }
            }
            case "float" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    if (x.type().is(PyType.Kind.INT) || x.type().is(PyType.Kind.FLOAT)) {
                        ctx.hit(Rule.BUILTIN_CONVERT);
                        return Code.op("(double) " + x.at(Code.UNARY), PyType.FLOAT, Code.UNARY);
                    }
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
                    if (x.type().is(PyType.Kind.INT) || x.type().is(PyType.Kind.FLOAT)) {
                        ctx.hit(Rule.BUILTIN_ABS);
                        return Code.call(rt("PyMath") + ".abs(" + x.unboxed() + ")", x.type());
                    }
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
            case "set", "list", "tuple", "sorted" -> {
                return collection(c, id, args, kw);
            }
            case "dict" -> {
                if (n == 0 && kw.isEmpty()) {
                    ctx.hit(Rule.BUILTIN_COLLECTION);
                    return Code.call(rt("PyColl") + ".dict()", PyType.dict(PyType.BOTTOM, PyType.BOTTOM));
                }
            }
            case "enumerate" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code it = em.iterable(em.expr(args.get(0)), c);
                    ctx.hit(Rule.ENUMERATE);
                    return Code.call(rt("PyComp") + ".enumerate(" + it.js() + ")",
                            PyType.gen(PyType.tuple(List.of(PyType.INT, it.type()))));
                }
            }
            case "range" -> {
                if (n >= 1 && n <= 3 && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.INT))) {
                        ctx.hit(Rule.RANGE_ZIP);
                        String a = n == 1 ? "0L" : xs.get(0).js();
                        String b = n == 1 ? xs.get(0).js() : xs.get(1).js();
                        String s = n == 3 ? xs.get(2).js() : "1L";
                        return Code.call(rt("PyComp") + ".range(" + a + ", " + b + ", " + s + ")", PyType.gen(PyType.INT));
                    }
                }
            }
            case "zip" -> {
                if (n == 2 && kw.isEmpty()) {
                    Code a = em.iterable(em.expr(args.get(0)), c);
                    Code b = em.iterable(em.expr(args.get(1)), c);
                    ctx.hit(Rule.RANGE_ZIP);
                    return Code.call(rt("PyComp") + ".zip(" + a.js() + ", " + b.js() + ")",
                            PyType.gen(PyType.tuple(List.of(a.type(), b.type()))));
                }
            }
            case "print" -> {
                return print(c, args, kw);
            }
            default -> { }
        }
        return ctx.residue("BUILTIN", c, id + "/" + n + (kw.isEmpty() ? "" : " kw=" + kw.keySet()), PyType.OBJ);
    }

    private Code round(Node c, List<Node> args, Map<String, Node> kw) {
        if (!kw.isEmpty() || args.isEmpty() || args.size() > 2) {
            return ctx.residue("BUILTIN", c, "round", PyType.OBJ);
        }
        Code x = Emit.narrow(em.expr(args.get(0)));
        if (args.size() == 1 && x.type().is(PyType.Kind.FLOAT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyMath") + ".round(" + x.js() + ")", PyType.INT);
        }
        if (args.size() == 1 && x.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return x;
        }
        Code nd = em.expr(args.get(1));
        if (x.type().is(PyType.Kind.FLOAT) && nd.type().is(PyType.Kind.INT)) {
            ctx.hit(Rule.BUILTIN_ROUND);
            return Code.call(rt("PyFloat") + ".round(" + x.js() + ", " + nd.js() + ")", PyType.FLOAT);
        }
        return ctx.residue("BUILTIN", c, "round(" + x.type() + ", " + nd.type() + ")", PyType.OBJ);
    }

    private Code minMax(Node c, String id, List<Node> args, Map<String, Node> kw) {
        if (!kw.isEmpty() || args.isEmpty()) {
            return ctx.residue("BUILTIN", c, id + " with key=/default=", PyType.OBJ);
        }
        if (args.size() == 1) {
            Code src = genOrIterable(c, args.get(0));
            if (src == null) {
                return ctx.residue("BUILTIN", c, id + "(iterable)", PyType.OBJ);
            }
            ctx.hit(Rule.BUILTIN_MINMAX);
            return Code.boxedCall(rt("PyColl") + "." + id + "(" + src.js() + ")", src.type());
        }
        List<Code> xs = new ArrayList<>();
        em.all(args).forEach(x -> xs.add(Emit.narrow(x)));
        PyType t = Emit.joinAll(xs);
        if (t.is(PyType.Kind.INT) || t.is(PyType.Kind.FLOAT)) {
            ctx.hit(Rule.BUILTIN_MINMAX);
            String acc = xs.get(0).unboxed();
            for (int i = 1; i < xs.size(); i++) {
                acc = rt("PyMath") + "." + id + "(" + acc + ", " + xs.get(i).unboxed() + ")";
            }
            return Code.call(acc, t);
        }
        return ctx.residue("BUILTIN", c, id + "(" + t + ")", PyType.OBJ);
    }

    /** @return a Java Iterable for a generator expression (materialized list) or an iterable value */
    private Code genOrIterable(Node c, Node arg) {
        if (arg.is("GeneratorExp")) {
            Emit.Clause cl = em.clause(arg);
            if (cl == null) {
                return null;
            }
            Code elt = em.inClause(cl, arg.node("elt"), false);
            ctx.hit(Rule.GEN_CONSUMER);
            return Code.call(rt("PyComp") + ".list(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                    + elt.at(Code.LAMBDA) + ")", elt.type());
        }
        Code it = em.iterable(em.expr(arg), c);
        return it;
    }

    private Code sum(Node c, Node arg) {
        Emit.Clause cl;
        Code elt;
        if (arg.is("GeneratorExp")) {
            cl = em.clause(arg);
            if (cl == null) {
                return ctx.residue("BUILTIN", c, "sum", PyType.OBJ);
            }
            elt = em.inClause(cl, arg.node("elt"), false);
        } else {
            Code it = em.iterable(em.expr(arg), c);
            String p = ctx.fresh("v");
            cl = new Emit.Clause(it.js(), p, Map.of(), p + " -> true");
            elt = new Code(p, it.type(), it.type().primitive(), Code.ATOM, false);
        }
        PyType t = elt.type();
        if (t.is(PyType.Kind.INT) || t.is(PyType.Kind.FLOAT) || t.is(PyType.Kind.BOOL)) {
            ctx.hit(arg.is("GeneratorExp") ? Rule.GEN_CONSUMER : Rule.BUILTIN_SUM);
            boolean f = t.is(PyType.Kind.FLOAT);
            String body = t.is(PyType.Kind.BOOL) ? "(" + elt.unboxed() + " ? 1L : 0L)" : elt.at(Code.LAMBDA);
            return Code.call(rt("PyComp") + ".sum" + (f ? "Float" : "Int") + "(" + cl.source() + ", " + cl.cond() + ", "
                    + cl.param() + " -> " + body + ")", f ? PyType.FLOAT : PyType.INT);
        }
        return ctx.residue("BUILTIN", c, "sum over " + t, PyType.OBJ);
    }

    private Code anyAll(Node c, String id, Node arg) {
        Emit.Clause cl;
        Code elt;
        if (arg.is("GeneratorExp")) {
            cl = em.clause(arg);
            if (cl == null) {
                return ctx.residue("BUILTIN", c, id, PyType.BOOL);
            }
            elt = em.inClause(cl, arg.node("elt"), true);
            ctx.hit(Rule.GEN_CONSUMER);
        } else {
            Code it = em.iterable(em.expr(arg), c);
            String p = ctx.fresh("v");
            cl = new Emit.Clause(it.js(), p, Map.of(), p + " -> true");
            elt = em.truthy(new Code(p, it.type(), it.type().primitive(), Code.ATOM, false));
            ctx.hit(Rule.BUILTIN_COLLECTION);
        }
        return Code.call(rt("PyComp") + "." + id + "(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + elt.at(Code.LAMBDA) + ")", PyType.BOOL);
    }

    private Code next(Node c, List<Node> args) {
        Emit.Clause cl = em.clause(args.get(0));
        if (cl == null) {
            return ctx.residue("BUILTIN", c, "next", PyType.OBJ);
        }
        Code elt = em.inClause(cl, args.get(0).node("elt"), false);
        ctx.hit(Rule.GEN_CONSUMER);
        String head = rt("PyComp") + ".next(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + elt.at(Code.LAMBDA);
        if (args.size() == 1) {
            return Code.boxedCall(head + ")", elt.type());
        }
        Code d = em.expr(args.get(1));
        PyType t = PyType.join(elt.type(), d.type());
        String dj = d.type().is(PyType.Kind.NONE) ? "(" + t.java(true) + ") null" : d.js();
        return new Code(head + ", " + dj + ")", t, true, Code.ATOM, true);
    }

    private Code collection(Node c, String id, List<Node> args, Map<String, Node> kw) {
        if (args.isEmpty() && kw.isEmpty() && (id.equals("set") || id.equals("list"))) {
            ctx.hit(Rule.BUILTIN_COLLECTION);
            return Code.call(rt("PyColl") + "." + id + "()",
                    id.equals("set") ? PyType.set(PyType.BOTTOM) : PyType.list(PyType.BOTTOM));
        }
        if (args.size() != 1 || !id.equals("sorted") && !kw.isEmpty()) {
            return ctx.residue("BUILTIN", c, id + " arity/keywords", PyType.OBJ);
        }
        Code src = genOrIterable(c, args.get(0));
        if (src == null) {
            return ctx.residue("BUILTIN", c, id, PyType.OBJ);
        }
        ctx.hit(Rule.BUILTIN_COLLECTION);
        PyType e = src.type();
        switch (id) {
            case "set" -> {
                return Code.call(rt("PyColl") + ".setOf(" + src.js() + ")", PyType.set(e));
            }
            case "list", "tuple" -> {
                return Code.call(rt("PyColl") + ".listOf(" + src.js() + ")", PyType.list(e));
            }
            default -> {
                return sorted(c, src, kw);
            }
        }
    }

    private Code sorted(Node c, Code src, Map<String, Node> kw) {
        Node key = kw.get("key");
        Node rev = kw.get("reverse");
        if (key == null && rev == null) {
            return Code.call(rt("PyColl") + ".sorted(" + src.js() + ")", PyType.list(src.type()));
        }
        String revJs = rev == null ? "false" : em.test(rev).js();
        if (key == null) {
            String p = ctx.fresh("v");
            return Code.call(rt("PyColl") + ".sorted(" + src.js() + ", " + p + " -> " + p + ", " + revJs + ")",
                    PyType.list(src.type()));
        }
        if (key.is("Lambda") && key.node("args").nodes("args").size() == 1) {
            String pn = key.node("args").nodes("args").get(0).str("arg");
            String p = ctx.fresh(Emit.javaName(pn));
            ctx.push(Map.of(pn, new Code(p, src.type(), src.type().primitive(), Code.ATOM, false)));
            ctx.lambdaDepth++;
            Code body = em.expr(key.node("body"));
            ctx.lambdaDepth--;
            ctx.pop();
            return Code.call(rt("PyColl") + ".sorted(" + src.js() + ", " + p + " -> " + body.at(Code.LAMBDA) + ", "
                    + revJs + ")", PyType.list(src.type()));
        }
        return ctx.residue("BUILTIN", c, "sorted(key=" + key.type() + ")", PyType.list(src.type()));
    }

    private Code print(Node c, List<Node> args, Map<String, Node> kw) {
        String stream = null;
        if (kw.containsKey("file")) {
            Node f = kw.get("file");
            if (f.is("Attribute") && "sys".equals(moduleOf(f.node("value"))) && "stderr".equals(f.str("attr"))) {
                stream = "System.err";
            } else {
                return ctx.residue("PRINT_FILE", c, "file=" + f.type(), PyType.NONE);
            }
        }
        if (kw.keySet().stream().anyMatch(k -> !k.equals("file"))) {
            return ctx.residue("PRINT_KWARGS", c, kw.keySet().toString(), PyType.NONE);
        }
        List<String> parts = new ArrayList<>();
        for (Code x : em.all(args)) {
            parts.add(x.type().is(PyType.Kind.STR) ? x.at(Code.ADD + 1) : rt("Py") + ".str(" + x.js() + ")");
        }
        String text = parts.isEmpty() ? "\"\"" : String.join(" + \" \" + ", parts);
        ctx.hit(Rule.PRINT);
        return Code.call(rt("PySys") + ".print(" + (stream == null ? "" : stream + ", ") + text + ")", PyType.NONE);
    }

    // ---- stdlib modules ----------------------------------------------------------------------------

    private Code moduleCall(Node c, String mod, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        switch (mod + "." + attr) {
            case "re.compile" -> {
                if ((n == 1 || n == 2) && kw.isEmpty()) {
                    Code p = em.expr(args.get(0));
                    ctx.hit(Rule.RE_COMPILE);
                    String flags = n == 2 ? ", " + em.expr(args.get(1)).js() : "";
                    return Code.call(rt("PyRe") + ".compile(" + p.js() + flags + ")", PyType.PATTERN);
                }
            }
            case "re.findall", "re.split" -> {
                if (n == 2 && kw.isEmpty()) {
                    Code p = em.expr(args.get(0));
                    Code s = em.expr(args.get(1));
                    String lit = args.get(0).strConst();
                    if (attr.equals("findall") && lit != null && Regex.groups(lit) > 1) {
                        return ctx.residue("RE_FINDALL_TUPLES", c, lit, PyType.OBJ);
                    }
                    ctx.hit(Rule.RE_CALL);
                    return Code.call(rt("PyRe") + "." + attr + "(" + p.js() + ", " + s.js() + ")", PyType.list(PyType.STR));
                }
            }
            case "re.sub" -> {
                if (n == 3 && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    ctx.hit(Rule.RE_CALL);
                    String pj = xs.get(0).type().is(PyType.Kind.STR) ? rt("PyRe") + ".compile(" + xs.get(0).js() + ")"
                            : xs.get(0).js();
                    return Code.call(rt("PyRe") + ".sub(" + pj + ", " + xs.get(1).js() + ", " + xs.get(2).js() + ")",
                            PyType.STR);
                }
            }
            case "json.dumps" -> {
                return jsonDumps(c, args, kw);
            }
            case "json.loads" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code s = em.expr(args.get(0));
                    ctx.hit(Rule.JSON_LOADS);
                    return Code.call(rt("PyJson") + ".loads(" + s.js() + ")", PyType.OBJ);
                }
            }
            case "unicodedata.normalize" -> {
                if (n == 2 && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    ctx.hit(Rule.UNICODEDATA_NORMALIZE);
                    return Code.call(rt("PyLib") + ".normalize(" + xs.get(0).js() + ", " + xs.get(1).js() + ")",
                            PyType.STR);
                }
            }
            case "hashlib.sha256" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code b = em.expr(args.get(0));
                    if (b.type().is(PyType.Kind.BYTES)) {
                        return Code.atom(b.js(), PyType.HASH);
                    }
                }
            }
            case "math.log", "math.exp", "math.sqrt" -> {
                if ((n == 1 || n == 2 && attr.equals("log")) && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.FLOAT) || x.type().is(PyType.Kind.INT))) {
                        ctx.hit(Rule.MATH_FN);
                        List<String> js = new ArrayList<>();
                        xs.forEach(x -> js.add(x.type().is(PyType.Kind.INT) ? "(double) " + x.at(Code.UNARY)
                                : x.unboxed()));
                        return Code.call(rt("PyMath") + "." + attr + "(" + String.join(", ", js) + ")", PyType.FLOAT);
                    }
                }
            }
            case "sys.exit" -> {
                if (n <= 1 && kw.isEmpty()) {
                    Code x = n == 0 ? Code.atom("0L", PyType.INT) : em.expr(args.get(0));
                    if (x.type().is(PyType.Kind.INT)) {
                        ctx.hit(Rule.SYS_ARGV_EXIT);
                        return Code.call(rt("PySys") + ".exit(" + x.js() + ")", PyType.NONE);
                    }
                }
            }
            default -> { }
        }
        return ctx.residue("MODULE_CALL", c, mod + "." + attr + "/" + n, PyType.OBJ);
    }

    private Code jsonDumps(Node c, List<Node> args, Map<String, Node> kw) {
        if (args.size() != 1) {
            return ctx.residue("MODULE_CALL", c, "json.dumps arity", PyType.STR);
        }
        boolean sortKeys = false;
        boolean ensureAscii = true;
        boolean allowNan = true;
        int indent = -1;
        String itemSep = null;
        String keySep = null;
        for (Map.Entry<String, Node> e : kw.entrySet()) {
            Node v = e.getValue();
            Boolean b = v.is("Constant") && v.raw("value") instanceof Json.Bool jb ? jb.value() : null;
            switch (e.getKey()) {
                case "sort_keys" -> sortKeys = flag(b, c);
                case "ensure_ascii" -> ensureAscii = flag(b, c);
                case "allow_nan" -> allowNan = flag(b, c);
                case "indent" -> {
                    Integer i = Emit.intConst(v);
                    if (i == null && !(v.is("Constant") && v.raw("value") instanceof Json.Null)) {
                        return ctx.residue("JSON_KWARG", c, "indent", PyType.STR);
                    }
                    indent = i == null ? -1 : i;
                }
                case "separators" -> {
                    List<Node> sep = v.nodes("elts");
                    if (!v.is("Tuple") || sep.size() != 2 || sep.get(0).strConst() == null || sep.get(1).strConst() == null) {
                        return ctx.residue("JSON_KWARG", c, "separators", PyType.STR);
                    }
                    itemSep = sep.get(0).strConst();
                    keySep = sep.get(1).strConst();
                }
                default -> {
                    return ctx.residue("JSON_KWARG", c, e.getKey(), PyType.STR);
                }
            }
        }
        if (itemSep == null) {
            itemSep = indent >= 0 ? "," : ", ";
            keySep = ": ";
        }
        Code v = em.expr(args.get(0));
        ctx.hit(Rule.JSON_DUMPS);
        return Code.call("new " + rt("PyJson") + "(" + sortKeys + ", " + ensureAscii + ", " + indent + ", "
                + Emit.lit(itemSep) + ", " + Emit.lit(keySep) + ", " + allowNan + ").dumps(" + v.js() + ")", PyType.STR);
    }

    private boolean flag(Boolean b, Node c) {
        if (b == null) {
            ctx.residue("JSON_KWARG", c, "non-constant flag", PyType.BOOL);
            return false;
        }
        return b;
    }

    private Code sysStream(Node c, String stream, String attr, Map<String, Node> kw) {
        if ("stdin".equals(stream) && "read".equals(attr) && c.nodes("args").isEmpty()) {
            ctx.hit(Rule.SYS_STDIN_READ);
            return Code.call(rt("PySys") + ".stdinRead()", PyType.STR);
        }
        if ("stdout".equals(stream) && "reconfigure".equals(attr) && kw.size() == 1 && kw.containsKey("encoding")
                && kw.get("encoding").strConst() != null) {
            ctx.hit(Rule.SYS_STDOUT_RECONFIGURE);
            return Code.call(rt("PySys") + ".stdoutReconfigure(" + Emit.lit(kw.get("encoding").strConst()) + ")",
                    PyType.NONE);
        }
        return ctx.residue("SYS_STREAM", c, "sys." + stream + "." + attr, PyType.OBJ);
    }

    // ---- methods -----------------------------------------------------------------------------------

    private Code method(Node c, Code r, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        return switch (r.type().kind()) {
            case STR -> strMethod(c, r, attr, args, kw);
            case LIST -> listMethod(c, r, recv, attr, args, kw);
            case SET -> setMethod(c, r, recv, attr, args, kw);
            case DICT -> dictMethod(c, r, attr, args, kw);
            case PATTERN -> patternMethod(c, r, recv, attr, args, kw);
            case HASH -> {
                if ("hexdigest".equals(attr) && args.isEmpty()) {
                    ctx.hit(Rule.HASHLIB_SHA256);
                    yield Code.call(rt("PyLib") + ".sha256Hex(" + r.js() + ")", PyType.STR);
                }
                yield ctx.residue("METHOD", c, "hash." + attr, PyType.OBJ);
            }
            default -> ctx.residue("METHOD", c, r.type() + "." + attr, PyType.OBJ);
        };
    }

    private Code strMethod(Node c, Code s, String attr, List<Node> args, Map<String, Node> kw) {
        if (!kw.isEmpty()) {
            return ctx.residue("METHOD", c, "str." + attr + " keywords", PyType.OBJ);
        }
        int n = args.size();
        String recv = s.at(Code.ATOM);
        switch (attr) {
            case "strip", "lstrip", "rstrip", "lower", "upper", "casefold" -> {
                if (n == 0 || n == 1 && attr.endsWith("strip")) {
                    ctx.hit(Rule.STR_METHOD);
                    String extra = n == 1 ? ", " + em.expr(args.get(0)).js() : "";
                    return Code.call(rt("PyStr") + "." + attr + "(" + s.js() + extra + ")", PyType.STR);
                }
            }
            case "split" -> {
                if (n <= 1) {
                    ctx.hit(Rule.STR_METHOD);
                    String extra = n == 1 ? ", " + em.expr(args.get(0)).js() : "";
                    return Code.call(rt("PyStr") + ".split(" + s.js() + extra + ")", PyType.list(PyType.STR));
                }
            }
            case "startswith", "endswith", "replace" -> {
                List<Code> xs = em.all(args);
                if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.STR)) && (n == 1 || n == 2 && attr.equals("replace"))) {
                    ctx.hit(Rule.STR_METHOD);
                    return Code.call(rt("PyStr") + "." + attr + "(" + s.js() + ", " + Emit.args(xs) + ")",
                            attr.equals("replace") ? PyType.STR : PyType.BOOL);
                }
            }
            case "join" -> {
                if (n == 1) {
                    Code src = genOrIterable(c, args.get(0));
                    if (src != null) {
                        ctx.hit(Rule.STR_METHOD);
                        return Code.call(rt("PyStr") + ".join(" + s.js() + ", " + src.js() + ")", PyType.STR);
                    }
                }
            }
            case "encode" -> {
                if (n == 1 && args.get(0).strConst() != null) {
                    ctx.hit(Rule.STR_METHOD);
                    return Code.call(rt("PyStr") + ".encode(" + s.js() + ", " + Emit.lit(args.get(0).strConst()) + ")",
                            PyType.BYTES);
                }
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "str." + attr + "/" + n + " on " + recv.length() + "-char receiver",
                PyType.OBJ);
    }

    private void refine(Node recv, PyType collection) {
        if (recv.is("Name") && ctx.fn != null && ctx.fn.scope.isLocal(recv.name()) && ctx.scoped(recv.name()) == null) {
            ctx.assign(recv.name(), collection);
        }
    }

    private Code listMethod(Node c, Code l, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        if (kw.isEmpty() && n == 1 && (attr.equals("append") || attr.equals("extend"))) {
            Code x = em.expr(args.get(0));
            PyType e = attr.equals("append") ? x.type() : em.iterable(x, c).type();
            refine(recv, PyType.list(e));
            ctx.hit(Rule.LIST_METHOD);
            String arg = attr.equals("append") ? x.js() : PyType.list(e).equals(x.type()) || x.type().is(PyType.Kind.SET)
                    ? x.js() : rt("PyColl") + ".listOf(" + em.iterable(x, c).js() + ")";
            return Code.call(l.at(Code.ATOM) + (attr.equals("append") ? ".add(" : ".addAll(") + arg + ")", PyType.NONE);
        }
        if (kw.isEmpty() && n == 0 && attr.equals("pop")) {
            ctx.hit(Rule.LIST_METHOD);
            return Code.boxedCall(l.at(Code.ATOM) + ".remove(" + l.at(Code.ATOM) + ".size() - 1)", l.type().arg(0));
        }
        if (kw.isEmpty() && n == 0 && attr.equals("sort")) {
            ctx.hit(Rule.LIST_METHOD);
            return Code.call(l.at(Code.ATOM) + ".sort(" + rt("PyColl") + ".NATURAL)", PyType.NONE);
        }
        return ctx.residue("METHOD", c, "list." + attr + "/" + n, PyType.OBJ);
    }

    private Code setMethod(Node c, Code s, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        if (kw.isEmpty() && args.size() == 1 && (attr.equals("add") || attr.equals("update") || attr.equals("discard"))) {
            Code x = em.expr(args.get(0));
            ctx.hit(Rule.SET_METHOD);
            if (attr.equals("discard")) {
                return Code.call(s.at(Code.ATOM) + ".remove(" + x.js() + ")", PyType.NONE);
            }
            Code it = attr.equals("add") ? x : em.iterable(x, c);
            refine(recv, PyType.set(it.type()));
            return Code.call(s.at(Code.ATOM) + (attr.equals("add") ? ".add(" + x.js() + ")"
                    : ".addAll(" + rt("PyColl") + ".listOf(" + it.js() + "))"), PyType.NONE);
        }
        return ctx.residue("METHOD", c, "set." + attr, PyType.OBJ);
    }

    private Code dictMethod(Node c, Code d, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        if (!kw.isEmpty()) {
            return ctx.residue("METHOD", c, "dict." + attr + " keywords", PyType.OBJ);
        }
        switch (attr) {
            case "get" -> {
                if (n == 1 || n == 2) {
                    List<Code> xs = em.all(args);
                    ctx.hit(Rule.DICT_METHOD);
                    PyType v = d.type().arg(1);
                    if (n == 1) {
                        return new Code(rt("PyColl") + ".get(" + d.js() + ", " + xs.get(0).js() + ")", PyType.opt(v), true,
                                Code.ATOM, true);
                    }
                    PyType t = PyType.join(v, xs.get(1).type());
                    return Code.boxedCall(rt("PyColl") + ".get(" + d.js() + ", " + xs.get(0).js() + ", " + xs.get(1).js()
                            + ")", t);
                }
            }
            case "items" -> {
                if (n == 0) {
                    ctx.hit(Rule.DICT_METHOD);
                    return Code.call(rt("PyComp") + ".items(" + d.js() + ")",
                            PyType.gen(PyType.tuple(List.of(d.type().arg(0), d.type().arg(1)))));
                }
            }
            case "keys", "values" -> {
                if (n == 0) {
                    ctx.hit(Rule.DICT_METHOD);
                    return Code.call(d.at(Code.ATOM) + (attr.equals("keys") ? ".keySet()" : ".values()"),
                            PyType.gen(d.type().arg(attr.equals("keys") ? 0 : 1)));
                }
            }
            default -> { }
        }
        return ctx.residue("METHOD", c, "dict." + attr + "/" + n, PyType.OBJ);
    }

    private Code patternMethod(Node c, Code p, Node recv, String attr, List<Node> args, Map<String, Node> kw) {
        if (!kw.isEmpty()) {
            return ctx.residue("METHOD", c, "pattern." + attr + " keywords", PyType.OBJ);
        }
        String lit = recv.is("Name") && ctx.model.globals.containsKey(recv.name())
                ? ctx.model.globals.get(recv.name()).regex : null;
        if ((attr.equals("findall") || attr.equals("split")) && args.size() == 1) {
            if (attr.equals("findall") && (lit == null || Regex.groups(lit) > 1)) {
                return ctx.residue("RE_FINDALL_TUPLES", c, lit == null ? "pattern text unknown" : lit, PyType.OBJ);
            }
            Code s = em.expr(args.get(0));
            ctx.hit(Rule.RE_CALL);
            return Code.call(rt("PyRe") + "." + attr + "(" + p.js() + ", " + s.js() + ")", PyType.list(PyType.STR));
        }
        if (attr.equals("sub") && args.size() == 2) {
            List<Code> xs = em.all(args);
            ctx.hit(Rule.RE_CALL);
            return Code.call(rt("PyRe") + ".sub(" + p.js() + ", " + xs.get(0).js() + ", " + xs.get(1).js() + ")",
                    PyType.STR);
        }
        return ctx.residue("METHOD", c, "pattern." + attr, PyType.OBJ);
    }

    /** {@code re.search/match/fullmatch} in a condition: the match object is only tested for None. */
    Code matchTest(Node c) {
        Node f = c.node("func");
        if (!f.is("Attribute") || !c.nodes("keywords").isEmpty()) {
            return null;
        }
        String attr = f.str("attr");
        if (!List.of("search", "match", "fullmatch").contains(attr)) {
            return null;
        }
        List<Node> args = c.nodes("args");
        String mod = moduleOf(f.node("value"));
        if ("re".equals(mod) && args.size() == 2) {
            List<Code> xs = em.all(args);
            ctx.hit(Rule.RE_CALL);
            String pj = xs.get(0).type().is(PyType.Kind.STR) ? rt("PyRe") + ".compile(" + xs.get(0).js() + ")"
                    : xs.get(0).js();
            return Code.call(rt("PyRe") + "." + attr + "Test(" + pj + ", " + xs.get(1).js() + ")", PyType.BOOL);
        }
        if (mod == null && args.size() == 1) {
            Code p = em.expr(f.node("value"));
            if (p.type().is(PyType.Kind.PATTERN)) {
                Code s = em.expr(args.get(0));
                ctx.hit(Rule.RE_CALL);
                return Code.call(rt("PyRe") + "." + attr + "Test(" + p.js() + ", " + s.js() + ")", PyType.BOOL);
            }
        }
        return null;
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Call rules: builtins, user functions/classes/nested functions, attribute loads; methods in {@link Methods}. */
final class Calls {
    static final Set<String> BUILTIN_TYPES = Set.of("str", "int", "float", "bool", "list", "dict", "set", "tuple",
            "bytes", "frozenset");
    private final Emit em;
    private final Ctx ctx;
    final Methods methods;
    final Stdlib stdlib;

    Calls(Emit em) {
        this.em = em;
        this.ctx = em.ctx;
        this.methods = new Methods(em, this);
        this.stdlib = new Stdlib(em, this);
    }

    private String rt(String s) {
        return em.rt(s);
    }

    /** @return keyword arguments by name (null key = **kwargs) */
    static Map<String, Node> kwargs(Node call) {
        Map<String, Node> out = new LinkedHashMap<>();
        for (Node k : call.nodes("keywords")) {
            out.put(k.str("arg"), k.node("value"));
        }
        return out;
    }

    static boolean starred(List<Node> args) {
        return args.stream().anyMatch(a -> a.is("Starred"));
    }

    Code call(Node c) {
        Node f = c.node("func");
        List<Node> args = c.nodes("args");
        Map<String, Node> kw = kwargs(c);
        if (kw.containsKey(null)) {
            return ctx.residue("STAR_ARGS", c, "**kwargs", PyType.OBJ);
        }
        if (f.is("Name")) {
            String id = f.name();
            Code local = ctx.scoped(id);
            boolean isLocal = local != null || ctx.fn != null && (ctx.fn.scope.isLocal(id) || ctx.fn.captured.contains(id));
            if (isLocal) {
                Code target = em.name(f);
                if (target.type().is(PyType.Kind.FUNC)) {
                    return lambdaCall(c, target, args);
                }
                return ctx.residue("CALL_LOCAL_VALUE", c, id + " : " + target.type(), PyType.OBJ);
            }
            Model.Fn nested = ctx.fn == null ? null : ctx.fn.nestedFn(id);
            if (nested != null) {
                return userCall(c, nested, args, kw, "", null);
            }
            Model.Fn fn = ctx.model.function(id);
            if (fn != null) {
                String prefix = fn.module == ctx.model ? "" : fn.module.className + ".";
                return userCall(c, fn, args, kw, prefix, null);
            }
            Model.Cls cls = ctx.model.cls(id);
            if (cls != null) {
                return construct(c, cls, args, kw);
            }
            String std = ctx.model.stdFromImports.get(id);
            if (std != null) {
                int dot = std.lastIndexOf('.');
                return stdlib.moduleCall(c, std.substring(0, dot), std.substring(dot + 1), args, kw);
            }
            if (starred(args) && !id.equals("print")) {
                return ctx.residue("STAR_ARGS", c, id + "(*args)", PyType.OBJ);
            }
            return builtin(c, id, args, kw);
        }
        if (f.is("Attribute")) {
            Node recv = f.node("value");
            String attr = f.str("attr");
            String mod = moduleOf(recv);
            if (mod != null) {
                return stdlib.moduleCall(c, mod, attr, args, kw);
            }
            Model user = userModuleOf(recv);
            if (user != null) {
                Model.Fn fn = user.functions.get(attr);
                if (fn != null) {
                    return userCall(c, fn, args, kw, user.className + ".", null);
                }
                Model.Cls cls = user.classes.get(attr);
                if (cls != null) {
                    return construct(c, cls, args, kw);
                }
                return ctx.residue("MODULE_CALL", c, user.moduleName + "." + attr, PyType.OBJ);
            }
            if (recv.is("Name") && "dict".equals(recv.name()) && "fromkeys".equals(attr) && ctx.scoped("dict") == null
                    && (ctx.fn == null || !ctx.fn.scope.isLocal("dict")) && (args.size() == 1 || args.size() == 2)) {
                Code it = em.iterable(em.expr(args.get(0)), c);
                Code v = args.size() == 2 ? em.expr(args.get(1)) : Code.atom("null", PyType.NONE);
                ctx.hit(Rule.BUILTIN_COLLECTION);
                PyType vt = v.type().is(PyType.Kind.NONE) ? PyType.OBJ : v.type();
                String vj = v.type().is(PyType.Kind.NONE) ? "(Object) null" : v.js();
                return Code.call(rt("PyColl") + ".<" + (it.type().is(PyType.Kind.BOTTOM) ? "Object" : it.type().java(true))
                        + ", " + vt.java(true) + ">fromkeys(" + it.js() + ", " + vj + ")", PyType.dict(it.type(), vt));
            }
            if (recv.is("Attribute") && "sys".equals(moduleOf(recv.node("value")))) {
                return stdlib.sysStream(c, recv.str("attr"), attr, args, kw);
            }
            if ("hexdigest".equals(attr) && args.isEmpty() && recv.is("Call") && recv.node("func").is("Attribute")
                    && "hashlib".equals(moduleOf(recv.node("func").node("value")))
                    && "sha256".equals(recv.node("func").str("attr")) && recv.nodes("args").size() == 1
                    && recv.nodes("keywords").isEmpty()) {
                Code b = em.expr(recv.nodes("args").get(0));
                if (b.type().is(PyType.Kind.BYTES)) {
                    ctx.hit(Rule.HASHLIB_SHA256);
                    return Code.call(rt("PyLib") + ".sha256Hex(" + b.js() + ")", PyType.STR);
                }
            }
            if (starred(args) && !("union".equals(attr) || "update".equals(attr) || "intersection".equals(attr))) {
                return ctx.residue("STAR_ARGS", c, "." + attr + "(*args)", PyType.OBJ);
            }
            Code r = em.expr(recv);
            return methods.method(c, r, recv, attr, args, kw);
        }
        return ctx.residue("CALL_TARGET", c, f.type(), PyType.OBJ);
    }

    /** @return the imported stdlib module a Name refers to, or null */
    String moduleOf(Node n) {
        if (n == null || !n.is("Name")) {
            return null;
        }
        String id = n.name();
        if (ctx.scoped(id) != null || ctx.fn != null && (ctx.fn.scope.isLocal(id) || ctx.fn.captured.contains(id))) {
            return null;
        }
        return ctx.model.imports.get(id);
    }

    /** @return the user module a Name refers to ({@code import m as alias}), or null */
    Model userModuleOf(Node n) {
        if (n == null || !n.is("Name")) {
            return null;
        }
        String id = n.name();
        if (ctx.scoped(id) != null || ctx.fn != null && (ctx.fn.scope.isLocal(id) || ctx.fn.captured.contains(id))) {
            return null;
        }
        return ctx.model.moduleImports.get(id);
    }

    /** Attribute loads: module attributes, instance fields, match/exception attributes. */
    Code attribute(Node e) {
        String mod = moduleOf(e.node("value"));
        String attr = e.str("attr");
        if (mod != null) {
            return stdlib.moduleAttr(e, mod, attr);
        }
        Model user = userModuleOf(e.node("value"));
        if (user != null) {
            Model.Global g = user.globals.get(attr);
            if (g != null) {
                ctx.hit(Rule.NAME);
                return Code.atom(user.className + "." + Emit.javaName(attr), g.type);
            }
            return ctx.residue("ATTRIBUTE", e, user.moduleName + "." + attr, PyType.OBJ);
        }
        Node v = e.node("value");
        if ("st_size".equals(attr) && v.is("Call") && v.node("func").is("Attribute")
                && "stat".equals(v.node("func").str("attr")) && v.nodes("args").isEmpty()) {
            Code p = em.expr(v.node("func").node("value"));
            if (p.type().is(PyType.Kind.PATH)) {
                ctx.hit(Rule.FILE_IO);
                return Code.call(rt("PyIO") + ".size(" + p.js() + ")", PyType.INT);
            }
        }
        if (v.is("Call") && v.node("func").is("Name") && "type".equals(v.node("func").name()) && "__name__".equals(attr)
                && v.nodes("args").size() == 1) {
            Code x = em.expr(v.nodes("args").get(0));
            ctx.hit(Rule.EXCEPT_TYPED);
            if (x.type().is(PyType.Kind.EXC)) {
                return Code.call(x.at(Code.ATOM) + ".type()", PyType.STR);
            }
            return Code.call(rt("Py") + ".typeName(" + x.js() + ")", PyType.STR);
        }
        Code r = em.expr(v);
        PyType t = r.type().unopt();
        if (t.is(PyType.Kind.CLASS)) {
            Model.Cls cls = (Model.Cls) t.ref();
            if (cls.properties.contains(attr)) {
                Model.Fn m = cls.methods.get(attr);
                return userCall(e, m, List.of(), Map.of(), "", r);
            }
            PyType ft = cls.fieldType(attr);
            if (ft != null) {
                ctx.hit(Rule.CLASS_FIELD);
                return new Code(r.at(Code.ATOM) + "." + Emit.javaName(attr), ft, false, Code.ATOM, false);
            }
            if (ctx.dry) {
                return Code.atom(r.at(Code.ATOM) + "." + Emit.javaName(attr), PyType.BOTTOM);
            }
        }
        if (t.is(PyType.Kind.NAMESPACE)) {
            Model.ParserSpec spec = (Model.ParserSpec) t.ref();
            PyType dt = spec.dests.get(attr);
            ctx.hit(Rule.ARGPARSE);
            Code raw = Code.call(r.at(Code.ATOM) + ".get(" + Emit.lit(attr) + ")", PyType.OBJ);
            if (dt == null) {
                return ctx.dry ? raw.withType(PyType.BOTTOM) : raw;
            }
            return em.to(raw, dt);
        }
        if (t.is(PyType.Kind.PATH) && List.of("name", "stem", "suffix").contains(attr)) {
            ctx.hit(Rule.FILE_IO);
            return Code.call(rt("PyIO") + "." + attr + "(" + r.js() + ")", PyType.STR);
        }
        if (t.is(PyType.Kind.PATTERN) && "pattern".equals(attr)) {
            ctx.hit(Rule.RE_COMPILE);
            return Code.call(r.at(Code.ATOM) + ".source()", PyType.STR);
        }
        if (t.is(PyType.Kind.EXC) && "args".equals(attr)) {
            return Code.call(rt("PyColl") + ".tuple(" + r.at(Code.ATOM) + ".str())", PyType.list(PyType.STR));
        }
        return ctx.residue("ATTRIBUTE", e, t + "." + attr, PyType.OBJ);
    }

    // ---- user functions, nested functions, classes and lambdas -------------------------------------

    /**
     * @return a call of user function {@code fn}; {@code recv} is the receiver code of a method call (null for
     *     functions), {@code prefix} the owning class qualifier
     */
    Code userCall(Node c, Model.Fn fn, List<Node> args, Map<String, Node> kw, String prefix, Code recv) {
        List<String> js = new ArrayList<>();
        for (String cap : fn.captured) {
            if (fn.isCell(cap)) {
                js.add(Emit.javaName(cap));
                continue;
            }
            Code cv = em.nameCode(cap, c);
            js.add(em.to(cv, fn.capturedType(cap)).js());
        }
        List<String> bound = bindArgs(c, fn.name, fn.params, args, kw);
        if (bound == null) {
            return ctx.residue("CALL_ARITY", c, fn.name, PyType.OBJ);
        }
        js.addAll(bound);
        ctx.hit(fn.outer != null ? Rule.CLOSURE_LIFT : recv != null ? Rule.CLASS_METHOD : Rule.USER_CALL);
        PyType r = ctx.dry && fn.ret.is(PyType.Kind.BOTTOM) && !fn.returnsNoneAnnotated ? PyType.BOTTOM : fn.returnType();
        String target = recv != null ? recv.at(Code.ATOM) + "." + fn.javaName
                : prefix + (fn.outer != null ? liftedName(fn) : fn.javaName);
        return new Code(target + "(" + String.join(", ", js) + ")", r, r.is(PyType.Kind.OPT), Code.ATOM, true);
    }

    /** @return the Java method name of a lifted nested function: {@code outer$inner} */
    static String liftedName(Model.Fn fn) {
        StringBuilder b = new StringBuilder(fn.name);
        for (Model.Fn o = fn.outer; o != null; o = o.outer) {
            b.insert(0, (o.owner != null ? o.owner.name + "$" : "") + o.name + "$");
        }
        return Emit.javaName(b.toString());
    }

    /**
     * Binds call arguments to {@code params} (positional, keywords, defaults, {@code *args} collection): the
     * Java argument texts, coerced to the parameter types; null when the call does not fit. Omitted trailing
     * defaults are dropped (the overload supplies them).
     */
    List<String> bindArgs(Node c, String name, List<Model.Param> params, List<Node> args, Map<String, Node> kw) {
        int fixed = (int) params.stream().filter(p -> !p.vararg).count();
        int fixedPositional = (int) params.stream().filter(p -> !p.vararg && !p.kwOnly).count();
        Model.Param va = params.stream().filter(p -> p.vararg).findFirst().orElse(null);
        List<Node> positional = new ArrayList<>();
        List<Node> extra = new ArrayList<>();
        for (Node a : args) {
            if (positional.size() < fixedPositional && !a.is("Starred")) {
                positional.add(a);
            } else {
                extra.add(a);
            }
        }
        if (!extra.isEmpty() && va == null) {
            return null;
        }
        if (positional.size() < fixedPositional && extra.stream().anyMatch(a -> a.is("Starred"))) {
            return null;
        }
        List<Node> bound = new ArrayList<>();
        for (int i = 0; i < fixed; i++) {
            Model.Param p = params.get(i);
            bound.add(i < positional.size() ? positional.get(i) : kw.get(p.name));
        }
        for (String k : kw.keySet()) {
            Model.Param p = params.stream().filter(x -> x.name.equals(k) && !x.vararg).findFirst().orElse(null);
            if (p == null || params.indexOf(p) < positional.size()) {
                return null;
            }
        }
        int last = bound.size();
        while (last > 0 && bound.get(last - 1) == null && va == null) {
            last--;
        }
        List<String> js = new ArrayList<>();
        for (int i = 0; i < last; i++) {
            Model.Param p = params.get(i);
            Node a = bound.get(i);
            if (a == null && p.dflt == null) {
                return null;
            }
            Code v = em.expr(a == null ? p.dflt : a);
            if (p.acceptCall(v.type())) {
                ctx.changed = true;
            }
            js.add(em.to(v, p.type()).js());
        }
        for (int i = last; i < fixed; i++) {
            if (params.get(i).dflt == null) {
                return null;
            }
        }
        if (va != null) {
            js.add(varargList(va, extra));
        }
        return js;
    }

    private String varargList(Model.Param va, List<Node> extra) {
        List<String> segs = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        PyType el = va.concrete;
        List<Code> codes = new ArrayList<>();
        for (Node a : extra) {
            Code v = a.is("Starred") ? em.iterable(em.expr(a.node("value")), a) : em.expr(a);
            codes.add(v);
            if (va.acceptCall(v.type())) {
                ctx.changed = true;
            }
        }
        el = va.concrete;
        String elJava = el.is(PyType.Kind.BOTTOM) ? "Object" : el.java(true);
        for (int i = 0; i < extra.size(); i++) {
            Node a = extra.get(i);
            Code v = codes.get(i);
            if (a.is("Starred")) {
                if (!pending.isEmpty()) {
                    segs.add(rt("PyColl") + ".<" + elJava + ">list(" + String.join(", ", pending) + ")");
                    pending.clear();
                }
                segs.add(rt("PyColl") + ".<" + elJava + ">listOf(" + v.js() + ")");
            } else {
                pending.add(em.to(v, el).js());
            }
        }
        if (!pending.isEmpty() || segs.isEmpty()) {
            segs.add(rt("PyColl") + ".<" + elJava + ">list(" + String.join(", ", pending) + ")");
        }
        ctx.hit(Rule.VARARGS);
        String acc = segs.get(0);
        for (int i = 1; i < segs.size(); i++) {
            acc = rt("PyColl") + ".<" + elJava + ">concat(" + acc + ", " + segs.get(i) + ")";
        }
        return acc;
    }

    private Code construct(Node c, Model.Cls cls, List<Node> args, Map<String, Node> kw) {
        String qual = cls.module == ctx.model ? cls.javaName : cls.module.className + "." + cls.javaName;
        if (cls.kind == Model.ClsKind.EXCEPTION) {
            String msg = args.isEmpty() ? "\"\"" : em.strOf(em.expr(args.get(0)));
            ctx.hit(Rule.EXCEPT_TYPED);
            return Code.call(rt("PyError") + ".of(" + Emit.lit(cls.name) + ", " + msg + exceptionBases(cls) + ")",
                    PyType.EXC);
        }
        List<Model.Param> params = cls.kind == Model.ClsKind.DATACLASS ? cls.dataFields
                : cls.init == null ? List.of() : cls.init.params;
        List<String> bound = bindArgs(c, cls.name, params, args, kw);
        if (bound == null) {
            return ctx.residue("CALL_ARITY", c, cls.name + "()", PyType.OBJ);
        }
        ctx.hit(cls.kind == Model.ClsKind.DATACLASS ? Rule.DATACLASS : Rule.CLASS_INIT);
        return Code.call("new " + qual + "(" + String.join(", ", bound) + ")", PyType.cls(cls));
    }

    /** @return {@code , "Base1", ...} for a user exception class's base chain */
    static String exceptionBases(Model.Cls cls) {
        StringBuilder b = new StringBuilder();
        Model.Cls cur = cls;
        while (cur != null && !cur.bases.isEmpty()) {
            String base = cur.bases.get(0);
            b.append(", ").append(Emit.lit(base));
            cur = cur.module.cls(base);
        }
        return b.toString();
    }

    private Code lambdaCall(Node c, Code target, List<Node> args) {
        Model.Lambda holder = ((Model.Lambda) target.type().ref()).find();
        if (args.size() != holder.params.size() || starred(args)) {
            return ctx.residue("CALL_ARITY", c, "lambda", PyType.OBJ);
        }
        List<String> js = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            Code v = em.expr(args.get(i));
            if (holder.params.get(i).acceptCall(v.type())) {
                ctx.changed = true;
            }
            js.add(em.to(v, holder.params.get(i).type()).js());
        }
        ctx.hit(Rule.LAMBDA);
        PyType r = holder.ret.is(PyType.Kind.BOTTOM) ? (ctx.dry ? PyType.BOTTOM : PyType.OBJ) : holder.ret;
        return new Code(target.at(Code.ATOM) + "." + holder.applyName() + "(" + String.join(", ", js) + ")", r,
                r.primitive() || r.is(PyType.Kind.OPT), Code.ATOM, true);
    }

    // ---- isinstance --------------------------------------------------------------------------------

    private static List<String> typeNames(Node t) {
        List<String> out = new ArrayList<>();
        if (t.is("Name")) {
            out.add(t.name());
        } else if (t.is("Tuple")) {
            for (Node x : t.nodes("elts")) {
                if (!x.is("Name")) {
                    return null;
                }
                out.add(x.name());
            }
        } else {
            return null;
        }
        return out;
    }

    /** @return the statically known result of an {@code isinstance(x, T)} test, or null */
    Boolean staticIsinstance(Node test) {
        if (!test.is("Call") || !test.node("func").is("Name") || !"isinstance".equals(test.node("func").name())
                || test.nodes("args").size() != 2) {
            return null;
        }
        List<String> names = typeNames(test.nodes("args").get(1));
        if (names == null) {
            return null;
        }
        boolean dry = ctx.dry;
        PyType t;
        Node x = test.nodes("args").get(0);
        if (!Emit.pure(x)) {
            return null;
        }
        t = em.expr(x).type();
        if (dry && t.is(PyType.Kind.BOTTOM)) {
            return null;
        }
        boolean any = false;
        for (String n : names) {
            Boolean r = staticIs(t, n);
            if (r == null) {
                return null;
            }
            any |= r;
        }
        return any;
    }

    private Boolean staticIs(PyType t, String n) {
        return switch (t.kind()) {
            case STR -> n.equals("str");
            case INT -> n.equals("int");
            case BOOL -> n.equals("bool") || n.equals("int");
            case FLOAT -> n.equals("float");
            case BYTES -> n.equals("bytes");
            case DICT -> n.equals("dict") ? Boolean.TRUE : BUILTIN_TYPES.contains(n) ? Boolean.FALSE : null;
            case SET -> n.equals("set") ? Boolean.TRUE : BUILTIN_TYPES.contains(n) ? Boolean.FALSE : null;
            case TUPLE -> n.equals("tuple") ? Boolean.TRUE : BUILTIN_TYPES.contains(n) ? Boolean.FALSE : null;
            case NONE -> BUILTIN_TYPES.contains(n) ? Boolean.FALSE : null;
            case LIST -> n.equals("list") || n.equals("tuple") ? null : BUILTIN_TYPES.contains(n) ? Boolean.FALSE : null;
            case CLASS -> ((Model.Cls) t.ref()).name.equals(n) ? Boolean.TRUE : BUILTIN_TYPES.contains(n)
                    ? Boolean.FALSE : null;
            default -> null;
        };
    }

    /** @return name -> narrowed code for an {@code isinstance(name, T)} test of a dynamic name, or null */
    Map<String, Code> narrowing(Node test) {
        if (!test.is("Call") || !test.node("func").is("Name") || !"isinstance".equals(test.node("func").name())
                || test.nodes("args").size() != 2 || !test.nodes("args").get(0).is("Name")
                || !test.nodes("args").get(1).is("Name")) {
            return null;
        }
        String var = test.nodes("args").get(0).name();
        Code cur = em.name(test.nodes("args").get(0));
        if (!cur.type().is(PyType.Kind.OBJ) && !cur.type().is(PyType.Kind.BOTTOM)) {
            return null;
        }
        PyType t = switch (test.nodes("args").get(1).name()) {
            case "str" -> PyType.STR;
            case "bytes" -> PyType.BYTES;
            case "dict" -> PyType.dict(PyType.OBJ, PyType.OBJ);
            case "list" -> PyType.list(PyType.OBJ);
            case "float" -> PyType.FLOAT;
            default -> null;
        };
        if (t == null) {
            return null;
        }
        Map<String, Code> m = new HashMap<>();
        m.put(var, new Code("((" + t.java(true) + ") " + cur.at(Code.UNARY) + ")", t, t.primitive(), Code.ATOM, false));
        return m;
    }

    // ---- builtins ----------------------------------------------------------------------------------

    private Code builtin(Node c, String id, List<Node> args, Map<String, Node> kw) {
        Code b = Builtins.call(em, this, c, id, args, kw);
        return b != null ? b : ctx.residue("BUILTIN", c, id + "/" + args.size()
                + (kw.isEmpty() ? "" : " kw=" + kw.keySet()), PyType.OBJ);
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
            return Code.call(rt("PyRe") + "." + attr + "Test(" + pj + ", " + em.to(xs.get(1), PyType.STR).js() + ")",
                    PyType.BOOL);
        }
        if (mod == null && userModuleOf(f.node("value")) == null && args.size() == 1) {
            Code p = em.expr(f.node("value"));
            if (p.type().is(PyType.Kind.PATTERN)) {
                Code s = em.expr(args.get(0));
                ctx.hit(Rule.RE_CALL);
                return Code.call(rt("PyRe") + "." + attr + "Test(" + p.js() + ", " + em.to(s, PyType.STR).js() + ")",
                        PyType.BOOL);
            }
        }
        return null;
    }
}

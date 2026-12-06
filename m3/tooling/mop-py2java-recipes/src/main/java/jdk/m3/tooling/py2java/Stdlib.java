// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Standard-library module rules: re, json, math, sys, unicodedata, hashlib, struct, random, copy, collections. */
final class Stdlib {
    private final Emit em;
    private final Calls calls;
    private final Ctx ctx;

    Stdlib(Emit em, Calls calls) {
        this.em = em;
        this.calls = calls;
        this.ctx = em.ctx;
    }

    private String rt(String s) {
        return em.rt(s);
    }

    /** Module attribute loads: {@code sys.argv}, {@code re.UNICODE}, {@code math.pi}, {@code string.digits}. */
    Code moduleAttr(Node e, String mod, String attr) {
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
        if ("math".equals(mod) && List.of("pi", "e", "inf", "nan", "tau").contains(attr)) {
            ctx.hit(Rule.MATH_FN);
            return Code.atom(switch (attr) {
                case "pi" -> "Math.PI";
                case "e" -> "Math.E";
                case "tau" -> "(2.0 * Math.PI)";
                case "nan" -> "Double.NaN";
                default -> "Double.POSITIVE_INFINITY";
            }, PyType.FLOAT);
        }
        if ("string".equals(mod)) {
            String v = switch (attr) {
                case "ascii_lowercase" -> "abcdefghijklmnopqrstuvwxyz";
                case "ascii_uppercase" -> "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
                case "ascii_letters" -> "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
                case "digits" -> "0123456789";
                case "hexdigits" -> "0123456789abcdefABCDEF";
                case "punctuation" -> "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";
                case "whitespace" -> " \t\n\r\u000b\f";
                default -> null;
            };
            if (v != null) {
                ctx.hit(Rule.CONST_STR);
                return Code.atom(Emit.lit(v), PyType.STR);
            }
        }
        return ctx.residue("ATTRIBUTE", e, mod + "." + attr, PyType.OBJ);
    }

    Code moduleCall(Node c, String mod, String attr, List<Node> args, Map<String, Node> kw) {
        int n = args.size();
        switch (mod + "." + attr) {
            case "re.compile" -> {
                if ((n == 1 || n == 2) && kw.isEmpty()) {
                    Code p = em.expr(args.get(0));
                    ctx.hit(Rule.RE_COMPILE);
                    String flags = n == 2 ? ", " + em.to(em.expr(args.get(1)), PyType.INT).unboxed() : "";
                    return Code.call(rt("PyRe") + ".compile(" + em.to(p, PyType.STR).js() + flags + ")", PyType.PATTERN);
                }
            }
            case "re.findall", "re.split", "re.search", "re.match", "re.fullmatch", "re.finditer", "re.sub" -> {
                List<String> extraNames = attr.equals("split") ? List.of("maxsplit", "flags")
                        : attr.equals("sub") ? List.of("count", "flags") : List.of("flags");
                int base = attr.equals("sub") ? 3 : 2;
                Map<String, Node> named = new java.util.LinkedHashMap<>(kw);
                for (int i = base; i < n && i - base < extraNames.size(); i++) {
                    named.put(extraNames.get(i - base), args.get(i));
                }
                if (n >= base && n <= base + extraNames.size() && extraNames.containsAll(named.keySet())) {
                    Node flagsNode = named.remove("flags");
                    Code p = em.expr(args.get(0));
                    String flags = flagsNode == null ? "" : ", " + em.to(em.expr(flagsNode), PyType.INT).unboxed();
                    Code pat = p.type().is(PyType.Kind.PATTERN) ? p
                            : Code.call(rt("PyRe") + ".compile(" + em.to(p, PyType.STR).js() + flags + ")", PyType.PATTERN);
                    if (attr.equals("findall") && args.get(0).strConst() != null) {
                        int g = Regex.groups(args.get(0).strConst());
                        if (g > 1) {
                            List<PyType> ts = new ArrayList<>();
                            for (int i = 0; i < g; i++) {
                                ts.add(PyType.STR);
                            }
                            PyType tt = PyType.tuple(ts);
                            Code s = em.to(em.expr(args.get(1)), PyType.STR);
                            ctx.hit(Rule.RE_CALL);
                            return Code.call(rt("Py") + ".<" + PyType.list(tt).java(true) + ">cast(" + rt("PyRe")
                                    + ".findallTuples(" + pat.js() + ", " + s.js() + "))", PyType.list(tt));
                        }
                    }
                    return calls.methods.patternMethod(c, pat, attr, args.subList(1, base), named);
                }
            }
            case "re.escape" -> {
                if (n == 1) {
                    ctx.hit(Rule.RE_CALL);
                    return Code.call(rt("PyRe") + ".escape(" + em.to(em.expr(args.get(0)), PyType.STR).js() + ")",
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
                    return Code.call(rt("PyJson") + ".loads(" + em.to(s, PyType.STR).js() + ")", PyType.OBJ);
                }
            }
            case "unicodedata.normalize" -> {
                if (n == 2 && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    ctx.hit(Rule.UNICODEDATA_NORMALIZE);
                    return Code.call(rt("PyLib") + ".normalize(" + em.to(xs.get(0), PyType.STR).js() + ", "
                            + em.to(xs.get(1), PyType.STR).js() + ")", PyType.STR);
                }
            }
            case "unicodedata.category" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.UNICODEDATA_NORMALIZE);
                    return Code.call(rt("PyLib") + ".category(" + em.to(em.expr(args.get(0)), PyType.STR).js() + ")",
                            PyType.STR);
                }
            }
            case "bisect.bisect_left", "bisect.bisect_right", "bisect.bisect", "bisect.insort", "bisect.insort_right" -> {
                if (n == 2 && kw.isEmpty()) {
                    Code a = em.expr(args.get(0));
                    Code x = em.expr(args.get(1));
                    ctx.hit(Rule.BISECT);
                    String la = a.type().is(PyType.Kind.LIST) ? a.js() : rt("Py") + ".listRecv(" + a.js() + ", \"bisect\")";
                    String xj = x.type().primitive() && !x.boxed() ? "(Object) " + x.at(Code.UNARY) : x.js();
                    if (attr.startsWith("insort")) {
                        calls.methods.refine(args.get(0), PyType.list(x.type()));
                        return Code.call(rt("PyLib") + ".insort(" + la + ", " + em.to(x, a.type().is(PyType.Kind.LIST)
                                ? a.type().arg(0) : PyType.OBJ).js() + ")", PyType.NONE);
                    }
                    String fn = attr.equals("bisect_left") ? "bisectLeft" : "bisectRight";
                    return Code.call(rt("PyLib") + "." + fn + "(" + la + ", " + xj + ")", PyType.INT);
                }
            }
            case "hashlib.sha256", "hashlib.sha1", "hashlib.md5", "hashlib.sha512" -> {
                if (n <= 1 && kw.isEmpty()) {
                    String alg = switch (attr) {
                        case "sha1" -> "SHA-1";
                        case "md5" -> "MD5";
                        case "sha512" -> "SHA-512";
                        default -> "SHA-256";
                    };
                    ctx.hit(Rule.HASHLIB_SHA256);
                    String init = n == 1 ? ", " + em.to(em.expr(args.get(0)), PyType.BYTES).js() : "";
                    return Code.call(rt("PyLib") + ".hasher(" + Emit.lit(alg) + init + ")", PyType.HASHER);
                }
            }
            case "struct.pack" -> {
                if (n == 2 && kw.isEmpty() && args.get(0).strConst() != null) {
                    ctx.hit(Rule.STRUCT_PACK);
                    return Code.call(rt("PyBytes") + ".pack(" + Emit.lit(args.get(0).strConst()) + ", "
                            + em.to(em.expr(args.get(1)), PyType.INT).unboxed() + ")", PyType.BYTES);
                }
            }
            case "argparse.ArgumentParser" -> {
                Model.ParserSpec spec = ctx.model.parsers.computeIfAbsent(c.obj(), k -> new Model.ParserSpec());
                ctx.hit(Rule.ARGPARSE);
                return Code.call("new " + rt("PyArgparse") + "()", new PyType(PyType.Kind.ARGPARSER, List.of(), spec));
            }
            case "pathlib.Path" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.FILE_IO);
                    Code p = em.expr(args.get(0));
                    return Code.call(rt("PyIO") + ".path(" + em.to(p, PyType.STR).js() + ")", PyType.PATH);
                }
            }
            case "math.sin", "math.cos" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = Emit.narrow(em.expr(args.get(0)));
                    ctx.hit(Rule.MATH_FN);
                    String xj = x.type().is(PyType.Kind.INT) ? "(double) " + x.at(Code.UNARY) : em.to(x, PyType.FLOAT).unboxed();
                    return Code.call(rt("PyMath") + "." + attr + "(" + xj + ")", PyType.FLOAT);
                }
            }
            case "fractions.Fraction" -> {
                if ((n == 1 || n == 2) && kw.isEmpty()) {
                    List<Code> xs = em.all(args);
                    if (xs.stream().allMatch(x -> x.type().is(PyType.Kind.INT))) {
                        ctx.hit(Rule.FRACTION);
                        return Code.call(rt("PyFraction") + ".of(" + Emit.args(xs) + ")", PyType.FRACTION);
                    }
                }
            }
            case "random.Random" -> {
                if (n == 1 && kw.isEmpty()) {
                    ctx.hit(Rule.RANDOM);
                    return Code.call("new " + rt("PyRandom") + "(" + em.to(em.expr(args.get(0)), PyType.INT).unboxed()
                            + ")", PyType.RANDOM);
                }
            }
            case "copy.deepcopy", "copy.copy" -> {
                if (n == 1 && kw.isEmpty()) {
                    Code x = em.expr(args.get(0));
                    ctx.hit(Rule.COPY);
                    return Code.call(rt("PyCopy") + "." + attr.replace("deepcopy", "deep").replace("copy", "shallow")
                            + "(" + x.js() + ")", x.type());
                }
            }
            case "collections.Counter" -> {
                if (n <= 1 && kw.isEmpty()) {
                    ctx.hit(Rule.COUNTER);
                    if (n == 0) {
                        return Code.call(rt("PyColl") + ".counter()", PyType.dict(PyType.BOTTOM, PyType.INT));
                    }
                    Code it = em.iterable(em.expr(args.get(0)), c);
                    return Code.call(rt("PyColl") + ".counter(" + it.js() + ")", PyType.dict(it.type(), PyType.INT));
                }
            }
            case "collections.defaultdict" -> {
                if (n == 1 && kw.isEmpty() && args.get(0).is("Name")) {
                    String f = args.get(0).name();
                    PyType vt = switch (f) {
                        case "int" -> PyType.INT;
                        case "float" -> PyType.FLOAT;
                        case "list" -> PyType.list(PyType.BOTTOM);
                        case "set" -> PyType.set(PyType.BOTTOM);
                        case "dict" -> PyType.dict(PyType.BOTTOM, PyType.BOTTOM);
                        case "str" -> PyType.STR;
                        default -> null;
                    };
                    if (vt != null) {
                        ctx.hit(Rule.COUNTER);
                        String sup = switch (f) {
                            case "int" -> "() -> 0L";
                            case "float" -> "() -> 0.0";
                            case "list" -> "java.util.ArrayList::new";
                            case "set" -> "java.util.LinkedHashSet::new";
                            case "dict" -> rt("PyColl") + "::dict";
                            default -> "() -> \"\"";
                        };
                        return Code.call(rt("PyColl") + ".defaultdict(" + sup + ")", PyType.dict(PyType.BOTTOM, vt));
                    }
                }
            }
            case "collections.OrderedDict" -> {
                if (n == 0 && kw.isEmpty()) {
                    ctx.hit(Rule.BUILTIN_COLLECTION);
                    return Code.call(rt("PyColl") + ".dict()", PyType.dict(PyType.BOTTOM, PyType.BOTTOM));
                }
            }
            case "math.log", "math.exp", "math.sqrt", "math.log2", "math.log10", "math.floor", "math.ceil",
                    "math.isclose", "math.fabs", "math.isnan", "math.isinf", "math.isfinite" -> {
                if ((n == 1 || n == 2 && (attr.equals("log") || attr.equals("isclose"))) && kw.isEmpty()) {
                    List<Code> xs = new ArrayList<>();
                    em.all(args).forEach(x -> xs.add(Emit.narrow(x)));
                    List<String> js = new ArrayList<>();
                    for (Code x : xs) {
                        js.add(x.type().is(PyType.Kind.INT) ? "(double) " + x.at(Code.UNARY)
                                : x.type().is(PyType.Kind.FLOAT) ? x.unboxed() : rt("Py") + ".asFloat(" + x.js() + ")");
                    }
                    ctx.hit(Rule.MATH_FN);
                    PyType t = switch (attr) {
                        case "floor", "ceil" -> PyType.INT;
                        case "isclose", "isnan", "isinf", "isfinite" -> PyType.BOOL;
                        default -> PyType.FLOAT;
                    };
                    if (attr.equals("fabs")) {
                        return Code.call("Math.abs(" + js.get(0) + ")", t);
                    }
                    if (attr.startsWith("is") && !attr.equals("isclose")) {
                        String jf = attr.equals("isnan") ? "isNaN" : attr.equals("isinf") ? "isInfinite" : "isFinite";
                        return Code.call("Double." + jf + "(" + js.get(0) + ")", t);
                    }
                    if ((attr.equals("floor") || attr.equals("ceil")) && xs.get(0).type().is(PyType.Kind.INT)) {
                        return xs.get(0);
                    }
                    return Code.call(rt("PyMath") + "." + attr + "(" + String.join(", ", js) + ")", t);
                }
            }
            case "sys.exit" -> {
                if (n <= 1 && kw.isEmpty()) {
                    Code x = n == 0 ? Code.atom("0L", PyType.INT) : em.expr(args.get(0));
                    if (x.type().is(PyType.Kind.INT)) {
                        ctx.hit(Rule.SYS_ARGV_EXIT);
                        return Code.call(rt("PySys") + ".exit(" + x.js() + ")", PyType.NONE);
                    }
                    ctx.hit(Rule.SYS_ARGV_EXIT);
                    return Code.call(rt("PySys") + ".exitWith(" + em.strOf(x) + ")", PyType.NONE);
                }
            }
            default -> { }
        }
        return ctx.residue("MODULE_CALL", c, mod + "." + attr + "/" + n + (kw.isEmpty() ? "" : " kw=" + kw.keySet()),
                PyType.OBJ);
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
        String vj = v.type().primitive() && !v.boxed() ? "(Object) " + v.at(Code.UNARY) : v.js();
        return Code.call("new " + rt("PyJson") + "(" + sortKeys + ", " + ensureAscii + ", " + indent + ", "
                + Emit.lit(itemSep) + ", " + Emit.lit(keySep) + ", " + allowNan + ").dumps(" + vj + ")", PyType.STR);
    }

    private boolean flag(Boolean b, Node c) {
        if (b == null) {
            ctx.residue("JSON_KWARG", c, "non-constant flag", PyType.BOOL);
            return false;
        }
        return b;
    }

    Code sysStream(Node c, String stream, String attr, List<Node> args, Map<String, Node> kw) {
        if ("stdin".equals(stream) && "read".equals(attr) && args.isEmpty()) {
            ctx.hit(Rule.SYS_STDIN_READ);
            return Code.call(rt("PySys") + ".stdinRead()", PyType.STR);
        }
        if ("stdout".equals(stream) && "reconfigure".equals(attr) && kw.size() == 1 && kw.containsKey("encoding")
                && kw.get("encoding").strConst() != null) {
            ctx.hit(Rule.SYS_STDOUT_RECONFIGURE);
            return Code.call(rt("PySys") + ".stdoutReconfigure(" + Emit.lit(kw.get("encoding").strConst()) + ")",
                    PyType.NONE);
        }
        if (("stdout".equals(stream) || "stderr".equals(stream)) && "write".equals(attr) && args.size() == 1) {
            ctx.hit(Rule.PRINT);
            return Code.call(rt("PySys") + "." + ("stdout".equals(stream) ? "write" : "writeErr") + "("
                    + em.to(em.expr(args.get(0)), PyType.STR).js() + ")", PyType.INT);
        }
        if (("stdout".equals(stream) || "stderr".equals(stream)) && "flush".equals(attr) && args.isEmpty()) {
            ctx.hit(Rule.PRINT);
            return Code.call("System." + ("stdout".equals(stream) ? "out" : "err") + ".flush()", PyType.NONE);
        }
        return ctx.residue("SYS_STREAM", c, "sys." + stream + "." + attr, PyType.OBJ);
    }
}

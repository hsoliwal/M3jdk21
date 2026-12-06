// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Expression rules: Python ast expression -> typed Java expression ({@link Code}). */
final class Emit {
    static final Set<String> KEYWORDS = Set.of("abstract", "assert", "boolean", "break", "byte", "case", "catch",
            "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
            "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long",
            "native", "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile",
            "while", "true", "false", "null", "var", "yield", "record", "sealed", "permits", "_", "args");
    static final String RT = "jdk.m3.tooling.py2java.rt.";

    final Ctx ctx;
    final Calls calls;
    private boolean tupleRecord;

    Emit(Ctx ctx) {
        this.ctx = ctx;
        this.calls = new Calls(this);
    }

    /** @return {@code c} with OPT(T) narrowed to T for a primitive T (Python raises on None; Java unboxing NPE) */
    static Code narrow(Code c) {
        PyType t = c.type();
        if (t.is(PyType.Kind.OPT) && t.arg(0).primitive()) {
            return new Code(c.js(), t.arg(0), true, c.prec(), c.call());
        }
        return c;
    }

    /** @return {@code e} with a 2..8-element tuple display typed as a fixed tuple record (return/unpack) */
    Code exprTupleRecord(Node e) {
        tupleRecord = e.is("Tuple");
        try {
            return expr(e);
        } finally {
            tupleRecord = false;
        }
    }

    static String javaName(String py) {
        return KEYWORDS.contains(py) ? py + "_" : py;
    }

    /** @return Java string-literal body for {@code s}: ASCII only, no unicode escapes for line breaks or quotes */
    static String escapeJava(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                case '\b' -> b.append("\\b");
                case '\f' -> b.append("\\f");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format("\\%03o", (int) c));
                    } else if (c >= 0x7f) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.toString();
    }

    static String lit(String s) {
        return "\"" + escapeJava(s) + "\"";
    }

    String rt(String simple) {
        ctx.use(RT + simple);
        return simple;
    }

    // ---- coercion ----------------------------------------------------------------------------------

    /** @return {@code c} converted to flow into a slot of static type {@code want} (Java generics are invariant) */
    Code to(Code c, PyType want) {
        PyType have = c.type();
        if (want.is(PyType.Kind.BOTTOM) || want.is(PyType.Kind.NONE) || have.equals(want)) {
            return c;
        }
        if (want.is(PyType.Kind.OBJ)) {
            return c;
        }
        if (have.is(PyType.Kind.NONE)) {
            return want.primitive() ? c : Code.atom("(" + want.java(true) + ") null", want);
        }
        if (have.kind() == want.unopt().kind() && hasBottom(have) && c.js().matches("PyColl\\.(list|dict|set|tuple)\\(\\)")) {
            return c.withType(want);
        }
        if (have.is(PyType.Kind.OBJ) || have.is(PyType.Kind.BOTTOM)) {
            ctx.hit(Rule.DYN_CAST);
            PyType w = want.unopt();
            return switch (w.kind()) {
                case STR -> want.is(PyType.Kind.OPT) ? Code.call(rt("Py") + ".asOptStr(" + c.js() + ")", want)
                        : Code.call(rt("Py") + ".asStr(" + c.js() + ")", PyType.STR);
                case INT -> want.is(PyType.Kind.OPT) ? Code.call(rt("Py") + ".<Long>cast(" + c.js() + ")", want)
                        : Code.call(rt("Py") + ".asInt(" + c.js() + ")", PyType.INT);
                case FLOAT -> want.is(PyType.Kind.OPT) ? Code.call(rt("Py") + ".<Double>cast(" + c.js() + ")", want)
                        : Code.call(rt("Py") + ".asFloat(" + c.js() + ")", PyType.FLOAT);
                case BOOL -> want.is(PyType.Kind.OPT) ? Code.call(rt("Py") + ".<Boolean>cast(" + c.js() + ")", want)
                        : Code.call(rt("Py") + ".asBool(" + c.js() + ")", PyType.BOOL);
                case FUNC -> c;
                default -> Code.call(rt("Py") + ".<" + want.java(true) + ">cast(" + c.js() + ")", want);
            };
        }
        if (want.is(PyType.Kind.OPT) && have.equals(want.arg(0))) {
            return c;
        }
        if (have.is(PyType.Kind.OPT) && have.arg(0).equals(want)) {
            return want.primitive() ? narrow(c) : c;
        }
        if (have.is(PyType.Kind.INT) && want.unopt().is(PyType.Kind.FLOAT)) {
            return Code.op("(double) " + c.at(Code.UNARY), PyType.FLOAT, Code.UNARY);
        }
        if (have.is(PyType.Kind.FUNC) || c.prec() == Code.LAMBDA) {
            return c;
        }
        if (have.is(PyType.Kind.TUPLE) && (want.is(PyType.Kind.LIST) || want.is(PyType.Kind.GEN))) {
            return Code.call(rt("Py") + ".<" + want.java(true) + ">cast(" + rt("PyColl") + ".tupleOf(" + c.at(Code.ATOM)
                    + ".items()))", want);
        }
        if (have.java(true).equals(want.java(true))) {
            return c;
        }
        if (have.primitive() || want.primitive()) {
            return c;
        }
        return Code.call(rt("Py") + ".<" + want.java(true) + ">cast(" + c.js() + ")", want);
    }

    private static boolean hasBottom(PyType t) {
        return t.is(PyType.Kind.BOTTOM) || t.args().stream().anyMatch(Emit::hasBottom);
    }

    // ---- dispatch ----------------------------------------------------------------------------------

    Code expr(Node e) {
        return switch (e.type()) {
            case "Constant" -> constant(e);
            case "Name" -> name(e);
            case "BinOp" -> binop(e);
            case "UnaryOp" -> unary(e);
            case "BoolOp" -> boolValue(e);
            case "Compare" -> compare(e);
            case "IfExp" -> ifExp(e);
            case "Call" -> calls.call(e);
            case "Attribute" -> calls.attribute(e);
            case "Subscript" -> subscript(e);
            case "List" -> listLiteral(e);
            case "Set" -> setLiteral(e);
            case "Dict" -> dictLiteral(e);
            case "Tuple" -> tupleLiteral(e);
            case "ListComp", "SetComp", "GeneratorExp" -> comprehension(e);
            case "DictComp" -> dictComp(e);
            case "Lambda" -> lambda(e);
            case "JoinedStr" -> fstring(e);
            default -> ctx.residue("UNSUPPORTED_EXPR", e, e.type(), PyType.OBJ);
        };
    }

    // ---- leaves ------------------------------------------------------------------------------------

    private Code constant(Node e) {
        Json v = e.raw("value");
        if (v instanceof Json.Str s) {
            ctx.hit(Rule.CONST_STR);
            return Code.atom(lit(s.value()), PyType.STR);
        }
        if (v instanceof Json.Bool b) {
            ctx.hit(Rule.CONST_BOOL_NONE);
            return Code.atom(String.valueOf(b.value()), PyType.BOOL);
        }
        if (v instanceof Json.Null) {
            ctx.hit(Rule.CONST_BOOL_NONE);
            return Code.atom("null", PyType.NONE);
        }
        if (v instanceof Json.Obj o && o.fields().get("_int") instanceof Json.Str s) {
            BigInteger big = new BigInteger(s.value());
            if (big.bitLength() >= 64) {
                return ctx.residue("BIG_INT_LITERAL", e, s.value(), PyType.INT);
            }
            ctx.hit(Rule.CONST_INT);
            return Code.atom(s.value() + "L", PyType.INT);
        }
        if (v instanceof Json.Obj o && o.fields().get("_float") instanceof Json.Str s) {
            ctx.hit(Rule.CONST_FLOAT);
            String r = s.value();
            if (r.equals("inf") || r.equals("nan")) {
                return Code.atom(r.equals("inf") ? "Double.POSITIVE_INFINITY" : "Double.NaN", PyType.FLOAT);
            }
            return Code.atom(r, PyType.FLOAT);
        }
        if (v instanceof Json.Obj o && o.fields().get("_bytes") instanceof Json.Str s) {
            ctx.hit(Rule.CONST_STR);
            return Code.call("java.util.HexFormat.of().parseHex(" + lit(s.value()) + ")", PyType.BYTES);
        }
        return ctx.residue("UNSUPPORTED_CONSTANT", e, "complex/Ellipsis", PyType.OBJ);
    }

    Code name(Node e) {
        return nameCode(e.name(), e);
    }

    /** @return the Java code reading Python name {@code id} at {@code e} */
    Code nameCode(String id, Node e) {
        Code scoped = ctx.scoped(id);
        if (scoped != null) {
            ctx.hit(Rule.NAME);
            return scoped;
        }
        Model.Fn fn = ctx.fn;
        if (fn != null && fn.owner != null && "self".equals(id) && fn.param("self") == null) {
            ctx.hit(Rule.NAME);
            return Code.atom("this", PyType.cls(fn.owner));
        }
        if (fn != null && fn.scope.isLocal(id) && fn.scope.cells.contains(id)) {
            ctx.hit(Rule.NONLOCAL_CELL);
            PyType t = fn.locals.getOrDefault(id, PyType.BOTTOM);
            return new Code(javaName(id) + ".v", t, t.primitive(), Code.ATOM, false);
        }
        if (fn != null && fn.captured.contains(id) && fn.isCell(id)) {
            ctx.hit(Rule.NONLOCAL_CELL);
            PyType t = fn.capturedType(id);
            return new Code(javaName(id) + ".v", t, t.primitive(), Code.ATOM, false);
        }
        if (fn != null && fn.scope.isLocal(id)) {
            Locals.Decl d = fn.scope.decls.get(id);
            PyType t = d.mode() == Locals.Mode.PARAM ? fn.param(id).type() : fn.locals.getOrDefault(id, PyType.BOTTOM);
            String jn = javaName(id);
            if (ctx.lambdaDepth > 0 && !d.effFinal()) {
                ctx.hit(Rule.LOCAL_SNAPSHOT);
                jn = ctx.snapshot(jn);
            }
            ctx.hit(Rule.NAME);
            return Code.atom(jn, t);
        }
        if (fn != null && fn.captured.contains(id)) {
            ctx.hit(Rule.CLOSURE_LIFT);
            return Code.atom(javaName(id), fn.capturedType(id));
        }
        Model.Imported g = ctx.model.global(id);
        if (g != null) {
            ctx.hit(Rule.NAME);
            Model.Global gl = g.module().globals.get(g.name());
            String prefix = g.module() == ctx.model ? "" : g.module().className + ".";
            return Code.atom(prefix + javaName(g.name()), gl.type);
        }
        if (ctx.model.imports.containsKey(id)) {
            return Code.atom(id, PyType.module(ctx.model.imports.get(id)));
        }
        if (ctx.model.moduleImports.containsKey(id)) {
            return Code.atom(id, PyType.module("user:" + id));
        }
        return ctx.residue("UNKNOWN_NAME", e, id, PyType.OBJ);
    }

    // ---- operators ---------------------------------------------------------------------------------

    /** @return BOTTOM in a dry pass when an input type is still unknown (keeps OBJ from poisoning inference), else OBJ */
    PyType unknownOr(PyType... inputs) {
        if (ctx.dry) {
            for (PyType t : inputs) {
                if (t.is(PyType.Kind.BOTTOM)) {
                    return PyType.BOTTOM;
                }
            }
        }
        return PyType.OBJ;
    }

    private static boolean isNum(PyType t) {
        return t.is(PyType.Kind.INT) || t.is(PyType.Kind.FLOAT) || t.is(PyType.Kind.BOOL);
    }

    private static boolean dyn(PyType t) {
        return t.is(PyType.Kind.OBJ) || t.is(PyType.Kind.BOTTOM) || t.is(PyType.Kind.OPT) || t.is(PyType.Kind.NONE);
    }

    private Code binop(Node e) {
        Code l = narrow(expr(e.node("left")));
        Code r = narrow(expr(e.node("right")));
        return binop(e, e.node("op").type(), l, r);
    }

    Code binop(Node e, String op, Code l, Code r) {
        PyType lt = l.type();
        PyType rtp = r.type();
        boolean ints = (lt.is(PyType.Kind.INT) || lt.is(PyType.Kind.BOOL)) && (rtp.is(PyType.Kind.INT)
                || rtp.is(PyType.Kind.BOOL)) && !(lt.is(PyType.Kind.BOOL) && rtp.is(PyType.Kind.BOOL));
        boolean nums = isNum(lt) && isNum(rtp) && !(lt.is(PyType.Kind.BOOL) && rtp.is(PyType.Kind.BOOL));
        String lj = lt.is(PyType.Kind.BOOL) ? "(" + l.unboxed() + " ? 1L : 0L)" : null;
        String rj = rtp.is(PyType.Kind.BOOL) ? "(" + r.unboxed() + " ? 1L : 0L)" : null;
        if (lj != null) {
            l = Code.atom(lj, PyType.INT);
            lt = PyType.INT;
        }
        if (rj != null) {
            r = Code.atom(rj, PyType.INT);
            rtp = PyType.INT;
        }
        boolean frac = lt.is(PyType.Kind.FRACTION) || rtp.is(PyType.Kind.FRACTION);
        if (frac && List.of("Add", "Sub", "Mult", "Div").contains(op)) {
            PyType other = lt.is(PyType.Kind.FRACTION) ? rtp : lt;
            String fn = switch (op) {
                case "Add" -> "add";
                case "Sub" -> "sub";
                case "Mult" -> "mul";
                default -> "div";
            };
            if (other.is(PyType.Kind.FRACTION) || other.is(PyType.Kind.INT)) {
                ctx.hit(Rule.FRACTION);
                return Code.call(rt("PyFraction") + "." + fn + "(" + boxObj(l).js() + ", " + boxObj(r).js() + ")",
                        PyType.FRACTION);
            }
        }
        switch (op) {
            case "Add", "Sub", "Mult" -> {
                String sym = op.equals("Add") ? "+" : op.equals("Sub") ? "-" : "*";
                int prec = op.equals("Mult") ? Code.MUL : Code.ADD;
                if (op.equals("Add") && lt.is(PyType.Kind.STR) && rtp.is(PyType.Kind.STR)) {
                    ctx.hit(Rule.STR_CONCAT);
                    return Code.op(l.at(prec) + " + " + r.at(prec + 1), PyType.STR, prec);
                }
                if (nums) {
                    ctx.hit(ints ? Rule.ARITH_INT : Rule.ARITH_FLOAT);
                    if (ints) {
                        String fnName = op.equals("Add") ? "addExact" : op.equals("Sub") ? "subtractExact" : "multiplyExact";
                        if (op.equals("Mult") || !isSmallConst(l) && !isSmallConst(r)) {
                            return Code.call("Math." + fnName + "(" + l.unboxed() + ", " + r.unboxed() + ")", PyType.INT);
                        }
                    }
                    return Code.op(l.at(prec) + " " + sym + " " + r.at(prec + 1), ints ? PyType.INT : PyType.FLOAT,
                            prec);
                }
                if (op.equals("Add") && lt.is(PyType.Kind.LIST) && rtp.is(PyType.Kind.LIST)) {
                    ctx.hit(Rule.LIST_CONCAT);
                    PyType t = PyType.join(lt, rtp);
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">concat(" + l.js() + ", " + r.js() + ")",
                            t);
                }
                if ((op.equals("Add") || op.equals("Sub")) && lt.is(PyType.Kind.DICT) && rtp.is(PyType.Kind.DICT)) {
                    ctx.hit(Rule.COUNTER);
                    PyType t = PyType.join(lt, rtp);
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">counter" + (op.equals("Add") ? "Add" : "Sub")
                            + "(" + rt("Py") + ".cast(" + l.js() + "), " + rt("Py") + ".cast(" + r.js() + "))",
                            PyType.dict(t.arg(0), PyType.INT));
                }
                if (op.equals("Add") && lt.is(PyType.Kind.BYTES) && rtp.is(PyType.Kind.BYTES)) {
                    ctx.hit(Rule.LIST_CONCAT);
                    return Code.call(rt("PyBytes") + ".concat(" + l.js() + ", " + r.js() + ")", PyType.BYTES);
                }
                if (op.equals("Add") && lt.record() && rtp.record() && lt.args().size() + rtp.args().size() <= 8) {
                    ctx.hit(Rule.TUPLE_LITERAL);
                    List<PyType> ts = new ArrayList<>(lt.args());
                    ts.addAll(rtp.args());
                    List<String> parts = new ArrayList<>();
                    for (int i = 0; i < lt.args().size(); i++) {
                        parts.add(l.at(Code.ATOM) + "." + (char) ('a' + i) + "()");
                    }
                    for (int i = 0; i < rtp.args().size(); i++) {
                        parts.add(r.at(Code.ATOM) + "." + (char) ('a' + i) + "()");
                    }
                    return Code.call("new " + rt("PyTuple") + ".T" + ts.size() + "<>(" + String.join(", ", parts) + ")",
                            PyType.tuple(ts));
                }
                if (op.equals("Sub") && lt.is(PyType.Kind.SET) && rtp.is(PyType.Kind.SET)) {
                    ctx.hit(Rule.SET_OPS);
                    return Code.call(rt("PyColl") + ".difference(" + l.js() + ", " + r.js() + ")", lt);
                }
                if (op.equals("Mult") && lt.is(PyType.Kind.STR) && rtp.is(PyType.Kind.INT)) {
                    ctx.hit(Rule.STR_METHOD);
                    return Code.call(rt("PyStr") + ".repeat(" + l.js() + ", " + r.unboxed() + ")", PyType.STR);
                }
                if (op.equals("Mult") && lt.is(PyType.Kind.LIST) && rtp.is(PyType.Kind.INT)) {
                    ctx.hit(Rule.LIST_CONCAT);
                    return Code.call(rt("PyColl") + ".repeat(" + l.js() + ", " + r.unboxed() + ")", lt);
                }
            }
            case "Div" -> {
                if (nums) {
                    ctx.hit(Rule.TRUE_DIV);
                    return Code.call(rt("PyMath") + ".div(" + l.unboxed() + ", " + r.unboxed() + ")", PyType.FLOAT);
                }
            }
            case "FloorDiv", "Mod" -> {
                if (nums) {
                    ctx.hit(Rule.FLOOR_DIV_MOD);
                    String fnName = op.equals("Mod") ? "mod" : "floordiv";
                    String a = ints ? l.unboxed() : asDouble(l);
                    String b = ints ? r.unboxed() : asDouble(r);
                    return Code.call(rt("PyMath") + "." + fnName + "(" + a + ", " + b + ")", ints ? PyType.INT : PyType.FLOAT);
                }
                if (op.equals("Mod") && lt.is(PyType.Kind.STR)) {
                    ctx.hit(Rule.FORMAT_SPEC);
                    Code args = r.type().is(PyType.Kind.TUPLE) ? Code.call(r.at(Code.ATOM) + ".items()", PyType.OBJ) : r;
                    return Code.call(rt("PyFormat") + ".percent(" + l.js() + ", " + args.js() + ")", PyType.STR);
                }
            }
            case "Pow" -> {
                if (ints && e != null && e.node("right") != null && intConst(e.node("right")) != null
                        && intConst(e.node("right")) >= 0) {
                    ctx.hit(Rule.MATH_FN);
                    return Code.call(rt("PyMath") + ".ipow(" + l.unboxed() + ", " + r.unboxed() + ")", PyType.INT);
                }
                if (nums && !ints) {
                    ctx.hit(Rule.MATH_FN);
                    return Code.call(rt("PyMath") + ".pow(" + asDouble(l) + ", " + asDouble(r) + ")", PyType.FLOAT);
                }
            }
            case "BitOr", "BitAnd", "BitXor" -> {
                if (lt.is(PyType.Kind.SET) && rtp.is(PyType.Kind.SET)) {
                    ctx.hit(Rule.SET_OPS);
                    String fnName = op.equals("BitOr") ? "union" : op.equals("BitAnd") ? "intersection"
                            : "symmetricDifference";
                    PyType t = op.equals("BitAnd") ? lt : PyType.join(lt, rtp);
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">" + fnName + "(" + l.js() + ", "
                            + r.js() + ")", t);
                }
                if (ints) {
                    ctx.hit(Rule.ARITH_INT);
                    String sym = op.equals("BitOr") ? " | " : op.equals("BitAnd") ? " & " : " ^ ";
                    return Code.op(l.at(Code.UNARY) + sym + r.at(Code.UNARY), PyType.INT, Code.AND + 5);
                }
                if (op.equals("BitOr") && lt.is(PyType.Kind.DICT) && rtp.is(PyType.Kind.DICT)) {
                    ctx.hit(Rule.DICT_LITERAL);
                    PyType t = PyType.join(lt, rtp);
                    return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ", " + t.arg(1).java(true) + ">merge("
                            + l.js() + ", " + r.js() + ")", t);
                }
            }
            case "LShift", "RShift" -> {
                if (ints) {
                    ctx.hit(Rule.ARITH_INT);
                    return Code.op(l.at(Code.UNARY) + (op.equals("LShift") ? " << " : " >> ") + r.at(Code.UNARY),
                            PyType.INT, Code.ADD - 5);
                }
            }
            default -> { }
        }
        if (dyn(lt) || dyn(rtp) || isNum(lt) && isNum(rtp)) {
            String fnName = switch (op) {
                case "Add" -> "add";
                case "Sub" -> "sub";
                case "Mult" -> "mul";
                case "Div" -> "truediv";
                case "FloorDiv" -> "floordiv";
                case "Mod" -> "mod";
                default -> null;
            };
            if (fnName != null) {
                ctx.hit(Rule.ARITH_DYN);
                boolean unknown = ctx.dry && (lt.is(PyType.Kind.BOTTOM) || rtp.is(PyType.Kind.BOTTOM));
                return Code.call(rt("Py") + "." + fnName + "(" + boxObj(l).js() + ", " + boxObj(r).js() + ")",
                        unknown ? PyType.BOTTOM : PyType.OBJ);
            }
        }
        return ctx.residue("UNSUPPORTED_BINOP", e, op + "(" + lt + ", " + rtp + ")", PyType.OBJ);
    }

    private static boolean isSmallConst(Code c) {
        return c.js().matches("-?\\d{1,9}L");
    }

    private String asDouble(Code c) {
        return c.type().is(PyType.Kind.INT) ? "(double) " + c.at(Code.UNARY) : c.unboxed();
    }

    private Code unary(Node e) {
        String op = e.node("op").type();
        if (op.equals("Not")) {
            ctx.hit(Rule.UNARY);
            Code t = test(e.node("operand"));
            if (t.prec() == Code.UNARY && t.js().startsWith("!") && !t.js().startsWith("!=")) {
                return Code.atom(t.js().substring(1), PyType.BOOL);
            }
            return Code.op("!" + t.at(Code.UNARY), PyType.BOOL, Code.UNARY);
        }
        Code x = narrow(expr(e.node("operand")));
        if (x.type().is(PyType.Kind.INT) || x.type().is(PyType.Kind.FLOAT)) {
            ctx.hit(Rule.UNARY);
            if (op.equals("UAdd")) {
                return x;
            }
            if (op.equals("USub")) {
                if (x.type().is(PyType.Kind.INT) && !x.js().matches("\\d+L")) {
                    return Code.call("Math.negateExact(" + x.unboxed() + ")", PyType.INT);
                }
                return Code.op("-" + x.at(Code.UNARY), x.type(), Code.UNARY);
            }
            if (op.equals("Invert") && x.type().is(PyType.Kind.INT)) {
                return Code.op("~" + x.at(Code.UNARY), PyType.INT, Code.UNARY);
            }
        }
        if (x.type().is(PyType.Kind.FRACTION) && op.equals("USub")) {
            ctx.hit(Rule.FRACTION);
            return Code.call(x.at(Code.ATOM) + ".neg()", PyType.FRACTION);
        }
        if (dyn(x.type()) && op.equals("USub")) {
            ctx.hit(Rule.ARITH_DYN);
            return Code.call(rt("Py") + ".neg(" + x.js() + ")", ctx.dry && x.type().is(PyType.Kind.BOTTOM)
                    ? PyType.BOTTOM : PyType.OBJ);
        }
        return ctx.residue("UNSUPPORTED_UNARY", e, op + "(" + x.type() + ")", PyType.OBJ);
    }

    /** {@code a and b} / {@code a or b} as a value. */
    private Code boolValue(Node e) {
        List<Node> vals = e.nodes("values");
        boolean and = e.node("op").is("And");
        Code acc = expr(vals.get(0));
        if (acc.type().is(PyType.Kind.BOOL)) {
            return test(e);
        }
        for (int i = 1; i < vals.size(); i++) {
            ctx.lambdaDepth++;
            Code right = expr(vals.get(i));
            ctx.lambdaDepth--;
            PyType j = PyType.join(acc.type(), right.type());
            String helper = switch (j.kind()) {
                case STR -> "Str";
                case FLOAT -> "Float";
                case INT -> "Int";
                case LIST, SET -> "Coll";
                case DICT -> "Map";
                case BOOL -> null;
                default -> "Obj";
            };
            if (helper == null) {
                return test(e);
            }
            ctx.hit(Rule.BOOL_VALUE);
            PyType rt = j.is(PyType.Kind.OPT) ? PyType.OBJ : j;
            Code a = helper.equals("Obj") ? acc : to(acc, j);
            Code b = helper.equals("Obj") ? right : to(right, j);
            if (helper.equals("Obj")) {
                a = boxObj(acc);
                b = boxObj(right);
            }
            acc = Code.call(rt("PyBool") + "." + (and ? "and" : "or") + helper + "(" + a.js() + ", () -> "
                    + b.at(Code.LAMBDA) + ")", rt);
        }
        return acc;
    }

    /** @return {@code c} boxed to Object only when its static Python type is dynamic */
    private static Code boxIfObj(Code c) {
        return c.type().is(PyType.Kind.OBJ) || c.type().is(PyType.Kind.BOTTOM) ? boxObj(c) : c;
    }

    private static Code boxObj(Code c) {
        if (c.type().primitive() && !c.boxed()) {
            return Code.op("(Object) " + c.at(Code.UNARY), PyType.OBJ, Code.UNARY);
        }
        return c;
    }

    // ---- truthiness --------------------------------------------------------------------------------

    /** @return {@code e} as a Java boolean expression (Python truthiness) */
    Code test(Node e) {
        if (e.is("BoolOp")) {
            boolean and = e.node("op").is("And");
            List<String> parts = new ArrayList<>();
            int prec = and ? Code.AND : Code.OR;
            for (Node v : e.nodes("values")) {
                parts.add(test(v).at(prec + 1));
            }
            ctx.hit(Rule.BOOL_TEST);
            return Code.op(String.join(and ? " && " : " || ", parts), PyType.BOOL, prec);
        }
        if (e.is("Call")) {
            Code m = calls.matchTest(e);
            if (m != null) {
                return m;
            }
        }
        return truthy(expr(e));
    }

    Code truthy(Code c) {
        PyType t = c.type();
        switch (t.kind()) {
            case BOOL -> {
                return c.boxed() ? Code.atom(c.unboxed(), PyType.BOOL) : c;
            }
            case INT -> {
                ctx.hit(Rule.TRUTHY);
                return Code.op(c.at(Code.REL) + " != 0L", PyType.BOOL, Code.EQ);
            }
            case FLOAT -> {
                ctx.hit(Rule.TRUTHY);
                return Code.op(c.at(Code.REL) + " != 0.0", PyType.BOOL, Code.EQ);
            }
            case STR, LIST, SET, DICT -> {
                ctx.hit(Rule.TRUTHY);
                return Code.op("!" + c.at(Code.ATOM) + ".isEmpty()", PyType.BOOL, Code.UNARY);
            }
            case NONE -> {
                ctx.hit(Rule.TRUTHY);
                return Code.atom("false", PyType.BOOL);
            }
            case MATCH, PATTERN, HASHER, RANDOM, CLASS, FUNC, EXC -> {
                ctx.hit(Rule.TRUTHY);
                return Code.op(c.at(Code.REL) + " != null", PyType.BOOL, Code.EQ);
            }
            case OPT -> {
                PyType in = t.arg(0);
                if (in.is(PyType.Kind.MATCH) || in.is(PyType.Kind.CLASS) || in.record()) {
                    ctx.hit(Rule.TRUTHY);
                    return Code.op(c.at(Code.REL) + " != null", PyType.BOOL, Code.EQ);
                }
                ctx.hit(Rule.TRUTHY);
                return Code.call(rt("Py") + ".truthy(" + c.js() + ")", PyType.BOOL);
            }
            default -> {
                ctx.hit(Rule.TRUTHY);
                return Code.call(rt("Py") + ".truthy(" + c.js() + ")", PyType.BOOL);
            }
        }
    }

    // ---- comparisons -------------------------------------------------------------------------------

    /** @return whether re-evaluating {@code n} is unobservable (no calls; names, constants, subscripts) */
    static boolean pure(Node n) {
        if (n == null) {
            return true;
        }
        return switch (n.type()) {
            case "Name", "Constant" -> true;
            case "Attribute" -> pure(n.node("value"));
            case "Subscript" -> pure(n.node("value")) && pure(n.node("slice"));
            case "UnaryOp" -> pure(n.node("operand"));
            case "BinOp" -> pure(n.node("left")) && pure(n.node("right"));
            case "Tuple" -> n.nodes("elts").stream().allMatch(Emit::pure);
            default -> false;
        };
    }

    private Code compare(Node e) {
        List<Node> ops = e.nodes("ops");
        List<Node> rights = e.nodes("comparators");
        List<String> parts = new ArrayList<>();
        Code left = expr(e.node("left"));
        Code single = null;
        for (int i = 0; i < ops.size(); i++) {
            if (i > 0 && !pure(rights.get(i - 1))) {
                return ctx.residue("CHAINED_COMPARE", e, "middle operand has calls", PyType.BOOL);
            }
            if (i > 0) {
                ctx.hit(Rule.CHAINED_COMPARE);
            }
            Code right = expr(rights.get(i));
            single = compareOne(e, ops.get(i).type(), left, right);
            parts.add(single.at(Code.AND + 1));
            left = right;
        }
        if (ops.size() == 1) {
            return single;
        }
        return Code.op(String.join(" && ", parts), PyType.BOOL, Code.AND);
    }

    Code compareOne(Node e, String op, Code l, Code r) {
        PyType lt = l.type();
        PyType rtp = r.type();
        switch (op) {
            case "Is", "IsNot" -> {
                if (lt.is(PyType.Kind.NONE) || rtp.is(PyType.Kind.NONE)) {
                    ctx.hit(Rule.CMP_NONE);
                    Code x = lt.is(PyType.Kind.NONE) ? r : l;
                    if (x.type().primitive() && !x.boxed()) {
                        return Code.atom(op.equals("Is") ? "false" : "true", PyType.BOOL);
                    }
                    return Code.op(x.at(Code.REL) + (op.equals("Is") ? " == null" : " != null"), PyType.BOOL, Code.EQ);
                }
                if (lt.is(PyType.Kind.BOOL) && rtp.is(PyType.Kind.BOOL) || (lt.is(PyType.Kind.OBJ)
                        && rtp.is(PyType.Kind.BOOL) && r.js().matches("true|false"))) {
                    ctx.hit(Rule.CMP_NONE);
                    String s = rt("Py") + ".eq(" + l.js() + ", " + r.js() + ")";
                    return op.equals("Is") ? Code.call(s, PyType.BOOL) : Code.op("!" + s, PyType.BOOL, Code.UNARY);
                }
                return ctx.residue("IDENTITY_COMPARE", e, op, PyType.BOOL);
            }
            case "In", "NotIn" -> {
                Code in = contains(e, r, l);
                return op.equals("In") ? in : Code.op("!" + in.at(Code.UNARY), PyType.BOOL, Code.UNARY);
            }
            case "Eq", "NotEq" -> {
                boolean eq = op.equals("Eq");
                if (!lt.is(PyType.Kind.NONE) && !rtp.is(PyType.Kind.NONE)
                        && lt.unopt().numeric() && rtp.unopt().numeric()) {
                    l = narrow(l);
                    r = narrow(r);
                    lt = l.type();
                    rtp = r.type();
                }
                if (lt.numeric() && rtp.numeric() && lt.is(PyType.Kind.BOOL) == rtp.is(PyType.Kind.BOOL)) {
                    ctx.hit(Rule.CMP_NUM);
                    return Code.op(unboxedAt(l, Code.REL) + (eq ? " == " : " != ") + unboxedAt(r, Code.REL),
                            PyType.BOOL, Code.EQ);
                }
                if (lt.is(PyType.Kind.NONE) || rtp.is(PyType.Kind.NONE)) {
                    ctx.hit(Rule.CMP_NONE);
                    Code x = lt.is(PyType.Kind.NONE) ? r : l;
                    if (x.type().primitive() && !x.boxed()) {
                        return Code.atom(eq ? "false" : "true", PyType.BOOL);
                    }
                    return Code.op(x.at(Code.REL) + (eq ? " == null" : " != null"), PyType.BOOL, Code.EQ);
                }
                if (lt.is(PyType.Kind.STR) && rtp.is(PyType.Kind.STR)) {
                    ctx.hit(Rule.CMP_STR);
                    String s = l.at(Code.ATOM) + ".equals(" + r.js() + ")";
                    return eq ? Code.call(s, PyType.BOOL) : Code.op("!" + s, PyType.BOOL, Code.UNARY);
                }
                ctx.hit(Rule.CMP_DYN);
                String s = rt("Py") + ".eq(" + boxObj(l).js() + ", " + boxObj(r).js() + ")";
                return eq ? Code.call(s, PyType.BOOL) : Code.op("!" + s, PyType.BOOL, Code.UNARY);
            }
            case "Lt", "LtE", "Gt", "GtE" -> {
                l = narrow(l);
                r = narrow(r);
                lt = l.type();
                rtp = r.type();
                String sym = switch (op) {
                    case "Lt" -> " < ";
                    case "LtE" -> " <= ";
                    case "Gt" -> " > ";
                    default -> " >= ";
                };
                if (lt.numeric() && rtp.numeric() && !lt.is(PyType.Kind.BOOL) && !rtp.is(PyType.Kind.BOOL)) {
                    ctx.hit(Rule.CMP_NUM);
                    return Code.op(l.at(Code.ADD) + sym + r.at(Code.ADD), PyType.BOOL, Code.REL);
                }
                if (lt.is(PyType.Kind.STR) && rtp.is(PyType.Kind.STR)) {
                    ctx.hit(Rule.CMP_STR);
                    return Code.op(rt("PyStr") + ".compare(" + l.js() + ", " + r.js() + ")" + sym + "0", PyType.BOOL,
                            Code.REL);
                }
                ctx.hit(Rule.CMP_DYN);
                String fnName = switch (op) {
                    case "Lt" -> "lt";
                    case "LtE" -> "le";
                    case "Gt" -> "gt";
                    default -> "ge";
                };
                return Code.call(rt("Py") + "." + fnName + "(" + boxObj(l).js() + ", " + boxObj(r).js() + ")",
                        PyType.BOOL);
            }
            default -> {
                return ctx.residue("UNSUPPORTED_COMPARE", e, op, PyType.BOOL);
            }
        }
    }

    private static String unboxedAt(Code c, int min) {
        return c.boxed() ? c.unboxed() : c.at(min);
    }

    /** @return {@code item in container} */
    Code contains(Node e, Code container, Code item) {
        PyType ct = container.type();
        switch (ct.kind()) {
            case STR -> {
                if (item.type().is(PyType.Kind.STR)) {
                    ctx.hit(Rule.IN_STR);
                    return Code.call(container.at(Code.ATOM) + ".contains(" + item.js() + ")", PyType.BOOL);
                }
            }
            case LIST, SET -> {
                PyType el = ct.arg(0);
                if (el.equals(item.type()) && (el.is(PyType.Kind.STR) || el.is(PyType.Kind.INT))
                        || ct.is(PyType.Kind.SET) && item.type().is(PyType.Kind.STR)) {
                    ctx.hit(Rule.IN_COLL);
                    return Code.call(container.at(Code.ATOM) + ".contains(" + boxObj(item).js() + ")", PyType.BOOL);
                }
            }
            case DICT -> {
                PyType kt = ct.arg(0);
                if (kt.equals(item.type()) && (kt.is(PyType.Kind.STR) || kt.is(PyType.Kind.INT) || kt.record())
                        || item.type().is(PyType.Kind.STR) || item.type().is(PyType.Kind.INT)) {
                    ctx.hit(Rule.IN_COLL);
                    return Code.call(container.at(Code.ATOM) + ".containsKey(" + boxObj(item).js() + ")", PyType.BOOL);
                }
            }
            default -> { }
        }
        ctx.hit(Rule.IN_DYN);
        return Code.call(rt("Py") + ".contains(" + container.js() + ", " + boxObj(item).js() + ")", PyType.BOOL);
    }

    private Code ifExp(Node e) {
        Node testNode = e.node("test");
        Boolean folded = calls.staticIsinstance(testNode);
        if (folded != null) {
            ctx.hit(Rule.ISINSTANCE);
            return expr(folded ? e.node("body") : e.node("orelse"));
        }
        Code c = test(testNode);
        Map<String, Code> narrowing = calls.narrowing(testNode);
        if (narrowing != null) {
            ctx.push(narrowing);
        }
        Code a = expr(e.node("body"));
        if (narrowing != null) {
            ctx.pop();
        }
        Code b = expr(e.node("orelse"));
        PyType t = PyType.join(a.type(), b.type());
        ctx.hit(Rule.IF_EXP);
        if (!t.is(PyType.Kind.OBJ)) {
            a = to(a, t);
            b = to(b, t);
        }
        String aj = a.at(Code.COND + 1);
        String bj = b.at(Code.COND);
        if (t.is(PyType.Kind.OBJ) && (a.type().primitive() || b.type().primitive())) {
            aj = a.type().primitive() ? "(Object) " + a.at(Code.UNARY) : aj;
            bj = b.type().primitive() ? "(Object) " + b.at(Code.UNARY) : bj;
        } else if (t.primitive() && (a.type().is(PyType.Kind.NONE) || b.type().is(PyType.Kind.NONE))) {
            aj = a.type().is(PyType.Kind.NONE) ? "(" + t.java(true) + ") null" : "(" + t.java(true) + ") " + a.at(Code.UNARY);
            bj = b.type().is(PyType.Kind.NONE) ? "(" + t.java(true) + ") null" : "(" + t.java(true) + ") " + b.at(Code.UNARY);
        } else if (a.type().is(PyType.Kind.NONE) && !t.is(PyType.Kind.NONE)) {
            aj = "(" + t.java(true) + ") null";
        } else if (b.type().is(PyType.Kind.NONE) && !t.is(PyType.Kind.NONE)) {
            bj = "(" + t.java(true) + ") null";
        }
        boolean boxed = t.is(PyType.Kind.OPT) || t.primitive() && (a.boxed() || b.boxed());
        return new Code(c.at(Code.OR) + " ? " + aj + " : " + bj, t, boxed, Code.COND, false);
    }

    // ---- subscripts --------------------------------------------------------------------------------

    private Code subscript(Node e) {
        Node sl = e.node("slice");
        Code o = narrowOpt(expr(e.node("value")));
        if (sl.is("Slice")) {
            return slice(e, o, sl);
        }
        Code k = expr(sl);
        PyType t = o.type();
        switch (t.kind()) {
            case LIST -> {
                if (k.type().is(PyType.Kind.INT) || k.type().is(PyType.Kind.OPT) && k.type().arg(0).is(PyType.Kind.INT)) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.boxedCall(rt("PyColl") + ".getitem(" + o.js() + ", " + narrow(k).unboxed() + ")", t.arg(0));
                }
                if (dyn(k.type())) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.boxedCall(rt("PyColl") + ".getitem(" + o.js() + ", " + rt("Py") + ".asInt(" + k.js()
                            + "))", t.arg(0));
                }
            }
            case DICT -> {
                ctx.hit(Rule.SUBSCRIPT);
                return Code.boxedCall(rt("PyColl") + ".getitem(" + o.js() + ", " + boxObj(k).js() + ")", t.arg(1));
            }
            case STR -> {
                if (k.type().is(PyType.Kind.INT)) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.call(rt("PyStr") + ".getitem(" + o.js() + ", " + k.unboxed() + ")", PyType.STR);
                }
                if (dyn(k.type())) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.call(rt("PyStr") + ".getitem(" + o.js() + ", " + rt("Py") + ".asInt(" + k.js() + "))",
                            PyType.STR);
                }
            }
            case TUPLE -> {
                Integer i = intConst(sl);
                int n = t.args().size();
                if (i != null && i < 0) {
                    i += n;
                }
                if (i != null && i >= 0 && i < n && t.record()) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.boxedCall(o.at(Code.ATOM) + "." + (char) ('a' + i) + "()", t.arg(i));
                }
                if (k.type().is(PyType.Kind.INT)) {
                    ctx.hit(Rule.SUBSCRIPT_DYN);
                    return Code.call(rt("Py") + ".getitem(" + o.js() + ", " + boxObj(k).js() + ")", PyType.OBJ);
                }
            }
            case MATCH -> {
                ctx.hit(Rule.RE_CALL);
                return Code.call(o.at(Code.ATOM) + ".group(" + k.js() + ")", PyType.opt(PyType.STR));
            }
            case OBJ, BOTTOM -> {
                ctx.hit(Rule.SUBSCRIPT_DYN);
                return Code.call(rt("Py") + ".getitem(" + o.js() + ", " + boxObj(k).js() + ")",
                        ctx.dry && t.is(PyType.Kind.BOTTOM) ? PyType.BOTTOM : PyType.OBJ);
            }
            default -> { }
        }
        return ctx.residue("UNSUPPORTED_SUBSCRIPT", e, t + "[" + k.type() + "]", PyType.OBJ);
    }

    private static Code narrowOpt(Code c) {
        if (c.type().is(PyType.Kind.OPT) && !c.type().arg(0).primitive()) {
            return c.withType(c.type().arg(0));
        }
        return c;
    }

    private String bound(Node n, String omitted) {
        if (n == null || n.is("Constant") && n.raw("value") instanceof Json.Null) {
            return omitted;
        }
        Code c = narrow(expr(n));
        if (c.type().is(PyType.Kind.INT)) {
            return c.unboxed();
        }
        return rt("Py") + ".asInt(" + c.js() + ")";
    }

    private Code slice(Node e, Code o, Node sl) {
        PyType t = o.type();
        Node step = sl.node("step");
        Integer lo = sl.node("lower") == null ? Integer.valueOf(0) : intConst(sl.node("lower"));
        Integer hi = sl.node("upper") == null ? null : intConst(sl.node("upper"));
        if (t.record() && step == null && lo != null && (sl.node("upper") == null || hi != null)) {
            int n = t.args().size();
            int a = Math.max(0, Math.min(n, lo < 0 ? lo + n : lo));
            int b = sl.node("upper") == null ? n : Math.max(0, Math.min(n, hi < 0 ? hi + n : hi));
            List<PyType> ts = new ArrayList<>();
            List<String> parts = new ArrayList<>();
            for (int i = a; i < b; i++) {
                ts.add(t.arg(i));
                parts.add(o.at(Code.ATOM) + "." + (char) ('a' + i) + "()");
            }
            if (ts.size() >= 2) {
                ctx.hit(Rule.SLICE);
                return Code.call("new " + rt("PyTuple") + ".T" + ts.size() + "<>(" + String.join(", ", parts) + ")",
                        PyType.tuple(ts));
            }
        }
        String a = bound(sl.node("lower"), "Long.MIN_VALUE");
        String b = bound(sl.node("upper"), "Long.MAX_VALUE");
        String s = step == null ? "" : ", " + bound(step, "1L");
        ctx.hit(Rule.SLICE);
        return switch (t.kind()) {
            case STR -> Code.call(rt("PyStr") + ".slice(" + o.js() + ", " + a + ", " + b + s + ")", PyType.STR);
            case LIST -> Code.call(rt("PyColl") + ".slice(" + o.js() + ", " + a + ", " + b + s + ")", t);
            case BYTES -> Code.call(rt("PyBytes") + ".slice(" + o.js() + ", " + a + ", " + b + ")", PyType.BYTES);
            default -> s.isEmpty() ? Code.call(rt("Py") + ".slice(" + o.js() + ", " + a + ", " + b + ")", unknownOr(t))
                    : ctx.residue("SLICE", e, "step slice of " + t, PyType.OBJ);
        };
    }

    static Integer intConst(Node n) {
        if (n == null) {
            return null;
        }
        if (n.is("UnaryOp") && n.node("op").is("USub")) {
            Integer v = intConst(n.node("operand"));
            return v == null ? null : -v;
        }
        if (n.is("Constant") && n.raw("value") instanceof Json.Obj o
                && o.fields().get("_int") instanceof Json.Str s && s.value().length() < 9) {
            return Integer.parseInt(s.value());
        }
        return null;
    }

    // ---- literals ----------------------------------------------------------------------------------

    List<Code> all(List<Node> nodes) {
        List<Code> out = new ArrayList<>();
        for (Node n : nodes) {
            out.add(expr(n));
        }
        return out;
    }

    static PyType joinAll(List<Code> codes) {
        PyType t = PyType.BOTTOM;
        for (Code c : codes) {
            t = PyType.join(t, c.type());
        }
        return t;
    }

    static String args(List<Code> codes) {
        List<String> parts = new ArrayList<>();
        for (Code c : codes) {
            parts.add(c.js());
        }
        return String.join(", ", parts);
    }

    /** @return the codes coerced to {@code t}, joined with ", " */
    String argsTo(List<Code> codes, PyType t) {
        List<String> parts = new ArrayList<>();
        for (Code c : codes) {
            parts.add(c.type().is(PyType.Kind.NONE) && (t.is(PyType.Kind.NONE) || t.is(PyType.Kind.OBJ))
                    ? "(Object) null" : to(c, t).js());
        }
        return String.join(", ", parts);
    }

    private Code listLiteral(Node e) {
        if (e.nodes("elts").stream().anyMatch(x -> x.is("Starred"))) {
            return starredList(e, false);
        }
        List<Code> items = all(e.nodes("elts"));
        PyType t = PyType.list(joinAll(items));
        ctx.hit(Rule.LIST_LITERAL);
        String gen = items.isEmpty() ? "" : "<" + t.arg(0).java(true) + ">";
        return Code.call(rt("PyColl") + "." + gen + "list(" + argsTo(items, t.arg(0)) + ")", t);
    }

    /** {@code [a, *xs, b]} / {@code (a, *xs)}: concatenated segments. */
    private Code starredList(Node e, boolean tuple) {
        List<Code> segs = new ArrayList<>();
        PyType el = PyType.BOTTOM;
        for (Node x : e.nodes("elts")) {
            if (x.is("Starred")) {
                Code it = iterable(expr(x.node("value")), x);
                el = PyType.join(el, it.type());
                segs.add(Code.call(rt("PyColl") + ".listOf(" + it.js() + ")", PyType.list(it.type())));
            } else {
                Code v = expr(x);
                el = PyType.join(el, v.type());
                segs.add(Code.call(rt("PyColl") + ".list(" + boxObj(v).js() + ")", PyType.list(v.type())));
            }
        }
        ctx.hit(Rule.STAR_ARGS);
        String acc = null;
        for (Code s : segs) {
            String j = to(s, PyType.list(el)).js();
            acc = acc == null ? j : rt("PyColl") + ".<" + el.java(true) + ">concat(" + acc + ", " + j + ")";
        }
        acc = acc == null ? rt("PyColl") + ".list()" : acc;
        return Code.call(tuple ? rt("PyColl") + ".tupleOf(" + acc + ")" : acc, PyType.list(el));
    }

    private Code setLiteral(Node e) {
        List<Code> items = all(e.nodes("elts"));
        PyType t = PyType.set(joinAll(items));
        ctx.hit(Rule.SET_LITERAL);
        return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">set(" + argsTo(items, t.arg(0)) + ")", t);
    }

    private Code dictLiteral(Node e) {
        if (e.nodes("keys").isEmpty()) {
            ctx.hit(Rule.DICT_LITERAL);
            return Code.call(rt("PyColl") + ".dict()", PyType.dict(PyType.BOTTOM, PyType.BOTTOM));
        }
        List<Code> keys = new ArrayList<>();
        List<Node> keyNodes = e.nodes("keys");
        List<Code> vals = all(e.nodes("values"));
        PyType kt = PyType.BOTTOM;
        PyType vt = PyType.BOTTOM;
        for (int i = 0; i < keyNodes.size(); i++) {
            Node k = keyNodes.get(i);
            if (k == null) {
                PyType mt = vals.get(i).type();
                keys.add(null);
                if (mt.is(PyType.Kind.DICT)) {
                    kt = PyType.join(kt, mt.arg(0));
                    vt = PyType.join(vt, mt.arg(1));
                } else {
                    kt = PyType.OBJ;
                    vt = PyType.OBJ;
                }
                continue;
            }
            Code kc = expr(k);
            keys.add(kc);
            kt = PyType.join(kt, kc.type());
            vt = PyType.join(vt, vals.get(i).type());
        }
        PyType t = PyType.dict(kt, vt);
        ctx.hit(Rule.DICT_LITERAL);
        StringBuilder b = new StringBuilder(rt("PyColl") + ".<" + t.arg(0).java(true) + ", " + t.arg(1).java(true)
                + ">dict()");
        for (int i = 0; i < keys.size(); i++) {
            if (keys.get(i) == null) {
                ctx.hit(Rule.DICT_UNPACK);
                b.append(".withAll(").append(to(vals.get(i), PyType.dict(kt, vt)).js()).append(')');
                continue;
            }
            b.append(".with(").append(to(keys.get(i), kt).js()).append(", ").append(to(vals.get(i), vt).js()).append(')');
        }
        return Code.call(b.toString(), t);
    }

    private Code tupleLiteral(Node e) {
        boolean record = tupleRecord;
        tupleRecord = false;
        if (e.nodes("elts").stream().anyMatch(x -> x.is("Starred"))) {
            return starredList(e, true);
        }
        List<Code> items = all(e.nodes("elts"));
        PyType j = joinAll(items);
        boolean uniform = !j.is(PyType.Kind.OBJ) && !j.is(PyType.Kind.OPT)
                && items.stream().allMatch(c -> c.type().equals(j));
        if (!record && (uniform || items.size() < 2 || items.size() > PyType.MAX_TUPLE) && !items.isEmpty()) {
            ctx.hit(Rule.TUPLE_LITERAL);
            PyType el = j.is(PyType.Kind.BOTTOM) ? PyType.OBJ : j;
            return Code.call(rt("PyColl") + ".<" + el.java(true) + ">tuple(" + argsTo(items, el) + ")", PyType.list(el));
        }
        if (items.size() >= 2 && items.size() <= PyType.MAX_TUPLE) {
            ctx.hit(Rule.TUPLE_LITERAL);
            List<PyType> ts = new ArrayList<>();
            List<String> js = new ArrayList<>();
            for (Code c : items) {
                PyType ti = c.type().is(PyType.Kind.NONE) ? PyType.OBJ : c.type();
                ts.add(ti);
                js.add(c.type().is(PyType.Kind.NONE) ? "(Object) null" : c.js());
            }
            return Code.call("new " + rt("PyTuple") + ".T" + items.size() + "<>(" + String.join(", ", js) + ")",
                    PyType.tuple(ts));
        }
        if (items.isEmpty()) {
            ctx.hit(Rule.TUPLE_LITERAL);
            return Code.call(rt("PyColl") + ".tuple()", PyType.list(PyType.BOTTOM));
        }
        return ctx.residue("TUPLE_ARITY", e, items.size() + " heterogeneous items", PyType.OBJ);
    }

    // ---- comprehensions and lambdas ----------------------------------------------------------------

    /**
     * One {@code for target in iter if ...} clause bound to a fresh lambda parameter.
     *
     * @param source Java Iterable expression
     * @param param lambda parameter name
     * @param scope Python names visible in the clause
     * @param cond Java predicate lambda for the {@code if} filters
     */
    record Clause(String source, String param, Map<String, Code> scope, String cond) { }

    /** @return the clause binding {@code target} to the elements of {@code it}, or null */
    private Clause bind(Node comp, Node target, Code it, List<Node> ifs) {
        PyType elem = it.type();
        Map<String, Code> scope = new HashMap<>();
        String param;
        if (target.is("Name")) {
            param = ctx.fresh(javaName(target.name()));
            scope.put(target.name(), new Code(param, elem, elem.primitive(), Code.ATOM, false));
        } else if (target.is("Tuple") || target.is("List")) {
            param = ctx.fresh("e");
            if (!unpackInto(target, Code.atom(param, elem), scope)) {
                ctx.residue("COMPREHENSION_TARGET", comp, target.type() + " over " + elem, PyType.OBJ);
                return null;
            }
        } else {
            ctx.residue("COMPREHENSION_TARGET", comp, target.type() + " over " + elem, PyType.OBJ);
            return null;
        }
        ctx.push(scope);
        ctx.lambdaDepth++;
        List<String> conds = new ArrayList<>();
        for (Node c : ifs) {
            conds.add(test(c).at(Code.AND + 1));
        }
        ctx.lambdaDepth--;
        ctx.pop();
        String cond = param + " -> " + (conds.isEmpty() ? "true" : String.join(" && ", conds));
        return new Clause(it.js(), param, scope, cond);
    }

    /** Binds the names of a (nested) tuple target to parts of {@code v}; false when the shape is unknown. */
    boolean unpackInto(Node target, Code v, Map<String, Code> scope) {
        List<Node> elts = target.nodes("elts");
        PyType t = v.type();
        for (int i = 0; i < elts.size(); i++) {
            Node x = elts.get(i);
            Code part;
            if (t.is(PyType.Kind.TUPLE) && t.args().size() == elts.size() && t.record()) {
                PyType ti = t.arg(i);
                part = new Code(v.at(Code.ATOM) + "." + (char) ('a' + i) + "()", ti, ti.primitive(), Code.ATOM, true);
            } else if (t.is(PyType.Kind.LIST)) {
                PyType ti = t.arg(0);
                part = new Code(rt("PyColl") + ".getitem(" + v.js() + ", " + i + "L)", ti, ti.primitive(), Code.ATOM,
                        true);
            } else if (t.is(PyType.Kind.OBJ) || t.is(PyType.Kind.BOTTOM)) {
                part = Code.call(rt("Py") + ".getitem(" + v.js() + ", " + i + "L)",
                        ctx.dry && t.is(PyType.Kind.BOTTOM) ? PyType.BOTTOM : PyType.OBJ);
            } else {
                return false;
            }
            if (x.is("Name")) {
                scope.put(x.name(), part);
            } else if (x.is("Tuple") || x.is("List")) {
                if (!unpackInto(x, part, scope)) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return true;
    }

    /** @return the clauses of a comprehension (one per generator), or null (residue recorded) */
    List<Clause> clauses(Node comp) {
        List<Clause> out = new ArrayList<>();
        int pushed = 0;
        try {
            for (Node g : comp.nodes("generators")) {
                ctx.lambdaDepth += pushed > 0 ? 1 : 0;
                Code it = iterable(expr(g.node("iter")), g);
                ctx.lambdaDepth -= pushed > 0 ? 1 : 0;
                Clause cl = bind(comp, g.node("target"), it, g.nodes("ifs"));
                if (cl == null) {
                    return null;
                }
                out.add(cl);
                ctx.push(cl.scope());
                pushed++;
            }
        } finally {
            for (int i = 0; i < pushed; i++) {
                ctx.pop();
            }
        }
        return out;
    }

    /** @return the single generator clause of a comprehension (several are flattened), or null */
    Clause clause(Node comp) {
        List<Node> gens = comp.nodes("generators");
        if (gens.size() == 1) {
            List<Clause> cls = clauses(comp);
            return cls == null ? null : cls.get(0);
        }
        return null;
    }

    /** Emits {@code body} as a lambda body under {@code cl}. */
    Code inClause(Clause cl, Node body, boolean asTest) {
        ctx.push(cl.scope());
        ctx.lambdaDepth++;
        Code c = asTest ? test(body) : expr(body);
        ctx.lambdaDepth--;
        ctx.pop();
        return c;
    }

    /** @return {@code c} as a Java Iterable; type() is the element type */
    Code iterable(Code c, Node at) {
        PyType t = narrowOpt(c).type();
        return switch (t.kind()) {
            case LIST, SET, GEN -> Code.atom(c.js(), t.arg(0));
            case STR -> Code.call(rt("PyComp") + ".chars(" + c.js() + ")", PyType.STR);
            case DICT -> Code.call(c.at(Code.ATOM) + ".keySet()", t.arg(0));
            case TUPLE -> Code.call(c.at(Code.ATOM) + ".items()", PyType.OBJ);
            case FILE -> Code.call(c.at(Code.ATOM) + ".lines()", PyType.STR);
            case OBJ, NONE -> Code.call(rt("Py") + ".iter(" + c.js() + ")", PyType.OBJ);
            case BOTTOM -> Code.call(rt("Py") + ".iter(" + c.js() + ")", ctx.dry ? PyType.BOTTOM : PyType.OBJ);
            default -> ctx.residue("NOT_ITERABLE", at, t.toString(), PyType.OBJ);
        };
    }

    /**
     * @return the generator expression / comprehension {@code e} as a Java Iterable of its element values
     *     ({@code type()} = element type); several {@code for} clauses become nested flat maps
     */
    Code generator(Node e, Node elt, boolean asTest) {
        List<Node> gens = e.nodes("generators");
        if (gens.size() == 1) {
            Clause cl = clause(e);
            if (cl == null) {
                return null;
            }
            Code v = inClause(cl, elt, asTest);
            return new Code(rt("PyComp") + ".map(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                    + boxIfObj(v).at(Code.LAMBDA) + ")", v.type(), false, Code.ATOM, true);
        }
        List<Clause> cls = clauses(e);
        if (cls == null) {
            return null;
        }
        for (Clause c : cls) {
            ctx.push(c.scope());
            ctx.lambdaDepth++;
        }
        Code v = asTest ? test(elt) : expr(elt);
        for (int i = 0; i < cls.size(); i++) {
            ctx.pop();
            ctx.lambdaDepth--;
        }
        ctx.hit(Rule.NESTED_GENERATOR);
        String acc = rt("PyComp") + ".map(" + cls.get(cls.size() - 1).source() + ", " + cls.get(cls.size() - 1).cond()
                + ", " + cls.get(cls.size() - 1).param() + " -> " + boxIfObj(v).at(Code.LAMBDA) + ")";
        for (int i = cls.size() - 2; i >= 0; i--) {
            Clause c = cls.get(i);
            acc = rt("PyComp") + ".flatMap(" + c.source() + ", " + c.cond() + ", " + c.param() + " -> " + acc + ")";
        }
        return new Code(acc, v.type(), false, Code.ATOM, true);
    }

    private Code comprehension(Node e) {
        boolean set = e.is("SetComp");
        if (e.nodes("generators").size() > 1) {
            Code g = generator(e, e.node("elt"), false);
            if (g == null) {
                return ctx.residue("COMPREHENSION", e, e.type(), PyType.OBJ);
            }
            if (e.is("GeneratorExp")) {
                ctx.hit(Rule.GEN_CONSUMER);
                return Code.call(rt("PyColl") + ".listOf(" + g.js() + ")", PyType.gen(g.type()));
            }
            ctx.hit(set ? Rule.SET_COMP : Rule.LIST_COMP);
            return Code.call(rt("PyColl") + "." + (set ? "setOf" : "listOf") + "(" + g.js() + ")",
                    set ? PyType.set(g.type()) : PyType.list(g.type()));
        }
        Clause cl = clause(e);
        if (cl == null) {
            return ctx.residue("COMPREHENSION", e, e.type(), PyType.OBJ);
        }
        Code elt = inClause(cl, e.node("elt"), false);
        if (e.is("GeneratorExp")) {
            ctx.hit(Rule.GEN_CONSUMER);
            return Code.call(rt("PyComp") + ".list(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                    + boxIfObj(elt).at(Code.LAMBDA) + ")", PyType.gen(elt.type()));
        }
        ctx.hit(set ? Rule.SET_COMP : Rule.LIST_COMP);
        String fnName = set ? "set" : "list";
        PyType et = elt.type().is(PyType.Kind.NONE) ? PyType.OBJ : elt.type();
        return Code.call(rt("PyComp") + "." + fnName + "(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + boxIfObj(elt).at(Code.LAMBDA) + ")", set ? PyType.set(et) : PyType.list(et));
    }

    private Code dictComp(Node e) {
        if (e.nodes("generators").size() > 1) {
            return ctx.residue("COMPREHENSION", e, "dict comprehension with several for clauses", PyType.OBJ);
        }
        Clause cl = clause(e);
        if (cl == null) {
            return ctx.residue("COMPREHENSION", e, e.type(), PyType.OBJ);
        }
        Code k = inClause(cl, e.node("key"), false);
        Code v = inClause(cl, e.node("value"), false);
        ctx.hit(Rule.DICT_COMP);
        PyType kt = k.type().is(PyType.Kind.NONE) ? PyType.OBJ : k.type();
        PyType vt = v.type().is(PyType.Kind.NONE) ? PyType.OBJ : v.type();
        return Code.call(rt("PyComp") + ".dict(" + cl.source()
                + ", " + cl.cond() + ", " + cl.param() + " -> " + boxIfObj(k).at(Code.LAMBDA) + ", " + cl.param() + " -> "
                + boxIfObj(v).at(Code.LAMBDA) + ")", PyType.dict(kt, vt));
    }

    Code lambda(Node e) {
        Model.Lambda holder = ctx.model.lambda(e);
        Model.Lambda root = holder.find();
        Map<String, Code> scope = new HashMap<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < holder.params.size(); i++) {
            Model.Param p = holder.params.get(i);
            PyType pt = root.params.get(i).type();
            String jn = ctx.fresh(javaName(p.name));
            names.add(jn);
            scope.put(p.name, new Code(jn, pt, pt.primitive(), Code.ATOM, false));
        }
        ctx.push(scope);
        ctx.lambdaDepth++;
        Code body = expr(e.node("body"));
        ctx.lambdaDepth--;
        ctx.pop();
        PyType j = PyType.join(root.ret, body.type());
        if (!j.equals(root.ret)) {
            root.ret = j;
            ctx.changed = true;
        }
        ctx.hit(Rule.LAMBDA);
        String params = names.size() == 1 ? names.get(0) : "(" + String.join(", ", names) + ")";
        String bj = root.ret.is(PyType.Kind.NONE) ? (body.call() ? body.js() : "{ }")
                : root.ret.is(PyType.Kind.BOTTOM) || root.ret.is(PyType.Kind.OBJ) ? boxObj(body).at(Code.LAMBDA)
                : to(body, root.ret).at(Code.LAMBDA);
        return new Code(params + " -> " + bj, PyType.func(root), false, Code.LAMBDA, false);
    }

    // ---- f-strings ---------------------------------------------------------------------------------

    /** @return {@code str(x)} as Java text */
    String strOf(Code x) {
        if (x.type().is(PyType.Kind.EXC)) {
            return x.at(Code.ATOM) + ".str()";
        }
        return x.type().is(PyType.Kind.STR) ? x.at(Code.ADD + 1) : rt("Py") + ".str(" + x.unboxed() + ")";
    }

    private Code fstring(Node e) {
        List<String> parts = new ArrayList<>();
        for (Node v : e.nodes("values")) {
            if (v.is("Constant")) {
                parts.add(lit(v.strConst()));
                continue;
            }
            Code x = expr(v.node("value"));
            Node spec = v.node("format_spec");
            Integer convBox = intConst(new Node(new Json.Obj(Map.of("_t", new Json.Str("Constant"),
                    "value", v.raw("conversion")))));
            int conv = convBox == null ? -1 : convBox;
            String value;
            if (conv == 'r') {
                value = rt("Py") + ".repr(" + boxObj(x).js() + ")";
            } else if (conv == -1 || conv == 's') {
                value = null;
            } else if (conv == 'a') {
                return ctx.residue("FSTRING_CONVERSION", v, "!a", PyType.STR);
            } else {
                return ctx.residue("FSTRING_CONVERSION", v, "!" + (char) conv, PyType.STR);
            }
            if (spec != null) {
                List<String> specParts = new ArrayList<>();
                for (Node sv : spec.nodes("values")) {
                    if (sv.is("Constant")) {
                        specParts.add(lit(sv.strConst()));
                    } else {
                        Code sx = expr(sv.node("value"));
                        specParts.add(strOf(sx));
                    }
                }
                String specJs = specParts.isEmpty() ? "\"\"" : String.join(" + ", specParts);
                String fmt = spec.nodes("values").size() == 1 ? spec.nodes("values").get(0).strConst() : null;
                ctx.hit(Rule.FORMAT_SPEC);
                if (value == null && fmt != null && fmt.matches("\\.\\d+f") && x.type().is(PyType.Kind.FLOAT)) {
                    parts.add(rt("PyFloat") + ".fixed(" + x.unboxed() + ", " + fmt.substring(1, fmt.length() - 1) + ")");
                } else {
                    String arg = value != null ? value : boxObj(x).js();
                    parts.add(rt("PyFormat") + ".format(" + arg + ", " + specJs + ")");
                }
                continue;
            }
            parts.add(value != null ? value : strOf(x));
        }
        ctx.hit(Rule.FSTRING);
        if (parts.isEmpty()) {
            return Code.atom("\"\"", PyType.STR);
        }
        if (!parts.get(0).startsWith("\"")) {
            parts.add(0, "\"\"");
        }
        return parts.size() == 1 ? Code.atom(parts.get(0), PyType.STR)
                : Code.op(String.join(" + ", parts), PyType.STR, Code.ADD);
    }
}

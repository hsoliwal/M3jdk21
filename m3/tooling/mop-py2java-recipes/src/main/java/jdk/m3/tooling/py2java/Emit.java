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
            "while", "true", "false", "null", "var", "yield", "record", "sealed", "permits", "_");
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

    /** @return {@code e} with a 2..4-element tuple display typed as a fixed tuple record (return/unpack) */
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
        return ctx.residue("UNSUPPORTED_CONSTANT", e, "bytes/complex/Ellipsis", PyType.OBJ);
    }

    Code name(Node e) {
        String id = e.name();
        Code scoped = ctx.scoped(id);
        if (scoped != null) {
            ctx.hit(Rule.NAME);
            return scoped;
        }
        if (ctx.fn != null && ctx.fn.scope.isLocal(id)) {
            Locals.Decl d = ctx.fn.scope.decls.get(id);
            PyType t = d.mode() == Locals.Mode.PARAM ? ctx.fn.param(id).type()
                    : ctx.fn.locals.getOrDefault(id, PyType.BOTTOM);
            String jn = javaName(id);
            if (ctx.lambdaDepth > 0 && !d.effFinal()) {
                ctx.hit(Rule.LOCAL_SNAPSHOT);
                jn = ctx.snapshot(jn);
            }
            ctx.hit(Rule.NAME);
            return Code.atom(jn, t);
        }
        Model.Global g = ctx.model.globals.get(id);
        if (g != null) {
            ctx.hit(Rule.NAME);
            return Code.atom(javaName(id), g.type);
        }
        if (ctx.model.imports.containsKey(id)) {
            return Code.atom(id, PyType.module(ctx.model.imports.get(id)));
        }
        return ctx.residue("UNKNOWN_NAME", e, id, PyType.OBJ);
    }

    // ---- operators ---------------------------------------------------------------------------------

    private Code binop(Node e) {
        Code l = narrow(expr(e.node("left")));
        Code r = narrow(expr(e.node("right")));
        String op = e.node("op").type();
        PyType lt = l.type();
        PyType rtp = r.type();
        boolean ints = lt.is(PyType.Kind.INT) && rtp.is(PyType.Kind.INT);
        boolean nums = (lt.is(PyType.Kind.INT) || lt.is(PyType.Kind.FLOAT))
                && (rtp.is(PyType.Kind.INT) || rtp.is(PyType.Kind.FLOAT));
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
                    return Code.op(l.at(prec) + " " + sym + " " + r.at(prec + 1), ints ? PyType.INT : PyType.FLOAT,
                            prec);
                }
                if (op.equals("Add") && lt.is(PyType.Kind.LIST) && rtp.is(PyType.Kind.LIST)) {
                    ctx.hit(Rule.LIST_CONCAT);
                    return Code.call(rt("PyColl") + ".concat(" + l.js() + ", " + r.js() + ")", PyType.join(lt, rtp));
                }
                if (op.equals("Sub") && lt.is(PyType.Kind.SET) && rtp.is(PyType.Kind.SET)) {
                    ctx.hit(Rule.SET_OPS);
                    return Code.call(rt("PyColl") + ".difference(" + l.js() + ", " + r.js() + ")", lt);
                }
            }
            case "Div" -> {
                if (nums) {
                    ctx.hit(Rule.TRUE_DIV);
                    return Code.call(rt("PyMath") + ".div(" + l.unboxed() + ", " + r.unboxed() + ")", PyType.FLOAT);
                }
            }
            case "FloorDiv", "Mod" -> {
                if (ints) {
                    ctx.hit(Rule.FLOOR_DIV_MOD);
                    String fnName = op.equals("Mod") ? "mod" : "floordiv";
                    return Code.call(rt("PyMath") + "." + fnName + "(" + l.unboxed() + ", " + r.unboxed() + ")",
                            PyType.INT);
                }
            }
            case "BitOr", "BitAnd" -> {
                if (lt.is(PyType.Kind.SET) && rtp.is(PyType.Kind.SET)) {
                    ctx.hit(Rule.SET_OPS);
                    String fnName = op.equals("BitOr") ? "union" : "intersection";
                    PyType t = op.equals("BitOr") ? PyType.join(lt, rtp) : lt;
                    return Code.call(rt("PyColl") + "." + fnName + "(" + l.js() + ", " + r.js() + ")", t);
                }
                if (ints) {
                    ctx.hit(Rule.ARITH_INT);
                    String sym = op.equals("BitOr") ? " | " : " & ";
                    return Code.op(l.at(Code.UNARY) + sym + r.at(Code.UNARY), PyType.INT, Code.AND + 5);
                }
            }
            default -> { }
        }
        return ctx.residue("UNSUPPORTED_BINOP", e, op + "(" + lt + ", " + rtp + ")", PyType.OBJ);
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
                return Code.op("-" + x.at(Code.UNARY), x.type(), Code.UNARY);
            }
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
            acc = Code.call(rt("PyBool") + "." + (and ? "and" : "or") + helper + "(" + acc.js() + ", () -> "
                    + right.at(Code.LAMBDA) + ")", j.is(PyType.Kind.OPT) ? PyType.OBJ : j);
        }
        return acc;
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
            default -> {
                ctx.hit(Rule.TRUTHY);
                return Code.call(rt("Py") + ".truthy(" + c.js() + ")", PyType.BOOL);
            }
        }
    }

    // ---- comparisons -------------------------------------------------------------------------------

    private Code compare(Node e) {
        List<Node> ops = e.nodes("ops");
        List<Node> rights = e.nodes("comparators");
        List<String> parts = new ArrayList<>();
        Code left = expr(e.node("left"));
        Code single = null;
        for (int i = 0; i < ops.size(); i++) {
            if (i > 0 && !(rights.get(i - 1).is("Name") || rights.get(i - 1).is("Constant"))) {
                return ctx.residue("CHAINED_COMPARE", e, "middle operand is not a name/constant", PyType.BOOL);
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

    private Code compareOne(Node e, String op, Code l, Code r) {
        PyType lt = l.type();
        PyType rtp = r.type();
        switch (op) {
            case "Is", "IsNot" -> {
                if (lt.is(PyType.Kind.NONE) || rtp.is(PyType.Kind.NONE)) {
                    ctx.hit(Rule.CMP_NONE);
                    Code x = lt.is(PyType.Kind.NONE) ? r : l;
                    return Code.op(x.at(Code.REL) + (op.equals("Is") ? " == null" : " != null"), PyType.BOOL, Code.EQ);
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
                    return Code.op(x.at(Code.REL) + (eq ? " == null" : " != null"), PyType.BOOL, Code.EQ);
                }
                if (lt.is(PyType.Kind.STR) && rtp.is(PyType.Kind.STR)) {
                    ctx.hit(Rule.CMP_STR);
                    String s = l.at(Code.ATOM) + ".equals(" + r.js() + ")";
                    return eq ? Code.call(s, PyType.BOOL) : Code.op("!" + s, PyType.BOOL, Code.UNARY);
                }
                ctx.hit(Rule.CMP_DYN);
                String s = rt("Py") + ".eq(" + l.js() + ", " + r.js() + ")";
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
                return Code.op(rt("PyColl") + ".compare(" + l.js() + ", " + r.js() + ")" + sym + "0", PyType.BOOL,
                        Code.REL);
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
                ctx.hit(Rule.IN_COLL);
                return Code.call(container.at(Code.ATOM) + ".contains(" + item.js() + ")", PyType.BOOL);
            }
            case DICT -> {
                ctx.hit(Rule.IN_COLL);
                return Code.call(container.at(Code.ATOM) + ".containsKey(" + item.js() + ")", PyType.BOOL);
            }
            default -> { }
        }
        ctx.hit(Rule.IN_DYN);
        return Code.call(rt("Py") + ".contains(" + container.js() + ", " + item.js() + ")", PyType.BOOL);
    }

    private Code ifExp(Node e) {
        Code c = test(e.node("test"));
        Code a = expr(e.node("body"));
        Code b = expr(e.node("orelse"));
        PyType t = PyType.join(a.type(), b.type());
        ctx.hit(Rule.IF_EXP);
        String aj = a.at(Code.COND + 1);
        String bj = b.at(Code.COND);
        if (t.is(PyType.Kind.OBJ) && (a.type().primitive() || b.type().primitive())) {
            aj = "(Object) " + a.at(Code.UNARY);
            bj = "(Object) " + b.at(Code.UNARY);
        }
        return new Code(c.at(Code.OR) + " ? " + aj + " : " + bj, t, t.is(PyType.Kind.OPT), Code.COND, false);
    }

    // ---- subscripts --------------------------------------------------------------------------------

    private Code subscript(Node e) {
        Node sl = e.node("slice");
        Code o = expr(e.node("value"));
        if (sl.is("Slice")) {
            return ctx.residue("SLICE", e, "slicing", o.type().is(PyType.Kind.STR) ? PyType.STR : o.type());
        }
        Code k = expr(sl);
        PyType t = o.type();
        switch (t.kind()) {
            case LIST -> {
                if (k.type().is(PyType.Kind.INT)) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.boxedCall(rt("PyColl") + ".getitem(" + o.js() + ", " + k.unboxed() + ")", t.arg(0));
                }
            }
            case DICT -> {
                ctx.hit(Rule.SUBSCRIPT);
                return Code.boxedCall(rt("PyColl") + ".getitem(" + o.js() + ", " + k.js() + ")", t.arg(1));
            }
            case STR -> {
                if (k.type().is(PyType.Kind.INT)) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.call(rt("PyStr") + ".getitem(" + o.js() + ", " + k.unboxed() + ")", PyType.STR);
                }
            }
            case TUPLE -> {
                Integer i = intConst(sl);
                if (i != null && i >= 0 && i < t.args().size() && t.args().size() <= 4) {
                    ctx.hit(Rule.SUBSCRIPT);
                    return Code.boxedCall(o.at(Code.ATOM) + "." + (char) ('a' + i) + "()", t.arg(i));
                }
            }
            case OBJ, BOTTOM -> {
                ctx.hit(Rule.SUBSCRIPT_DYN);
                return Code.call(rt("Py") + ".getitem(" + o.js() + ", " + k.js() + ")", PyType.OBJ);
            }
            default -> { }
        }
        return ctx.residue("UNSUPPORTED_SUBSCRIPT", e, t + "[" + k.type() + "]", PyType.OBJ);
    }

    static Integer intConst(Node n) {
        if (n != null && n.is("Constant") && n.raw("value") instanceof Json.Obj o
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

    private Code listLiteral(Node e) {
        List<Code> items = all(e.nodes("elts"));
        PyType t = PyType.list(joinAll(items));
        ctx.hit(Rule.LIST_LITERAL);
        String gen = items.isEmpty() ? "" : "<" + t.arg(0).java(true) + ">";
        return Code.call(rt("PyColl") + "." + gen + "list(" + args(items) + ")", t);
    }

    private Code setLiteral(Node e) {
        List<Code> items = all(e.nodes("elts"));
        PyType t = PyType.set(joinAll(items));
        ctx.hit(Rule.SET_LITERAL);
        return Code.call(rt("PyColl") + ".<" + t.arg(0).java(true) + ">set(" + args(items) + ")", t);
    }

    private Code dictLiteral(Node e) {
        if (e.nodes("keys").isEmpty()) {
            ctx.hit(Rule.DICT_LITERAL);
            return Code.call(rt("PyColl") + ".dict()", PyType.dict(PyType.BOTTOM, PyType.BOTTOM));
        }
        List<Code> keys = new ArrayList<>();
        for (Node k : e.nodes("keys")) {
            if (k == null) {
                return ctx.residue("DICT_UNPACK", e, "**mapping in dict display", PyType.OBJ);
            }
            keys.add(expr(k));
        }
        List<Code> vals = all(e.nodes("values"));
        PyType t = PyType.dict(joinAll(keys), joinAll(vals));
        ctx.hit(Rule.DICT_LITERAL);
        StringBuilder b = new StringBuilder(rt("PyColl") + ".<" + t.arg(0).java(true) + ", " + t.arg(1).java(true)
                + ">dict()");
        for (int i = 0; i < keys.size(); i++) {
            b.append(".with(").append(keys.get(i).js()).append(", ").append(vals.get(i).js()).append(')');
        }
        return Code.call(b.toString(), t);
    }

    private Code tupleLiteral(Node e) {
        boolean record = tupleRecord;
        tupleRecord = false;
        List<Code> items = all(e.nodes("elts"));
        PyType j = joinAll(items);
        if (!record && !j.is(PyType.Kind.OBJ) && !items.isEmpty()) {
            ctx.hit(Rule.TUPLE_LITERAL);
            return Code.call(rt("PyColl") + ".<" + j.java(true) + ">tuple(" + args(items) + ")", PyType.list(j));
        }
        if (items.size() >= 2 && items.size() <= 4) {
            ctx.hit(Rule.TUPLE_LITERAL);
            List<PyType> ts = new ArrayList<>();
            items.forEach(c -> ts.add(c.type()));
            return Code.call("new " + rt("PyTuple") + ".T" + items.size() + "<>(" + args(items) + ")",
                    PyType.tuple(ts));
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

    /** @return the single generator clause of a comprehension, or null (residue recorded) */
    Clause clause(Node comp) {
        List<Node> gens = comp.nodes("generators");
        if (gens.size() != 1) {
            ctx.residue("NESTED_GENERATOR", comp, gens.size() + " for-clauses", PyType.OBJ);
            return null;
        }
        Node g = gens.get(0);
        Code it = iterable(expr(g.node("iter")), g);
        PyType elem = it.type();
        Node target = g.node("target");
        Map<String, Code> scope = new HashMap<>();
        String param;
        if (target.is("Name")) {
            param = ctx.fresh(javaName(target.name()));
            scope.put(target.name(), new Code(param, elem, elem.primitive(), Code.ATOM, false));
        } else if (target.is("Tuple") && elem.is(PyType.Kind.TUPLE)
                && elem.args().size() == target.nodes("elts").size()) {
            param = ctx.fresh("e");
            List<Node> elts = target.nodes("elts");
            for (int i = 0; i < elts.size(); i++) {
                PyType ti = elem.arg(i);
                scope.put(elts.get(i).name(), new Code(param + "." + (char) ('a' + i) + "()", ti, ti.primitive(),
                        Code.ATOM, true));
            }
        } else {
            ctx.residue("COMPREHENSION_TARGET", comp, target.type() + " over " + elem, PyType.OBJ);
            return null;
        }
        ctx.push(scope);
        ctx.lambdaDepth++;
        List<String> conds = new ArrayList<>();
        for (Node c : g.nodes("ifs")) {
            conds.add(test(c).at(Code.AND + 1));
        }
        ctx.lambdaDepth--;
        ctx.pop();
        String cond = param + " -> " + (conds.isEmpty() ? "true" : String.join(" && ", conds));
        return new Clause(it.js(), param, scope, cond);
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
        PyType t = c.type();
        return switch (t.kind()) {
            case LIST, SET, GEN -> Code.atom(c.js(), t.arg(0));
            case STR -> Code.call(rt("PyComp") + ".chars(" + c.js() + ")", PyType.STR);
            case DICT -> Code.call(c.at(Code.ATOM) + ".keySet()", t.arg(0));
            case OBJ -> Code.call(rt("Py") + ".iter(" + c.js() + ")", PyType.OBJ);
            default -> ctx.residue("NOT_ITERABLE", at, t.toString(), PyType.OBJ);
        };
    }

    private Code comprehension(Node e) {
        Clause cl = clause(e);
        if (cl == null) {
            return ctx.residue("COMPREHENSION", e, e.type(), PyType.OBJ);
        }
        Code elt = inClause(cl, e.node("elt"), false);
        if (e.is("GeneratorExp")) {
            return ctx.residue("FREE_GENERATOR", e,
                    "generator outside sum/any/all/next/list/set/sorted/min/max/join", PyType.gen(elt.type()));
        }
        boolean set = e.is("SetComp");
        ctx.hit(set ? Rule.SET_COMP : Rule.LIST_COMP);
        String fnName = set ? "set" : "list";
        return Code.call(rt("PyComp") + "." + fnName + "(" + cl.source() + ", " + cl.cond() + ", " + cl.param()
                + " -> " + elt.at(Code.LAMBDA) + ")", set ? PyType.set(elt.type()) : PyType.list(elt.type()));
    }

    private Code dictComp(Node e) {
        Clause cl = clause(e);
        if (cl == null) {
            return ctx.residue("COMPREHENSION", e, e.type(), PyType.OBJ);
        }
        Code k = inClause(cl, e.node("key"), false);
        Code v = inClause(cl, e.node("value"), false);
        ctx.hit(Rule.DICT_COMP);
        return Code.call(rt("PyComp") + ".dict(" + cl.source() + ", " + cl.cond() + ", " + cl.param() + " -> "
                + k.at(Code.LAMBDA) + ", " + cl.param() + " -> " + v.at(Code.LAMBDA) + ")",
                PyType.dict(k.type(), v.type()));
    }

    private Code lambda(Node e) {
        Model.Lambda holder = ctx.model.lambda(e);
        Map<String, Code> scope = new HashMap<>();
        List<String> names = new ArrayList<>();
        for (Model.Param p : holder.params) {
            String jn = ctx.fresh(javaName(p.name));
            names.add(jn);
            scope.put(p.name, new Code(jn, p.type(), p.type().primitive(), Code.ATOM, false));
        }
        ctx.push(scope);
        ctx.lambdaDepth++;
        Code body = expr(e.node("body"));
        ctx.lambdaDepth--;
        ctx.pop();
        PyType j = PyType.join(holder.ret, body.type());
        if (!j.equals(holder.ret)) {
            holder.ret = j;
            ctx.changed = true;
        }
        ctx.hit(Rule.LAMBDA);
        String params = names.size() == 1 ? names.get(0) : "(" + String.join(", ", names) + ")";
        return new Code(params + " -> " + body.at(Code.LAMBDA), PyType.func(holder), false, Code.LAMBDA, false);
    }

    // ---- f-strings ---------------------------------------------------------------------------------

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
            if (spec != null) {
                List<Node> sv = spec.nodes("values");
                String fmt = sv.size() == 1 ? sv.get(0).strConst() : null;
                if (fmt != null && fmt.matches("\\.\\d+f") && x.type().is(PyType.Kind.FLOAT) && conv == -1) {
                    parts.add(rt("PyFloat") + ".fixed(" + x.js() + ", " + fmt.substring(1, fmt.length() - 1) + ")");
                    continue;
                }
                return ctx.residue("FORMAT_SPEC", v, fmt == null ? "dynamic spec" : fmt, PyType.STR);
            }
            if (conv == 'r') {
                parts.add(rt("Py") + ".repr(" + x.js() + ")");
            } else if (conv == -1 || conv == 's') {
                parts.add(x.type().is(PyType.Kind.STR) ? x.at(Code.ADD + 1) : rt("Py") + ".str(" + x.js() + ")");
            } else {
                return ctx.residue("FSTRING_CONVERSION", v, "!" + (char) conv, PyType.STR);
            }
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

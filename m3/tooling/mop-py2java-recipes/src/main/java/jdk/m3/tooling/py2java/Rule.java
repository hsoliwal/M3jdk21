// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

/**
 * The transpiler rule catalogue: each constant is one deterministic Python-construct -> Java-template
 * operator. The emitter records every application ({@link Report}); {@code Py2JavaCli rules} prints the
 * catalogue as TSV. Caveat codes are explained in TRANSPILE_RULES.tsv.
 *
 * @see Report
 */
enum Rule {
    MODULE_CLASS("module", "public final class <CamelModule> { private <C>() { } ... }", "-", "-"),
    MODULE_DOCSTRING("module docstring", "class Javadoc (HTML-escaped, ASCII)", "-", "-"),
    IMPORT_STDLIB("import re, json, ...", "(no code; alias table) ", "-", "-"),
    GLOBAL_CONST("NAME = expr at module level", "static final <T> NAME = <expr>;", "-", "-"),
    FUNC_DEF("def f(a, b=d): ...", "static <R> f(<A> a, <B> b) { ... } + overload per omitted default", "-",
            "DEFAULT_EVAL_ONCE"),
    FUNC_DOCSTRING("function docstring", "method Javadoc", "-", "-"),
    MAIN_GUARD("if __name__ == \"__main__\":", "public static void main(String[] args) { PySys.init(script, args); ... }",
            "PySys", "-"),
    LOCAL_DECL("x = e (first, dominating assignment)", "<T> x = <e>;", "-", "-"),
    LOCAL_HOIST("x assigned on several paths", "<T> x = <default>; ... x = <e>;", "-", "UNBOUND_LOCAL"),
    LOCAL_SNAPSHOT("closure over a reassigned local", "final <T> x$sN = x; (lambda reads x$sN)", "-", "-"),
    TUPLE_UNPACK("a, b, c = f()", "var t$N = f(); <A> a = t$N.a(); ...", "PyTuple", "-"),
    SUBSCRIPT_STORE("d[k] = v", "d.put(k, v) / l.set(i, v)", "-", "-"),
    AUG_ASSIGN("x += e", "x += e (typed) / l.addAll(e)", "-", "INT64_RANGE"),
    RETURN("return e", "return <e>;", "-", "-"),
    IF("if/elif/else", "if (<truthy>) { } else if { } else { }", "-", "-"),
    FOR_EACH("for x in xs:", "for (<T> x : <iterable>) { }", "PyComp", "SET_ORDER"),
    FOR_TUPLE("for k, v in pairs:", "for (var e$N : <pairs>) { K k = e$N.a(); V v = e$N.b(); }", "PyTuple", "-"),
    WHILE("while c:", "while (<truthy>) { }", "-", "-"),
    BREAK_CONTINUE_PASS("break / continue / pass", "break; / continue; / (nothing)", "-", "-"),
    ASSERT("assert c, msg", "if (!(<c>)) { throw new AssertionError(Py.str(msg)); }", "Py", "ASSERT_ENABLED"),
    TRY_EXCEPT_ALL("try: ... except Exception: ...", "try { } catch (RuntimeException e$N) { }", "-",
            "EXCEPT_SCOPE"),
    RAISE("raise ValueError(msg)", "throw PyError.of(\"ValueError\", Py.str(msg));", "PyError", "-"),
    EXPR_STMT("call(...) as statement", "<call>;", "-", "-"),
    CONST_STR("'text'", "\"text\" (Java escapes, ASCII source)", "-", "-"),
    CONST_INT("123", "123L (Python int -> long)", "-", "INT64_RANGE"),
    CONST_FLOAT("1.5", "repr digits as Java double literal (exact round trip)", "-", "-"),
    CONST_BOOL_NONE("True / False / None", "true / false / null", "-", "-"),
    NAME("name", "local / static field / lambda parameter", "-", "-"),
    FSTRING("f\"a{x}b\"", "\"a\" + <str(x)> + \"b\"", "Py.str / PyFloat.reprPython", "-"),
    ARITH_INT("a + b, a - b, a * b on int", "a + b (long)", "-", "INT64_RANGE"),
    ARITH_FLOAT("arithmetic with a float operand", "a + b (double; int operand widens exactly)", "-", "-"),
    STR_CONCAT("s + t", "s + t", "-", "-"),
    TRUE_DIV("a / b", "PyMath.div(a, b) (ZeroDivisionError; int/int correctly rounded)", "PyMath", "-"),
    FLOOR_DIV_MOD("a // b, a % b on int", "PyMath.floordiv / PyMath.mod (floor semantics)", "PyMath", "-"),
    SET_OPS("a | b, a & b, a - b on sets", "PyColl.union / intersection / difference", "PyColl", "SET_ORDER"),
    LIST_CONCAT("a + b on lists", "PyColl.concat(a, b)", "PyColl", "-"),
    UNARY("not x, -x, +x", "!<truthy(x)>, -x, x", "-", "-"),
    BOOL_TEST("a and b / a or b in a condition", "<truthy(a)> && <truthy(b)>", "-", "-"),
    BOOL_VALUE("a or b as a value", "PyBool.or(a, () -> b) (lazy, returns an operand)", "PyBool", "-"),
    TRUTHY("if x: (non-bool x)", "x != 0 / x != 0.0 / !x.isEmpty() / Py.truthy(x)", "Py", "-"),
    CMP_NUM("a < b, a == b on numbers", "a < b / a == b (boxed operands unboxed)", "-", "INT_FLOAT_COMPARE"),
    CMP_STR("a == b, a < b on str", "a.equals(b) / PyStr.compare(a, b) < 0", "PyStr", "-"),
    CMP_DYN("a == b on dynamic values", "Py.eq(a, b)", "Py", "-"),
    CMP_NONE("x is None / x is not None", "x == null / x != null", "-", "-"),
    IN_STR("sub in s", "s.contains(sub)", "-", "-"),
    IN_COLL("x in list/set/tuple, k in dict", "c.contains(x) / d.containsKey(k)", "-", "-"),
    IN_DYN("x in <dynamic>", "Py.contains(c, x)", "Py", "-"),
    IF_EXP("a if c else b", "<truthy(c)> ? a : b", "-", "-"),
    SUBSCRIPT("l[i], d[k], s[i], t[0]", "PyColl.getitem(l, i) / PyColl.getitem(d, k) / PyStr.getitem / t.a()",
            "PyColl / PyStr", "-"),
    SUBSCRIPT_DYN("o[k] on a dynamic value", "Py.getitem(o, k)", "Py", "-"),
    LIST_LITERAL("[a, b]", "PyColl.list(a, b)", "PyColl", "-"),
    SET_LITERAL("{a, b}", "PyColl.set(a, b)", "PyColl", "SET_ORDER"),
    DICT_LITERAL("{k: v, ...}", "PyColl.<K, V>dict().with(k, v)...", "PyColl.Dict", "-"),
    TUPLE_LITERAL("(a, b, ...)", "PyColl.tuple(...) (homogeneous) / new PyTuple.Tn<>(...)", "PyTuple", "-"),
    LIST_COMP("[e for x in xs if c]", "PyComp.list(xs, x$N -> c, x$N -> e)", "PyComp", "-"),
    SET_COMP("{e for x in xs if c}", "PyComp.set(xs, x$N -> c, x$N -> e)", "PyComp", "SET_ORDER"),
    DICT_COMP("{k: v for x in xs if c}", "PyComp.dict(xs, cond, key, value)", "PyComp", "-"),
    GEN_CONSUMER("sum/any/all/next/list/set/sorted/max/min/join over a generator",
            "PyComp.sumInt|sumFloat|any|all|next(...) (lazy, short-circuit)", "PyComp", "SUM_EMPTY_INT"),
    ENUMERATE("enumerate(xs)", "PyComp.enumerate(xs) -> PyTuple.T2<Long, T>", "PyComp", "-"),
    RANGE_ZIP("range(a, b, s) / zip(a, b)", "PyComp.range / PyComp.zip", "PyComp", "-"),
    LAMBDA("f = lambda x: e", "Function<X, R> f = x$N -> e; f(x) -> f.apply(x)", "-", "LATE_BINDING"),
    BUILTIN_LEN("len(x)", "PyStr.len(s) (code points) / PyColl.len(c) / Py.len(o)", "PyStr / PyColl", "-"),
    BUILTIN_MINMAX("min(a, b) / max(a, b) / max(xs)", "PyMath.min/max (first wins) / PyColl.max(xs)", "PyMath",
            "-"),
    BUILTIN_ROUND("round(x) / round(x, n)", "PyMath.round(x) (half-even long) / PyFloat.round(x, n)",
            "PyMath / PyFloat", "INT64_RANGE"),
    BUILTIN_ABS("abs(x)", "PyMath.abs(x)", "PyMath", "-"),
    BUILTIN_CONVERT("str(x) / int(x) / float(x) / bool(x)", "Py.str(x) / ... ", "Py", "-"),
    BUILTIN_COLLECTION("set(xs) / list(xs) / sorted(xs[, key, reverse]) / dict()",
            "PyColl.setOf / listOf / sorted (stable, code-point str order)", "PyColl", "SET_ORDER"),
    BUILTIN_SUM("sum(xs)", "PyComp.sumInt / PyComp.sumFloat (Neumaier, CPython 3.12+)", "PyComp / PyFloat",
            "SUM_EMPTY_INT"),
    PRINT("print(x)", "PySys.print(Py.str(x)) (UTF-8, platform newline)", "PySys", "-"),
    STR_METHOD("s.strip/lstrip/rstrip/split/lower/upper/casefold/startswith/endswith/replace/join/encode",
            "PyStr.<method>(s, ...)", "PyStr", "UNICODE_VERSION"),
    LIST_METHOD("l.append/extend/pop/insert/index/sort", "l.add / l.addAll / ...", "-", "-"),
    SET_METHOD("s.add/update/discard", "s.add / s.addAll / s.remove", "-", "SET_ORDER"),
    DICT_METHOD("d.get(k[, dflt]) / d.items() / keys() / values() / setdefault",
            "PyColl.get(d, k, dflt) / PyComp.items(d) / d.keySet() / d.values()", "PyColl", "-"),
    RE_COMPILE("re.compile(p[, flags])", "PyRe.compile(\"<python pattern>\", flags) (translated at class init)",
            "PyRe", "REGEX_DIALECT"),
    RE_CALL("p.findall/split/search/match/fullmatch/sub, re.findall/split(...)",
            "PyRe.findall/split/searchTest/matchTest/fullmatchTest/sub", "PyRe", "REGEX_DIALECT"),
    UNICODEDATA_NORMALIZE("unicodedata.normalize(form, s)", "PyLib.normalize(form, s)", "PyLib", "UNICODE_VERSION"),
    HASHLIB_SHA256("hashlib.sha256(b).hexdigest()", "PyLib.sha256Hex(b)", "PyLib", "-"),
    JSON_DUMPS("json.dumps(v, ensure_ascii=, sort_keys=, separators=, indent=)",
            "new PyJson(sortKeys, ensureAscii, indent, itemSep, keySep, allowNan).dumps(v)", "PyJson", "-"),
    JSON_LOADS("json.loads(s)", "PyJson.loads(s) (dynamic Object)", "PyJson", "-"),
    MATH_FN("math.log/exp/sqrt", "PyMath.log/exp/sqrt (platform libm via FFM)", "PyMath / Libm", "LIBM"),
    SYS_ARGV_EXIT("sys.argv / sys.exit(n)", "PySys.argv() / PySys.exit(n)", "PySys", "-"),
    SYS_STDIN_READ("sys.stdin.read()", "PySys.stdinRead() (UTF-8 surrogateescape, universal newlines)", "PySys", "-"),
    SYS_STDOUT_RECONFIGURE("sys.stdout.reconfigure(encoding=\"utf-8\")", "PySys.stdoutReconfigure(\"utf-8\")",
            "PySys", "-"),
    DYN_CAST("dynamic value passed where a static type is required", "Py.asStr(o) / Py.asInt(o) / Py.asFloat(o)",
            "Py", "-"),
    USER_CALL("f(a, k=v)", "f(a, v) (keywords bound to positions; omitted defaults -> overload)", "-", "-");

    final String python;
    final String java;
    final String helper;
    final String caveat;

    Rule(String python, String java, String helper, String caveat) {
        this.python = python;
        this.java = java;
        this.helper = helper;
        this.caveat = caveat;
    }

    /** @return the stable rule id, e.g. {@code R.STR_METHOD} */
    String id() {
        return "R." + name();
    }
}

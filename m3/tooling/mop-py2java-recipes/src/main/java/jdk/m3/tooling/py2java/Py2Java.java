// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The transpiler: canonical CPython AST JSON ({@code py_ast_json.py}) -> one Java 21 class per module.
 *
 * <p>Pipeline: program model (modules, imports between them, classes, nested functions) -> per-function
 * scope analysis ({@link Locals}) -> whole-program type inference by repeated dry emission until every
 * local/parameter/field/return type is stable -> final emission with rule accounting ({@link Report}).
 * Output is a pure function of the AST bytes (in program order) and the package name.
 */
public final class Py2Java {
    /** Transpiler version recorded in every generated file. */
    public static final String VERSION = "0.2.0";
    private static final int MAX_PASSES = 96;
    private static final List<String> RT_CLASSES = List.of("Py", "PyArgparse", "PyBool", "PyBytes", "PyColl", "PyComp", "PyCopy",
            "PyError", "PyFloat", "PyFormat", "PyIO", "PyJson", "PyLib", "PyMath", "PyNum", "PyObject", "PyRandom", "PyRe",
            "PyStr", "PySys", "PyTuple", "PyCell", "PyFraction");

    /**
     * Transpilation result of one module.
     *
     * @param java generated Java source (LF line ends)
     * @param className generated class simple name
     * @param report rule applications and residue
     * @param passes inference passes until the fixpoint
     */
    public record Result(String java, String className, Report report, int passes) { }

    private Py2Java() { }

    /** @return the Java translation of AST JSON {@code astJson} (a one-module program) into package {@code pkg} */
    public static Result transpile(String astJson, String pkg) {
        return transpileProgram(List.of(astJson), pkg).get(0);
    }

    /** @return the Java translations of the program's modules (same order as {@code astJsons}) */
    public static List<Result> transpileProgram(List<String> astJsons, String pkg) {
        Program program = new Program();
        List<Node> roots = new ArrayList<>();
        for (String astJson : astJsons) {
            Json.Obj doc = (Json.Obj) Json.parse(astJson);
            String format = ((Json.Str) doc.fields().get("format")).value();
            if (!"mop-py2java-ast/1".equals(format)) {
                throw new IllegalArgumentException("unsupported AST format " + format);
            }
            String name = ((Json.Str) doc.fields().get("source_name")).value();
            String sha = ((Json.Str) doc.fields().get("source_sha256")).value();
            Model model = new Model(name, sha);
            model.program = program;
            program.modules.put(model.moduleName, model);
            roots.add(new Node((Json.Obj) doc.fields().get("module")));
        }
        List<Model> models = new ArrayList<>(program.modules.values());
        Map<Model, Report> reports = new LinkedHashMap<>();
        Map<Model, List<Node>> residues = new LinkedHashMap<>();
        for (int i = 0; i < models.size(); i++) {
            Model m = models.get(i);
            reports.put(m, new Report());
            residues.put(m, build(program, m, roots.get(i)));
        }
        int passes = infer(program, reports);
        List<Result> out = new ArrayList<>();
        for (Model m : models) {
            Report r = reports.get(m);
            r.enable(true);
            String java = emit(m, r, pkg, residues.get(m));
            out.add(new Result(java, m.className, r, passes));
        }
        return out;
    }

    // ---- model -------------------------------------------------------------------------------------

    private static List<Node> build(Program program, Model model, Node module) {
        List<Node> residue = new ArrayList<>();
        List<Node> body = module.nodes("body");
        for (int i = 0; i < body.size(); i++) {
            Node s = body.get(i);
            if (i == 0 && s.is("Expr") && s.node("value").strConst() != null) {
                model.docstring = s.node("value").strConst();
            } else if (s.is("Import")) {
                for (Node a : s.nodes("names")) {
                    String n = a.str("name");
                    String as = a.str("asname") == null ? n : a.str("asname");
                    if (Model.MODULES.contains(n.split("\\.")[0])) {
                        model.imports.put(as, n);
                    } else if (program.modules.containsKey(n)) {
                        model.moduleImports.put(as, program.modules.get(n));
                    } else {
                        residue.add(s);
                    }
                }
            } else if (s.is("ImportFrom")) {
                String mod = s.str("module");
                if ("__future__".equals(mod) || "typing".equals(mod)) {
                    continue;
                }
                for (Node a : s.nodes("names")) {
                    String n = a.str("name");
                    String as = a.str("asname") == null ? n : a.str("asname");
                    if (mod != null && Model.MODULES.contains(mod.split("\\.")[0])) {
                        model.stdFromImports.put(as, mod + "." + n);
                    } else if (mod != null && program.modules.containsKey(mod)) {
                        model.fromImports.put(as, new Model.Imported(program.modules.get(mod), n));
                    } else {
                        residue.add(s);
                        break;
                    }
                }
            } else if (s.is("Assign") && s.nodes("targets").size() == 1 && s.nodes("targets").get(0).is("Name")) {
                Model.Global g = new Model.Global(s.nodes("targets").get(0).name(), s.node("value"));
                Node v = s.node("value");
                if (v.is("Call") && v.node("func").is("Attribute") && "compile".equals(v.node("func").str("attr"))
                        && !v.nodes("args").isEmpty()) {
                    g.regex = v.nodes("args").get(0).strConst();
                }
                model.globals.put(g.name, g);
            } else if (s.is("AnnAssign") && s.node("target").is("Name") && s.node("value") != null) {
                Model.Global g = new Model.Global(s.node("target").name(), s.node("value"));
                model.globals.put(g.name, g);
            } else if (s.is("FunctionDef")) {
                Model.Fn fn = function(s, residue, model, null, null);
                model.functions.put(fn.name, fn);
            } else if (s.is("ClassDef")) {
                Model.Cls cls = cls(s, residue, model);
                if (cls != null) {
                    model.classes.put(cls.name, cls);
                }
            } else if (isMainGuard(s)) {
                model.hasMain = true;
                model.mainBody.add(s);
            } else {
                residue.add(s);
            }
        }
        localImports(model, module);
        if (model.hasMain) {
            model.main = mainFn(model, residue);
        }
        return residue;
    }

    /** Registers stdlib {@code import m} statements found inside functions / the main block as module aliases. */
    private static void localImports(Model model, Node n) {
        if (n.is("Import") && n.line() > 0) {
            for (Node a : n.nodes("names")) {
                String name = a.str("name");
                String as = a.str("asname") == null ? name : a.str("asname");
                if (Model.MODULES.contains(name.split("\\.")[0]) && !model.globals.containsKey(as)
                        && !model.functions.containsKey(as)) {
                    model.imports.putIfAbsent(as, name);
                }
            }
        }
        for (Json v : n.obj().fields().values()) {
            if (v instanceof Json.Obj o && o.fields().containsKey("_t")) {
                localImports(model, new Node(o));
            } else if (v instanceof Json.Arr arr) {
                for (Json j : arr.items()) {
                    if (j instanceof Json.Obj o && o.fields().containsKey("_t")) {
                        localImports(model, new Node(o));
                    }
                }
            }
        }
    }

    private static boolean isMainGuard(Node s) {
        if (!s.is("If") || !s.node("test").is("Compare")) {
            return false;
        }
        Node t = s.node("test");
        return "__name__".equals(t.node("left").name()) && t.nodes("comparators").size() == 1
                && "__main__".equals(t.nodes("comparators").get(0).strConst()) && s.nodes("orelse").isEmpty();
    }

    private static Model.Fn function(Node s, List<Node> residue, Model model, Model.Cls owner, Model.Fn outer) {
        Model.Fn fn = new Model.Fn(s.str("name"), s);
        fn.module = model;
        fn.owner = owner;
        fn.outer = outer;
        Node args = s.node("args");
        List<Node> params = new ArrayList<>(args.nodes("posonlyargs"));
        params.addAll(args.nodes("args"));
        List<Node> defaults = args.nodes("defaults");
        int firstDefault = params.size() - defaults.size();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < params.size(); i++) {
            String pn = params.get(i).str("arg");
            names.add(pn);
            if (owner != null && i == 0) {
                continue;
            }
            fn.params.add(new Model.Param(pn, i >= firstDefault ? defaults.get(i - firstDefault) : null));
        }
        List<Node> kwonly = args.nodes("kwonlyargs");
        List<Node> kwDefaults = args.nodes("kw_defaults");
        for (int i = 0; i < kwonly.size(); i++) {
            Model.Param kp = new Model.Param(kwonly.get(i).str("arg"), i < kwDefaults.size() ? kwDefaults.get(i) : null);
            kp.kwOnly = true;
            fn.params.add(kp);
            names.add(kp.name);
        }
        if (args.node("vararg") != null) {
            Model.Param va = new Model.Param(args.node("vararg").str("arg"), null);
            va.vararg = true;
            fn.params.add(va);
            names.add(va.name);
        }
        boolean knownDecorators = s.nodes("decorator_list").stream().allMatch(d -> d.is("Name")
                && ("staticmethod".equals(d.name()) || owner != null && "property".equals(d.name())));
        if (args.node("kwarg") != null || !knownDecorators) {
            residue.add(s);
        }
        Node ret = s.node("returns");
        fn.returnsNoneAnnotated = ret != null && ret.is("Constant") && ret.raw("value") instanceof Json.Null;
        fn.scope = new Locals(s, names);
        nested(fn, residue, model);
        return fn;
    }

    private static void nested(Model.Fn fn, List<Node> residue, Model model) {
        for (Map.Entry<String, Node> e : fn.scope.nestedDefs.entrySet()) {
            Model.Fn inner = function(e.getValue(), residue, model, null, fn);
            Set<String> free = new LinkedHashSet<>(fn.scope.nestedFreeNames(e.getKey()));
            for (String n : free) {
                boolean outerLocal = fn.scope.isLocal(n) && !(fn.owner != null && "self".equals(n))
                        || fn.captured.contains(n);
                if (outerLocal && !fn.scope.nestedDefs.containsKey(n) && !inner.scope.isLocal(n)) {
                    inner.captured.add(n);
                }
            }
            fn.nested.put(inner.name, inner);
        }
    }

    private static Model.Cls cls(Node s, List<Node> residue, Model model) {
        String name = s.str("name");
        List<Node> decos = s.nodes("decorator_list");
        List<Node> bases = s.nodes("bases");
        boolean dataclass = decos.size() == 1 && (decos.get(0).is("Name") && "dataclass".equals(decos.get(0).name())
                || decos.get(0).is("Call") && decos.get(0).node("func").is("Name")
                && "dataclass".equals(decos.get(0).node("func").name()));
        List<Node> body = s.nodes("body");
        boolean onlyDoc = body.stream().allMatch(x -> x.is("Pass") || x.is("Expr") && x.node("value").strConst() != null);
        Model.ClsKind kind;
        if (dataclass && bases.isEmpty()) {
            kind = Model.ClsKind.DATACLASS;
        } else if (decos.isEmpty() && bases.size() == 1 && bases.get(0).is("Name") && onlyDoc) {
            kind = Model.ClsKind.EXCEPTION;
        } else if (decos.isEmpty() && (bases.isEmpty() || bases.size() == 1 && bases.get(0).is("Name")
                && "object".equals(bases.get(0).name()))) {
            kind = Model.ClsKind.PLAIN;
        } else {
            residue.add(s);
            return null;
        }
        Model.Cls cls = new Model.Cls(name, s, kind);
        cls.module = model;
        if (kind == Model.ClsKind.EXCEPTION) {
            cls.bases.add(bases.get(0).name());
            return cls;
        }
        if (kind == Model.ClsKind.DATACLASS && decos.get(0).is("Call")) {
            for (Node k : decos.get(0).nodes("keywords")) {
                if ("frozen".equals(k.str("arg")) && k.node("value").raw("value") instanceof Json.Bool b) {
                    cls.frozen = b.value();
                }
            }
        }
        for (Node x : body) {
            if (x.is("FunctionDef")) {
                Model.Fn m = function(x, residue, model, cls, null);
                if (x.nodes("decorator_list").stream().anyMatch(d -> d.is("Name") && "property".equals(d.name()))) {
                    cls.properties.add(m.name);
                }
                if ("__init__".equals(m.name)) {
                    cls.init = m;
                } else {
                    cls.methods.put(m.name, m);
                }
            } else if (x.is("AnnAssign") && kind == Model.ClsKind.DATACLASS && x.node("target").is("Name")) {
                cls.dataFields.add(new Model.Param(x.node("target").name(), dataDefault(x.node("value"))));
            } else if (!(x.is("Pass") || x.is("Expr") && x.node("value").strConst() != null)) {
                residue.add(x);
            }
        }
        return cls;
    }

    /** @return the default expression of a dataclass field ({@code field(default_factory=f)} -> {@code f()}) */
    private static Node dataDefault(Node v) {
        if (v == null) {
            return null;
        }
        if (v.is("Call") && v.node("func").is("Name") && "field".equals(v.node("func").name())) {
            for (Node k : v.nodes("keywords")) {
                if ("default_factory".equals(k.str("arg"))) {
                    Map<String, Json> call = new LinkedHashMap<>();
                    call.put("_t", new Json.Str("Call"));
                    call.put("func", k.node("value").obj());
                    call.put("args", new Json.Arr(List.of()));
                    call.put("keywords", new Json.Arr(List.of()));
                    call.put("_lineno", v.raw("_lineno"));
                    call.put("_col_offset", v.raw("_col_offset"));
                    return new Node(new Json.Obj(call));
                }
                if ("default".equals(k.str("arg"))) {
                    return k.node("value");
                }
            }
        }
        return v;
    }

    private static Model.Fn mainFn(Model model, List<Node> residue) {
        Node guard = model.mainBody.get(0);
        Model.Fn fn = new Model.Fn("main", guard);
        fn.module = model;
        fn.returnsNoneAnnotated = true;
        fn.scope = new Locals(guard, List.of());
        nested(fn, residue, model);
        return fn;
    }

    // ---- inference ---------------------------------------------------------------------------------

    private static List<Model.Fn> allFunctions(Model m) {
        List<Model.Fn> out = new ArrayList<>();
        for (Model.Fn fn : m.functions.values()) {
            addWithNested(fn, out);
        }
        for (Model.Cls c : m.classes.values()) {
            if (c.init != null) {
                addWithNested(c.init, out);
            }
            c.methods.values().forEach(fn -> addWithNested(fn, out));
        }
        if (m.main != null) {
            addWithNested(m.main, out);
        }
        return out;
    }

    private static void addWithNested(Model.Fn fn, List<Model.Fn> out) {
        out.add(fn);
        fn.nested.values().forEach(n -> addWithNested(n, out));
    }

    private static int infer(Program program, Map<Model, Report> reports) {
        boolean promoted = false;
        for (int pass = 1; pass <= MAX_PASSES; pass++) {
            boolean changed = false;
            for (Model model : program.modules.values()) {
                Report report = reports.get(model);
                Ctx mctx = new Ctx(model, null, report, true, new TreeSet<>());
                Emit mem = new Emit(mctx);
                for (Model.Global g : model.globals.values()) {
                    PyType j = PyType.join(g.type, mem.expr(g.value).type());
                    if (!j.equals(g.type)) {
                        g.type = j;
                        changed = true;
                    }
                }
                for (Model.Fn fn : allFunctions(model)) {
                    for (Model.Param p : fn.params) {
                        if (p.dflt != null && p.accept(mem.expr(p.dflt).type())) {
                            changed = true;
                        }
                    }
                }
                for (Model.Cls c : model.classes.values()) {
                    for (Model.Param p : c.dataFields) {
                        if (p.dflt != null && p.accept(mem.expr(p.dflt).type())) {
                            changed = true;
                        }
                    }
                }
                changed |= mctx.changed;
                for (Model.Fn fn : allFunctions(model)) {
                    Ctx ctx = new Ctx(model, fn, report, true, new TreeSet<>());
                    new Stmts(new Emit(ctx)).block(fn.def.nodes("body"), 2);
                    changed |= ctx.changed;
                }
            }
            if (!changed && !promoted && promoteUnknown(program)) {
                promoted = true;
                continue;
            }
            if (!changed) {
                return pass;
            }
        }
        throw new IllegalStateException("type inference did not converge in " + MAX_PASSES + " passes");
    }

    /**
     * After the first fixpoint, a parameter (or lambda parameter) that no call site typed statically only
     * receives dynamic values: it becomes OBJ and inference runs to a new fixpoint (dynamic flow made explicit).
     */
    private static boolean promoteUnknown(Program program) {
        boolean any = false;
        for (Model model : program.modules.values()) {
            for (Model.Fn fn : allFunctions(model)) {
                for (Model.Param p : fn.params) {
                    if (p.concrete.is(PyType.Kind.BOTTOM)) {
                        p.concrete = PyType.OBJ;
                        any = true;
                    }
                }
            }
            for (Model.Lambda l : model.lambdas.values()) {
                for (Model.Param p : l.find().params) {
                    if (p.concrete.is(PyType.Kind.BOTTOM)) {
                        p.concrete = PyType.OBJ;
                        any = true;
                    }
                }
            }
        }
        return any;
    }

    // ---- emission ----------------------------------------------------------------------------------

    private static String emit(Model model, Report report, String pkg, List<Node> moduleResidue) {
        TreeSet<String> imports = new TreeSet<>();
        List<String> body = new ArrayList<>();
        Ctx mctx = new Ctx(model, null, report, false, imports);
        Emit mem = new Emit(mctx);
        mctx.hit(Rule.MODULE_CLASS);
        if (!model.imports.isEmpty() || !model.stdFromImports.isEmpty()) {
            mctx.hit(Rule.IMPORT_STDLIB);
        }
        if (!model.fromImports.isEmpty() || !model.moduleImports.isEmpty()) {
            mctx.hit(Rule.PROGRAM_IMPORT);
        }
        for (Node r : moduleResidue) {
            Code c = mctx.residue("MODULE_STATEMENT", r, r.type(), PyType.NONE);
            body.add("    // RESIDUE: " + c.js());
        }
        for (Model.Global g : model.globals.values()) {
            Code v = mem.to(mem.expr(g.value), g.type);
            mctx.hit(Rule.GLOBAL_CONST);
            String vis = g.name.startsWith("_") ? "static final " : "public static final ";
            PyType t = g.type.is(PyType.Kind.BOTTOM) || g.type.is(PyType.Kind.NONE) ? PyType.OBJ : g.type;
            body.add("    " + vis + t.java(false) + " " + Emit.javaName(g.name) + " = " + v.js() + ";");
        }
        if (!model.globals.isEmpty()) {
            body.add("");
        }
        body.add("    private " + model.className + "() {");
        body.add("    }");
        for (Model.Cls c : model.classes.values()) {
            body.add("");
            body.addAll(Classes.emit(model, report, imports, c));
        }
        for (Model.Fn fn : model.functions.values()) {
            body.add("");
            body.addAll(function(model, report, imports, fn, 1));
        }
        if (model.hasMain) {
            body.add("");
            body.addAll(main(model, report, imports));
        }
        List<String> out = new ArrayList<>();
        out.add("// SPDX-License-Identifier: Apache-2.0");
        out.add("// Generated by mop-py2java-recipes " + VERSION + " from " + model.sourceName + " (sha256 "
                + model.sourceSha256 + ").");
        out.add("// Do not edit: regenerate with jdk.m3.tooling.py2java.Py2JavaCli.");
        out.add("package " + pkg + ";");
        out.add("");
        String text = String.join("\n", body);
        imports.removeIf(i -> i.startsWith(Emit.RT));
        imports.addAll(javaUtilImports(text));
        String group = null;
        for (String imp : imports) {
            String g = imp.startsWith("java.") ? "java" : "other";
            if (group != null && !group.equals(g)) {
                out.add("");
            }
            group = g;
            out.add("import " + imp + ";");
        }
        if (!imports.isEmpty()) {
            out.add("");
        }
        if (model.docstring != null) {
            mctx.hit(Rule.MODULE_DOCSTRING);
            out.addAll(javadoc(model.docstring, 0));
        }
        out.add("public final class " + model.className + " {");
        out.addAll(body);
        out.add("}");
        return String.join("\n", out) + "\n";
    }

    private static List<String> javaUtilImports(String text) {
        String code = text.replaceAll("\"(?:[^\"\\\\]|\\\\.)*\"", "\"\"");
        List<String> out = new ArrayList<>();
        for (String[] p : new String[][] {{"List", "java.util.List"}, {"Map", "java.util.Map"},
                {"Set", "java.util.Set"}}) {
            Matcher m = Pattern.compile("(?<![\\w.])" + p[0] + "\\b").matcher(code);
            if (m.find()) {
                out.add(p[1]);
            }
        }
        for (String rt : RT_CLASSES) {
            if (Pattern.compile("(?<![\\w.$])" + rt + "\\b(?![$])").matcher(code).find()) {
                out.add(Emit.RT + rt);
            }
        }
        return out;
    }

    /** @return the Java method(s) of function {@code fn} (with overloads and lifted nested functions) */
    static List<String> function(Model model, Report report, TreeSet<String> imports, Model.Fn fn, int depth) {
        Ctx ctx = new Ctx(model, fn, report, false, imports);
        Emit em = new Emit(ctx);
        ctx.hit(Rule.FUNC_DEF);
        String pad = "    ".repeat(depth);
        List<String> out = new ArrayList<>();
        List<Node> body = fn.def.nodes("body");
        if (!body.isEmpty() && body.get(0).is("Expr") && body.get(0).node("value").strConst() != null) {
            ctx.hit(Rule.FUNC_DOCSTRING);
            out.addAll(javadoc(body.get(0).node("value").strConst(), depth));
        }
        boolean method = fn.owner != null;
        String vis = method ? "" : fn.outer != null || fn.name.startsWith("_") ? "static " : "public static ";
        PyType r = fn.returnType();
        String rt = r.is(PyType.Kind.NONE) ? "void" : r.java(false);
        List<String> params = new ArrayList<>();
        for (String cap : fn.captured) {
            params.add(captureDecl(fn, cap));
        }
        for (Model.Param p : fn.params) {
            params.add(paramType(p).java(false) + " " + Emit.javaName(p.name));
        }
        String jname = fn.outer != null ? Calls.liftedName(fn) : fn.javaName;
        out.add(pad + vis + rt + " " + jname + "(" + String.join(", ", params) + ") {");
        out.addAll(hoisted(fn, depth + 1));
        out.addAll(new Stmts(em).block(body, depth + 1));
        out.add(pad + "}");
        out.addAll(overloads(model, report, imports, fn, vis, rt, jname, depth));
        for (Model.Fn inner : fn.nested.values()) {
            out.add("");
            out.addAll(function(model, report, imports, inner, depth));
        }
        return out;
    }

    private static String captureDecl(Model.Fn fn, String cap) {
        PyType t = fn.capturedType(cap);
        if (fn.isCell(cap)) {
            t = t.is(PyType.Kind.NONE) || t.is(PyType.Kind.BOTTOM) ? PyType.OBJ : t;
            return "PyCell<" + t.java(true) + "> " + Emit.javaName(cap);
        }
        return t.java(false) + " " + Emit.javaName(cap);
    }

    static PyType paramType(Model.Param p) {
        PyType t = p.type();
        return t.is(PyType.Kind.NONE) ? PyType.OBJ : t;
    }

    private static List<String> hoisted(Model.Fn fn, int depth) {
        List<String> out = new ArrayList<>();
        fn.scope.decls.forEach((name, d) -> {
            if (fn.scope.cells.contains(name)) {
                PyType t = fn.locals.getOrDefault(name, PyType.OBJ);
                t = t.is(PyType.Kind.NONE) || t.is(PyType.Kind.BOTTOM) ? PyType.OBJ : t;
                out.add("    ".repeat(depth) + "final PyCell<" + t.java(true) + "> " + Emit.javaName(name)
                        + " = new PyCell<>(" + (t.primitive() ? t.javaDefault() : "null") + ");");
                return;
            }
            if (d.mode() == Locals.Mode.HOISTED) {
                PyType t = fn.locals.getOrDefault(name, PyType.OBJ);
                if (t.is(PyType.Kind.NONE) || t.is(PyType.Kind.BOTTOM)) {
                    t = PyType.OBJ;
                }
                out.add("    ".repeat(depth) + t.java(false) + " " + Emit.javaName(name) + " = " + t.javaDefault() + ";");
            }
        });
        return out;
    }

    private static List<String> overloads(Model model, Report report, TreeSet<String> imports, Model.Fn fn, String vis,
            String rt, String jname, int depth) {
        List<String> out = new ArrayList<>();
        String pad = "    ".repeat(depth);
        int required = (int) fn.params.stream().filter(p -> p.dflt == null && !p.vararg).count();
        boolean va = fn.params.stream().anyMatch(p -> p.vararg);
        int fixed = fn.params.size() - (va ? 1 : 0);
        for (int k = required; k < fixed; k++) {
            Ctx ctx = new Ctx(model, null, report, false, imports);
            Emit em = new Emit(ctx);
            List<String> decl = new ArrayList<>();
            List<String> call = new ArrayList<>();
            for (String cap : fn.captured) {
                decl.add(captureDecl(fn, cap));
                call.add(Emit.javaName(cap));
            }
            for (int i = 0; i < fixed; i++) {
                Model.Param p = fn.params.get(i);
                if (i < k) {
                    decl.add(paramType(p).java(false) + " " + Emit.javaName(p.name));
                    call.add(Emit.javaName(p.name));
                } else {
                    Code dv = em.expr(p.dflt);
                    call.add(dv.type().is(PyType.Kind.NONE) && !paramType(p).primitive()
                            ? "(" + paramType(p).java(true) + ") null" : em.to(dv, paramType(p)).js());
                }
            }
            if (va) {
                call.add(em.rt("PyColl") + ".list()");
            }
            ctx.hit(Rule.FUNC_DEF);
            out.add("");
            out.add(pad + vis + rt + " " + jname + "(" + String.join(", ", decl) + ") {");
            out.add(pad + "    " + (rt.equals("void") ? "" : "return ") + jname + "(" + String.join(", ", call) + ");");
            out.add(pad + "}");
        }
        return out;
    }

    private static List<String> main(Model model, Report report, TreeSet<String> imports) {
        Model.Fn fn = model.main;
        Ctx ctx = new Ctx(model, fn, report, false, imports);
        Emit em = new Emit(ctx);
        ctx.hit(Rule.MAIN_GUARD);
        List<String> out = new ArrayList<>();
        out.add("    public static void main(String[] args) {");
        out.add("        " + em.rt("PySys") + ".init(" + Emit.lit(model.sourceName) + ", args);");
        out.addAll(hoisted(fn, 2));
        out.add("        try {");
        out.addAll(new Stmts(em).block(fn.def.nodes("body"), 3));
        out.add("        } catch (RuntimeException ex$main) {");
        out.add("            " + em.rt("PyError") + ".uncaught(ex$main);");
        out.add("        }");
        out.add("    }");
        for (Model.Fn inner : fn.nested.values()) {
            out.add("");
            out.addAll(function(model, report, imports, inner, 1));
        }
        return out;
    }

    /** @return {@code doc} as a Javadoc block: cleandoc'd, HTML-escaped, ASCII only */
    static List<String> javadoc(String doc, int depth) {
        String pad = "    ".repeat(depth);
        List<String> lines = cleandoc(doc);
        List<String> out = new ArrayList<>();
        out.add(pad + "/**");
        for (String l : lines) {
            String esc = escapeDoc(l);
            out.add(esc.isEmpty() ? pad + " *" : pad + " * " + esc);
        }
        out.add(pad + " */");
        return out;
    }

    private static List<String> cleandoc(String doc) {
        String[] raw = doc.replace("\t", "        ").split("\n", -1);
        int indent = Integer.MAX_VALUE;
        for (int i = 1; i < raw.length; i++) {
            String l = raw[i];
            int lead = l.length() - l.stripLeading().length();
            if (!l.isBlank()) {
                indent = Math.min(indent, lead);
            }
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            String l = i == 0 ? raw[i].strip() : raw[i].length() >= indent && indent != Integer.MAX_VALUE
                    ? raw[i].substring(indent) : raw[i].strip();
            out.add(l.stripTrailing());
        }
        while (!out.isEmpty() && out.get(0).isEmpty()) {
            out.remove(0);
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    private static String escapeDoc(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(cp -> {
            switch (cp) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '@' -> b.append("&#64;");
                case '\\' -> b.append("&#92;");
                case '/' -> b.append(b.length() > 0 && b.charAt(b.length() - 1) == '*' ? "&#47;" : "/");
                default -> {
                    if (cp < 0x20 || cp >= 0x7f) {
                        b.append("&#x").append(Integer.toHexString(cp).toUpperCase()).append(';');
                    } else {
                        b.appendCodePoint(cp);
                    }
                }
            }
        });
        return b.toString();
    }
}

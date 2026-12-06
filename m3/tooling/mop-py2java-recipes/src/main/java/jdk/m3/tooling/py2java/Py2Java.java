// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The transpiler: canonical CPython AST JSON ({@code py_ast_json.py}) -> one Java 21 class.
 *
 * <p>Pipeline: module model -> per-function scope analysis ({@link Locals}) -> type inference by
 * repeated dry emission until every local/parameter/return type is stable -> final emission with rule
 * accounting ({@link Report}). Output is a pure function of the AST bytes and the package name.
 */
public final class Py2Java {
    /** Transpiler version recorded in every generated file. */
    public static final String VERSION = "0.1.0";
    private static final int MAX_PASSES = 64;
    private static final List<String> RT_CLASSES = List.of("Py", "PyBool", "PyColl", "PyComp", "PyError", "PyFloat",
            "PyJson", "PyLib", "PyMath", "PyRe", "PyStr", "PySys", "PyTuple");

    /**
     * Transpilation result.
     *
     * @param java generated Java source (LF line ends)
     * @param className generated class simple name
     * @param report rule applications and residue
     * @param passes inference passes until the fixpoint
     */
    public record Result(String java, String className, Report report, int passes) { }

    private Py2Java() { }

    /** @return the Java translation of AST JSON {@code astJson} into package {@code pkg} */
    public static Result transpile(String astJson, String pkg) {
        Json.Obj doc = (Json.Obj) Json.parse(astJson);
        String format = ((Json.Str) doc.fields().get("format")).value();
        if (!"mop-py2java-ast/1".equals(format)) {
            throw new IllegalArgumentException("unsupported AST format " + format);
        }
        String name = ((Json.Str) doc.fields().get("source_name")).value();
        String sha = ((Json.Str) doc.fields().get("source_sha256")).value();
        Node module = new Node((Json.Obj) doc.fields().get("module"));
        Model model = new Model(name, sha);
        Report report = new Report();
        List<Node> moduleResidue = build(model, module);
        if (model.hasMain) {
            model.main = mainFn(model);
        }
        int passes = infer(model, report);
        report.enable(true);
        String java = emit(model, report, pkg, moduleResidue);
        return new Result(java, model.className, report, passes);
    }

    // ---- model -------------------------------------------------------------------------------------

    private static List<Node> build(Model model, Node module) {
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
                    if (Model.MODULES.contains(n)) {
                        model.imports.put(as, n);
                    } else {
                        residue.add(s);
                    }
                }
            } else if (s.is("ImportFrom") && "__future__".equals(s.str("module"))) {
                continue;
            } else if (s.is("Assign") && s.nodes("targets").size() == 1 && s.nodes("targets").get(0).is("Name")) {
                Model.Global g = new Model.Global(s.nodes("targets").get(0).name(), s.node("value"));
                Node v = s.node("value");
                if (v.is("Call") && v.node("func").is("Attribute") && "compile".equals(v.node("func").str("attr"))
                        && !v.nodes("args").isEmpty()) {
                    g.regex = v.nodes("args").get(0).strConst();
                }
                model.globals.put(g.name, g);
            } else if (s.is("FunctionDef")) {
                Model.Fn fn = function(s, residue);
                model.functions.put(fn.name, fn);
            } else if (isMainGuard(s)) {
                model.hasMain = true;
                model.mainBody.add(s);
            } else {
                residue.add(s);
            }
        }
        return residue;
    }

    private static boolean isMainGuard(Node s) {
        if (!s.is("If") || !s.node("test").is("Compare")) {
            return false;
        }
        Node t = s.node("test");
        return "__name__".equals(t.node("left").name()) && t.nodes("comparators").size() == 1
                && "__main__".equals(t.nodes("comparators").get(0).strConst()) && s.nodes("orelse").isEmpty();
    }

    private static Model.Fn function(Node s, List<Node> residue) {
        Model.Fn fn = new Model.Fn(s.str("name"), s);
        Node args = s.node("args");
        List<Node> params = new ArrayList<>(args.nodes("posonlyargs"));
        params.addAll(args.nodes("args"));
        List<Node> defaults = args.nodes("defaults");
        int firstDefault = params.size() - defaults.size();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < params.size(); i++) {
            String pn = params.get(i).str("arg");
            fn.params.add(new Model.Param(pn, i >= firstDefault ? defaults.get(i - firstDefault) : null));
            names.add(pn);
        }
        if (args.node("vararg") != null || args.node("kwarg") != null || !args.nodes("kwonlyargs").isEmpty()
                || !s.nodes("decorator_list").isEmpty()) {
            residue.add(s);
        }
        Node ret = s.node("returns");
        fn.returnsNoneAnnotated = ret != null && ret.is("Constant") && ret.raw("value") instanceof Json.Null;
        fn.scope = new Locals(s, names);
        return fn;
    }

    private static Model.Fn mainFn(Model model) {
        Node guard = model.mainBody.get(0);
        Model.Fn fn = new Model.Fn("main", guard);
        fn.returnsNoneAnnotated = true;
        fn.scope = new Locals(guard, List.of());
        return fn;
    }

    // ---- inference ---------------------------------------------------------------------------------

    private static int infer(Model model, Report report) {
        Model.Fn main = model.main;
        for (int pass = 1; pass <= MAX_PASSES; pass++) {
            boolean changed = false;
            Ctx mctx = new Ctx(model, null, report, true, new TreeSet<>());
            Emit mem = new Emit(mctx);
            for (Model.Global g : model.globals.values()) {
                PyType j = PyType.join(g.type, mem.expr(g.value).type());
                if (!j.equals(g.type)) {
                    g.type = j;
                    changed = true;
                }
            }
            for (Model.Fn fn : model.functions.values()) {
                for (Model.Param p : fn.params) {
                    if (p.dflt != null && p.accept(mem.expr(p.dflt).type())) {
                        changed = true;
                    }
                }
            }
            changed |= mctx.changed;
            List<Model.Fn> all = new ArrayList<>(model.functions.values());
            if (main != null) {
                all.add(main);
            }
            for (Model.Fn fn : all) {
                Ctx ctx = new Ctx(model, fn, report, true, new TreeSet<>());
                new Stmts(new Emit(ctx)).block(fn.def.nodes("body"), 2);
                changed |= ctx.changed;
            }
            if (!changed) {
                return pass;
            }
        }
        throw new IllegalStateException("type inference did not converge in " + MAX_PASSES + " passes");
    }

    // ---- emission ----------------------------------------------------------------------------------

    private static String emit(Model model, Report report, String pkg, List<Node> moduleResidue) {
        TreeSet<String> imports = new TreeSet<>();
        List<String> body = new ArrayList<>();
        Ctx mctx = new Ctx(model, null, report, false, imports);
        Emit mem = new Emit(mctx);
        mctx.hit(Rule.MODULE_CLASS);
        if (!model.imports.isEmpty()) {
            mctx.hit(Rule.IMPORT_STDLIB);
        }
        for (Node r : moduleResidue) {
            Code c = mctx.residue("MODULE_STATEMENT", r, r.type(), PyType.NONE);
            body.add("    // RESIDUE: " + c.js());
        }
        for (Model.Global g : model.globals.values()) {
            Code v = mem.expr(g.value);
            mctx.hit(Rule.GLOBAL_CONST);
            String vis = g.name.startsWith("_") ? "private" : "public";
            body.add("    " + vis + " static final " + g.type.java(false) + " " + Emit.javaName(g.name) + " = " + v.js()
                    + ";");
        }
        if (!model.globals.isEmpty()) {
            body.add("");
        }
        body.add("    private " + model.className + "() {");
        body.add("    }");
        for (Model.Fn fn : model.functions.values()) {
            body.add("");
            body.addAll(function(model, report, imports, fn));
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
        for (String imp : javaUtilImports(text)) {
            imports.add(imp);
        }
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
        List<String> out = new ArrayList<>();
        for (String[] p : new String[][] {{"List", "java.util.List"}, {"Map", "java.util.Map"},
                {"Set", "java.util.Set"}, {"Pattern", "java.util.regex.Pattern"}}) {
            Matcher m = Pattern.compile("(?<![\\w.\"])" + p[0] + "\\b(?!\")").matcher(text);
            if (m.find()) {
                out.add(p[1]);
            }
        }
        for (String rt : RT_CLASSES) {
            if (Pattern.compile("(?<![\\w.\"])" + rt + "\\.").matcher(text).find()) {
                out.add(Emit.RT + rt);
            }
        }
        return out;
    }

    private static List<String> function(Model model, Report report, TreeSet<String> imports, Model.Fn fn) {
        Ctx ctx = new Ctx(model, fn, report, false, imports);
        Emit em = new Emit(ctx);
        ctx.hit(Rule.FUNC_DEF);
        List<String> out = new ArrayList<>();
        List<Node> body = fn.def.nodes("body");
        if (!body.isEmpty() && body.get(0).is("Expr") && body.get(0).node("value").strConst() != null) {
            ctx.hit(Rule.FUNC_DOCSTRING);
            out.addAll(javadoc(body.get(0).node("value").strConst(), 1));
        }
        String vis = fn.name.startsWith("_") ? "static" : "public static";
        PyType r = fn.returnType();
        String rt = r.is(PyType.Kind.NONE) ? "void" : r.java(false);
        List<String> params = new ArrayList<>();
        for (Model.Param p : fn.params) {
            params.add(p.type().java(false) + " " + Emit.javaName(p.name));
        }
        out.add("    " + vis + " " + rt + " " + Emit.javaName(fn.name) + "(" + String.join(", ", params) + ") {");
        out.addAll(hoisted(fn));
        out.addAll(new Stmts(em).block(body, 2));
        out.add("    }");
        out.addAll(overloads(model, report, imports, fn, vis, rt));
        return out;
    }

    private static List<String> hoisted(Model.Fn fn) {
        List<String> out = new ArrayList<>();
        fn.scope.decls.forEach((name, d) -> {
            if (d.mode() == Locals.Mode.HOISTED) {
                PyType t = fn.locals.getOrDefault(name, PyType.OBJ);
                out.add("        " + t.java(false) + " " + Emit.javaName(name) + " = " + t.javaDefault() + ";");
            }
        });
        return out;
    }

    private static List<String> overloads(Model model, Report report, TreeSet<String> imports, Model.Fn fn,
            String vis, String rt) {
        List<String> out = new ArrayList<>();
        int required = (int) fn.params.stream().filter(p -> p.dflt == null).count();
        for (int k = required; k < fn.params.size(); k++) {
            Ctx ctx = new Ctx(model, null, report, false, imports);
            Emit em = new Emit(ctx);
            List<String> decl = new ArrayList<>();
            List<String> call = new ArrayList<>();
            for (int i = 0; i < fn.params.size(); i++) {
                Model.Param p = fn.params.get(i);
                if (i < k) {
                    decl.add(p.type().java(false) + " " + Emit.javaName(p.name));
                    call.add(Emit.javaName(p.name));
                } else {
                    call.add(em.expr(p.dflt).js());
                }
            }
            ctx.hit(Rule.FUNC_DEF);
            out.add("");
            out.add("    " + vis + " " + rt + " " + Emit.javaName(fn.name) + "(" + String.join(", ", decl) + ") {");
            out.add("        " + (rt.equals("void") ? "" : "return ") + Emit.javaName(fn.name) + "("
                    + String.join(", ", call) + ");");
            out.add("    }");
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
        out.addAll(hoisted(fn));
        out.addAll(new Stmts(em).block(fn.def.nodes("body"), 2));
        out.add("    }");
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

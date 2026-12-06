// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Class rules: plain classes, {@code @dataclass} records and exception subclasses as static nested classes. */
final class Classes {
    private Classes() { }

    static List<String> emit(Model model, Report report, TreeSet<String> imports, Model.Cls c) {
        List<String> out = new ArrayList<>();
        Ctx ctx = new Ctx(model, null, report, false, imports);
        Emit em = new Emit(ctx);
        Node doc = c.def.nodes("body").isEmpty() ? null : c.def.nodes("body").get(0);
        if (doc != null && doc.is("Expr") && doc.node("value").strConst() != null) {
            out.addAll(Py2Java.javadoc(doc.node("value").strConst(), 1));
        }
        if (c.kind == Model.ClsKind.EXCEPTION) {
            ctx.hit(Rule.EXCEPT_TYPED);
            out.add("    // Python exception class " + c.name + "(" + String.join(", ", c.bases)
                    + "): raised as PyError.of(\"" + c.name + "\", message" + Calls.exceptionBases(c).replace("\"", "'")
                    + ")");
            return out;
        }
        boolean data = c.kind == Model.ClsKind.DATACLASS;
        ctx.hit(data ? Rule.DATACLASS : Rule.CLASS_INIT);
        out.add("    static final class " + c.javaName + (data ? " implements " + em.rt("PyObject") : "") + " {");
        if (data) {
            for (Model.Param p : c.dataFields) {
                out.add("        " + (c.frozen ? "final " : "") + Py2Java.paramType(p).java(false) + " "
                        + Emit.javaName(p.name) + ";");
            }
            out.add("");
            List<String> params = new ArrayList<>();
            List<String> assigns = new ArrayList<>();
            for (Model.Param p : c.dataFields) {
                params.add(Py2Java.paramType(p).java(false) + " " + Emit.javaName(p.name));
                assigns.add("            this." + Emit.javaName(p.name) + " = " + Emit.javaName(p.name) + ";");
            }
            out.add("        " + c.javaName + "(" + String.join(", ", params) + ") {");
            out.addAll(assigns);
            if (c.methods.containsKey("__post_init__")) {
                ctx.hit(Rule.DATACLASS);
                out.add("            this.__post_init__();");
            }
            out.add("        }");
            int required = (int) c.dataFields.stream().filter(p -> p.dflt == null).count();
            for (int k = required; k < c.dataFields.size(); k++) {
                List<String> decl = new ArrayList<>();
                List<String> call = new ArrayList<>();
                for (int i = 0; i < c.dataFields.size(); i++) {
                    Model.Param p = c.dataFields.get(i);
                    if (i < k) {
                        decl.add(Py2Java.paramType(p).java(false) + " " + Emit.javaName(p.name));
                        call.add(Emit.javaName(p.name));
                    } else {
                        call.add(em.to(em.expr(p.dflt), Py2Java.paramType(p)).js());
                    }
                }
                out.add("");
                out.add("        " + c.javaName + "(" + String.join(", ", decl) + ") {");
                out.add("            this(" + String.join(", ", call) + ");");
                out.add("        }");
            }
            out.add("");
            List<String> reprParts = new ArrayList<>();
            List<String> eqParts = new ArrayList<>();
            List<String> hashParts = new ArrayList<>();
            for (Model.Param p : c.dataFields) {
                String f = Emit.javaName(p.name);
                String boxed = Py2Java.paramType(p).primitive() ? "(Object) " + f : f;
                reprParts.add("\"" + (reprParts.isEmpty() ? "" : ", ") + p.name + "=\" + " + em.rt("Py") + ".repr("
                        + boxed + ")");
                eqParts.add(em.rt("Py") + ".eq(" + boxed + ", o." + f + ")");
                hashParts.add(f);
            }
            out.add("        @Override");
            out.add("        public String pyRepr() {");
            out.add("            return \"" + c.name + "(\" + " + (reprParts.isEmpty() ? "\"\"" : String.join(" + ",
                    reprParts)) + " + \")\";");
            out.add("        }");
            out.add("");
            out.add("        @Override");
            out.add("        public String pyTypeName() {");
            out.add("            return " + Emit.lit(c.name) + ";");
            out.add("        }");
            out.add("");
            out.add("        @Override");
            out.add("        public boolean equals(Object other) {");
            out.add("            return other instanceof " + c.javaName + " o" + (eqParts.isEmpty() ? "" : " && "
                    + String.join(" && ", eqParts)) + ";");
            out.add("        }");
            out.add("");
            out.add("        @Override");
            out.add("        public int hashCode() {");
            out.add("            return java.util.Objects.hash(" + String.join(", ", hashParts) + ");");
            out.add("        }");
        } else {
            for (Map.Entry<String, PyType> f : c.fields.entrySet()) {
                PyType t = f.getValue().is(PyType.Kind.NONE) || f.getValue().is(PyType.Kind.BOTTOM) ? PyType.OBJ
                        : f.getValue();
                out.add("        " + t.java(false) + " " + Emit.javaName(f.getKey()) + ";");
            }
            if (c.init != null) {
                out.add("");
                List<String> init = Py2Java.function(model, report, imports, c.init, 2);
                out.addAll(constructor(init, c));
            }
        }
        for (Model.Fn m : c.methods.values()) {
            out.add("");
            out.addAll(Py2Java.function(model, report, imports, m, 2));
        }
        out.add("    }");
        return out;
    }

    /** Rewrites the emitted {@code void __init__(...)} method (and overloads) into constructors. */
    private static List<String> constructor(List<String> init, Model.Cls c) {
        List<String> out = new ArrayList<>();
        for (String line : init) {
            String l = line.replace("void __init__(", c.javaName + "(");
            if (l.trim().startsWith("__init__(")) {
                l = l.replace("__init__(", "this(");
            }
            out.add(l);
        }
        return out;
    }
}

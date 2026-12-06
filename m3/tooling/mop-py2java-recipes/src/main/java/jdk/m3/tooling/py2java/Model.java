// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Module-level facts: imports, constants, functions, classes, lambdas and the {@code __main__} block. */
final class Model {
    static final Set<String> MODULES = Set.of("re", "json", "math", "sys", "unicodedata", "hashlib", "struct", "random",
            "copy", "collections", "dataclasses", "typing", "string", "itertools", "functools", "bisect", "heapq",
            "os", "pathlib", "argparse", "fractions", "time", "decimal", "statistics", "textwrap", "operator");

    /** A function parameter; its type is the join of default and call-site types (dynamic args ignored). */
    static final class Param {
        final String name;
        final Node dflt;
        PyType concrete = PyType.BOTTOM;
        boolean vararg;
        boolean kwOnly;

        Param(String name, Node dflt) {
            this.name = name;
            this.dflt = dflt;
        }

        PyType type() {
            return vararg ? PyType.list(concrete) : concrete;
        }

        /** Call-site binding: every argument type joins the parameter (a dynamic argument makes it dynamic). */
        boolean acceptCall(PyType t) {
            return accept(t);
        }

        boolean accept(PyType t) {
            if (t.is(PyType.Kind.BOTTOM)) {
                return false;
            }
            PyType j = PyType.join(concrete, t);
            boolean changed = !j.equals(concrete);
            concrete = j;
            return changed;
        }
    }

    /** A function: module-level, a method of a user class, or a nested function lifted to the module class. */
    static final class Fn {
        final String name;
        final Node def;
        final List<Param> params = new ArrayList<>();
        final Map<String, PyType> locals = new LinkedHashMap<>();
        final Map<String, Fn> nested = new LinkedHashMap<>();
        final List<String> captured = new ArrayList<>();
        PyType ret = PyType.BOTTOM;
        boolean returnsNoneAnnotated;
        boolean valueReturn;
        Locals scope;
        Fn outer;
        Cls owner;
        Model module;
        String javaName;

        Fn(String name, Node def) {
            this.name = name;
            this.def = def;
            this.javaName = Emit.javaName(name);
        }

        PyType returnType() {
            if (ret.is(PyType.Kind.BOTTOM) && valueReturn && !returnsNoneAnnotated) {
                return PyType.OBJ;
            }
            if (returnsNoneAnnotated || ret.is(PyType.Kind.BOTTOM) || ret.is(PyType.Kind.NONE)) {
                return PyType.NONE;
            }
            return ret;
        }

        Param param(String n) {
            return params.stream().filter(p -> p.name.equals(n)).findFirst().orElse(null);
        }

        /** @return whether local {@code n} lives in a {@code PyCell} (a nested function rebinds it via nonlocal) */
        boolean isCell(String n) {
            for (Fn f = this; f != null; f = f.outer) {
                if (f.scope != null && f.scope.isLocal(n) && (f == this || !captured.contains(n))) {
                    return f.scope.cells.contains(n);
                }
                if (f.scope != null && f.scope.cells.contains(n)) {
                    return true;
                }
            }
            return false;
        }

        /** @return the function owning local {@code n} along the enclosing chain */
        Fn owner(String n) {
            for (Fn f = outer; f != null; f = f.outer) {
                if (f.scope.isLocal(n)) {
                    return f;
                }
            }
            return null;
        }

        /** @return the type of a captured name: the enclosing function's local or parameter type */
        PyType capturedType(String n) {
            for (Fn f = outer; f != null; f = f.outer) {
                if (f.param(n) != null) {
                    return f.param(n).type();
                }
                if (f.locals.containsKey(n)) {
                    return f.locals.get(n);
                }
            }
            return PyType.OBJ;
        }

        /** @return the nested function {@code n} visible from this function (own or enclosing) */
        Fn nestedFn(String n) {
            for (Fn f = this; f != null; f = f.outer) {
                if (f.nested.containsKey(n)) {
                    return f.nested.get(n);
                }
                if (f.scope != null && f.scope.isLocal(n) && f != this) {
                    return null;
                }
            }
            return null;
        }
    }

    /** A Python {@code lambda}: parameter types come from its call sites, the result from its body. */
    static final class Lambda {
        final Node node;
        final List<Param> params = new ArrayList<>();
        PyType ret = PyType.BOTTOM;
        private Lambda parent;

        Lambda(Node node) {
            this.node = node;
            for (Node a : node.node("args").nodes("args")) {
                params.add(new Param(a.str("arg"), null));
            }
        }

        Lambda find() {
            Lambda r = this;
            while (r.parent != null) {
                r = r.parent;
            }
            return r;
        }

        /** Unifies two same-arity lambdas (one functional type): parameter and result types are shared. */
        Lambda unify(Lambda other) {
            Lambda a = find();
            Lambda b = other.find();
            if (a == b) {
                return a;
            }
            b.parent = a;
            for (int i = 0; i < a.params.size(); i++) {
                a.params.get(i).accept(b.params.get(i).concrete);
            }
            a.ret = PyType.join(a.ret, b.ret);
            return a;
        }

        List<Param> rootParams() {
            return find().params;
        }

        String javaType() {
            Lambda r = find();
            boolean none = r.ret.is(PyType.Kind.NONE);
            String ret = r.ret.is(PyType.Kind.BOTTOM) ? "Object" : r.ret.java(true);
            String p0 = r.params.isEmpty() ? null : r.params.get(0).type().java(true);
            return switch (r.params.size()) {
                case 0 -> none ? "Runnable" : "java.util.function.Supplier<" + ret + ">";
                case 1 -> none ? "java.util.function.Consumer<" + p0 + ">"
                        : "java.util.function.Function<" + p0 + ", " + ret + ">";
                case 2 -> none ? "java.util.function.BiConsumer<" + p0 + ", " + r.params.get(1).type().java(true) + ">"
                        : "java.util.function.BiFunction<" + p0 + ", " + r.params.get(1).type().java(true) + ", " + ret
                        + ">";
                default -> "Object";
            };
        }

        String applyName() {
            Lambda r = find();
            boolean none = r.ret.is(PyType.Kind.NONE);
            return r.params.isEmpty() ? (none ? "run" : "get") : none ? "accept" : "apply";
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Lambda l && l.find() == find();
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    /** A module-level constant. */
    static final class Global {
        final String name;
        final Node value;
        PyType type = PyType.BOTTOM;
        String regex;

        Global(String name, Node value) {
            this.name = name;
            this.value = value;
        }
    }

    /** Kind of user class. */
    enum ClsKind { PLAIN, DATACLASS, EXCEPTION }

    /** A user class: plain (fields from {@code self.x = ...}), {@code @dataclass}, or an exception subclass. */
    static final class Cls {
        final String name;
        final Node def;
        final ClsKind kind;
        final String javaName;
        final List<String> bases = new ArrayList<>();
        final Map<String, PyType> fields = new LinkedHashMap<>();
        final Map<String, Fn> methods = new LinkedHashMap<>();
        final List<Param> dataFields = new ArrayList<>();
        Fn init;
        boolean frozen;
        final java.util.Set<String> properties = new java.util.HashSet<>();
        Model module;

        Cls(String name, Node def, ClsKind kind) {
            this.name = name;
            this.def = def;
            this.kind = kind;
            this.javaName = Emit.javaName(name);
        }

        void field(String n, PyType t, Ctx ctx) {
            PyType old = fields.getOrDefault(n, PyType.BOTTOM);
            PyType j = PyType.join(old, t);
            if (!j.equals(old)) {
                fields.put(n, j);
                ctx.changed = true;
            }
        }

        PyType fieldType(String n) {
            for (Param p : dataFields) {
                if (p.name.equals(n)) {
                    return p.type();
                }
            }
            return fields.get(n);
        }
    }

    /** An {@code argparse.ArgumentParser}: the static type of each destination of its namespace. */
    static final class ParserSpec {
        final Map<String, PyType> dests = new LinkedHashMap<>();
    }

    /** A name imported from another module of the program ({@code from m import name as alias}). */
    record Imported(Model module, String name) { }

    final String sourceName;
    final String sourceSha256;
    final String className;
    final String moduleName;
    final Map<String, String> imports = new LinkedHashMap<>();
    final Map<String, Imported> fromImports = new LinkedHashMap<>();
    final Map<String, Model> moduleImports = new LinkedHashMap<>();
    final Map<String, String> stdFromImports = new LinkedHashMap<>();
    final Map<String, Global> globals = new LinkedHashMap<>();
    final Map<String, Fn> functions = new LinkedHashMap<>();
    final Map<String, Cls> classes = new LinkedHashMap<>();
    final Map<Json.Obj, Lambda> lambdas = new IdentityHashMap<>();
    final Map<Json.Obj, ParserSpec> parsers = new IdentityHashMap<>();
    final List<Node> mainBody = new ArrayList<>();
    final List<Node> other = new ArrayList<>();
    String docstring;
    boolean hasMain;
    Fn main;
    Program program;

    Model(String sourceName, String sourceSha256) {
        this.sourceName = sourceName;
        this.sourceSha256 = sourceSha256;
        this.moduleName = sourceName.endsWith(".py") ? sourceName.substring(0, sourceName.length() - 3) : sourceName;
        this.className = camel(moduleName);
    }

    static String camel(String snake) {
        StringBuilder b = new StringBuilder();
        for (String part : snake.split("[^A-Za-z0-9]+")) {
            if (!part.isEmpty()) {
                b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return b.length() == 0 || Character.isDigit(b.charAt(0)) ? "M" + b : b.toString();
    }

    Lambda lambda(Node n) {
        return lambdas.computeIfAbsent(n.obj(), k -> new Lambda(n));
    }

    /** @return the module-level function {@code n}, own or imported */
    Fn function(String n) {
        Fn f = functions.get(n);
        if (f != null) {
            return f;
        }
        Imported im = fromImports.get(n);
        return im == null ? null : im.module().functions.get(im.name());
    }

    /** @return the user class {@code n}, own or imported */
    Cls cls(String n) {
        Cls c = classes.get(n);
        if (c != null) {
            return c;
        }
        Imported im = fromImports.get(n);
        return im == null ? null : im.module().classes.get(im.name());
    }

    /** @return the module-level constant {@code n}, own or imported, with its owning module */
    Imported global(String n) {
        if (globals.containsKey(n)) {
            return new Imported(this, n);
        }
        Imported im = fromImports.get(n);
        return im != null && im.module().globals.containsKey(im.name()) ? im : null;
    }
}

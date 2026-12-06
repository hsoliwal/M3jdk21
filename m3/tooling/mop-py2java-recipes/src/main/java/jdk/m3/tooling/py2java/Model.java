// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Module-level facts: imports, constants, functions, lambdas and the {@code __main__} block. */
final class Model {
    static final Set<String> MODULES = Set.of("re", "json", "math", "sys", "unicodedata", "hashlib");

    /** A function parameter; its type is the join of default and call-site types (dynamic args ignored). */
    static final class Param {
        final String name;
        final Node dflt;
        PyType concrete = PyType.BOTTOM;

        Param(String name, Node dflt) {
            this.name = name;
            this.dflt = dflt;
        }

        PyType type() {
            return concrete;
        }

        boolean accept(PyType t) {
            if (t.is(PyType.Kind.OBJ) || t.is(PyType.Kind.BOTTOM)) {
                return false;
            }
            PyType j = PyType.join(concrete, t);
            boolean changed = !j.equals(concrete);
            concrete = j;
            return changed;
        }
    }

    /** A module-level function. */
    static final class Fn {
        final String name;
        final Node def;
        final List<Param> params = new ArrayList<>();
        final Map<String, PyType> locals = new LinkedHashMap<>();
        PyType ret = PyType.BOTTOM;
        boolean returnsNoneAnnotated;
        boolean valueReturn;
        Locals scope;

        Fn(String name, Node def) {
            this.name = name;
            this.def = def;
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
    }

    /** A Python {@code lambda}: parameter types come from its call sites, the result from its body. */
    static final class Lambda {
        final Node node;
        final List<Param> params = new ArrayList<>();
        PyType ret = PyType.BOTTOM;

        Lambda(Node node) {
            this.node = node;
            for (Node a : node.node("args").nodes("args")) {
                params.add(new Param(a.str("arg"), null));
            }
        }

        String javaType() {
            String r = ret.is(PyType.Kind.BOTTOM) ? "Object" : ret.java(true);
            return switch (params.size()) {
                case 0 -> "java.util.function.Supplier<" + r + ">";
                case 1 -> "java.util.function.Function<" + params.get(0).type().java(true) + ", " + r + ">";
                case 2 -> "java.util.function.BiFunction<" + params.get(0).type().java(true) + ", "
                        + params.get(1).type().java(true) + ", " + r + ">";
                default -> "Object";
            };
        }

        String applyName() {
            return params.isEmpty() ? "get" : "apply";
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

    final String sourceName;
    final String sourceSha256;
    final String className;
    final Map<String, String> imports = new LinkedHashMap<>();
    final Map<String, Global> globals = new LinkedHashMap<>();
    final Map<String, Fn> functions = new LinkedHashMap<>();
    final Map<Json.Obj, Lambda> lambdas = new IdentityHashMap<>();
    final List<Node> mainBody = new ArrayList<>();
    final List<Node> other = new ArrayList<>();
    String docstring;
    boolean hasMain;
    Fn main;

    Model(String sourceName, String sourceSha256) {
        this.sourceName = sourceName;
        this.sourceSha256 = sourceSha256;
        this.className = camel(sourceName.endsWith(".py") ? sourceName.substring(0, sourceName.length() - 3)
                : sourceName);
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
}

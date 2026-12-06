// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Static type lattice for translated values. BOTTOM is "no information yet"; OBJ is the dynamic
 * top (rendered {@code Object}, operated on through {@code rt.Py}). OPT(T) is "T or None".
 *
 * @param kind kind
 * @param args element/parameter types
 * @param ref extra identity (lambda holder, module name)
 */
record PyType(Kind kind, List<PyType> args, Object ref) {
    /** Type kinds. */
    enum Kind { BOTTOM, OBJ, NONE, BOOL, INT, FLOAT, STR, BYTES, LIST, SET, DICT, TUPLE, OPT, PATTERN, FUNC, GEN, HASH,
        MODULE }

    static final PyType BOTTOM = of(Kind.BOTTOM);
    static final PyType OBJ = of(Kind.OBJ);
    static final PyType NONE = of(Kind.NONE);
    static final PyType BOOL = of(Kind.BOOL);
    static final PyType INT = of(Kind.INT);
    static final PyType FLOAT = of(Kind.FLOAT);
    static final PyType STR = of(Kind.STR);
    static final PyType BYTES = of(Kind.BYTES);
    static final PyType PATTERN = of(Kind.PATTERN);
    static final PyType HASH = of(Kind.HASH);

    private static PyType of(Kind k) {
        return new PyType(k, List.of(), null);
    }

    static PyType list(PyType e) {
        return new PyType(Kind.LIST, List.of(e), null);
    }

    static PyType set(PyType e) {
        return new PyType(Kind.SET, List.of(e), null);
    }

    static PyType dict(PyType k, PyType v) {
        return new PyType(Kind.DICT, List.of(k, v), null);
    }

    static PyType tuple(List<PyType> items) {
        return new PyType(Kind.TUPLE, List.copyOf(items), null);
    }

    static PyType opt(PyType t) {
        return t.kind == Kind.OPT || t.kind == Kind.NONE ? t : new PyType(Kind.OPT, List.of(t), null);
    }

    static PyType gen(PyType e) {
        return new PyType(Kind.GEN, List.of(e), null);
    }

    static PyType module(String name) {
        return new PyType(Kind.MODULE, List.of(), name);
    }

    static PyType func(Object holder) {
        return new PyType(Kind.FUNC, List.of(), holder);
    }

    PyType arg(int i) {
        return args.get(i);
    }

    boolean is(Kind k) {
        return kind == k;
    }

    boolean numeric() {
        return kind == Kind.INT || kind == Kind.FLOAT || kind == Kind.BOOL;
    }

    /** @return element type when iterated (BOTTOM when unknown) */
    PyType elem() {
        return switch (kind) {
            case LIST, SET, GEN -> arg(0);
            case DICT -> arg(0);
            case STR -> STR;
            case TUPLE -> args.stream().reduce(BOTTOM, PyType::join);
            case BOTTOM -> BOTTOM;
            default -> OBJ;
        };
    }

    /** @return the least upper bound of two types */
    static PyType join(PyType a, PyType b) {
        if (a.kind == Kind.BOTTOM) {
            return b;
        }
        if (b.kind == Kind.BOTTOM || a.equals(b)) {
            return a;
        }
        if (a.kind == Kind.NONE) {
            return opt(b);
        }
        if (b.kind == Kind.NONE) {
            return opt(a);
        }
        if (a.kind == Kind.OPT || b.kind == Kind.OPT) {
            PyType x = a.kind == Kind.OPT ? a.arg(0) : a;
            PyType y = b.kind == Kind.OPT ? b.arg(0) : b;
            PyType j = join(x, y);
            return j.kind == Kind.OBJ ? OBJ : opt(j);
        }
        if (a.kind == b.kind && (a.kind == Kind.LIST || a.kind == Kind.SET || a.kind == Kind.GEN
                || a.kind == Kind.DICT || a.kind == Kind.TUPLE && a.args.size() == b.args.size())) {
            List<PyType> js = new ArrayList<>();
            for (int i = 0; i < a.args.size(); i++) {
                js.add(join(a.arg(i), b.arg(i)));
            }
            return new PyType(a.kind, List.copyOf(js), null);
        }
        if (a.kind == Kind.FUNC && b.kind == Kind.FUNC && Objects.equals(a.ref, b.ref)) {
            return a;
        }
        return OBJ;
    }

    /** @return the Java type text ({@code boxed} for generic arguments) */
    String java(boolean boxed) {
        return switch (kind) {
            case STR -> "String";
            case INT -> boxed ? "Long" : "long";
            case FLOAT -> boxed ? "Double" : "double";
            case BOOL -> boxed ? "Boolean" : "boolean";
            case BYTES -> "byte[]";
            case LIST, GEN -> (kind == Kind.LIST ? "List<" : "Iterable<") + arg(0).java(true) + ">";
            case SET -> "Set<" + arg(0).java(true) + ">";
            case DICT -> "Map<" + arg(0).java(true) + ", " + arg(1).java(true) + ">";
            case TUPLE -> args.size() >= 2 && args.size() <= 4 ? "PyTuple.T" + args.size() + "<"
                    + String.join(", ", args.stream().map(t -> t.java(true)).toList()) + ">" : "List<Object>";
            case OPT -> arg(0).java(true);
            case PATTERN -> "Pattern";
            case FUNC -> ((Model.Lambda) ref).javaType();
            default -> "Object";
        };
    }

    /** @return whether values of this type are Java primitives when unboxed */
    /** @return T for OPT(T), else this */
    PyType unopt() {
        return kind == Kind.OPT ? arg(0) : this;
    }

    boolean primitive() {
        return kind == Kind.INT || kind == Kind.FLOAT || kind == Kind.BOOL;
    }

    /** @return Java default value for a hoisted declaration */
    String javaDefault() {
        return switch (kind) {
            case INT -> "0L";
            case FLOAT -> "0.0";
            case BOOL -> "false";
            default -> "null";
        };
    }

    @Override
    public String toString() {
        return kind + (args.isEmpty() ? "" : args.toString());
    }
}

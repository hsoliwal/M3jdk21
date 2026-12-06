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
 * @param ref extra identity (lambda holder, module name, user class)
 */
record PyType(Kind kind, List<PyType> args, Object ref) {
    /** Type kinds. */
    enum Kind { BOTTOM, OBJ, NONE, BOOL, INT, FLOAT, STR, BYTES, LIST, SET, DICT, TUPLE, OPT, PATTERN, FUNC, GEN, HASH,
        MODULE, CLASS, MATCH, HASHER, RANDOM, EXC, FILE, ARGPARSER, NAMESPACE, PATH, FRACTION, BINFILE }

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
    static final PyType MATCH = of(Kind.MATCH);
    static final PyType HASHER = of(Kind.HASHER);
    static final PyType RANDOM = of(Kind.RANDOM);
    static final PyType EXC = of(Kind.EXC);
    static final PyType FILE = of(Kind.FILE);
    static final PyType PATH = of(Kind.PATH);
    static final PyType FRACTION = of(Kind.FRACTION);
    static final PyType BINFILE = of(Kind.BINFILE);

    /** Largest fixed tuple arity with a typed record ({@code PyTuple.T2..T8}). */
    static final int MAX_TUPLE = 8;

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
        return t.kind == Kind.OPT || t.kind == Kind.NONE || t.kind == Kind.OBJ || t.kind == Kind.BOTTOM ? t
                : new PyType(Kind.OPT, List.of(t), null);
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

    static PyType cls(Model.Cls c) {
        return new PyType(Kind.CLASS, List.of(), c);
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

    /** @return whether this is a fixed tuple with a typed record */
    boolean record() {
        return kind == Kind.TUPLE && args.size() >= 2 && args.size() <= MAX_TUPLE;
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
        if (a.kind == Kind.OBJ || b.kind == Kind.OBJ) {
            return OBJ;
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
        if (a.kind == Kind.FUNC && b.kind == Kind.FUNC && a.ref instanceof Model.Lambda la
                && b.ref instanceof Model.Lambda lb && la.params.size() == lb.params.size()) {
            Model.Lambda root = la.unify(lb);
            return func(root);
        }
        if (a.kind == Kind.FUNC && b.kind == Kind.FUNC && Objects.equals(a.ref, b.ref)) {
            return a;
        }
        if (a.kind == Kind.CLASS && b.kind == Kind.CLASS && a.ref == b.ref) {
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
            case LIST -> "List<" + arg(0).java(true) + ">";
            case GEN -> "Iterable<" + arg(0).java(true) + ">";
            case SET -> "Set<" + arg(0).java(true) + ">";
            case DICT -> "Map<" + arg(0).java(true) + ", " + arg(1).java(true) + ">";
            case TUPLE -> record() ? "PyTuple.T" + args.size() + "<"
                    + String.join(", ", args.stream().map(t -> t.java(true)).toList()) + ">" : "PyTuple.Tup<Object>";
            case OPT -> arg(0).java(true);
            case PATTERN -> "PyRe.Compiled";
            case MATCH -> "PyRe.Match";
            case HASHER -> "PyLib.Hasher";
            case RANDOM -> "PyRandom";
            case EXC -> "PyError";
            case FILE -> "PyIO.TextFile";
            case ARGPARSER -> "PyArgparse";
            case NAMESPACE -> "PyArgparse.Namespace";
            case PATH -> "String";
            case FRACTION -> "PyFraction";
            case BINFILE -> "PyIO.BinaryFile";
            case FUNC -> ((Model.Lambda) ref).find().javaType();
            case CLASS -> ((Model.Cls) ref).module.className + "." + ((Model.Cls) ref).javaName;
            default -> "Object";
        };
    }

    /** @return T for OPT(T), else this */
    PyType unopt() {
        return kind == Kind.OPT ? arg(0) : this;
    }

    /** @return whether values of this type are Java primitives when unboxed */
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

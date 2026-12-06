// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java;

/**
 * An emitted Java expression with its Python static type.
 *
 * @param js Java text
 * @param type Python type
 * @param boxed whether the Java static type is a wrapper (Long/Double/Boolean) for a numeric/bool value
 * @param prec Java precedence of the outermost operator ({@link #ATOM} for primaries)
 * @param call whether the expression is a method invocation (valid as a Java statement)
 */
record Code(String js, PyType type, boolean boxed, int prec, boolean call) {
    static final int ATOM = 100;
    static final int UNARY = 90;
    static final int MUL = 80;
    static final int ADD = 70;
    static final int REL = 60;
    static final int EQ = 55;
    static final int AND = 40;
    static final int OR = 30;
    static final int COND = 20;
    static final int LAMBDA = 10;

    static Code atom(String js, PyType t) {
        return new Code(js, t, false, ATOM, false);
    }

    static Code call(String js, PyType t) {
        return new Code(js, t, false, ATOM, true);
    }

    static Code boxedCall(String js, PyType t) {
        return new Code(js, t, t.primitive(), ATOM, true);
    }

    static Code op(String js, PyType t, int prec) {
        return new Code(js, t, false, prec, false);
    }

    /** @return the text, parenthesized when its precedence is below {@code min} */
    String at(int min) {
        return prec >= min ? js : "(" + js + ")";
    }

    /** @return the text as an unboxed primitive when boxed */
    String unboxed() {
        if (!boxed) {
            return js;
        }
        return switch (type.kind()) {
            case INT -> "((long) " + js + ")";
            case FLOAT -> "((double) " + js + ")";
            case BOOL -> "((boolean) " + js + ")";
            default -> js;
        };
    }

    Code withPrec(int p) {
        return new Code(js, type, boxed, p, call);
    }

    Code withType(PyType t) {
        return new Code(js, t, boxed, prec, call);
    }
}

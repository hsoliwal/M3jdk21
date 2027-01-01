/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 * GPL version 2 only, with the Classpath exception.
 */
package com.sun.tools.javac.comp;

import com.sun.tools.javac.code.Symbol.OperatorSymbol;
import com.sun.tools.javac.code.Symtab;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.util.Context;

/** Compiler-internal, bounded preview bridge; actual arithmetic is ConstFold's. */
public final class M3PrimitiveFoldAccess {
    private final ConstFold fold;
    private final Symtab syms;
    public M3PrimitiveFoldAccess(Context context) {
        fold = ConstFold.instance(context);
        syms = Symtab.instance(context);
    }
    public Type integer(int value) { return syms.intType.constType(value); }
    private static boolean admitted(Type t) {
        return t != null && (t.hasTag(TypeTag.INT) || t.hasTag(TypeTag.BOOLEAN));
    }
    private static boolean matches(Type expected, Type actual) {
        return admitted(expected) && admitted(actual) && actual.constValue() != null
                && expected.getTag() == actual.getTag();
    }
    public Type unary(OperatorSymbol op, Type argument) {
        if (op == null || op.type == null) return null;
        var types = op.type.getParameterTypes();
        Type result = op.type.getReturnType();
        if (types.size() != 1 || !matches(types.head, argument) || !admitted(result)) return null;
        return checked(fold.fold1(op.opcode, argument), result);
    }
    public Type binary(OperatorSymbol op, Type a, Type b) {
        if (op == null || op.type == null) return null;
        var types = op.type.getParameterTypes();
        Type result = op.type.getReturnType();
        if (types.size() != 2 || !matches(types.head, a) || !matches(types.tail.head, b)
                || !admitted(result)) return null;
        return checked(fold.fold2(op.opcode, a, b), result);
    }
    private Type checked(Type value, Type expected) {
        if (!admitted(value) || value.constValue() == null) return null;
        Type coercion = fold.coerce(value, expected);
        return matches(expected, coercion) ? coercion : null;
    }
}

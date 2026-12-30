/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation. Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 */
package com.sun.tools.javac.m3;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.M3AST;
import com.sun.tools.javac.tree.JCTree;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.type.TypeKind;
import javax.tools.JavaFileObject;

/**
 * Advisory, constant primitive return-expression preview in the existing M3AST
 * frontend, not Java application invocation. No independent parser, evaluator,
 * classfile generation, method invocation, processor, or persistent cache.
 * The actual javac attribution owner supplies every previewed value.
 */
final class M3InterpretPreview implements M3AST.Consumer {
    private static final String NAME = "[A-Za-z_$][A-Za-z0-9_$]*";
    private static final Pattern SELECTOR = Pattern.compile("(?:" + NAME + "\\.)*" + NAME + "#"
        + NAME);
    private static final int MAX_EXPRESSION_NODES = 256;
    private static final int MAX_ORIGINAL_SOURCES = 65536;

    private final String selector;
    private final String className;
    private final String methodName;
    private final Set<URI> sources;
    private boolean parsedSeen;
    private boolean parsedAllowed;
    private long parsedStart = -1;
    private long parsedEnd = -1;
    private boolean seen;
    private String disposition = "NOT_FOUND";
    private String sourceSeal = "-";
    private String value = "-";

    M3InterpretPreview(String selector, Iterable<JavaFileObject> originalSources) {
        if (selector.length() > 512 || !SELECTOR.matcher(selector).matches())
            throw new IllegalArgumentException(
                "M3AST interpret requires Class#method (ASCII identifier form)");
        this.selector = selector;
        int split = selector.indexOf('#');
        className = selector.substring(0, split);
        methodName = selector.substring(split + 1);
        Set<URI> admitted = new HashSet<>();
        for (JavaFileObject source : originalSources) {
            if (admitted.size() >= MAX_ORIGINAL_SOURCES)
                throw new
                    IllegalArgumentException("M3AST interpret original-source budget exceeded");
            admitted.add(source.toUri());
        }
        sources = Set.copyOf(admitted);
    }

    /** Inspect original syntax before attribution can alter a tree. */
    @Override public void parsed(M3AST.Unit unit) {
        var tree = unit.tree();
        if (!sources.contains(tree.getSourceFile().toUri())) return;
        String prefix = tree.getPackageName() == null ? "" : tree.getPackageName() + ".";
        for (Tree declaration : tree.getTypeDecls()) {
            if (!(declaration instanceof ClassTree cls)
                    || !(prefix + cls.getSimpleName()).equals(className)) continue;
            if (parsedSeen) {
                parsedAllowed = false;
                disposition = "AMBIGUOUS_TARGET";
                return;
            }
            parsedSeen = true;
            try {
                sourceSeal = unit.source().utf16Sha256();
                JCTree.JCExpression expr = select(cls);
                if (expr == null) return;
                var positions = unit.trees().getSourcePositions();
                parsedStart = positions.getStartPosition(tree, expr);
                parsedEnd = positions.getEndPosition(tree, expr);
                if (parsedStart < 0 || parsedEnd <= parsedStart) {
                    disposition = "SOURCE_POSITION_UNVERIFIED";
                    return;
                }
                parsedAllowed = true;
                disposition = "NO_ANALYZED_TARGET";
            } catch (IOException unsealed) {
                disposition = "SOURCE_UNVERIFIED";
                sourceSeal = "-";
            } catch (RuntimeException unavailable) {
                disposition = "PREVIEW_UNAVAILABLE";
            }
        }
    }

    @Override public void analyzed(M3AST.Unit unit) {
        var type = unit.analyzedType();
        if (type == null || !type.getQualifiedName().contentEquals(className)) return;
        if (seen) {
            disposition = "AMBIGUOUS_TARGET";
            sourceSeal = value = "-";
            return;
        }
        seen = true;
        try {
            if (!sources.contains(unit.tree().getSourceFile().toUri())) {
                disposition = "NOT_ORIGINAL_SOURCE";
                return;
            }
            if (!parsedAllowed) return;
            // Reuse actual parser-input seal; never derive identity from pretty-printed AST.
            if (!sourceSeal.equals(unit.source().utf16Sha256())) {
                disposition = "SOURCE_UNVERIFIED";
                sourceSeal = "-";
                return;
            }
            var path = unit.trees().getPath(type);
            if (type.getNestingKind() != NestingKind.TOP_LEVEL
                    || type.getKind() != ElementKind.CLASS
                    || path == null || !(path.getLeaf() instanceof ClassTree cls)) {
                disposition = "UNSUPPORTED_CLASS";
                return;
            }
            JCTree.JCExpression expr = select(cls);
            if (expr == null) return;
            var positions = unit.trees().getSourcePositions();
            if (positions.getStartPosition(unit.tree(), expr) != parsedStart
                    || positions.getEndPosition(unit.tree(), expr) != parsedEnd
                    || expr.type == null) {
                disposition = "UNVERIFIED_ATTRIBUTED_EXPRESSION";
                return;
            }
            // Existing primitive-image collector performs javac constant decoding
            // including boolean/char boxed representation, NaN and signed zero.
            String encoded = M3PrimitiveImageCompiler.describeAttributedConstant(expr);
            if (encoded == null) {
                disposition = "NO_ATTRIBUTED_CONSTANT";
                return;
            }
            value = encoded;
            disposition = "VALUE";
        } catch (IOException unsealed) {
            disposition = "SOURCE_UNVERIFIED";
            sourceSeal = value = "-";
        } catch (RuntimeException unavailable) {
            // A preview is advisory. Refuse incomplete owner facts without
            // changing ordinary compiler diagnostics or code generation.
            disposition = "PREVIEW_UNAVAILABLE";
            value = "-";
        }
    }

    /** Same narrow admission before and after attribution; no source execution. */
    private JCTree.JCExpression select(ClassTree cls) {
        if (cls.getKind() != Tree.Kind.CLASS
                || cls.getExtendsClause() != null || !cls.getImplementsClause().isEmpty()) {
            disposition = "UNSUPPORTED_CLASS";
            return null;
        }
        MethodTree target = null;
        for (Tree member : cls.getMembers()) {
            // Refuse explicit class initialization effects, even though
            // preview never executes them; do not pretend to invoke a method.
            if (member instanceof BlockTree block && block.isStatic()
                    || member instanceof VariableTree field
                    && field.getModifiers().getFlags().contains(Modifier.STATIC)) {
                disposition = "UNSUPPORTED_STATIC_STATE";
                return null;
            }
            if (member instanceof MethodTree method && method.getName().contentEquals(methodName)) {
                if (target != null) {
                    disposition = "AMBIGUOUS_METHOD";
                    return null;
                }
                target = method;
            }
        }
        if (target == null) {
            disposition = "NOT_FOUND";
            return null;
        }
        Set<Modifier> flags = target.getModifiers().getFlags();
        if (!flags.contains(Modifier.STATIC) || flags.contains(Modifier.SYNCHRONIZED)
                || flags.contains(Modifier.NATIVE) || flags.contains(Modifier.ABSTRACT)
                || !target.getModifiers().getAnnotations().isEmpty()
                || !target.getParameters().isEmpty() || target.getReceiverParameter() != null
                || !target.getTypeParameters().isEmpty() || !target.getThrows().isEmpty()
                || !(target.getReturnType() instanceof PrimitiveTypeTree ret)
                || target.getBody() == null || target.getBody().getStatements().size() != 1
                || !(target.getBody().getStatements().getFirst() instanceof ReturnTree returned)
                || !(returned.getExpression() instanceof JCTree.JCExpression expr)
                || (expr.type != null && expr.type.getKind() != ret.getPrimitiveTypeKind())) {
            disposition = "UNSUPPORTED_SIGNATURE_OR_BODY";
            return null;
        }
        if (!purePrimitiveExpression(expr)) {
            disposition = "UNSUPPORTED_EXPRESSION";
            return null;
        }
        return expr;
    }

    /** Whitelist shape, not an evaluator; reject every identifier, call and assignment. */
    private static boolean purePrimitiveExpression(ExpressionTree root) {
        ArrayDeque<ExpressionTree> todo = new ArrayDeque<>();
        todo.push(root);
        int nodes = 0;
        while (!todo.isEmpty()) {
            ExpressionTree tree = todo.pop();
            if (++nodes > MAX_EXPRESSION_NODES) return false;
            switch (tree.getKind()) {
                case BOOLEAN_LITERAL, CHAR_LITERAL, INT_LITERAL, LONG_LITERAL, FLOAT_LITERAL,
                    DOUBLE_LITERAL -> {
                    if (!(tree instanceof LiteralTree)) return false;
                }
                case PARENTHESIZED -> todo.push(((ParenthesizedTree) tree).getExpression());
                case UNARY_PLUS, UNARY_MINUS, BITWISE_COMPLEMENT, LOGICAL_COMPLEMENT ->
                    todo.push(((UnaryTree) tree).getExpression());
                case MULTIPLY, DIVIDE, REMAINDER, PLUS, MINUS, LEFT_SHIFT, RIGHT_SHIFT,
                     UNSIGNED_RIGHT_SHIFT, LESS_THAN, GREATER_THAN, LESS_THAN_EQUAL,
                         GREATER_THAN_EQUAL,
                     EQUAL_TO, NOT_EQUAL_TO, AND, XOR, OR, CONDITIONAL_AND, CONDITIONAL_OR -> {
                    BinaryTree binary = (BinaryTree) tree;
                    todo.push(binary.getLeftOperand());
                    todo.push(binary.getRightOperand());
                }
                case CONDITIONAL_EXPRESSION -> {
                    ConditionalExpressionTree conditional = (ConditionalExpressionTree) tree;
                    todo.push(conditional.getCondition());
                    todo.push(conditional.getTrueExpression());
                    todo.push(conditional.getFalseExpression());
                }
                case TYPE_CAST -> {
                    TypeCastTree cast = (TypeCastTree) tree;
                    if (!(cast.getType() instanceof PrimitiveTypeTree primitive)
                            || primitive.getPrimitiveTypeKind() == TypeKind.VOID) return false;
                    todo.push(cast.getExpression());
                }
                default -> { return false; }
            }
        }
        return true;
    }

    /** Called last, after other M3 consumers and owner publishers have completed. */
    @Override public void finished(M3AST.Summary summary) {
        if (summary.completed() && summary.compilerErrors() == 0 && !summary.consumerFailed()) {
            // Receipt is advisory, not execution authorization or a cache key.
            // The enclosing javac process must also report a successful exit.
            System.out.println("M3_INTERPRET_PREVIEW_V1 mode=advisory-expression"
                    + " target=" + selector + " disposition=" + disposition
                    + " sourceUtf16Sha256=" + sourceSeal + " kindBits=" + value);
        }
        sourceSeal = value = "-";
    }
}

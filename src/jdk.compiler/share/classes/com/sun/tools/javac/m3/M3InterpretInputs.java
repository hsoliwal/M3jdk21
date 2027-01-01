/*
 * Copyright (c) 2026, Hitesh Soliwal and contributors. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 * GPL version 2 only, with the Classpath exception.
 */
package com.sun.tools.javac.m3;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.M3AST;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Symbol.VarSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.comp.M3PrimitiveFoldAccess;
import com.sun.tools.javac.tree.JCTree.JCBinary;
import com.sun.tools.javac.tree.JCTree.JCClassDecl;
import com.sun.tools.javac.tree.JCTree.JCConditional;
import com.sun.tools.javac.tree.JCTree.JCExpression;
import com.sun.tools.javac.tree.JCTree.JCIdent;
import com.sun.tools.javac.tree.JCTree.JCLiteral;
import com.sun.tools.javac.tree.JCTree.JCMethodDecl;
import com.sun.tools.javac.tree.JCTree.JCMethodInvocation;
import com.sun.tools.javac.tree.JCTree.JCParens;
import com.sun.tools.javac.tree.JCTree.JCUnary;
import com.sun.tools.javac.tree.TreeInfo;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.type.TypeKind;
import javax.tools.JavaFileObject;
import static com.sun.source.util.M3AST.MethodFacts.CALL;
import static com.sun.source.util.M3AST.MethodFacts.DECLARATION_FLAGS;
import static com.sun.source.util.M3AST.MethodFacts.FIELD_READ_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.FIELD_WRITE_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.FLAG_STATIC;
import static com.sun.source.util.M3AST.MethodFacts.INVOCATION_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.LAMBDA_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.LOOP_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.MEMBER_REFERENCE_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.METHOD_ID;
import static com.sun.source.util.M3AST.MethodFacts.NEW_ARRAY_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.NEW_CLASS_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.OWNER_ID;
import static com.sun.source.util.M3AST.MethodFacts.PARAMETER_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.SOURCE_END;
import static com.sun.source.util.M3AST.MethodFacts.SOURCE_START;
import static com.sun.source.util.M3AST.MethodFacts.SYNCHRONIZED_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.THROW_COUNT;
import static com.sun.source.util.M3AST.MethodFacts.UNRESOLVED;

/**
 * Advisory batch interpretation of an explicitly bounded int-input, same-class
 * pure return-expression DAG: compiler-selected symbols and ConstFold operations.
 * Never invokes application code, mutates AST, or authorizes compiler skips.
 */
final class M3InterpretInputs implements M3AST.Consumer {
    private static final String NAME = "[A-Za-z_$][A-Za-z0-9_$]*";
    private static final Pattern TARGET = Pattern.compile("(?:" + NAME + "\\.)*" + NAME + "#" +
        NAME);
    private static final Pattern INTEGER = Pattern.compile("0|-?[1-9][0-9]{0,9}");
    private static final int MAX_BATCH = 64, MAX_ARGS = 8, MAX_DECLARATIONS = 128,
            MAX_METHODS = 32, MAX_NODES = 256, MAX_DEPTH = 128, MAX_STEPS = 32768,
            MAX_MEMO = 4096, MAX_SOURCES = 65536;

    private static final class Refusal extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final String reason;
        Refusal(String reason) { super(reason, null, false, false); this.reason = reason; }
    }
    private static Refusal refuse(String reason) { return new Refusal(reason); }
    private static void require(boolean ok, String reason) { if (!ok) throw refuse(reason); }

    private record Parsed(String name, List<String> params, TypeKind kind, long start, long end,
                          long exprStart, long exprEnd, List<String> calls) {}
    private record Live(Parsed parsed, JCMethodDecl declaration, JCExpression expression) {}
    private record Row(String input, String disposition, String value, int evaluated,
        int reused, int steps) {}
    private final String selector, className, rootName;
    private final Set<URI> originalSources;
    private final List<List<Integer>> inputs;
    private final List<Row> rows = new ArrayList<>();
    private Map<String,Parsed> graph = Map.of();
    private String sourceSeal = "-", disposition = "NOT_FOUND", contextId = "-";
    private boolean parsedSeen, analyzedSeen;
    private int evaluated, reused, steps, atomCount;

    M3InterpretInputs(String selector, String arguments, Iterable<JavaFileObject> sources) {
        if (selector.length() > 512 || !TARGET.matcher(selector).matches())
            throw new IllegalArgumentException("M3AST interpret requires Class#method");
        this.selector = selector;
        int split = selector.indexOf('#');
        className = selector.substring(0, split); rootName = selector.substring(split + 1);
        if (arguments.isEmpty() || arguments.length() > 4096)
            throw new IllegalArgumentException("M3AST interpretArgs requires bounded integer rows");
        List<List<Integer>> batch = new ArrayList<>();
        for (String row : arguments.split(";", -1)) {
            if (batch.size() == MAX_BATCH) throw new IllegalArgumentException(
                "M3AST interpretArgs row budget");
            List<Integer> values = new ArrayList<>();
            for (String value : row.split(",", -1)) {
                if (values.size() == MAX_ARGS || !INTEGER.matcher(value).matches())
                    throw new
                        IllegalArgumentException(
                        "M3AST interpretArgs requires canonical signed ints");
                try { values.add(Integer.parseInt(value)); }
                catch (NumberFormatException bad) { throw new IllegalArgumentException(
                    "M3AST interpretArgs integer range"); }
            }
            batch.add(List.copyOf(values));
        }
        inputs = List.copyOf(batch);
        Set<URI> admitted = new HashSet<>();
        for (JavaFileObject source : sources) {
            if (admitted.size() >= MAX_SOURCES) throw new IllegalArgumentException(
                "M3AST original source budget");
            admitted.add(source.toUri());
        }
        originalSources = Set.copyOf(admitted);
    }

    private static boolean okKind(TypeKind kind) { return kind == TypeKind.INT || kind ==
        TypeKind.BOOLEAN; }
    private static boolean okType(Type type) {
        return type != null && (type.hasTag(TypeTag.INT) || type.hasTag(TypeTag.BOOLEAN));
    }
    private static void basicClass(ClassTree cls) {
        require(cls.getKind() == Tree.Kind.CLASS && cls.getExtendsClause() == null
                && cls.getImplementsClause().isEmpty(), "UNSUPPORTED_CLASS");
        require(cls.getMembers().size() <= MAX_DECLARATIONS, "DECLARATION_BUDGET");
        for (Tree member : cls.getMembers())
            require(!(member instanceof BlockTree b && b.isStatic())
                    && !(member instanceof VariableTree f && f.getModifiers().getFlags().
                        contains(Modifier.STATIC)),
                    "UNSUPPORTED_STATIC_STATE");
    }

    private static JCExpression expression(MethodTree method) {
        Set<Modifier> flags = method.getModifiers().getFlags();
        require(flags.contains(Modifier.STATIC) && !flags.contains(Modifier.SYNCHRONIZED)
                && !flags.contains(Modifier.NATIVE) && !flags.contains(Modifier.ABSTRACT)
                && method.getModifiers().getAnnotations().isEmpty()
                && method.getReceiverParameter() == null && method.getTypeParameters().isEmpty()
                && method.getThrows().isEmpty() && method.getParameters().size() <= MAX_ARGS
                && method.getReturnType() instanceof PrimitiveTypeTree ret &&
                    okKind(ret.getPrimitiveTypeKind())
                && method.getBody() != null && method.getBody().getStatements().size() == 1
                && method.getBody().getStatements().getFirst() instanceof ReturnTree,
                "UNSUPPORTED_SIGNATURE_OR_BODY");
        var returned = (ReturnTree)method.getBody().getStatements().getFirst();
        require(returned.getExpression() instanceof JCExpression, "UNSUPPORTED_SIGNATURE_OR_BODY");
        Set<String> names = new HashSet<>();
        for (VariableTree parameter : method.getParameters()) {
            require(parameter.getType() instanceof PrimitiveTypeTree primitive
                    && primitive.getPrimitiveTypeKind() == TypeKind.INT
                    && parameter.getModifiers().getAnnotations().isEmpty()
                    && names.add(parameter.getName().toString()), "UNSUPPORTED_PARAMETER");
        }
        return (JCExpression)returned.getExpression();
    }

    /** Whitelist shape only. The arithmetic/value owner is attributed ConstFold. */
    private static List<? extends ExpressionTree> children(ExpressionTree tree) {
        return switch (tree.getKind()) {
            case INT_LITERAL, BOOLEAN_LITERAL, IDENTIFIER -> List.of();
            case PARENTHESIZED -> List.of(((ParenthesizedTree)tree).getExpression());
            case UNARY_PLUS, UNARY_MINUS, BITWISE_COMPLEMENT, LOGICAL_COMPLEMENT ->
                    List.of(((UnaryTree)tree).getExpression());
            case MULTIPLY, DIVIDE, REMAINDER, PLUS, MINUS, LEFT_SHIFT, RIGHT_SHIFT,
                UNSIGNED_RIGHT_SHIFT,
                 LESS_THAN, GREATER_THAN, LESS_THAN_EQUAL, GREATER_THAN_EQUAL, EQUAL_TO,
                     NOT_EQUAL_TO,
                 AND, XOR, OR, CONDITIONAL_AND, CONDITIONAL_OR ->
                    List.of(((BinaryTree)tree).getLeftOperand(), ((BinaryTree)tree).
                        getRightOperand());
            case CONDITIONAL_EXPRESSION -> {
                var c = (ConditionalExpressionTree)tree;
                yield List.of(c.getCondition(), c.getTrueExpression(), c.getFalseExpression());
            }
            case METHOD_INVOCATION -> {
                var call = (MethodInvocationTree)tree;
                require(call.getMethodSelect() instanceof IdentifierTree &&
                    call.getTypeArguments().isEmpty()
                        && call.getArguments().size() <= MAX_ARGS, "UNSUPPORTED_CALL");
                yield call.getArguments();
            }
            default -> throw refuse("UNSUPPORTED_EXPRESSION");
        };
    }
    private static List<ExpressionTree> walk(JCExpression root) {
        List<ExpressionTree> nodes = new ArrayList<>();
        ArrayDeque<ExpressionTree> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {
            var node = stack.pop();
            require(nodes.size() < MAX_NODES, "EXPRESSION_BUDGET");
            nodes.add(node);
            var children = children(node);
            for (int k = children.size()-1; k >= 0; --k) stack.push(children.get(k));
        }
        return nodes;
    }
    private Parsed parseMethod(M3AST.Unit unit, MethodTree method) {
        var expression = expression(method);
        List<String> params = method.getParameters().stream().map(p ->
            p.getName().toString()).toList();
        List<String> calls = new ArrayList<>();
        for (var node : walk(expression)) {
            if (node instanceof IdentifierTree id)
                require(params.contains(id.getName().toString()), "UNBOUND_IDENTIFIER");
            if (node instanceof MethodInvocationTree call)
                calls.add(((IdentifierTree)call.getMethodSelect()).getName().toString());
        }
        var positions = unit.trees().getSourcePositions(); var tree = unit.tree();
        long start = positions.getStartPosition(tree, method), end =
            positions.getEndPosition(tree, method),
                es = positions.getStartPosition(tree, expression), ee =
                    positions.getEndPosition(tree, expression);
        require(start >= 0 && end > start && es >= start && ee > es && ee <= end,
            "UNVERIFIED_SOURCE_POSITION");
        return new Parsed(method.getName().toString(), params,
                ((PrimitiveTypeTree)method.getReturnType()).getPrimitiveTypeKind(), start,end,
                    es,ee,List.copyOf(calls));
    }
    private void collect(M3AST.Unit unit, String name, Map<String,List<MethodTree>> declarations,
                         Map<String,Parsed> accepted, Set<String> active) {
        require(!active.contains(name), "RECURSIVE_CALL_GRAPH");
        if (accepted.containsKey(name)) return;
        require(accepted.size() < MAX_METHODS, "CALL_GRAPH_BUDGET");
        var candidates = declarations.get(name);
        require(candidates != null && !candidates.isEmpty(), "UNBOUND_CALL");
        require(candidates.size() == 1, "AMBIGUOUS_METHOD");
        var parsed = parseMethod(unit, candidates.getFirst());
        active.add(name); accepted.put(name, parsed);
        for (String call : parsed.calls()) collect(unit,call,declarations,accepted,active);
        active.remove(name);
    }
    @Override public void parsed(M3AST.Unit unit) {
        var tree = unit.tree();
        if (!originalSources.contains(tree.getSourceFile().toUri())) return;
        String prefix = tree.getPackageName() == null ? "" : tree.getPackageName() + ".";
        for (Tree declaration : tree.getTypeDecls()) {
            if (!(declaration instanceof ClassTree cls) || !(prefix+cls.getSimpleName()).equals(
                className)) continue;
            if (parsedSeen) { graph=Map.of(); disposition="AMBIGUOUS_TARGET"; return; }
            parsedSeen=true;
            try {
                sourceSeal=unit.source().utf16Sha256();
                basicClass(cls);
                Map<String,List<MethodTree>> declarations = new HashMap<>();
                for (Tree member : cls.getMembers())
                    if (member instanceof MethodTree m)
                        declarations.computeIfAbsent(m.getName().toString(),
                            ignored->new ArrayList<>()).add(m);
                require(declarations.containsKey(rootName), "NOT_FOUND");
                Map<String,Parsed> accepted = new LinkedHashMap<>();
                collect(unit,rootName,declarations,accepted,new HashSet<>());
                graph=Map.copyOf(accepted); disposition="NO_ANALYZED_TARGET";
            } catch (Refusal r) { graph=Map.of(); disposition=r.reason; }
            catch (Exception failure) { graph=Map.of(); disposition=
                "SOURCE_OR_PREVIEW_UNAVAILABLE"; }
        }
    }

    @Override public void analyzed(M3AST.Unit unit) {
        var type=unit.analyzedType();
        if (type==null || !type.getQualifiedName().contentEquals(className)) return;
        if (analyzedSeen) { rows.clear(); disposition="AMBIGUOUS_TARGET"; return; }
        analyzedSeen=true;
        if (graph.isEmpty()) return;
        try {
            require(originalSources.contains(unit.tree().getSourceFile().toUri())
                    && sourceSeal.equals(unit.source().utf16Sha256()), "UNVERIFIED_SOURCE");
            var path=unit.trees().getPath(type);
            require(type.getNestingKind()==NestingKind.TOP_LEVEL && type.getKind()==ElementKind.
                CLASS
                    && path!=null && path.getLeaf() instanceof JCClassDecl, "UNSUPPORTED_CLASS");
            var cls=(JCClassDecl)path.getLeaf();
            basicClass(cls);
            Map<MethodSymbol,Live> methods = new IdentityHashMap<>();
            Live root=null;
            for (Tree member : cls.getMembers()) {
                if (!(member instanceof JCMethodDecl m)) continue;
                Parsed parsed=graph.get(m.getName().toString());
                if (parsed==null) continue;
                require(parsed.equals(parseMethod(unit,m)) && m.sym!=null && m.sym.owner==cls.sym,
                        "UNVERIFIED_ATTRIBUTED_METHOD");
                var expr=expression(m);
                require(okType(expr.type) && expr.type.getKind()==parsed.kind(),
                    "UNSUPPORTED_RETURN_CONVERSION");
                for (var p:m.params) require(p.sym!=null && p.sym.type.hasTag(TypeTag.INT),
                    "UNVERIFIED_PARAMETER");
                Live live=new Live(parsed,m,expr);
                require(methods.put(m.sym,live)==null,"AMBIGUOUS_METHOD");
                if (parsed.name().equals(rootName)) {
                    require(root==null,"AMBIGUOUS_METHOD"); root=live;
                }
            }
            require(root!=null && methods.size()==graph.size(),"INCOMPLETE_ATTRIBUTED_GRAPH");
            Map<MethodSymbol,List<MethodSymbol>> edges=new IdentityHashMap<>();
            for (Live live:methods.values()) edges.put(live.declaration().sym, bindings(live,
                methods));
            corroborateOwner(unit,methods,edges);
            atomCount=methods.size();
            var machine=new Machine(new M3PrimitiveFoldAccess(M3ASTPC.contextOf(unit)),methods);
            for (List<Integer> input:inputs) {
                int ev=evaluated, re=reused, st=steps;
                String status="VALUE",value="-";
                try {
                    require(input.size()==root.parsed().params().size(),"ARGUMENT_ARITY");
                    Type result=machine.invoke(root,input,0);
                    value=M3PrimitiveImageCompiler.describeConstantType(result);
                    require(value!=null,"UNVERIFIED_RESULT");
                } catch(Refusal r) { status=r.reason; value="-"; }
                rows.add(new Row(inputText(input),status,value,evaluated-ev,reused-re,steps-st));
            }
            disposition="BATCH";
        } catch (Refusal r) { rows.clear(); disposition=r.reason; }
        catch (Exception failure) { rows.clear();
            disposition="OWNER_FACTS_OR_PREVIEW_UNAVAILABLE"; }
    }

    private static List<MethodSymbol> bindings(Live live, Map<MethodSymbol,Live> methods) {
        Set<Symbol> params=Collections.newSetFromMap(new IdentityHashMap<>());
        for (var p:live.declaration().params) params.add(p.sym);
        List<MethodSymbol> calls=new ArrayList<>();
        for (var node:walk(live.expression())) {
            var expr=(JCExpression)node;
            require(okType(expr.type),"UNSUPPORTED_ATTRIBUTED_TYPE");
            if (expr instanceof JCIdent id)
                require(params.contains(id.sym),"UNBOUND_PARAMETER");
            if (expr instanceof JCUnary u) require(u.operator!=null,"UNRESOLVED_OPERATOR");
            if (expr instanceof JCBinary b) require(b.operator!=null,"UNRESOLVED_OPERATOR");
            if (expr instanceof JCMethodInvocation call) {
                Symbol sym=TreeInfo.symbol(call.meth);
                require(sym instanceof MethodSymbol && methods.containsKey(sym),"UNBOUND_CALL");
                Live callee=methods.get(sym);
                require(call.args.size()==callee.parsed().params().size()
                        && expr.type.getKind()==callee.parsed().kind(),
                            "UNSUPPORTED_CALL_CONVERSION");
                for (var arg:call.args) require(arg.type!=null && arg.type.hasTag(TypeTag.INT),
                    "UNSUPPORTED_CALL_CONVERSION");
                calls.add((MethodSymbol)sym);
            }
        }
        return List.copyOf(calls);
    }

    /** Existing compiler-owned method facts corroborate exact observed call sites.
     * The source facts explicitly do not certify a general complete call graph. */
    private void corroborateOwner(M3AST.Unit unit, Map<MethodSymbol,Live> methods,
                                  Map<MethodSymbol,List<MethodSymbol>> edges) throws Exception {
        var facts=M3AST.methodFacts(unit);
        require(facts.sourceUtf16Sha256().equals(sourceSeal)
                && facts.analyzedBinaryName().equals(className), "OWNER_FACT_MISMATCH");
        Map<MethodSymbol,Integer> rowByMethod=new IdentityHashMap<>();
        for (var entry:methods.entrySet()) {
            Parsed p=entry.getValue().parsed();
            int selected=-1;
            for(int i=0;i<facts.rowCount();i++) {
                if (facts.hasValue(i,SOURCE_START) && facts.hasValue(i,SOURCE_END)
                        && facts.intValue(i,SOURCE_START)==p.start() && facts.intValue(i,
                            SOURCE_END)==p.end()) {
                    require(selected==-1,"OWNER_FACT_MISMATCH"); selected=i;
                }
            }
            require(selected>=0,"OWNER_FACT_MISMATCH");
            require(facts.hasValue(selected,PARAMETER_COUNT) && facts.intValue(selected,
                PARAMETER_COUNT)==p.params().size()
                    && facts.hasValue(selected,METHOD_ID) && facts.hasValue(selected,OWNER_ID)
                    && facts.identity(facts.intValue(selected,OWNER_ID)).equals(className)
                    && facts.hasValue(selected,DECLARATION_FLAGS)
                    && (facts.longValue(selected,DECLARATION_FLAGS)&FLAG_STATIC)!=0
                    && facts.intValue(selected,UNRESOLVED)==0,"OWNER_FACT_MISMATCH");
            for (int col:new int[]{FIELD_READ_COUNT,FIELD_WRITE_COUNT,NEW_CLASS_COUNT,
                NEW_ARRAY_COUNT,
                    THROW_COUNT,SYNCHRONIZED_COUNT,LAMBDA_COUNT,MEMBER_REFERENCE_COUNT,LOOP_COUNT})
                require(facts.hasValue(selected,col) && facts.intValue(selected,col)==0,
                    "OWNER_EFFECT_FACT");
            rowByMethod.put(entry.getKey(),selected);
        }
        int[] offsets=facts.relationOffsets(CALL), ids=facts.relationIds(CALL),
            owners=facts.relationOwnerIds(CALL);
        for (var entry:edges.entrySet()) {
            int row=rowByMethod.get(entry.getKey());
            List<Integer> wanted=new ArrayList<>(), actual=new ArrayList<>();
            for(MethodSymbol target:entry.getValue()) wanted.add(facts.intValue(rowByMethod.get(
                target),METHOD_ID));
            require(facts.intValue(row,INVOCATION_COUNT)==wanted.size(),"OWNER_CALL_MISMATCH");
            for(int i=offsets[row];i<offsets[row+1];i++) {
                require(facts.identity(owners[i]).equals(className),"OWNER_CALL_MISMATCH");
                    actual.add(ids[i]);
            }
            wanted.sort(Integer::compare); actual.sort(Integer::compare);
            require(wanted.equals(actual),"OWNER_CALL_MISMATCH");
        }
        contextId=facts.compilerContextId();
    }

    private final class Machine {
        private final M3PrimitiveFoldAccess fold;
        private final Map<MethodSymbol,Live> methods;
        private final Map<MethodSymbol,Map<List<Integer>,Type>> memo=new IdentityHashMap<>();
        Machine(M3PrimitiveFoldAccess fold, Map<MethodSymbol,Live> methods) { this.fold=fold;
            this.methods=methods; }
        Type invoke(Live live,List<Integer> args,int depth) {
            require(depth<=MAX_DEPTH,"EVALUATION_DEPTH");
            var cache=memo.computeIfAbsent(live.declaration().sym,ignored->new HashMap<>());
            Type known=cache.get(args);
            if(known!=null) { reused++;return known; }
            require(evaluated<MAX_MEMO,"MEMO_BUDGET");evaluated++;
            Map<VarSymbol,Type> bound=new IdentityHashMap<>();
            for(int i=0;i<args.size();i++) bound.put(live.declaration().params.get(i).sym,
                fold.integer(args.get(i)));
            Type result=eval(live.expression(),bound,depth+1);
            require(result.getKind()==live.parsed().kind(),"UNSUPPORTED_RETURN_CONVERSION");
            cache.put(List.copyOf(args),result);return result;
        }
        Type eval(JCExpression expr,Map<VarSymbol,Type> bound,int depth) {
            require(depth<=MAX_DEPTH,"EVALUATION_DEPTH");
            require(steps<MAX_STEPS,"EVALUATION_BUDGET");steps++;
            Type result;
            if(expr instanceof JCLiteral literal) result=literal.type;
            else if(expr instanceof JCIdent id) result=bound.get(id.sym);
            else if(expr instanceof JCParens p) result=eval(p.expr,bound,depth+1);
            else if(expr instanceof JCUnary unary) result=fold.unary(unary.operator,
                eval(unary.arg,bound,depth+1));
            else if(expr instanceof JCBinary binary) {
                Type left=eval(binary.lhs,bound,depth+1);
                // Runtime short-circuit control: never evaluate an untaken operand.
                if(binary.getKind()==Tree.Kind.CONDITIONAL_AND && left.isFalse()
                        || binary.getKind()==Tree.Kind.CONDITIONAL_OR && left.isTrue()) result=left;
                else result=fold.binary(binary.operator,left,eval(binary.rhs,bound,depth+1));
            } else if(expr instanceof JCConditional c) {
                Type condition=eval(c.cond,bound,depth+1);
                require(condition.hasTag(TypeTag.BOOLEAN),"UNVERIFIED_CONDITIONAL");
                result=eval(condition.isTrue()?c.truepart:c.falsepart,bound,depth+1);
            } else if(expr instanceof JCMethodInvocation call) {
                Live callee=methods.get(TreeInfo.symbol(call.meth));
                require(callee!=null,"UNBOUND_CALL");
                List<Integer> args=new ArrayList<>();
                for(var arg:call.args) {
                    Type t=eval(arg,bound,depth+1);
                    require(t.hasTag(TypeTag.INT),"UNSUPPORTED_CALL_CONVERSION");
                    args.add(((Number)t.constValue()).intValue());
                }
                result=invoke(callee,List.copyOf(args),depth+1);
            } else throw refuse("UNSUPPORTED_EXPRESSION");
            require(okType(result) && result.constValue()!=null
                    && result.getTag()==expr.type.getTag(),"ARITHMETIC_OR_UNSUPPORTED_RESULT");
            return result;
        }
    }

    private static String inputText(List<Integer> input) {
        return String.join(",",input.stream().map(String::valueOf).toList());
    }
    @Override public void finished(M3AST.Summary summary) {
        if(summary.completed() && summary.compilerErrors()==0 && !summary.consumerFailed()) {
            List<Row> output=rows.isEmpty()?inputs.stream().map(i->new Row(inputText(i),
                disposition,"-",0,0,0)).toList():rows;
            for(Row row:output)
                System.out.println("M3_INTERPRET_INPUT_V1 mode=advisory-pure-int-dag target="+
                selector
                    +" input="+row.input()+" disposition="+row.disposition()+
                        " sourceUtf16Sha256="+sourceSeal
                    +" kindBits="+row.value()+" evaluated="+row.evaluated()+" reused="+row.
                        reused()+" steps="+row.steps());
            System.out.println("M3_INTERPRET_INPUT_SUMMARY_V1 target="+selector+
                " compilerContextId="+contextId
                    +" methods="+atomCount+" evaluated="+evaluated+" reused="+reused+" steps="+
                        steps);
        }
        graph=Map.of();rows.clear();sourceSeal=contextId="-";
    }
}

/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Method references to String.equals, strip, translateEscapes and repeat stay exact, and
 *          no String method of Java 21 gets an overload with a new argument count, so javac
 *          resolves overloads and infers types exactly as stock Java 21 does, also for
 *          MethodRefStuck.java of this directory
 * @modules jdk.compiler
 * @run main M3StringMethodRefExactnessCompat
 */

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

public class M3StringMethodRefExactnessCompat {
    // A reference such as s::equals is exact only while String declares one method named equals
    // (JLS 15.13.1). Then 15.12.2.5 prefers pick(Predicate) and inference inside the implicitly
    // typed lambdas sees Optional<Boolean>. A second String method named equals, even a static
    // one of another arity, makes the reference inexact: pick becomes ambiguous and the
    // MethodRefStuck diagnostic changes. The same holds for strip, translateEscapes and repeat.
    // All sources compile against the running JDK's own modules, never with --release, so its
    // actual String API is the one being checked.
    private static final String EQUALS_SOURCE = """
            import java.util.Optional;
            import java.util.function.*;
            import java.util.stream.Stream;

            @SuppressWarnings("overloads")
            class Shapes {
                static boolean pick(Predicate<String> predicate) { return true; }
                static <R> R pick(Function<String, R> function) { return null; }

                static class J {
                    J(Optional<Boolean> value) { }
                }

                void shapes(Stream<String> xs, Optional<String> x, String s) {
                    pick(s::equals);
                    var picked = pick(s::equals);
                    xs.map(c -> { return new J(x.map(c::equals)); });
                    var mapped = xs.map(c -> new J(x.map(c::equals)));
                    var optional = x.map(s::equals);
                    xs.filter(s::equals);
                    var found = xs.anyMatch("m3"::equals);
                }
            }
            """;

    // Recorded with stock javac 21 (no M3 API) from EQUALS_SOURCE; the same list must result here.
    private static final List<String> EQUALS_EXPECTED = List.of(
            "EXPRESSION_STATEMENT pick(s::equals) => "
                + "Shapes#pick(java.util.function.Predicate)"
                + " : boolean"
                + " [s::equals -> java.lang.String#equals(java.lang.Object)]",
            "VARIABLE pick(s::equals) => "
                + "Shapes#pick(java.util.function.Predicate)"
                + " : boolean"
                + " [s::equals -> java.lang.String#equals(java.lang.Object)]",
            "EXPRESSION_STATEMENT xs.map(c -> { return new J(x.map(c::equals)); }) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<Shapes.J>"
                + " [lambda]",
            "NEW_CLASS x.map(c::equals) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.Boolean>"
                + " [c::equals -> java.lang.String#equals(java.lang.Object)]",
            "VARIABLE xs.map(c -> new J(x.map(c::equals))) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<Shapes.J>"
                + " [lambda]",
            "NEW_CLASS x.map(c::equals) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.Boolean>"
                + " [c::equals -> java.lang.String#equals(java.lang.Object)]",
            "VARIABLE x.map(s::equals) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.Boolean>"
                + " [s::equals -> java.lang.String#equals(java.lang.Object)]",
            "EXPRESSION_STATEMENT xs.filter(s::equals) => "
                + "java.util.stream.Stream#filter(java.util.function.Predicate)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [s::equals -> java.lang.String#equals(java.lang.Object)]",
            "VARIABLE xs.anyMatch(\"m3\"::equals) => "
                + "java.util.stream.Stream#anyMatch(java.util.function.Predicate)"
                + " : boolean"
                + " [\"m3\"::equals -> java.lang.String#equals(java.lang.Object)]");

    // Shapes for the Java 21 String methods that take no argument, strip() and translateEscapes();
    // NAME stands for the method. Each shape is ordinary Java 21 code whose outcome depends on the
    // reference being exact: overloaded targets (submit, schedule, task, pick), generic methods
    // whose type arguments come only from the reference (toMap, groupingBy, comparing, compose)
    // and references inside implicitly typed lambdas. The rest lock that nothing else changes.
    private static final String UNARY_SOURCE = """
            import java.util.*;
            import java.util.concurrent.*;
            import java.util.function.*;
            import java.util.stream.*;

            @SuppressWarnings("overloads")
            class Unary {
                static boolean pick(Predicate<String> predicate) { return true; }
                static <R> R pick(Function<String, R> function) { return null; }
                static void task(Runnable runnable) { }
                static <T> T task(Supplier<T> supplier) { return null; }
                record K(Optional<String> value) { }

                String s;
                Stream<String> xs;
                Optional<String> x;
                List<String> list;
                ExecutorService ex;
                ScheduledExecutorService ses;
                CompletableFuture<String> cf;

                void submit() { ex.submit(s::NAME); }
                void submitVar() { var f = ex.submit(s::NAME); }
                void submitFuture() { Future<String> f = ex.submit(s::NAME); }
                void schedule() { var f = ses.schedule(s::NAME, 1, TimeUnit.SECONDS); }
                void taskStatement() { task(s::NAME); }
                void taskVar() { var t = task(s::NAME); }
                void supplyAsync() { var a = CompletableFuture.supplyAsync(s::NAME); }
                void thread() { new Thread(s::NAME); }
                void pickStatement() { pick(String::NAME); }
                void pickVar() { var p = pick(String::NAME); }
                void streamMap() { xs.map(String::NAME); }
                void streamMapVar() { var y = xs.map(String::NAME); }
                void optionalMap() { var o = x.map(String::NAME); }
                void thenApply() { var t = cf.thenApply(String::NAME); }
                void toMapCollect() { var m = xs.collect(Collectors.toMap(String::NAME, String::length)); }
                void toMapCollectIdentity() { var m = xs.collect(Collectors.toMap(String::NAME, Function.identity())); }
                void toMapVar() { var c = Collectors.toMap(String::NAME, v -> v); }
                void toMapVarIdentity() { var c = Collectors.toMap(String::NAME, Function.identity()); }
                void groupingByVar() { var c = Collectors.groupingBy(String::NAME); }
                void comparingVar() { var c = Comparator.comparing(String::NAME); }
                void comparingReversed() { list.sort(Comparator.comparing(String::NAME).reversed()); }
                void comparingThen() { list.sort(Comparator.comparing(String::NAME).thenComparing(String::length)); }
                void compose() { var c = Function.<String>identity().compose(String::NAME); }
                void lambdaBlock() { xs.map(c -> { return new K(x.map(String::NAME)); }); }
                void lambdaExpression() { var y = xs.map(c -> new K(Optional.of(c).map(String::NAME))); }
                void lambdaFlatMap() { var y = xs.flatMap(c -> Stream.of(c).map(String::NAME)); }
            }
            """;

    // Recorded with stock javac 21 from UNARY_SOURCE, once with NAME = strip and once with
    // NAME = translateEscapes; both gave this list with the method name in place of NAME.
    private static final List<String> UNARY_EXPECTED = List.of(
            "EXPRESSION_STATEMENT ex.submit(s::NAME) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [s::NAME -> java.lang.String#NAME()]",
            "VARIABLE ex.submit(s::NAME) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [s::NAME -> java.lang.String#NAME()]",
            "VARIABLE ex.submit(s::NAME) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [s::NAME -> java.lang.String#NAME()]",
            "VARIABLE ses.schedule(s::NAME, 1, TimeUnit.SECONDS) => "
                + "java.util.concurrent.ScheduledExecutorService#schedule(java.util.concurrent.Callable,long,java.util.concurrent.TimeUnit)"
                + " : java.util.concurrent.ScheduledFuture<java.lang.String>"
                + " [s::NAME -> java.lang.String#NAME()]",
            "EXPRESSION_STATEMENT task(s::NAME) => "
                + "Unary#task(java.util.function.Supplier)"
                + " : java.lang.String"
                + " [s::NAME -> java.lang.String#NAME()]",
            "VARIABLE task(s::NAME) => "
                + "Unary#task(java.util.function.Supplier)"
                + " : java.lang.String"
                + " [s::NAME -> java.lang.String#NAME()]",
            "VARIABLE CompletableFuture.supplyAsync(s::NAME) => "
                + "java.util.concurrent.CompletableFuture#supplyAsync(java.util.function.Supplier)"
                + " : java.util.concurrent.CompletableFuture<java.lang.String>"
                + " [s::NAME -> java.lang.String#NAME()]",
            "EXPRESSION_STATEMENT new Thread(s::NAME) => "
                + "java.lang.Thread#<init>(java.lang.Runnable)"
                + " : java.lang.Thread"
                + " [s::NAME -> java.lang.String#NAME()]",
            "EXPRESSION_STATEMENT pick(String::NAME) => "
                + "Unary#pick(java.util.function.Function)"
                + " : java.lang.String"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE pick(String::NAME) => "
                + "Unary#pick(java.util.function.Function)"
                + " : java.lang.String"
                + " [String::NAME -> java.lang.String#NAME()]",
            "EXPRESSION_STATEMENT xs.map(String::NAME) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE xs.map(String::NAME) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE x.map(String::NAME) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE cf.thenApply(String::NAME) => "
                + "java.util.concurrent.CompletableFuture#thenApply(java.util.function.Function)"
                + " : java.util.concurrent.CompletableFuture<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "METHOD_INVOCATION Collectors.toMap(String::NAME, String::length) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.String,capture of ?,java.util.Map<java.lang.String,java.lang.Integer>>"
                + " [String::NAME -> java.lang.String#NAME(), String::length -> java.lang.String#length()]",
            "METHOD_INVOCATION Collectors.toMap(String::NAME, Function.identity()) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.String,capture of ?,java.util.Map<java.lang.String,java.lang.String>>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE Collectors.toMap(String::NAME, v -> v) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.String,capture of ?,java.util.Map<java.lang.String,java.lang.String>>"
                + " [String::NAME -> java.lang.String#NAME(), lambda]",
            "VARIABLE Collectors.toMap(String::NAME, Function.identity()) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.String,capture of ?,java.util.Map<java.lang.String,java.lang.Object>>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE Collectors.groupingBy(String::NAME) => "
                + "java.util.stream.Collectors#groupingBy(java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.String,capture of ?,java.util.Map<java.lang.String,java.util.List<java.lang.String>>>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE Comparator.comparing(String::NAME) => "
                + "java.util.Comparator#comparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "MEMBER_SELECT Comparator.comparing(String::NAME) => "
                + "java.util.Comparator#comparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "METHOD_INVOCATION Comparator.comparing(String::NAME).thenComparing(String::length) => "
                + "java.util.Comparator#thenComparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.String>"
                + " [String::length -> java.lang.String#length()]",
            "MEMBER_SELECT Comparator.comparing(String::NAME) => "
                + "java.util.Comparator#comparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE Function.<String>identity().compose(String::NAME) => "
                + "java.util.function.Function#compose(java.util.function.Function)"
                + " : java.util.function.Function<java.lang.String,java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "EXPRESSION_STATEMENT xs.map(c -> { return new K(x.map(String::NAME)); }) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<Unary.K>"
                + " [lambda]",
            "NEW_CLASS x.map(String::NAME) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE xs.map(c -> new K(Optional.of(c).map(String::NAME))) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<Unary.K>"
                + " [lambda]",
            "NEW_CLASS Optional.of(c).map(String::NAME) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]",
            "VARIABLE xs.flatMap(c -> Stream.of(c).map(String::NAME)) => "
                + "java.util.stream.Stream#flatMap(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [lambda]",
            "LAMBDA_EXPRESSION Stream.of(c).map(String::NAME) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [String::NAME -> java.lang.String#NAME()]");

    // Shapes for repeat(int), the Java 21 String method that takes one int.
    private static final String REPEAT_SOURCE = """
            import java.util.*;
            import java.util.concurrent.*;
            import java.util.function.*;
            import java.util.stream.*;

            @SuppressWarnings("overloads")
            class Repeat {
                static boolean pickInt(IntPredicate predicate) { return true; }
                static <R> R pickInt(IntFunction<R> function) { return null; }
                static boolean pick2(BiPredicate<String, Integer> predicate) { return true; }
                static <R> R pick2(BiFunction<String, Integer, R> function) { return null; }

                String s;
                Stream<String> xs;
                CompletableFuture<String> cf;
                Map<String, Integer> counts;

                void pickIntStatement() { pickInt(s::repeat); }
                void pickIntVar() { var p = pickInt(s::repeat); }
                void pick2Statement() { pick2(String::repeat); }
                void pick2Var() { var p = pick2(String::repeat); }
                void mapToObj() { var y = IntStream.range(0, 3).mapToObj(s::repeat); }
                void streamMap() { var y = Stream.of(1, 2).map(s::repeat); }
                void optionalMap() { var o = Optional.of(2).map(s::repeat); }
                void thenApply() { var t = CompletableFuture.completedFuture(3).thenApply(s::repeat); }
                void toMapCollect() { var m = Stream.of(1, 2).collect(Collectors.toMap(Function.identity(), s::repeat)); }
                void toMapVar() { var c = Collectors.toMap(i -> i, s::repeat); }
                void comparingVar() { var c = Comparator.comparing(s::repeat); }
                void comparingReversed() { var c = Comparator.comparing(s::repeat).reversed(); }
                void forEach() { counts.forEach(String::repeat); }
                void biFunction() { BiFunction<String, Integer, String> f = String::repeat; }
                void thenCombine() { var t = cf.thenCombine(CompletableFuture.completedFuture(2), String::repeat); }
                void lambdaExpression() { var y = xs.map(c -> Optional.of(2).map(c::repeat)); }
            }
            """;

    // Recorded with stock javac 21 from REPEAT_SOURCE.
    private static final List<String> REPEAT_EXPECTED = List.of(
            "EXPRESSION_STATEMENT pickInt(s::repeat) => "
                + "Repeat#pickInt(java.util.function.IntFunction)"
                + " : java.lang.String"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE pickInt(s::repeat) => "
                + "Repeat#pickInt(java.util.function.IntFunction)"
                + " : java.lang.String"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "EXPRESSION_STATEMENT pick2(String::repeat) => "
                + "Repeat#pick2(java.util.function.BiFunction)"
                + " : java.lang.String"
                + " [String::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE pick2(String::repeat) => "
                + "Repeat#pick2(java.util.function.BiFunction)"
                + " : java.lang.String"
                + " [String::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE IntStream.range(0, 3).mapToObj(s::repeat) => "
                + "java.util.stream.IntStream#mapToObj(java.util.function.IntFunction)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE Stream.of(1, 2).map(s::repeat) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE Optional.of(2).map(s::repeat) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.String>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE CompletableFuture.completedFuture(3).thenApply(s::repeat) => "
                + "java.util.concurrent.CompletableFuture#thenApply(java.util.function.Function)"
                + " : java.util.concurrent.CompletableFuture<java.lang.String>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "METHOD_INVOCATION Collectors.toMap(Function.identity(), s::repeat) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.Integer,capture of ?,java.util.Map<java.lang.Integer,java.lang.String>>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE Collectors.toMap(i -> i, s::repeat) => "
                + "java.util.stream.Collectors#toMap(java.util.function.Function,java.util.function.Function)"
                + " : java.util.stream.Collector<java.lang.Integer,capture of ?,java.util.Map<java.lang.Integer,java.lang.String>>"
                + " [lambda, s::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE Comparator.comparing(s::repeat) => "
                + "java.util.Comparator#comparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.Integer>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "MEMBER_SELECT Comparator.comparing(s::repeat) => "
                + "java.util.Comparator#comparing(java.util.function.Function)"
                + " : java.util.Comparator<java.lang.Integer>"
                + " [s::repeat -> java.lang.String#repeat(int)]",
            "EXPRESSION_STATEMENT counts.forEach(String::repeat) => "
                + "java.util.Map#forEach(java.util.function.BiConsumer)"
                + " : void"
                + " [String::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE String::repeat"
                + " : java.util.function.BiFunction<java.lang.String,java.lang.Integer,java.lang.String>"
                + " -> java.lang.String#repeat(int)",
            "VARIABLE cf.thenCombine(CompletableFuture.completedFuture(2), String::repeat) => "
                + "java.util.concurrent.CompletableFuture#thenCombine(java.util.concurrent.CompletionStage,java.util.function.BiFunction)"
                + " : java.util.concurrent.CompletableFuture<java.lang.String>"
                + " [String::repeat -> java.lang.String#repeat(int)]",
            "VARIABLE xs.map(c -> Optional.of(2).map(c::repeat)) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.util.Optional<java.lang.String>>"
                + " [lambda]",
            "LAMBDA_EXPRESSION Optional.of(2).map(c::repeat) => "
                + "java.util.Optional#map(java.util.function.Function)"
                + " : java.util.Optional<java.lang.String>"
                + " [c::repeat -> java.lang.String#repeat(int)]");

    // A new argument count of an overloaded name does harm as well. A reference fits a function
    // type only when the method has an overload with a matching argument count (JLS 15.12.2.1), so
    // each call below has one candidate in Java 21. A split without arguments, or a replace with
    // three, would add the second candidate and make the call ambiguous.
    private static final String COUNTS_SOURCE = """
            import java.util.function.*;
            import java.util.stream.*;

            @SuppressWarnings("overloads")
            class Counts {
                interface F3<A, B, C, R> { R apply(A a, B b, C c); }
                interface F4<A, B, C, D, R> { R apply(A a, B b, C c, D d); }

                static void parts(Supplier<String[]> f) { }
                static void parts(Function<String, String[]> f) { }
                static void partsOf(Function<String, String[]> f) { }
                static void partsOf(BiFunction<String, String, String[]> f) { }
                static void text(BiFunction<CharSequence, CharSequence, String> f) { }
                static void text(F3<CharSequence, CharSequence, Integer, String> f) { }
                static void textOf(F3<String, CharSequence, CharSequence, String> f) { }
                static void textOf(F4<String, String, String, Integer, String> f) { }

                void splitBound(String s) { parts(s::split); }
                void splitUnbound() { partsOf(String::split); }
                void replaceBound(String s) { text(s::replace); }
                void replaceUnbound() { textOf(String::replace); }
                void splitMap(Stream<String> xs, String s) { var y = xs.map(s::split); }
            }
            """;

    // Recorded with stock javac 21 from COUNTS_SOURCE.
    private static final List<String> COUNTS_EXPECTED = List.of(
            "EXPRESSION_STATEMENT parts(s::split) => "
                + "Counts#parts(java.util.function.Function)"
                + " : void"
                + " [s::split -> java.lang.String#split(java.lang.String)]",
            "EXPRESSION_STATEMENT partsOf(String::split) => "
                + "Counts#partsOf(java.util.function.BiFunction)"
                + " : void"
                + " [String::split -> java.lang.String#split(java.lang.String)]",
            "EXPRESSION_STATEMENT text(s::replace) => "
                + "Counts#text(java.util.function.BiFunction)"
                + " : void"
                + " [s::replace -> java.lang.String#replace(java.lang.CharSequence,"
                + "java.lang.CharSequence)]",
            "EXPRESSION_STATEMENT textOf(String::replace) => "
                + "Counts#textOf(Counts.F3)"
                + " : void"
                + " [String::replace -> java.lang.String#replace(java.lang.CharSequence,"
                + "java.lang.CharSequence)]",
            "VARIABLE xs.map(s::split) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.lang.String[]>"
                + " [s::split -> java.lang.String#split(java.lang.String)]");

    // The argument counts of every public method name of Java 21's String, recorded with stock
    // JDK 21; "static" marks static methods and "..." variable arity. A method of another name may
    // be added, but these names keep exactly these counts.
    private static final String STRING_COUNTS = """
            charAt 1; chars 0; codePointAt 1; codePointBefore 1; codePointCount 2; codePoints 0;
            compareTo 1; compareToIgnoreCase 1; concat 1; contains 1; contentEquals 1;
            copyValueOf static 1, static 3; describeConstable 0; endsWith 1; equals 1;
            equalsIgnoreCase 1; format static 2..., static 3...; formatted 1...;
            getBytes 0, 1, 4; getChars 4; getClass 0; hashCode 0; indent 1; indexOf 1, 2, 3;
            intern 0; isBlank 0; isEmpty 0; join static 2, static 2...; lastIndexOf 1, 2;
            length 0; lines 0; matches 1; notify 0; notifyAll 0; offsetByCodePoints 2;
            regionMatches 4, 5; repeat 1; replace 2; replaceAll 2; replaceFirst 2;
            resolveConstantDesc 1; split 1, 2; splitWithDelimiters 2; startsWith 1, 2; strip 0;
            stripIndent 0; stripLeading 0; stripTrailing 0; subSequence 2; substring 1, 2;
            toCharArray 0; toLowerCase 0, 1; toString 0; toUpperCase 0, 1; transform 1;
            translateEscapes 0; trim 0; valueOf static 1, static 3; wait 0, 1, 2""";

    // Path.resolve(Path, Path...) and resolve(String, String...) are JDK 22 methods (JDK-8262742)
    // that keep their names here. The usual references to resolve mean the same as in Java 21.
    private static final String RESOLVE_SOURCE = """
            import java.nio.file.Path;
            import java.util.function.*;
            import java.util.stream.*;

            @SuppressWarnings("overloads")
            class Resolve {
                static void one(Function<Path, Path> f) { }
                static void one(BiFunction<Path, Path, Path> f) { }

                void map(Stream<Path> xs, Path p) { var y = xs.map(p::resolve); }
                void reduce(Stream<Path> xs, Path p) { var y = xs.reduce(p, Path::resolve); }
                void function(Path p) { Function<Path, Path> f = p::resolve; }
                void operator() { BinaryOperator<Path> f = Path::resolve; }
                void cast(Path p) { one((Function<Path, Path>) p::resolve); }
            }
            """;

    // Recorded with stock javac 21 from RESOLVE_SOURCE.
    private static final List<String> RESOLVE_EXPECTED = List.of(
            "VARIABLE xs.map(p::resolve) => "
                + "java.util.stream.Stream#map(java.util.function.Function)"
                + " : java.util.stream.Stream<java.nio.file.Path>"
                + " [p::resolve -> java.nio.file.Path#resolve(java.nio.file.Path)]",
            "VARIABLE xs.reduce(p, Path::resolve) => "
                + "java.util.stream.Stream#reduce(java.lang.Object,"
                + "java.util.function.BinaryOperator)"
                + " : java.nio.file.Path"
                + " [Path::resolve -> java.nio.file.Path#resolve(java.nio.file.Path)]",
            "VARIABLE p::resolve"
                + " : java.util.function.Function<java.nio.file.Path,java.nio.file.Path>"
                + " -> java.nio.file.Path#resolve(java.nio.file.Path)",
            "VARIABLE Path::resolve"
                + " : java.util.function.BinaryOperator<java.nio.file.Path>"
                + " -> java.nio.file.Path#resolve(java.nio.file.Path)");

    // A known difference: Java 21 compiles these three calls, and they are ambiguous here
    // because resolve has the new argument counts. The cast in RESOLVE_SOURCE is the way out.
    private static final String AMBIGUOUS_SOURCE = """
            import java.nio.file.Path;
            import java.util.function.*;

            class Ambiguous {
                interface F3<A, B, C, R> { R apply(A a, B b, C c); }

                static void one(Function<Path, Path> f) { }
                static void one(BiFunction<Path, Path, Path> f) { }
                static void two(BiFunction<Path, Path, Path> f) { }
                static void two(F3<Path, Path, Path, Path> f) { }
                static void same(UnaryOperator<Path> f) { }
                static void same(BinaryOperator<Path> f) { }

                void bound(Path p) { one(p::resolve); }
                void unbound() { two(Path::resolve); }
                void operator(Path p) { same(p::resolve); }
            }
            """;

    private static final List<String> AMBIGUOUS_EXPECTED = List.of(
            "14 compiler.err.ref.ambiguous",
            "15 compiler.err.ref.ambiguous",
            "16 compiler.err.ref.ambiguous");

    // Recorded with stock javac 21 by compiling MethodRefStuck.java of this directory; it is also
    // the content of MethodRefStuck.out, which this test requires to stay equal.
    private static final List<String> STUCK_EXPECTED = List.of(
            "MethodRefStuck.java:15:18: compiler.err.cant.apply.symbol: kindname.constructor, I, boolean,"
                + " java.util.Optional<java.lang.Boolean>, kindname.class, MethodRefStuck.I,"
                + " (compiler.misc.no.conforming.assignment.exists:"
                + " (compiler.misc.infer.no.conforming.instance.exists: U, java.util.Optional<U>, boolean))",
            "1 error");

    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();
        int resolutions = check("Shapes", EQUALS_SOURCE, EQUALS_EXPECTED, failures);
        for (String name : List.of("strip", "translateEscapes")) {
            resolutions += check("Unary", UNARY_SOURCE.replace("NAME", name),
                    UNARY_EXPECTED.stream().map(line -> line.replace("NAME", name)).toList(), failures);
        }
        resolutions += check("Repeat", REPEAT_SOURCE, REPEAT_EXPECTED, failures);
        resolutions += check("Counts", COUNTS_SOURCE, COUNTS_EXPECTED, failures);
        resolutions += check("Resolve", RESOLVE_SOURCE, RESOLVE_EXPECTED, failures);
        checkStringCounts(failures);
        List<String> ambiguous = errors("Ambiguous", AMBIGUOUS_SOURCE);
        if (!ambiguous.equals(AMBIGUOUS_EXPECTED)) {
            failures.add("Path.resolve: the documented difference changed\nexpected:\n  "
                    + String.join("\n  ", AMBIGUOUS_EXPECTED) + "\nactual:\n  "
                    + String.join("\n  ", ambiguous));
        }
        // MethodRefStuck.java is the existing jtreg test of this directory; it compiles with
        // @compile/fail/ref=MethodRefStuck.out, so its golden output must equal STUCK_EXPECTED.
        Path dir = Path.of(System.getProperty("test.src", "."));
        List<String> golden = Files.readAllLines(dir.resolve("MethodRefStuck.out"));
        if (!golden.equals(STUCK_EXPECTED)) {
            failures.add("MethodRefStuck.out is not the stock Java 21 diagnostic:\n  "
                    + String.join("\n  ", golden));
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StringWriter raw = new StringWriter();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, Locale.ROOT, null)) {
            compiler.getTask(raw, files, null, List.of("-proc:none", "-XDrawDiagnostics", "-d",
                    Files.createTempDirectory(Path.of("."), "stuck").toString()), null,
                    files.getJavaFileObjects(dir.resolve("MethodRefStuck.java"))).call();
        }
        List<String> stuck = raw.toString().lines().toList();
        stuck.forEach(line -> System.out.println("ACTUAL STUCK " + line));
        if (!stuck.equals(STUCK_EXPECTED)) {
            failures.add("MethodRefStuck inference differs from stock Java 21\nexpected:\n  "
                    + String.join("\n  ", STUCK_EXPECTED) + "\nactual:\n  " + String.join("\n  ", stuck));
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " check(s) differ from stock Java 21:\n"
                    + String.join("\n", failures));
        }
        System.out.println("PASS resolutions=" + resolutions + " stuckDiagnostics=" + stuck.size());
    }

    // Compiles one source and compares its resolutions with the stock Java 21 list; any
    // diagnostic, even a warning, is a difference, because the stock compile has none.
    static int check(String name, String source, List<String> expected, List<String> failures) throws Exception {
        List<String> actual = new ArrayList<>();
        List<String> diagnostics = compile(name, source, List.of("-proc:none", "-Xlint:all"), actual);
        actual.forEach(line -> System.out.println("ACTUAL " + line));
        if (!diagnostics.isEmpty()) {
            failures.add(name + ": stock Java 21 source must compile without diagnostics:\n  "
                    + String.join("\n  ", diagnostics));
        }
        if (!actual.equals(expected)) {
            failures.add(name + ": overload resolution differs from stock Java 21\nexpected:\n  "
                    + String.join("\n  ", expected) + "\nactual:\n  " + String.join("\n  ", actual));
        }
        return actual.size();
    }

    // Compares the argument counts of the method names of Java 21's String with STRING_COUNTS.
    static void checkStringCounts(List<String> failures) {
        Map<String, TreeSet<String>> counts = new TreeMap<>();
        for (Method method : String.class.getMethods()) {
            if (method.isSynthetic()) continue;
            counts.computeIfAbsent(method.getName(), name -> new TreeSet<>()).add(
                    (Modifier.isStatic(method.getModifiers()) ? "static " : "")
                    + method.getParameterCount() + (method.isVarArgs() ? "..." : ""));
        }
        for (String entry : STRING_COUNTS.replace('\n', ' ').split("; *")) {
            String name = entry.substring(0, entry.indexOf(' '));
            String actual = name + " " + String.join(", ", counts.get(name));
            if (!actual.equals(entry)) {
                failures.add("String has the argument counts [" + actual
                        + "], stock Java 21 has [" + entry + "]");
            }
        }
    }

    // The line and the code of every error in a source.
    static List<String> errors(String name, String source) {
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        ToolProvider.getSystemJavaCompiler().getTask(null, null, collector,
                List.of("-proc:none"), null, List.of(file(name, source))).call();
        return collector.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                .map(diagnostic -> diagnostic.getLineNumber() + " " + diagnostic.getCode())
                .toList();
    }

    static JavaFileObject file(String name, String source) {
        return new SimpleJavaFileObject(URI.create("string:///" + name + ".java"), JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) { return source; }
        };
    }

    static List<String> compile(String name, String source, List<String> options, List<String> out)
            throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        JavacTask task = (JavacTask) compiler.getTask(null, null, collector, options, null,
                List.of(file(name, source)));
        Trees trees = Trees.instance(task);
        Types types = task.getTypes();
        task.addTaskListener(new TaskListener() {
            @Override public void finished(TaskEvent event) {
                if (event.getKind() != TaskEvent.Kind.ANALYZE) return;
                CompilationUnitTree unit = event.getCompilationUnit();
                SourcePositions positions = trees.getSourcePositions();
                new TreePathScanner<Void, Void>() {
                    @Override public Void visitMethodInvocation(MethodInvocationTree tree, Void unused) {
                        record(getCurrentPath(), tree.getArguments());
                        return super.visitMethodInvocation(tree, unused);
                    }

                    @Override public Void visitNewClass(NewClassTree tree, Void unused) {
                        record(getCurrentPath(), tree.getArguments());
                        return super.visitNewClass(tree, unused);
                    }

                    // A reference that initializes a variable directly: its function type and
                    // compile-time declaration.
                    @Override public Void visitVariable(VariableTree tree, Void unused) {
                        if (tree.getInitializer() instanceof MemberReferenceTree reference) {
                            TreePath path = new TreePath(getCurrentPath(), reference);
                            out.add("VARIABLE " + text(reference) + " : " + type(trees.getTypeMirror(path))
                                    + " -> " + method(trees.getElement(path)));
                        }
                        return super.visitVariable(tree, unused);
                    }

                    private void record(TreePath path, List<? extends ExpressionTree> arguments) {
                        List<String> functional = new ArrayList<>();
                        for (ExpressionTree argument : arguments) {
                            if (argument instanceof MemberReferenceTree reference) {
                                functional.add(text(reference) + " -> "
                                        + method(trees.getElement(new TreePath(path, reference))));
                            } else if (argument instanceof LambdaExpressionTree) {
                                functional.add("lambda");
                            }
                        }
                        if (functional.isEmpty()) return;
                        out.add(path.getParentPath().getLeaf().getKind() + " " + text(path.getLeaf())
                                + " => " + method(trees.getElement(path)) + " : "
                                + type(trees.getTypeMirror(path)) + " [" + String.join(", ", functional) + "]");
                    }

                    private String text(Tree tree) {
                        return source.substring((int) positions.getStartPosition(unit, tree),
                                (int) positions.getEndPosition(unit, tree));
                    }

                    private String method(Element element) {
                        if (!(element instanceof ExecutableElement method)) return String.valueOf(element);
                        return ((TypeElement) method.getEnclosingElement()).getQualifiedName() + "#"
                                + method.getSimpleName() + method.getParameters().stream()
                                        .map(parameter -> types.erasure(parameter.asType()).toString())
                                        .collect(Collectors.joining(",", "(", ")"));
                    }
                }.scan(unit, null);
            }
        });
        task.call();
        List<String> diagnostics = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diagnostic : collector.getDiagnostics()) {
            diagnostics.add(diagnostic.getKind() + " " + diagnostic.getLineNumber() + ":"
                    + diagnostic.getColumnNumber() + ": " + diagnostic.getMessage(Locale.ROOT));
        }
        return diagnostics;
    }

    // Captured wildcards print with an identity hash in javac; normalize them to stay deterministic.
    static String type(TypeMirror type) {
        if (type == null) return "null";
        if (type instanceof DeclaredType declared) {
            String name = ((TypeElement) declared.asElement()).getQualifiedName().toString();
            List<? extends TypeMirror> arguments = declared.getTypeArguments();
            return arguments.isEmpty() ? name : arguments.stream().map(M3StringMethodRefExactnessCompat::type)
                    .collect(Collectors.joining(",", name + "<", ">"));
        }
        String text = type.toString();
        return text.startsWith("capture#") ? "capture of " + text.substring(text.indexOf(" of ") + 4) : text;
    }
}

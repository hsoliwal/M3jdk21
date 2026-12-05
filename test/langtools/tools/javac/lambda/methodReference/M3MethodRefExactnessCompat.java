/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Method references to the functional methods of Runnable, Callable, Supplier,
 *          Consumer, Function and Executor stay exact, so javac resolves overloads and
 *          infers types exactly as stock Java 21 does
 * @modules jdk.compiler
 * @run main M3MethodRefExactnessCompat
 */

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
import javax.tools.ToolProvider;

public class M3MethodRefExactnessCompat {
    // Each call has more than one stock Java 21 candidate. javac separates them only because the
    // method reference argument is exact (JLS 15.13.1) and 15.12.2.5 then prefers one functional
    // interface. A second method named run, call, get, accept, apply or execute makes the
    // reference inexact, and submit, Executors.callable, pick and use become ambiguous.
    // The source is compiled against the running JDK's own modules, never with --release, so
    // its actual API is the one being checked.
    private static final String SOURCE = """
            import java.util.concurrent.*;
            import java.util.function.*;

            @SuppressWarnings("overloads")
            class Shapes {
                static void pick(Consumer<String> consumer) { }
                static <R> R pick(Function<String, R> function) { return null; }
                static void use(Consumer<Runnable> consumer) { }
                static <R> R use(Function<Runnable, R> function) { return null; }

                void shapes(ExecutorService es, Executor ex, Runnable r, Callable<String> c,
                        Supplier<String> s, Consumer<String> k, Function<String, Integer> fn) {
                    es.submit(r::run);
                    Future<?> submittedRunnable = es.submit(r::run);
                    es.submit(c::call);
                    Future<String> submittedCallable = es.submit(c::call);
                    var inferredCallable = es.submit(c::call);
                    es.submit(s::get);
                    var inferredSupplier = es.submit(s::get);
                    CompletableFuture.runAsync(r::run);
                    CompletableFuture<Void> async = CompletableFuture.runAsync(r::run);
                    var inferredAsync = CompletableFuture.supplyAsync(s::get);
                    new Thread(r::run);
                    Thread thread = new Thread(r::run);
                    Executors.callable(r::run);
                    var adapted = Executors.callable(r::run);
                    pick(k::accept);
                    var applied = pick(fn::apply);
                    use(ex::execute);
                }
            }
            """;

    // Recorded with stock javac 21 (no M3 API) from SOURCE above; the same list must result here.
    private static final List<String> EXPECTED = List.of(
            "EXPRESSION_STATEMENT es.submit(r::run) => "
                + "java.util.concurrent.ExecutorService#submit(java.lang.Runnable)"
                + " : java.util.concurrent.Future<capture of ?>"
                + " [r::run -> java.lang.Runnable#run()]",
            "VARIABLE es.submit(r::run) => "
                + "java.util.concurrent.ExecutorService#submit(java.lang.Runnable)"
                + " : java.util.concurrent.Future<capture of ?>"
                + " [r::run -> java.lang.Runnable#run()]",
            "EXPRESSION_STATEMENT es.submit(c::call) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [c::call -> java.util.concurrent.Callable#call()]",
            "VARIABLE es.submit(c::call) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [c::call -> java.util.concurrent.Callable#call()]",
            "VARIABLE es.submit(c::call) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [c::call -> java.util.concurrent.Callable#call()]",
            "EXPRESSION_STATEMENT es.submit(s::get) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [s::get -> java.util.function.Supplier#get()]",
            "VARIABLE es.submit(s::get) => "
                + "java.util.concurrent.ExecutorService#submit(java.util.concurrent.Callable)"
                + " : java.util.concurrent.Future<java.lang.String>"
                + " [s::get -> java.util.function.Supplier#get()]",
            "EXPRESSION_STATEMENT CompletableFuture.runAsync(r::run) => "
                + "java.util.concurrent.CompletableFuture#runAsync(java.lang.Runnable)"
                + " : java.util.concurrent.CompletableFuture<java.lang.Void>"
                + " [r::run -> java.lang.Runnable#run()]",
            "VARIABLE CompletableFuture.runAsync(r::run) => "
                + "java.util.concurrent.CompletableFuture#runAsync(java.lang.Runnable)"
                + " : java.util.concurrent.CompletableFuture<java.lang.Void>"
                + " [r::run -> java.lang.Runnable#run()]",
            "VARIABLE CompletableFuture.supplyAsync(s::get) => "
                + "java.util.concurrent.CompletableFuture#supplyAsync(java.util.function.Supplier)"
                + " : java.util.concurrent.CompletableFuture<java.lang.String>"
                + " [s::get -> java.util.function.Supplier#get()]",
            "EXPRESSION_STATEMENT new Thread(r::run) => "
                + "java.lang.Thread#<init>(java.lang.Runnable)"
                + " : java.lang.Thread"
                + " [r::run -> java.lang.Runnable#run()]",
            "VARIABLE new Thread(r::run) => "
                + "java.lang.Thread#<init>(java.lang.Runnable)"
                + " : java.lang.Thread"
                + " [r::run -> java.lang.Runnable#run()]",
            "EXPRESSION_STATEMENT Executors.callable(r::run) => "
                + "java.util.concurrent.Executors#callable(java.lang.Runnable)"
                + " : java.util.concurrent.Callable<java.lang.Object>"
                + " [r::run -> java.lang.Runnable#run()]",
            "VARIABLE Executors.callable(r::run) => "
                + "java.util.concurrent.Executors#callable(java.lang.Runnable)"
                + " : java.util.concurrent.Callable<java.lang.Object>"
                + " [r::run -> java.lang.Runnable#run()]",
            "EXPRESSION_STATEMENT pick(k::accept) => "
                + "Shapes#pick(java.util.function.Consumer)"
                + " : void"
                + " [k::accept -> java.util.function.Consumer#accept(java.lang.Object)]",
            "VARIABLE pick(fn::apply) => "
                + "Shapes#pick(java.util.function.Function)"
                + " : java.lang.Integer"
                + " [fn::apply -> java.util.function.Function#apply(java.lang.Object)]",
            "EXPRESSION_STATEMENT use(ex::execute) => "
                + "Shapes#use(java.util.function.Consumer)"
                + " : void"
                + " [ex::execute -> java.util.concurrent.Executor#execute(java.lang.Runnable)]");

    public static void main(String[] args) throws Exception {
        List<String> actual = new ArrayList<>();
        List<String> diagnostics = compile(SOURCE, actual);
        actual.forEach(line -> System.out.println("ACTUAL " + line));
        if (!diagnostics.isEmpty()) {
            throw new AssertionError("stock Java 21 source must compile without diagnostics:\n"
                    + String.join("\n", diagnostics));
        }
        if (!actual.equals(EXPECTED)) {
            throw new AssertionError("overload resolution differs from stock Java 21\nexpected:\n  "
                    + String.join("\n  ", EXPECTED) + "\nactual:\n  " + String.join("\n  ", actual));
        }
        System.out.println("PASS resolutions=" + actual.size());
    }

    static List<String> compile(String source, List<String> out) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///Shapes.java"),
                JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) { return source; }
        };
        JavacTask task = (JavacTask) compiler.getTask(null, null, collector,
                List.of("-proc:none", "-Xlint:all"), null, List.of(file));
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

                    private void record(TreePath path, List<? extends ExpressionTree> arguments) {
                        List<String> references = new ArrayList<>();
                        for (ExpressionTree argument : arguments) {
                            if (argument instanceof MemberReferenceTree reference) {
                                references.add(text(reference) + " -> "
                                        + method(trees.getElement(new TreePath(path, reference))));
                            }
                        }
                        if (references.isEmpty()) return;
                        out.add(path.getParentPath().getLeaf().getKind() + " " + text(path.getLeaf())
                                + " => " + method(trees.getElement(path)) + " : "
                                + type(trees.getTypeMirror(path)) + " [" + String.join(", ", references) + "]");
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
            diagnostics.add(diagnostic.getKind() + " " + diagnostic.getLineNumber() + ": "
                    + diagnostic.getCode() + " " + diagnostic.getMessage(Locale.ROOT));
        }
        return diagnostics;
    }

    // Captured wildcards print with an identity hash in javac; normalize them to stay deterministic.
    static String type(TypeMirror type) {
        if (type instanceof DeclaredType declared) {
            String name = ((TypeElement) declared.asElement()).getQualifiedName().toString();
            List<? extends TypeMirror> arguments = declared.getTypeArguments();
            return arguments.isEmpty() ? name : arguments.stream().map(M3MethodRefExactnessCompat::type)
                    .collect(Collectors.joining(",", name + "<", ">"));
        }
        String text = type.toString();
        return text.startsWith("capture#") ? "capture of " + text.substring(text.indexOf(" of ") + 4) : text;
    }
}

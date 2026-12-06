// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rewrite;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import jdk.m3.tooling.py2java.Py2Java;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaParser;
import org.openrewrite.tree.ParseError;

/**
 * OpenRewrite transpiler recipe (Apache-2.0 modules only): scans {@code *.pyast.json} sources (the
 * canonical CPython AST written by {@code py_ast_json.py}, parsed as PlainText), transpiles them as one
 * program (imports between the scanned modules resolve to each other's classes) and generates one Java
 * {@code J.CompilationUnit} per module next to it ({@code <dir>/<CamelModule>.java}). Each generated
 * source must parse with rewrite-java and print back byte-identically (lossless LST). A target that
 * already exists is not regenerated, so a second run is a fixed point.
 */
public class Py2JavaTranspileRecipe extends ScanningRecipe<Py2JavaTranspileRecipe.Accumulator> {
    @Option(displayName = "Java package", description = "Package of the generated classes.",
            example = "jdk.m3.tooling.py2java.generated")
    private final String javaPackage;

    /** Scan state: AST texts by path, and Java paths already present. */
    public static final class Accumulator {
        final Map<Path, String> asts = new TreeMap<>();
        final Set<Path> existing = new HashSet<>();
    }

    /** @param javaPackage package of the generated classes */
    @JsonCreator
    public Py2JavaTranspileRecipe(@JsonProperty("javaPackage") String javaPackage) {
        this.javaPackage = javaPackage;
    }

    @Override
    public String getDisplayName() {
        return "Transpile Python modules (CPython AST JSON) to Java 21";
    }

    @Override
    public String getDescription() {
        return "Applies the mop-py2java-recipes rule catalogue to *.pyast.json sources and generates Java classes.";
    }

    @Override
    public Accumulator getInitialValue(ExecutionContext ctx) {
        return new Accumulator();
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getScanner(Accumulator acc) {
        return new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public Tree visit(Tree tree, ExecutionContext ctx) {
                if (tree instanceof SourceFile sf) {
                    String p = sf.getSourcePath().toString().replace('\\', '/');
                    if (p.endsWith(".pyast.json")) {
                        acc.asts.put(sf.getSourcePath(), sf.printAll());
                    } else if (p.endsWith(".java")) {
                        acc.existing.add(sf.getSourcePath());
                    }
                }
                return tree;
            }
        };
    }

    @Override
    public Collection<? extends SourceFile> generate(Accumulator acc, ExecutionContext ctx) {
        List<SourceFile> out = new ArrayList<>();
        List<Path> paths = new ArrayList<>(acc.asts.keySet());
        List<Py2Java.Result> results = Py2Java.transpileProgram(new ArrayList<>(acc.asts.values()), javaPackage);
        for (int i = 0; i < paths.size(); i++) {
            Map.Entry<Path, String> e = Map.entry(paths.get(i), acc.asts.get(paths.get(i)));
            Py2Java.Result r = results.get(i);
            Path parent = e.getKey().getParent();
            Path target = parent == null ? Path.of(r.className() + ".java") : parent.resolve(r.className() + ".java");
            if (acc.existing.contains(target)) {
                continue;
            }
            SourceFile cu = JavaParser.fromJavaVersion().build().parse(ctx, r.java()).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no compilation unit for " + target));
            if (cu instanceof ParseError) {
                throw new IllegalStateException("generated Java does not parse: " + target);
            }
            if (!cu.printAll().equals(r.java())) {
                throw new IllegalStateException("generated Java is not print-idempotent: " + target);
            }
            out.add(cu.withSourcePath(target));
        }
        return out;
    }
}

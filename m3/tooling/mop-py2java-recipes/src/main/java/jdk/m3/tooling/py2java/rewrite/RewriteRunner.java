// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.py2java.rewrite;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.openrewrite.ExecutionContext;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.Parser;
import org.openrewrite.Recipe;
import org.openrewrite.Result;
import org.openrewrite.SourceFile;
import org.openrewrite.internal.InMemoryLargeSourceSet;
import org.openrewrite.text.PlainTextParser;

/**
 * Runs {@link Py2JavaTranspileRecipe} in memory (OpenRewrite {@link InMemoryLargeSourceSet}):
 * {@code <out-dir> <package> <base-dir> <rel/a.pyast.json>...}. Writes every generated source under
 * {@code out-dir} at its source path, then re-runs the recipe over inputs + outputs and reports the
 * second-run result count (0 = fixed point).
 */
public final class RewriteRunner {
    private RewriteRunner() { }

    /**
     * Outcome of one run.
     *
     * @param generated generated sources (path and text)
     * @param secondRunResults results of the fixed-point re-run
     */
    public record Outcome(List<String[]> generated, int secondRunResults) { }

    /** @return the recipe outcome for AST files under {@code base} */
    public static Outcome run(String pkg, Path base, List<Path> relAsts) {
        ExecutionContext ctx = new InMemoryExecutionContext(t -> {
            throw new IllegalStateException(t);
        });
        List<Parser.Input> inputs = new ArrayList<>();
        for (Path rel : relAsts) {
            byte[] bytes = read(base.resolve(rel));
            inputs.add(new Parser.Input(base.resolve(rel), () -> new ByteArrayInputStream(bytes)));
        }
        List<SourceFile> sources = new PlainTextParser().parseInputs(inputs, base, ctx).collect(Collectors.toList());
        Recipe recipe = new Py2JavaTranspileRecipe(pkg);
        List<Result> first = recipe.run(new InMemoryLargeSourceSet(sources), ctx).getChangeset().getAllResults();
        List<String[]> generated = new ArrayList<>();
        List<SourceFile> all = new ArrayList<>(sources);
        for (Result r : first) {
            SourceFile after = r.getAfter();
            if (r.getBefore() == null && after != null) {
                generated.add(new String[] {after.getSourcePath().toString().replace('\\', '/'), after.printAll()});
                all.add(after);
            }
        }
        int second = recipe.run(new InMemoryLargeSourceSet(all), ctx).getChangeset().getAllResults().size();
        return new Outcome(generated, second);
    }

    private static byte[] read(Path p) {
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Entry point. */
    public static void main(String[] args) throws IOException {
        if (args.length < 4) {
            System.err.println("usage: <out-dir> <package> <base-dir> <rel.pyast.json>...");
            System.exit(2);
        }
        Path out = Path.of(args[0]);
        Path base = Path.of(args[2]);
        List<Path> rels = new ArrayList<>();
        for (int i = 3; i < args.length; i++) {
            rels.add(Path.of(args[i]));
        }
        Outcome o = run(args[1], base, rels);
        for (String[] g : o.generated()) {
            Path target = out.resolve(g[0]);
            Files.createDirectories(target.getParent());
            Files.write(target, g[1].getBytes(StandardCharsets.UTF_8));
            System.out.println("generated " + g[0]);
        }
        System.out.println("recipe=" + Py2JavaTranspileRecipe.class.getName() + " generated=" + o.generated().size()
                + " second_run_results=" + o.secondRunResults());
    }
}

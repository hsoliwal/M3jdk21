// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * The default {@link AtomScanner}: the JDK compiler's own parser through the public {@code javax.tools} and
 * {@code com.sun.source} APIs, parse only (no class path, no attribution, no annotation processing). Files not ending
 * in {@code .java} are skipped. Every method and constructor declaration, including those of nested, local and
 * anonymous classes, is one atom. Planes:
 * <ul>
 *   <li>EXACT: SHA-256 of the UTF-8 encoding of the declaration's source text, from the compiler's start position
 *       (first modifier or annotation; Javadoc excluded) to its end position, with CRLF read as LF;</li>
 *   <li>LOGIC: SHA-256 of the {@link PlaneWalker} LOGIC tokens joined by single spaces;</li>
 *   <li>STRUCTURE: SHA-256 of the {@link PlaneWalker} STRUCTURE tokens joined by single spaces;</li>
 *   <li>SIMHASH: {@link SimHash64} of the LOGIC tokens.</li>
 * </ul>
 * Sources are decoded as UTF-8. Syntax errors do not stop the scan: the compiler's error-recovered tree is used.
 */
public final class JavacAtomScanner implements AtomScanner {
    /** A scanner. It holds no state, so one instance may scan any number of shards concurrently. */
    public JavacAtomScanner() {
    }

    @Override
    public String name() {
        return "javac-tree";
    }

    /**
     * Includes the atomization algorithm version and running JDK version; bump the algorithm token when atom output
     * semantics change.
     *
     * @return a stable cache identity for this scanner implementation
     */
    @Override
    public Optional<String> cacheIdentity() {
        return Optional.of("javac-tree-v1/jdk-" + Runtime.version());
    }

    @Override
    public List<MethodAtom> scan(Path root, List<String> files) {
        Path base = root.toAbsolutePath().normalize();
        List<Path> sources = files.stream().filter(f -> f.endsWith(".java"))
                .map(file -> SourceManifest.resolveSource(base, file)).toList();
        if (sources.isEmpty()) {
            return List.of();
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(d -> { }, null, StandardCharsets.UTF_8)) {
            JavacTask task = (JavacTask) compiler.getTask(Writer.nullWriter(), fm, d -> { }, List.of("-proc:none"),
                    null, fm.getJavaFileObjectsFromPaths(sources));
            SourcePositions positions = Trees.instance(task).getSourcePositions();
            return StreamSupport.stream(task.parse().spliterator(), false)
                    .flatMap(unit -> new Collector(base, unit, positions).atoms().stream())
                    .sorted(MethodAtom.ORDER).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(root.toString(), e);
        }
    }

    /** Collects the method atoms of one compilation unit, tracking the enclosing class names. */
    private static final class Collector extends TreeScanner<Void, Void> {
        private final CompilationUnitTree unit;
        private final SourcePositions positions;
        private final String path;
        private final String text;
        private final Deque<String> owners = new ArrayDeque<>();
        private final List<MethodAtom> atoms = new ArrayList<>();

        Collector(Path root, CompilationUnitTree unit, SourcePositions positions) {
            this.unit = unit;
            this.positions = positions;
            this.path = SourceManifest.relative(root, Path.of(unit.getSourceFile().toUri()));
            this.text = content(unit);
        }

        private static String content(CompilationUnitTree unit) {
            try {
                return unit.getSourceFile().getCharContent(true).toString();
            } catch (IOException e) {
                throw new UncheckedIOException(unit.getSourceFile().getName(), e);
            }
        }

        List<MethodAtom> atoms() {
            scan(unit, null);
            return atoms;
        }

        @Override
        public Void visitClass(ClassTree type, Void unused) {
            String name = type.getSimpleName().toString();
            owners.addLast(name.isEmpty() ? "<anon>" : name);
            super.visitClass(type, unused);
            owners.removeLast();
            return null;
        }

        @Override
        public Void visitMethod(MethodTree method, Void unused) {
            long start = positions.getStartPosition(unit, method);
            long end = positions.getEndPosition(unit, method);
            if (start >= 0 && end > start && end <= text.length()) {
                atoms.add(atom(method, (int) start, (int) end));
            }
            return super.visitMethod(method, unused);
        }

        private MethodAtom atom(MethodTree method, int start, int end) {
            PlaneWalker walker = PlaneWalker.walk(method);
            List<String> logic = walker.logic();
            return new MethodAtom(path, symbol(method), line(start), line(end - 1), logic.size(),
                    Sha256.text(text.substring(start, end).replace("\r\n", "\n")),
                    Sha256.text(String.join(" ", logic)), Sha256.text(String.join(" ", walker.structure())),
                    SimHash64.of(logic));
        }

        private String symbol(MethodTree method) {
            String params = method.getParameters().stream().map(p -> String.valueOf(p.getType()))
                    .collect(Collectors.joining(","));
            return String.join(".", owners) + "#" + method.getName() + "(" + params + ")";
        }

        private int line(int offset) {
            return (int) unit.getLineMap().getLineNumber(offset);
        }
    }
}

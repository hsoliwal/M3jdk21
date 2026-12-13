// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.lang.model.element.Modifier;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Target-specific source gate; compilation, VM layout and jtreg remain separate gates. */
final class M3StringLayout {
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private M3StringLayout() { }

    public static void main(String[] args) {
        try {
            if (args.length != 1 && args.length != 5) {
                throw new IllegalArgumentException("expected M3String.java and optionally all four owner files");
            }
            check(read(Path.of(args[0])));
            if (args.length == 5) {
                int next = 1;
                for (String owner : List.of("M3StringOwner", "M3StringAtom", "M3StringTuple", "M3StringFacts")) {
                    checkOwner(parse(read(Path.of(args[next++])), owner));
                }
            }
            System.out.println("M3_STRING_LAYOUT_OK");
        } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
            System.err.println("M3_STRING_LAYOUT_FAIL: " + failure.getMessage());
            System.exit(1);
        }
    }

    private static String read(Path path) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("source byte budget");
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }

    private static ClassTree parse(String source, String name) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var input = new SimpleJavaFileObject(URI.create("string:///" + name + ".java"),
                JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        // Parse only: never load processors, resolve target dependencies or execute target code.
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    List.of("--release", "21", "-proc:none"), null, List.of(input));
            List<CompilationUnitTree> units = new ArrayList<>();
            task.parse().forEach(units::add);
            if (diagnostics.getDiagnostics().stream().anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
                throw new IllegalStateException("invalid Java 21 syntax");
            }
            if (units.size() != 1 || units.getFirst().getPackageName() == null
                    || !units.getFirst().getPackageName().toString().equals("java.lang")) {
                throw new IllegalStateException("expected java.lang compilation unit");
            }
            var matches = units.getFirst().getTypeDecls().stream()
                    .filter(t -> t instanceof ClassTree c && c.getSimpleName().contentEquals(name))
                    .map(t -> (ClassTree) t).toList();
            if (matches.size() != 1) throw new IllegalStateException("expected one top-level " + name);
            return matches.getFirst();
        }
    }

    static void check(String source) throws IOException {
        ClassTree type = parse(source, "M3String");
        if (type.getKind() != Tree.Kind.CLASS
                || !type.getModifiers().getFlags().equals(Set.of(Modifier.FINAL))
                || type.getExtendsClause() != null || !type.getTypeParameters().isEmpty()) {
            throw new IllegalStateException("M3String class shape changed");
        }
        List<String> fields = new ArrayList<>();
        // Direct declarations only. Nested/local/anonymous class fields have other owners.
        for (Tree member : type.getMembers()) {
            if (!(member instanceof VariableTree field)) continue;
            Set<Modifier> flags = field.getModifiers().getFlags();
            if (flags.contains(Modifier.STATIC)) continue;
            if (!flags.equals(Set.of(Modifier.PRIVATE, Modifier.FINAL)) || field.getInitializer() != null) {
                throw new IllegalStateException("instance field modifiers/initializer changed: " + field.getName());
            }
            fields.add(field.getType() + " " + field.getName());
        }
        if (!fields.equals(List.of("M3StringOwner owner", "long value"))) {
            throw new IllegalStateException("M3String instance fields changed: " + fields);
        }
    }

    // Parse field declarations, including nested classes, but never mistake local scratch
    // arrays or comments for retained state. Only the tuple's three index arrays are valid.
    private static void checkOwner(ClassTree owner) {
        if (owner.getKind() != Tree.Kind.CLASS) throw new IllegalStateException("expected owner class");
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitClass(ClassTree type, Void unused) {
                boolean segments = owner.getSimpleName().contentEquals("M3StringTuple")
                        && owner.getMembers().contains(type) && type.getSimpleName().contentEquals("Segments")
                        && type.getModifiers().getFlags().equals(Set.of(Modifier.STATIC, Modifier.FINAL));
                if (segments) checkSegmentLimit(owner, type);
                List<String> metadata = new ArrayList<>();
                for (Tree member : type.getMembers()) {
                    if (!(member instanceof VariableTree field)) continue;
                    Set<Modifier> flags = field.getModifiers().getFlags();
                    if (flags.contains(Modifier.STATIC)) continue;
                    Tree declared = field.getType();
                    while (declared instanceof AnnotatedTypeTree annotated) declared = annotated.getUnderlyingType();
                    if (segments && flags.equals(Set.of(Modifier.FINAL)) && field.getInitializer() == null) {
                        metadata.add(declared + " " + field.getName());
                    } else if (segments || declared.getKind() == Tree.Kind.ARRAY_TYPE) {
                        throw new IllegalStateException(type.getSimpleName() + " retains array field or unexpected "
                                + "segment field: " + field.getName());
                    }
                }
                if (segments && !metadata.equals(List.of("int[] ends", "M3StringOwner[] owners", "int[] starts"))) {
                    throw new IllegalStateException("Segments retains array fields outside index layout: " + metadata);
                }
                return super.visitClass(type, unused);
            }
        }.scan(owner, null);
    }

    private static void checkSegmentLimit(ClassTree owner, ClassTree segments) {
        boolean limit = owner.getMembers().stream().anyMatch(t -> t instanceof VariableTree f
                && f.getName().contentEquals("SEGMENT_MAX_COUNT") && f.getType().toString().equals("int")
                && f.getModifiers().getFlags().equals(Set.of(Modifier.PRIVATE, Modifier.STATIC, Modifier.FINAL))
                && f.getInitializer() != null && f.getInitializer().toString().equals("1024"));
        var guard = new TreeScanner<Boolean, Void>() {
            @Override
            public Boolean visitIf(IfTree branch, Void unused) {
                if (branch.getCondition().toString().equals(
                        "(count == SEGMENT_MAX_COUNT || leaves.owner() instanceof M3StringTuple)")
                        && branch.getThenStatement() instanceof BlockTree block
                        && block.getStatements().size() == 1
                        && block.getStatements().getFirst().toString().equals("return NO_SEGMENTS;")) {
                    return true;
                }
                return super.visitIf(branch, unused);
            }

            @Override
            public Boolean reduce(Boolean left, Boolean right) {
                return Boolean.TRUE.equals(left) || Boolean.TRUE.equals(right);
            }
        };
        boolean capped = segments.getMembers().stream().anyMatch(t -> t instanceof MethodTree factory
                && factory.getName().contentEquals("of")
                && Boolean.TRUE.equals(guard.scan(factory.getBody(), null)));
        if (!limit || !capped) throw new IllegalStateException("missing tuple segment limit or fallback");
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** Deterministic, source-only Java import catalogue and conservative reverse impact closure. */
public final class JavaDependencyCatalogue {
    private static final Comparator<SourceType> TYPE_ORDER = Comparator.comparing(SourceType::qualifiedName)
            .thenComparing(SourceType::source, SourceManifest.BYTE_ORDER);
    private static final Comparator<ImportEntry> IMPORT_ORDER = Comparator.comparing(ImportEntry::source,
            SourceManifest.BYTE_ORDER).thenComparing(ImportEntry::importName, SourceManifest.BYTE_ORDER);
    private static final Comparator<Dependency> DEPENDENCY_ORDER = Comparator.comparing(Dependency::source,
            SourceManifest.BYTE_ORDER).thenComparing(Dependency::target, SourceManifest.BYTE_ORDER)
            .thenComparing(Dependency::qualifiedType, SourceManifest.BYTE_ORDER)
            .thenComparing(Dependency::evidence, SourceManifest.BYTE_ORDER);

    private JavaDependencyCatalogue() {
    }

    /** A source declaration. Nested types share their declaring source path. */
    public record SourceType(String source, String packageName, String qualifiedName, String simpleName, String kind) {
    }

    /** An import with its source-corpus resolution status. */
    public record ImportEntry(String source, String importName, boolean isStatic, String status, String target) {
    }

    /** One source-file dependency edge with the syntax that established it. */
    public record Dependency(String source, String target, String qualifiedType, String evidence) {
    }

    /** A changed source and one source reached through reverse dependency edges. */
    public record Impact(String changed, String source, int distance, String path) {
    }

    /** Immutable results from parsing and indexing one source manifest. */
    public record Result(List<SourceType> sourceTypes, List<ImportEntry> imports, List<Dependency> dependencies,
            Set<String> sourceFiles, Map<String, String> sourceHashes, long fingerprintBytes, long parserBytes,
            long validationBytes) {
        public Result {
            sourceTypes = List.copyOf(sourceTypes);
            imports = List.copyOf(imports);
            dependencies = List.copyOf(dependencies);
            sourceFiles = Set.copyOf(sourceFiles);
            sourceHashes = Map.copyOf(sourceHashes);
        }

        /** Logical bytes read for source fingerprints, javac parsing and final stability validation. */
        public long bytesProcessed() {
            return fingerprintBytes + parserBytes + validationBytes;
        }

        /** Computes a deterministic breadth-first reverse dependency closure, including the changed sources. */
        public List<Impact> affectedDependents(Set<String> changedSources) {
            List<String> changed = changedSources.stream().map(JavaDependencyCatalogue::normaliseRelative)
                    .sorted(SourceManifest.BYTE_ORDER).toList();
            if (!sourceFiles.containsAll(changed)) {
                Set<String> unknown = new TreeSet<>(SourceManifest.BYTE_ORDER);
                unknown.addAll(changed);
                unknown.removeAll(sourceFiles);
                throw new IllegalArgumentException("changed source is not in the manifest: " + unknown);
            }
            Map<String, List<String>> reverse = new HashMap<>();
            for (Dependency dependency : dependencies) {
                reverse.computeIfAbsent(dependency.target(), ignored -> new ArrayList<>()).add(dependency.source());
            }
            reverse.values().forEach(values -> values.sort(SourceManifest.BYTE_ORDER));
            List<Impact> impacts = new ArrayList<>();
            for (String seed : changed) {
                Map<String, Integer> distance = new LinkedHashMap<>();
                Map<String, String> path = new HashMap<>();
                Deque<String> queue = new ArrayDeque<>();
                distance.put(seed, 0);
                path.put(seed, seed);
                queue.add(seed);
                while (!queue.isEmpty()) {
                    String target = queue.removeFirst();
                    int nextDistance = distance.get(target) + 1;
                    for (String dependent : reverse.getOrDefault(target, List.of())) {
                        if (distance.putIfAbsent(dependent, nextDistance) == null) {
                            path.put(dependent, path.get(target) + " -> " + dependent);
                            queue.addLast(dependent);
                        }
                    }
                }
                distance.forEach((source, depth) -> impacts.add(new Impact(seed, source, depth, path.get(source))));
            }
            return impacts.stream().sorted(Comparator.comparing(Impact::changed, SourceManifest.BYTE_ORDER)
                    .thenComparingInt(Impact::distance).thenComparing(Impact::source, SourceManifest.BYTE_ORDER))
                    .toList();
        }
    }

    /** Parses a deterministic manifest without resolving external classpaths or executing annotation processors. */
    public static Result scan(Path root, List<String> manifest) {
        Path absoluteRoot = root.toAbsolutePath().normalize();
        List<String> sources = manifest.stream().map(JavaDependencyCatalogue::normaliseRelative).toList();
        if (new HashSet<>(sources).size() != sources.size()) {
            throw new IllegalArgumentException("manifest contains duplicate source paths");
        }
        List<Path> files = sources.stream().map(source -> SourceManifest.resolveSource(absoluteRoot, source)).toList();
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("a full JDK is required for Java dependency parsing");
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        Map<String, UnitFacts> unitsBySource = new LinkedHashMap<>();
        Map<String, String> initialHashes = new LinkedHashMap<>();
        long fingerprintBytes = 0;
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            try {
                fingerprintBytes = Math.addExact(fingerprintBytes, java.nio.file.Files.size(file));
            } catch (IOException e) {
                throw new IllegalStateException("could not fingerprint Java source " + file, e);
            }
            initialHashes.put(sources.get(index), Sha256.file(file));
        }
        try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, Locale.ROOT,
                StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> javaFiles = fileManager.getJavaFileObjectsFromPaths(files);
            JavacTask task = (JavacTask) compiler.getTask(null, fileManager, diagnostics,
                    List.of("-proc:none"), null, javaFiles);
            for (CompilationUnitTree unit : task.parse()) {
                Path sourcePath = Path.of(unit.getSourceFile().toUri()).toAbsolutePath().normalize();
                String source = SourceManifest.relative(absoluteRoot, sourcePath);
                String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
                UnitFacts facts = new UnitFacts(source, packageName);
                FactsScanner scanner = new FactsScanner(packageName, facts);
                scanner.scan(unit, null);
                for (ImportTree importTree : unit.getImports()) {
                    String name = importTree.getQualifiedIdentifier().toString();
                    facts.imports.add(new RawImport(name, importTree.isStatic()));
                }
                unitsBySource.put(source, facts);
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not parse Java source manifest under " + absoluteRoot, e);
        }
        List<Diagnostic<? extends JavaFileObject>> errors = diagnostics.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR).toList();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Java syntax errors while building dependency catalogue: "
                    + errors.stream().limit(8).map(JavaDependencyCatalogue::formatDiagnostic).toList());
        }
        if (unitsBySource.size() != sources.size()) {
            throw new IllegalStateException("javac parsed " + unitsBySource.size() + " of " + manifest.size()
                    + " manifest files");
        }
        Map<String, String> validatedHashes = new LinkedHashMap<>();
        long validationBytes = 0;
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            try {
                validationBytes = Math.addExact(validationBytes, java.nio.file.Files.size(file));
            } catch (IOException e) {
                throw new IllegalStateException("could not validate Java source " + file, e);
            }
            String relative = sources.get(index);
            String hash = Sha256.file(file);
            if (!initialHashes.get(relative).equals(hash)) {
                throw new IllegalStateException("Java source changed during dependency parsing: " + relative);
            }
            validatedHashes.put(relative, hash);
        }

        Map<String, List<SourceType>> typesByQualifiedName = new HashMap<>();
        Map<String, List<SourceType>> typesByPackage = new HashMap<>();
        List<SourceType> types = unitsBySource.values().stream().flatMap(unit -> unit.types.stream())
                .sorted(TYPE_ORDER).toList();
        for (SourceType type : types) {
            typesByQualifiedName.computeIfAbsent(type.qualifiedName(), ignored -> new ArrayList<>()).add(type);
            typesByPackage.computeIfAbsent(type.packageName(), ignored -> new ArrayList<>()).add(type);
        }

        List<ImportEntry> imports = new ArrayList<>();
        Set<Dependency> dependencies = new TreeSet<>(DEPENDENCY_ORDER);
        for (UnitFacts unit : unitsBySource.values()) {
            addSamePackageEdges(unit, typesByPackage, dependencies);
            addQualifiedUseEdges(unit, typesByQualifiedName, dependencies);
            for (RawImport raw : unit.imports) {
                addImport(unit, raw, typesByQualifiedName, typesByPackage, imports, dependencies);
            }
        }
        imports.sort(IMPORT_ORDER);
        return new Result(types, imports, List.copyOf(dependencies), unitsBySource.keySet(), validatedHashes,
                fingerprintBytes, fingerprintBytes, validationBytes);
    }

    /** Writes the durable source, import, edge and optional changed-file impact catalogues. */
    public static void write(Path out, Result result, Set<String> changedSources) {
        Tsv.write(out.resolve("SOURCE_TYPES.tsv"), "source\tpackage\tqualified_type\tsimple_name\tkind",
                result.sourceTypes().stream().map(type -> Tsv.row(type.source(), type.packageName(),
                        type.qualifiedName(), type.simpleName(), type.kind())).toList());
        Tsv.write(out.resolve("SOURCE_DIGESTS.tsv"), "source\tsha256",
                result.sourceHashes().entrySet().stream().sorted(Map.Entry.comparingByKey(SourceManifest.BYTE_ORDER))
                        .map(entry -> Tsv.row(entry.getKey(), entry.getValue())).toList());
        Tsv.write(out.resolve("IMPORTS.tsv"), "source\timport\tstatic\tstatus\ttarget_source",
                result.imports().stream().map(item -> Tsv.row(item.source(), item.importName(), item.isStatic(),
                        item.status(), item.target())).toList());
        Tsv.write(out.resolve("DEPENDENCIES.tsv"), "dependent_source\ttarget_source\tqualified_type\tevidence",
                result.dependencies().stream().map(edge -> Tsv.row(edge.source(), edge.target(),
                        edge.qualifiedType(), edge.evidence())).toList());
        List<Impact> impacts = changedSources.isEmpty() ? List.of()
                : result.affectedDependents(changedSources);
        Tsv.write(out.resolve("AFFECTED_DEPENDENTS.tsv"), "changed_source\taffected_source\tdistance\tpath",
                impacts.stream().map(item -> Tsv.row(item.changed(), item.source(), item.distance(), item.path()))
                        .toList());
        long externalImports = result.imports().stream()
                .filter(item -> item.status().equals("EXTERNAL_OR_UNRESOLVED")).count();
        long directImpacts = impacts.stream().filter(item -> item.distance() == 1).count();
        long transitiveImpacts = impacts.stream().filter(item -> item.distance() > 1).count();
        Tsv.write(out.resolve("DEPENDENCY_SUMMARY.tsv"), "metric\tvalue", List.of(
                Tsv.row("source_files", result.sourceFiles().size()),
                Tsv.row("declared_types", result.sourceTypes().size()),
                Tsv.row("imports", result.imports().size()),
                Tsv.row("local_dependencies", result.dependencies().size()),
                Tsv.row("external_or_unresolved_imports", externalImports),
                Tsv.row("fingerprint_bytes", result.fingerprintBytes()),
                Tsv.row("parser_bytes", result.parserBytes()),
                Tsv.row("validation_bytes", result.validationBytes()),
                Tsv.row("bytes_processed", result.bytesProcessed()),
                Tsv.row("changed_sources", changedSources.size()),
                Tsv.row("affected_source_rows", impacts.size()),
                Tsv.row("direct_dependents", directImpacts),
                Tsv.row("transitive_dependents", transitiveImpacts)));
    }

    /** Command-line entry point: {@code <root> <out> [--start=src] [--changed=a.java,b.java]}. */
    public static void main(String[] args) {
        CliOptions options = CliOptions.parse(args);
        Path root = Path.of(options.positional(0)).toAbsolutePath().normalize();
        Path out = Path.of(options.positional(1));
        String start = options.value("--start").orElse("src");
        List<String> manifest = SourceManifest.files(root, start, Set.of("java"));
        Result result = scan(root, manifest);
        Set<String> changed = options.value("--changed").stream()
                .flatMap(value -> List.of(value.split(",")).stream()).map(String::trim)
                .filter(value -> !value.isEmpty()).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        write(out, result, changed);
        long externalImports = result.imports().stream()
                .filter(item -> item.status().equals("EXTERNAL_OR_UNRESOLVED")).count();
        long impactRows = changed.isEmpty() ? 0 : result.affectedDependents(changed).size();
        System.out.println("DEPENDENCIES sources=" + result.sourceFiles().size() + " types="
                + result.sourceTypes().size() + " imports=" + result.imports().size() + " edges="
                + result.dependencies().size() + " external_or_unresolved=" + externalImports
                + " affected_rows=" + impactRows);
    }

    private static void addSamePackageEdges(UnitFacts unit, Map<String, List<SourceType>> typesByPackage,
            Set<Dependency> dependencies) {
        for (SourceType type : typesByPackage.getOrDefault(unit.packageName, List.of())) {
            if (!type.source().equals(unit.source) && unit.identifiers.contains(type.simpleName())) {
                dependencies.add(new Dependency(unit.source, type.source(), type.qualifiedName(),
                        "same-package-name-match"));
            }
        }
    }

    private static void addQualifiedUseEdges(UnitFacts unit, Map<String, List<SourceType>> typesByQualifiedName,
            Set<Dependency> dependencies) {
        for (String selection : unit.memberSelections) {
            int end = 0;
            while ((end = selection.indexOf('.', end + 1)) >= 0) {
                addQualifiedPrefix(unit, selection.substring(0, end), typesByQualifiedName, dependencies);
            }
            addQualifiedPrefix(unit, selection, typesByQualifiedName, dependencies);
        }
    }

    private static void addQualifiedPrefix(UnitFacts unit, String prefix,
            Map<String, List<SourceType>> typesByQualifiedName, Set<Dependency> dependencies) {
        for (SourceType type : typesByQualifiedName.getOrDefault(prefix, List.of())) {
            if (!type.source().equals(unit.source)) {
                dependencies.add(new Dependency(unit.source, type.source(), type.qualifiedName(),
                        "fully-qualified-name-use"));
            }
        }
    }

    private static void addImport(UnitFacts unit, RawImport raw, Map<String, List<SourceType>> typesByQualifiedName,
            Map<String, List<SourceType>> typesByPackage, List<ImportEntry> imports,
            Set<Dependency> dependencies) {
        String name = raw.name();
        boolean wildcard = name.endsWith(".*");
        String owner = raw.isStatic() ? staticOwner(name) : name;
        if (wildcard && !raw.isStatic()) {
            String packageName = name.substring(0, name.length() - 2);
            List<SourceType> candidates = typesByPackage.getOrDefault(packageName, List.of());
            boolean resolved = false;
            for (SourceType type : candidates) {
                if (!type.source().equals(unit.source) && unit.identifiers.contains(type.simpleName())) {
                    dependencies.add(new Dependency(unit.source, type.source(), type.qualifiedName(),
                            "wildcard-import-name-match"));
                    resolved = true;
                }
            }
            String status = resolved ? "SOURCE_PACKAGE_MATCH"
                    : candidates.isEmpty() ? "EXTERNAL_OR_UNRESOLVED" : "SOURCE_PACKAGE_NO_MATCH";
            imports.add(new ImportEntry(unit.source, name, false, status, ""));
            return;
        }
        List<SourceType> targets = typesByQualifiedName.getOrDefault(owner, List.of());
        if (targets.isEmpty()) {
            imports.add(new ImportEntry(unit.source, name, raw.isStatic(), "EXTERNAL_OR_UNRESOLVED", ""));
            return;
        }
        for (SourceType type : targets) {
            imports.add(new ImportEntry(unit.source, name, raw.isStatic(), "RESOLVED_SOURCE", type.source()));
            if (!type.source().equals(unit.source)) {
                dependencies.add(new Dependency(unit.source, type.source(), type.qualifiedName(),
                        raw.isStatic() ? "static-import-owner" : "explicit-import"));
            }
        }
    }

    private static String staticOwner(String name) {
        if (name.endsWith(".*")) {
            return name.substring(0, name.length() - 2);
        }
        int lastDot = name.lastIndexOf('.');
        return lastDot < 0 ? name : name.substring(0, lastDot);
    }

    private static String normaliseRelative(String source) {
        return source.replace('\\', '/');
    }

    private static String formatDiagnostic(Diagnostic<? extends JavaFileObject> diagnostic) {
        String source = diagnostic.getSource() == null ? "<unknown>"
                : Path.of(diagnostic.getSource().toUri()).getFileName().toString();
        return source + ":" + diagnostic.getLineNumber() + ": " + diagnostic.getMessage(Locale.ROOT);
    }

    private static final class UnitFacts {
        private final String source;
        private final String packageName;
        private final List<SourceType> types = new ArrayList<>();
        private final List<RawImport> imports = new ArrayList<>();
        private final Set<String> identifiers = new HashSet<>();
        private final Set<String> memberSelections = new HashSet<>();

        private UnitFacts(String source, String packageName) {
            this.source = source;
            this.packageName = packageName;
        }
    }

    private record RawImport(String name, boolean isStatic) {
    }

    private static final class FactsScanner extends TreePathScanner<Void, Void> {
        private final String packageName;
        private final UnitFacts facts;
        private final Deque<String> nesting = new ArrayDeque<>();

        private FactsScanner(String packageName, UnitFacts facts) {
            this.packageName = packageName;
            this.facts = facts;
        }

        @Override
        public Void visitClass(ClassTree tree, Void unused) {
            String simpleName = tree.getSimpleName().toString();
            if (!simpleName.isEmpty()) {
                nesting.addLast(simpleName);
                String localName = String.join(".", nesting);
                String qualifiedName = packageName.isEmpty() ? localName : packageName + "." + localName;
                facts.types.add(new SourceType(facts.source, packageName, qualifiedName, simpleName,
                        tree.getKind().name()));
            }
            try {
                return super.visitClass(tree, unused);
            } finally {
                if (!simpleName.isEmpty()) {
                    nesting.removeLast();
                }
            }
        }

        @Override
        public Void visitIdentifier(com.sun.source.tree.IdentifierTree tree, Void unused) {
            facts.identifiers.add(tree.getName().toString());
            return super.visitIdentifier(tree, unused);
        }

        @Override
        public Void visitImport(ImportTree tree, Void unused) {
            // Imports are catalogued separately. Keeping them out of syntax-use evidence avoids duplicate edges.
            return null;
        }

        @Override
        public Void visitMemberSelect(MemberSelectTree tree, Void unused) {
            facts.memberSelections.add(tree.toString());
            return super.visitMemberSelect(tree, unused);
        }
    }
}

// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_java_lsem.py (parse_java_source, _javadocs, ParseCache, iter_java_files,
// _package_tree, parse_repository; PARSER_VERSION 1.3.0); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.lsem;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.core.SourceTree;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.Comment;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.Masked;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.PositionMap;
import jdk.m3.tooling.cpullm.next.lsem.JavaLexer.Token;
import jdk.m3.tooling.cpullm.next.summary.PyIO;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/**
 * Parse-once Java lexical-semantic skeleton compiler ({@code cpu_java_lsem}): per-file skeletons and the
 * repository receipt whose identities feed {@code cpullm_next build}.
 */
public final class JavaLsem {
    /** {@code PARSER_SCHEMA}. */
    public static final String PARSER_SCHEMA = "synexia.java-lexical-skeleton.v1";
    /** {@code REPOSITORY_SCHEMA}. */
    public static final String REPOSITORY_SCHEMA = "synexia.java-repository-skeleton.v1";
    /** {@code PARSER_VERSION}. */
    public static final String PARSER_VERSION = "1.3.0";
    /** {@code CACHE_SCHEMA}. */
    public static final String CACHE_SCHEMA = "synexia.java-skeleton-cache.v1";
    /**
     * SHA-256 of the reference {@code cpu_java_lsem.py} whose semantics this port is parity-tested against;
     * {@code cpullm_next} records it as {@code parser_identity.java.parser_source_sha256}.
     */
    public static final String REFERENCE_SOURCE_SHA256 =
            "5613e18de7a3340c58b5d5466212f2b8f17bb8083ecf1996c9a39b11416793a7";
    private static final Set<String> EXCLUDED_DIRS = Set.of(".git", ".idea", ".gradle", "target", "build", "out",
            "node_modules", ".cache");
    private static final Pattern JD_EDGES = PyRegex.compile("^" + PyRegex.S + "*/\\*\\*|\\*/" + PyRegex.S + "*$");
    private static final Pattern JD_STARS = Pattern.compile("^" + PyRegex.S + "*\\*" + PyRegex.S + "?",
            Pattern.MULTILINE | Pattern.UNIX_LINES);
    private static final Pattern JD_TAG = Pattern.compile("^" + PyRegex.S + "*@" + PyRegex.W + "+",
            Pattern.MULTILINE | Pattern.UNIX_LINES);

    private JavaLsem() { }

    /** {@code parse_java_source(source, path=path)}. */
    public static Map<String, Object> parseSource(String sourceText, String path) {
        int[] source = PyStr.cps(sourceText);
        PositionMap pos = new PositionMap(source);
        Masked masked = JavaLexer.mask(source, pos);
        List<Token> tokens = JavaLexer.tokenize(masked.cps(), pos);
        List<String> braceDiagnostics = new ArrayList<>();
        Map<Integer, Integer> braces = JavaLexer.braces(tokens, braceDiagnostics);
        List<Map<String, Object>> imports = new ArrayList<>();
        String pkg = JavaTypes.packageImports(tokens, source, pos, imports);
        List<Map<String, Object>> types = JavaTypes.typeDeclarations(tokens, source, pos, braces);
        List<Object> diagnostics = new ArrayList<>();
        for (String value : braceDiagnostics) {
            diagnostics.add(new LinkedHashMap<>(Map.of("code", value)));
        }
        for (Map<String, Object> typeRow : types) {
            List<Map<String, Object>> nested = new ArrayList<>();
            for (Map<String, Object> row : types) {
                if (row != typeRow) {
                    nested.add(row);
                }
            }
            typeRow.put("members", JavaTypes.members(typeRow, tokens, source, pos, braces, nested, diagnostics));
        }
        List<Map<String, Object>> allNodes = new ArrayList<>(imports);
        allNodes.addAll(types);
        for (Map<String, Object> typeRow : types) {
            for (Object member : (List<?>) typeRow.get("members")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) member;
                allNodes.add(m);
            }
        }
        List<Object> javadocs = javadocs(masked.comments(), source, pos, allNodes);
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("schema", PARSER_SCHEMA);
        record.put("parser_version", PARSER_VERSION);
        record.put("path", path);
        record.put("source_sha256", Sha.text(sourceText));
        record.put("source_bytes", PyStr.utf8Len(sourceText));
        record.put("source_chars", source.length);
        record.put("package", pkg);
        record.put("imports", new ArrayList<Object>(imports));
        record.put("types", new ArrayList<Object>(types));
        record.put("javadocs", javadocs);
        record.put("literals", new ArrayList<Object>(masked.literals()));
        record.put("comment_counts", commentCounts(masked.comments()));
        record.put("token_count", tokens.size());
        List<Object> declared = new ArrayList<>();
        for (Map<String, Object> row : types) {
            declared.add(row.get("name"));
        }
        record.put("declared_types", declared);
        record.put("referenced_types", referencedTypes(tokens, declared));
        record.put("template_catalog", templateCatalog(allNodes));
        record.put("diagnostics", diagnostics);
        record.put("counts", fileCounts(imports, types, javadocs, diagnostics));
        record.put("skeleton_sha256", Sha.json(record));
        return record;
    }

    private static Map<String, Object> commentCounts(List<Comment> comments) {
        Map<String, Integer> counts = new TreeMap<>(PyText.CODE_POINT_ORDER);
        for (Comment c : comments) {
            counts.merge(c.kind(), 1, Integer::sum);
        }
        return new LinkedHashMap<>(counts);
    }

    private static List<Object> referencedTypes(List<Token> tokens, List<Object> declared) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Set<Object> declaredSet = new LinkedHashSet<>(declared);
        for (Token token : tokens) {
            String v = token.value();
            if ("ident".equals(token.kind()) && !v.isEmpty() && Character.isUpperCase(v.charAt(0))
                    && !declaredSet.contains(v)) {
                counts.merge(v, 1, Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        List<Object> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : entries) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", e.getKey());
            row.put("count", e.getValue());
            out.add(row);
        }
        return out;
    }

    private static List<Object> templateCatalog(List<Map<String, Object>> nodes) {
        Map<List<String>, Integer> counts = new LinkedHashMap<>();
        Map<List<String>, Object> examples = new HashMap<>();
        for (Map<String, Object> node : nodes) {
            List<String> key = List.of((String) node.get("kind"), (String) node.getOrDefault("template", ""),
                    (String) node.getOrDefault("regex_seed", ""));
            counts.merge(key, 1, Integer::sum);
            examples.putIfAbsent(key, node.getOrDefault("declaration", ""));
        }
        return catalogRows(counts, examples);
    }

    static List<Object> catalogRows(Map<List<String>, Integer> counts, Map<List<String>, Object> examples) {
        List<Map.Entry<List<String>, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> {
            int c = Integer.compare(b.getValue(), a.getValue());
            for (int i = 0; c == 0 && i < 3; i++) {
                c = PyText.compareCodePoints(a.getKey().get(i), b.getKey().get(i));
            }
            return c;
        });
        List<Object> out = new ArrayList<>();
        for (Map.Entry<List<String>, Integer> e : entries) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", e.getKey().get(0));
            row.put("template", e.getKey().get(1));
            row.put("regex_seed", e.getKey().get(2));
            row.put("count", e.getValue());
            row.put("example", examples.get(e.getKey()));
            out.add(row);
        }
        return out;
    }

    private static Map<String, Object> fileCounts(List<Map<String, Object>> imports, List<Map<String, Object>> types,
            List<Object> javadocs, List<Object> diagnostics) {
        int members = 0;
        int methods = 0;
        int fields = 0;
        int calls = 0;
        for (Map<String, Object> row : types) {
            for (Object o : (List<?>) row.get("members")) {
                Map<?, ?> member = (Map<?, ?>) o;
                members++;
                Object kind = member.get("kind");
                if ("method".equals(kind) || "constructor".equals(kind)) {
                    methods++;
                }
                if ("field".equals(kind) || "constant".equals(kind) || "enum_constants".equals(kind)) {
                    fields++;
                }
                Object c = member.get("calls");
                calls += c instanceof List<?> l ? l.size() : 0;
            }
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("imports", imports.size());
        counts.put("types", types.size());
        counts.put("members", members);
        counts.put("methods", methods);
        counts.put("fields", fields);
        counts.put("calls", calls);
        counts.put("javadocs", javadocs.size());
        counts.put("diagnostics", diagnostics.size());
        return counts;
    }

    /** {@code _javadocs(comments, source, pos, nodes)}. */
    private static List<Object> javadocs(List<Comment> comments, int[] source, PositionMap pos,
            List<Map<String, Object>> nodes) {
        List<Map<String, Object>> structural = new ArrayList<>();
        for (Map<String, Object> row : nodes) {
            if (!"import".equals(row.get("kind")) && !"package".equals(row.get("kind"))) {
                structural.add(row);
            }
        }
        structural.sort(Comparator.comparingInt(row -> JavaTypes.intOf(row, "start")));
        List<Object> result = new ArrayList<>();
        for (Comment comment : comments) {
            if (!"javadoc".equals(comment.kind())) {
                continue;
            }
            Map<String, Object> following = null;
            for (Map<String, Object> row : structural) {
                if (JavaTypes.intOf(row, "start") >= comment.end()) {
                    following = row;
                    break;
                }
            }
            String summary = JD_EDGES.matcher(comment.text()).replaceAll("");
            summary = JD_STARS.matcher(summary).replaceAll("");
            Matcher tag = JD_TAG.matcher(summary);
            if (tag.find()) {
                summary = summary.substring(0, tag.start());
            }
            summary = String.join(" ", PyStr.split(summary));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "javadoc");
            row.put("target_node_id", following == null ? null : following.get("node_id"));
            row.put("target_name", following == null ? null : following.get("name"));
            pos.span(row, comment.start(), comment.end());
            row.put("summary", summary);
            row.put("text_sha256", Sha.text(comment.text()));
            result.add(row);
        }
        return result;
    }

    /** {@code iter_java_files(root)}: {@code *.java} (case-insensitive on Windows), sorted by lowercased path. */
    static List<Path> javaFiles(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(p -> p.getFileName() != null
                    && p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".java"))
                    .filter(p -> {
                        for (Path part : root.relativize(p)) {
                            if (EXCLUDED_DIRS.contains(part.toString())) {
                                return false;
                            }
                        }
                        return Files.isRegularFile(p);
                    })
                    .forEach(out::add);
        }
        out.sort(Comparator.comparing((Path p) -> PyStr.lower(SourceTree.posix(p)), PyText.CODE_POINT_ORDER));
        return out;
    }

    /** One parsed file: its skeleton and the would-be cache record. */
    record Parsed(String relative, String sourceSha256, Map<String, Object> skeleton) { }

    private static Parsed parseFile(Path root, Path path) {
        try {
            byte[] raw = Files.readAllBytes(path);
            String relative = SourceTree.posix(root.relativize(path));
            String source = PyIO.decode(raw, PyIO.Errors.REPLACE);
            return new Parsed(relative, Sha.bytes(raw), parseSource(source, relative));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * {@code parse_repository(root, cache_dir=cacheDir)}: files are parsed in parallel on {@code pool};
     * the cache is written (never read), so the receipt is that of a cold build.
     *
     * @param root resolved repository root
     * @param cacheDir cache directory recorded in the receipt
     * @param writeCache whether to persist per-file cache records as the reference does
     * @param pool executor for per-file parsing
     * @return the repository receipt
     * @throws IOException on I/O failure
     */
    public static Map<String, Object> parseRepository(Path root, Path cacheDir, boolean writeCache, ExecutorService pool)
            throws IOException {
        List<Path> paths = javaFiles(root);
        List<Future<Parsed>> futures = new ArrayList<>(paths.size());
        for (Path path : paths) {
            futures.add(pool.submit(() -> parseFile(root, path)));
        }
        List<Map<String, Object>> files = new ArrayList<>(paths.size());
        List<Parsed> parsed = new ArrayList<>(paths.size());
        for (Future<Parsed> f : futures) {
            try {
                Parsed p = f.get();
                parsed.add(p);
                files.add(p.skeleton());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            } catch (java.util.concurrent.ExecutionException e) {
                throw new IOException(e.getCause());
            }
        }
        if (writeCache) {
            writeCache(cacheDir, parsed, pool);
        }
        return JavaRepository.assemble(root, cacheDir, files);
    }

    private static void writeCache(Path cacheDir, List<Parsed> parsed, ExecutorService pool) throws IOException {
        Path fileDir = cacheDir.resolve("files");
        Files.createDirectories(fileDir);
        List<Future<?>> writes = new ArrayList<>();
        for (Parsed p : parsed) {
            writes.add(pool.submit(() -> {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("schema", CACHE_SCHEMA);
                payload.put("parser_version", PARSER_VERSION);
                payload.put("path", p.relative());
                payload.put("source_sha256", p.sourceSha256());
                payload.put("skeleton", p.skeleton());
                byte[] body = JsonOut.bytes(payload, JsonOut.Style.CANONICAL);
                byte[] line = java.util.Arrays.copyOf(body, body.length + 1);
                line[body.length] = '\n';
                try {
                    Files.write(fileDir.resolve(Sha.text(p.relative()) + ".json"), line);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return null;
            }));
        }
        for (Future<?> w : writes) {
            try {
                w.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            } catch (java.util.concurrent.ExecutionException e) {
                throw new IOException(e.getCause());
            }
        }
    }
}

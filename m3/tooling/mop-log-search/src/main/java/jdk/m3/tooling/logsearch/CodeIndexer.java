/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.LongAdder;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexWriter;

/**
 * Concurrent code ingestion: every MANIFEST file is read from its checkout (read-only), checked against
 * its git blob id, and indexed as one FILE document plus one ATOM document per census atom, with
 * package hierarchy, census patterns, plane clusters, families, Spp templating and annotations.
 */
final class CodeIndexer {
    /** Checkout roots of the logical prefixes m3jdk21/src/, m3jdk21/ (m3, test) and synexia/. */
    record Roots(Path m3Src, Path m3Wt, Path synexia) {
        Path physical(String logical) {
            return logical.startsWith("m3jdk21/src/") ? m3Src.resolve(logical.substring("m3jdk21/src/".length()))
                    : logical.startsWith("m3jdk21/") ? m3Wt.resolve(logical.substring("m3jdk21/".length()))
                    : synexia.resolve(logical.substring("synexia/".length()));
        }
    }

    /** Counters: files, atoms, bytes, missing files, blob mismatches, lexical fallbacks, joined/unjoined diagnostics. */
    record Counters(LongAdder files, LongAdder atoms, LongAdder bytes, LongAdder missing, LongAdder blobMismatch,
                    LongAdder fallback, LongAdder diags, LongAdder unjoined) {
        static Counters create() {
            return new Counters(new LongAdder(), new LongAdder(), new LongAdder(), new LongAdder(), new LongAdder(),
                    new LongAdder(), new LongAdder(), new LongAdder());
        }
    }

    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][\\w$]*");
    private final CodeEvidence ev;
    private final Roots roots;
    private final IndexWriter writer;
    final Counters counters = Counters.create();

    CodeIndexer(CodeEvidence ev, Roots roots, IndexWriter writer) {
        this.ev = ev;
        this.roots = roots;
        this.writer = writer;
    }

    void run(int threads) throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Void>> tasks = ev.files.stream()
                    .sorted(Comparator.comparingInt(CodeEvidence.FileMeta::atoms).reversed()
                            .thenComparing(CodeEvidence.FileMeta::path))
                    .map(f -> (Callable<Void>) () -> {
                        index(f);
                        return null;
                    }).toList();
            pool.invokeAll(tasks).forEach(CodeIndexer::check);
        } finally {
            pool.shutdown();
        }
    }

    private static void check(java.util.concurrent.Future<Void> f) {
        try {
            f.get();
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    private void index(CodeEvidence.FileMeta f) throws IOException {
        Path p = roots.physical(f.path());
        if (!Files.isRegularFile(p)) {
            counters.missing().increment();
            return;
        }
        byte[] b = Files.readAllBytes(p);
        String blob = gitBlob(b);
        counters.blobMismatch().add(blob.equals(f.gitBlob()) ? 0 : 1);
        JavaFacts jf = facts(new String(b, StandardCharsets.UTF_8), f.path().endsWith(".java"));
        FileView v = new FileView(f, jf, blob.equals(f.gitBlob()) ? "yes" : "no", ev);
        add(fileDoc(v, b.length));
        v.atoms.forEach(a -> add(atomDoc(v, a)));
        List<CodeEvidence.Diag> diags = ev.diags.getOrDefault(f.path(), List.of());
        diags.forEach(g -> add(diagDoc(v, g)));
        counters.diags().add(diags.size());
        counters.files().increment();
        counters.atoms().add(v.atoms.size());
        counters.bytes().add(b.length);
    }

    private JavaFacts facts(String text, boolean java) {
        try {
            return new JavaFacts(text, java);
        } catch (StackOverflowError e) {
            counters.fallback().increment();
            return new JavaFacts(text, false);
        }
    }

    /** Diagnostics whose file is not a MANIFEST file (or "-"): indexed with their own fields only, joined=no. */
    void indexUnjoined() {
        java.util.Set<String> known = ev.files.stream().map(CodeEvidence.FileMeta::path).collect(Collectors.toSet());
        ev.diags.entrySet().stream().filter(e -> !known.contains(e.getKey())).flatMap(e -> e.getValue().stream())
                .forEach(g -> {
                    Document d = new Document();
                    CodeSchema.single(d, CodeSchema.DOC_TYPE, "DIAG");
                    CodeSchema.single(d, CodeSchema.PATH, g.path());
                    CodeSchema.single(d, CodeSchema.JOINED, "no");
                    CodeDiag.fields(d, g);
                    add(d);
                    counters.unjoined().increment();
                });
    }

    private Document diagDoc(FileView v, CodeEvidence.Diag g) {
        Document d = common(v, "DIAG");
        Optional<CodeEvidence.Atom> atom = CodeAtoms.innermost(v.atoms, g.line());
        CodeDiag.fields(d, g);
        CodeSchema.single(d, CodeSchema.JOINED, atom.isPresent() ? "atom" : "file");
        atom.ifPresent(a -> {
            CodeSchema.stored(d, CodeSchema.SYMBOL, a.symbol());
            CodeSchema.single(d, CodeSchema.ATOM_NAME, CodeAtoms.simpleName(a));
            CodeSchema.single(d, CodeSchema.ATOM_KIND, a.kind());
            clusters(d, ev.clusters.getOrDefault(a.key(), new String[4]));
            CodeSchema.multi(d, CodeSchema.FAMILY, CodeAtoms.family(v.families, a).map(f -> List.of(f.id())).orElse(List.of()));
        });
        patterns(d, Stream.concat(atom.map(a -> v.hits.getOrDefault(a, List.<CodeEvidence.Hit>of())).orElse(List.of()).stream(),
                v.hits.values().stream().flatMap(List::stream).filter(h -> h.line() == g.line())).distinct().toList());
        return d;
    }

    /** Per-file joined view. */
    private static final class FileView {
        final CodeEvidence.FileMeta meta;
        final JavaFacts jf;
        final String blobMatch;
        final List<CodeEvidence.Atom> atoms;
        final Map<CodeEvidence.Atom, List<CodeEvidence.Hit>> hits;
        final List<CodeEvidence.Family> families;
        final Optional<CodeEvidence.Regen> regen;
        final List<String> pkgs;

        FileView(CodeEvidence.FileMeta meta, JavaFacts jf, String blobMatch, CodeEvidence ev) {
            this.meta = meta;
            this.jf = jf;
            this.blobMatch = blobMatch;
            this.atoms = ev.atoms.getOrDefault(meta.path(), List.of()).stream()
                    .sorted(Comparator.comparingInt(CodeEvidence.Atom::line).thenComparing(CodeEvidence.Atom::symbol)).toList();
            this.hits = CodeAtoms.hits(atoms, ev.hits.getOrDefault(meta.path(), List.of()));
            this.families = ev.families.getOrDefault(meta.path(), List.of());
            this.regen = Optional.ofNullable(ev.regen.get(meta.path()));
            this.pkgs = jf.pkg.isEmpty() ? List.of() : IntStream.rangeClosed(1, jf.pkg.split("\\.").length)
                    .mapToObj(n -> String.join(".", List.of(jf.pkg.split("\\.")).subList(0, n))).toList();
        }
    }

    private Document common(FileView v, String docType) {
        Document d = new Document();
        CodeSchema.single(d, CodeSchema.DOC_TYPE, docType);
        CodeSchema.single(d, CodeSchema.CORPUS, v.meta.corpus());
        CodeSchema.single(d, CodeSchema.CORPUS_CLASS, v.meta.corpusClass());
        CodeSchema.single(d, CodeSchema.MODULE, v.meta.module());
        CodeSchema.single(d, CodeSchema.AREA, v.meta.area());
        CodeSchema.single(d, CodeSchema.PATH, v.meta.path());
        CodeSchema.single(d, CodeSchema.EXT, SourceWalker.ext(v.meta.path()));
        CodeSchema.single(d, CodeSchema.PACKAGE, v.jf.pkg);
        CodeSchema.multi(d, CodeSchema.PKG, v.pkgs);
        CodeSchema.single(d, CodeSchema.BLOB_MATCH, v.blobMatch);
        CodeSchema.single(d, CodeSchema.TEMPLATED, v.regen.isPresent() ? "yes" : "no");
        CodeSchema.single(d, CodeSchema.TEMPLATE, v.regen.map(CodeEvidence.Regen::template).orElse(""));
        CodeSchema.single(d, CodeSchema.SPP_TYPE, v.regen.map(CodeEvidence.Regen::type).orElse(""));
        return d;
    }

    private Document fileDoc(FileView v, int bytes) {
        Document d = common(v, "FILE");
        List<CodeEvidence.Hit> hits = v.hits.values().stream().flatMap(List::stream).toList();
        patterns(d, hits);
        CodeSchema.multi(d, CodeSchema.CLASS, v.jf.types);
        CodeSchema.terms(d, CodeSchema.METHOD, v.atoms.stream().filter(a -> "METHOD".equals(a.kind()))
                .map(CodeAtoms::simpleName).collect(Collectors.toSet()));
        annotations(d, v.jf.annotations);
        CodeSchema.multi(d, CodeSchema.FAMILY, v.families.stream().map(CodeEvidence.Family::id).toList());
        CodeSchema.number(d, CodeSchema.LINES, v.jf.lineCount());
        CodeSchema.number(d, CodeSchema.BYTES, bytes);
        CodeSchema.number(d, CodeSchema.ATOMS, v.atoms.size());
        CodeSchema.terms(d, CodeSchema.IDENT, v.jf.identifiers);
        CodeSchema.text(d, CodeSchema.CODE, v.jf.text);
        return d;
    }

    private Document atomDoc(FileView v, CodeEvidence.Atom a) {
        Document d = common(v, "ATOM");
        List<JavaFacts.Use> uses = CodeAtoms.annotations(v.jf, a);
        List<CodeEvidence.Hit> hits = v.hits.getOrDefault(a, List.of());
        String[] cl = ev.clusters.getOrDefault(a.key(), new String[4]);
        Optional<CodeEvidence.Family> fam = CodeAtoms.family(v.families, a);
        CodeSchema.single(d, CodeSchema.ATOM_KIND, a.kind());
        CodeSchema.stored(d, CodeSchema.SYMBOL, a.symbol());
        CodeSchema.single(d, CodeSchema.ATOM_NAME, CodeAtoms.simpleName(a));
        CodeSchema.single(d, CodeSchema.OWNER, CodeAtoms.owner(a));
        CodeSchema.stored(d, CodeSchema.HASH_EXACT, a.exact());
        patterns(d, hits);
        clusters(d, cl);
        annotations(d, uses);
        CodeSchema.multi(d, CodeSchema.FAMILY, fam.map(f -> List.of(f.id())).orElse(List.of()));
        CodeSchema.single(d, CodeSchema.FAMILY_ROLE, fam.map(f -> f.repSymbol().equals(a.symbol()) ? "rep" : "member").orElse(""));
        boolean clustered = Stream.of(cl).anyMatch(c -> c != null);
        CodeSchema.single(d, CodeSchema.RESIDUE, hits.isEmpty() && !clustered && uses.isEmpty() ? "yes" : "no");
        CodeSchema.number(d, CodeSchema.LINE, a.line());
        CodeSchema.number(d, CodeSchema.END_LINE, a.endLine());
        CodeSchema.number(d, CodeSchema.TOKENS, a.tokens());
        body(d, v, a);
        return d;
    }

    private void body(Document d, FileView v, CodeEvidence.Atom a) {
        if ("METHOD".equals(a.kind()) && a.line() >= 1 && a.endLine() <= v.jf.lineCount()) {
            int from = v.jf.lineStarts[a.line() - 1];
            int to = a.endLine() < v.jf.lineCount() ? v.jf.lineStarts[a.endLine()] : v.jf.text.length();
            CodeSchema.text(d, CodeSchema.CODE, v.jf.text.substring(from, Math.max(from, to)));
            CodeSchema.terms(d, CodeSchema.IDENT, IDENT.matcher(v.jf.stripped.substring(from, Math.max(from, to)))
                    .results().map(MatchResult::group).collect(Collectors.toSet()));
        }
    }

    private void patterns(Document d, List<CodeEvidence.Hit> hits) {
        List<CodeEvidence.Rule> rules = hits.stream().map(h -> ev.rules.get(h.rule())).distinct().toList();
        CodeSchema.multi(d, CodeSchema.PATTERN, rules.stream().map(CodeEvidence.Rule::id).toList());
        CodeSchema.multi(d, CodeSchema.PATTERN_CATEGORY, rules.stream().map(CodeEvidence.Rule::category).toList());
        CodeSchema.multi(d, CodeSchema.PATTERN_NAME, rules.stream().map(CodeEvidence.Rule::name).toList());
        CodeSchema.stored(d, "pattern_lines", hits.stream().map(h -> h.rule() + "@" + h.line()).sorted()
                .collect(Collectors.joining(",")));
    }

    private void clusters(Document d, String[] cl) {
        CodeSchema.multi(d, CodeSchema.CLUSTER, Stream.of(cl).filter(c -> c != null).toList());
        IntStream.range(0, 4).filter(i -> cl[i] != null).forEach(i -> {
            String plane = CodeSchema.PLANES.get(i).toLowerCase(java.util.Locale.ROOT);
            CodeSchema.single(d, "cluster_" + plane, cl[i]);
            CodeSchema.number(d, CodeSchema.COPIES + plane, ev.clusterSize.getOrDefault(cl[i], 1) - 1);
        });
    }

    private static void annotations(Document d, List<JavaFacts.Use> uses) {
        CodeSchema.multi(d, CodeSchema.ANNOTATION, uses.stream().map(JavaFacts.Use::name).toList());
        CodeSchema.multi(d, CodeSchema.ANNOTATION_Q, uses.stream().map(JavaFacts.Use::qualified).toList());
        CodeSchema.text(d, CodeSchema.ANNOTATION_ARGS, uses.stream().filter(u -> !u.args().isEmpty())
                .map(u -> u.name() + u.args()).collect(Collectors.joining(" ")));
    }

    private void add(Document d) {
        try {
            writer.addDocument(d);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String gitBlob(byte[] b) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            md.update(("blob " + b.length + "\0").getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(md.digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.store.Directory;

/**
 * MOP log search CLI (Splunk replacement on jdk.m3.search / Apache Lucene).
 * <pre>
 * ingest    --threads N --mop-root D:/mop-lab --k-root DIR --exclude DIR --run LABEL --bench BENCH.tsv
 *           [--ingest INGEST.tsv] [--snapshot DIR] [--cpu CPU.tsv] [--ram-mb MB] [--merge-threads M]
 *           [--suite queries.tsv --queries-out QUERIES.tsv --results DIR [--warmup W] [--reps R]]
 * suite     --index DIR --suite queries.tsv --queries-out QUERIES.tsv --results DIR [--threads N] [--bench F]
 *           [--schema log|code]
 * query     --index DIR [--threads N] [--schema log|code] PIPELINE...
 * code-ingest (see {@link CodeRun})
 * inventory --mop-root D:/mop-lab --k-root DIR --exclude DIR --out MANIFEST.tsv [--bench F]
 * (ingest --manifest MANIFEST.tsv replaces the walk with the frozen manifest)
 * </pre>
 */
public final class LogSearchCli {
    static final PrintStream OUT = new PrintStream(new FileOutputStream(FileDescriptor.out), true,
            StandardCharsets.UTF_8);

    private LogSearchCli() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> o = options(args);
        switch (args[0]) {
            case "ingest" -> IngestRun.run(o);
            case "code-ingest" -> CodeRun.run(o);
            case "suite" -> suite(o);
            case "query" -> query(o, positional(args));
            case "inventory" -> inventory(o);
            default -> throw new IllegalArgumentException("unknown subcommand: " + args[0]);
        }
    }

    static Map<String, String> options(String[] args) {
        Map<String, String> o = new HashMap<>();
        IntStream.range(1, args.length - 1).filter(i -> args[i].startsWith("--"))
                .forEach(i -> o.put(args[i].substring(2), args[i + 1]));
        return o;
    }

    private static String positional(String[] args) {
        return IntStream.range(1, args.length)
                .filter(i -> !args[i].startsWith("--") && !args[i - 1].startsWith("--"))
                .mapToObj(i -> args[i]).collect(Collectors.joining(" "));
    }

    private static IndexSchema schema(Map<String, String> o) {
        return "code".equals(o.get("schema")) ? CodeSchema.SCHEMA : LogSchema.SCHEMA;
    }

    static List<SourceWalker.Root> roots(Map<String, String> o) {
        Set<Path> exclude = Arrays.stream(o.getOrDefault("exclude", "").split(";")).filter(s -> !s.isBlank())
                .map(Path::of).collect(Collectors.toSet());
        SourceWalker.Root mop = new SourceWalker.Root("mop-lab", Path.of(o.get("mop-root")), "", "D:/mop-lab/", exclude);
        return o.containsKey("k-root") ? List.of(mop, new SourceWalker.Root("k-synexia-root",
                Path.of(o.get("k-root")), "k:ws2/com.synexia", "K:/ws2/com.synexia/", Set.of())) : List.of(mop);
    }

    private static void inventory(Map<String, String> o) throws IOException {
        long t0 = System.nanoTime();
        List<SourceFile> files = SourceWalker.walk(roots(o));
        bench(o, "inventory", 0, "walk_ms", (System.nanoTime() - t0) / 1_000_000L, "ms");
        Manifest.write(Path.of(o.get("out")), files);
        OUT.println("inventory entries=" + files.size() + " index=" + files.stream().filter(SourceFile::indexable)
                .count() + " bytes=" + files.stream().filter(SourceFile::indexable).mapToLong(SourceFile::bytes).sum());
    }

    private static void suite(Map<String, String> o) throws IOException {
        int threads = Integer.parseInt(o.getOrDefault("threads", "80"));
        long t0 = System.nanoTime();
        Directory ram = Snapshot.load(Path.of(o.get("index")));
        long loadMs = (System.nanoTime() - t0) / 1_000_000;
        ExecutorService exec = Executors.newFixedThreadPool(threads);
        try (DirectoryReader reader = DirectoryReader.open(ram)) {
            List<QuerySuite.Outcome> out = runSuite(o, new SearchEngine(reader, exec, schema(o)));
            bench(o, "suite-t" + threads, threads, "snapshot_load_to_ram", loadMs, "ms");
            summarize(o, "suite-t" + threads, threads, out);
        } finally {
            exec.shutdown();
        }
    }

    static List<QuerySuite.Outcome> runSuite(Map<String, String> o, SearchEngine engine) throws IOException {
        List<QuerySuite.Outcome> out = QuerySuite.run(engine, QuerySuite.read(Path.of(o.get("suite"))),
                Integer.parseInt(o.getOrDefault("warmup", "3")), Integer.parseInt(o.getOrDefault("reps", "20")),
                Path.of(o.get("results")));
        Files.writeString(Path.of(o.get("queries-out")), QuerySuite.table(out), StandardCharsets.UTF_8);
        OUT.print(QuerySuite.table(out));
        return out;
    }

    static void summarize(Map<String, String> o, String run, int threads, List<QuerySuite.Outcome> out)
            throws IOException {
        double[] all = QuerySuite.all(out);
        bench(o, run, threads, "query_all_p50", all[(int) Math.ceil(0.50 * all.length) - 1], "ms");
        bench(o, run, threads, "query_all_p95", all[(int) Math.ceil(0.95 * all.length) - 1], "ms");
        out.forEach(q -> bench(o, run, threads, "query_" + q.entry().id() + "_p50", q.pct(0.5), "ms"));
        out.forEach(q -> bench(o, run, threads, "query_" + q.entry().id() + "_p95", q.pct(0.95), "ms"));
    }

    private static void query(Map<String, String> o, String pipeline) throws IOException {
        ExecutorService exec = Executors.newFixedThreadPool(Integer.parseInt(o.getOrDefault("threads", "80")));
        try (DirectoryReader reader = DirectoryReader.open(Snapshot.load(Path.of(o.get("index"))))) {
            long t0 = System.nanoTime();
            SearchEngine.Result r = new SearchEngine(reader, exec, schema(o)).run(pipeline);
            OUT.print("# " + pipeline + "\n# hits=" + r.hits() + " ms=" + (System.nanoTime() - t0) / 1_000_000
                    + "\n" + r.tsv());
        } finally {
            exec.shutdown();
        }
    }

    static void bench(Map<String, String> o, String run, int threads, String metric, double value, String unit) {
        if (!o.containsKey("bench")) {
            return;
        }
        Path f = Path.of(o.get("bench"));
        String row = String.join("\t", run, Integer.toString(threads), metric,
                value == Math.rint(value) ? Long.toString((long) value) : String.format(java.util.Locale.ROOT, "%.3f",
                        value), unit) + "\n";
        try {
            Files.writeString(f, (Files.exists(f) ? "" : "run\tthreads\tmetric\tvalue\tunit\n") + row,
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}

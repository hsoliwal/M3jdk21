/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.lucene.index.ConcurrentMergeScheduler;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.ByteBuffersDirectory;

/**
 * One measured ingestion: walk, load into RAM, index with N threads into a {@link ByteBuffersDirectory},
 * commit and close; optionally write INGEST.tsv, persist an FSDirectory snapshot and run the query suite
 * on the in-RAM index. Every phase is timed into the bench TSV.
 */
final class IngestRun {
    private IngestRun() {
    }

    static void run(Map<String, String> o) throws Exception {
        int threads = Integer.parseInt(o.get("threads"));
        String run = o.getOrDefault("run", "ingest-t" + threads);
        try (CpuSampler cpu = new CpuSampler(Path.of(o.getOrDefault("cpu", "CPU_JVM.tsv")), run, 1000)) {
            ByteBuffersDirectory ram = Snapshot.ram();
            List<LoadedSource> loaded = ingest(o, run, threads, cpu, ram);
            cpu.phase("snapshot");
            snapshot(o, run, threads, ram);
            cpu.phase("suite");
            suite(o, run, threads, ram);
            cpu.phase("inventory");
            inventory(o, loaded);
        }
    }

    private static List<LoadedSource> ingest(Map<String, String> o, String run, int threads, CpuSampler cpu,
                                             ByteBuffersDirectory ram) throws Exception {
        LogSearchCli.bench(o, run, threads, "start_epoch_ms", System.currentTimeMillis(), "ms");
        cpu.phase("walk");
        List<SourceFile> files = o.containsKey("manifest")
                ? timed(o, run, threads, "manifest_read_ms", () -> Manifest.read(Path.of(o.get("manifest"))))
                : timed(o, run, threads, "walk_ms", () -> SourceWalker.walk(LogSearchCli.roots(o)));
        cpu.phase("load");
        List<LoadedSource> loaded = timed(o, run, threads, "load_ms", () -> load(files, threads));
        List<Indexer.Chunk> chunks = Indexer.plan(loaded);
        cpu.phase("index");
        Map<String, Indexer.Count> counts = write(o, run, threads, cpu, ram, chunks);
        report(o, run, threads, loaded, chunks, counts, ram);
        return loaded.stream().map(l -> withCounts(l, counts)).toList();
    }

    private static List<LoadedSource> load(List<SourceFile> files, int threads) throws Exception {
        ForkJoinPool pool = new ForkJoinPool(threads);
        try {
            return pool.submit(() -> files.parallelStream().map(f -> f.indexable() ? LoadedSource.load(f)
                    : new LoadedSource(f, new byte[0], "", 0)).toList()).get();
        } finally {
            pool.shutdown();
        }
    }

    private static Map<String, Indexer.Count> write(Map<String, String> o, String run, int threads, CpuSampler cpu,
                                                    ByteBuffersDirectory ram, List<Indexer.Chunk> chunks)
            throws Exception {
        IndexWriterConfig cfg = config(o, threads);
        IndexWriter w = new IndexWriter(ram, cfg);
        Map<String, Indexer.Count> counts = timed(o, run, threads, "index_ms", () -> Indexer.run(w, chunks, threads));
        cpu.phase("flush");
        timed(o, run, threads, "parallel_flush_ms", () -> Indexer.flush(w, threads));
        cpu.phase("commit");
        timed(o, run, threads, "commit_ms", w::commit);
        cpu.phase("close");
        timed(o, run, threads, "close_merges_ms", () -> {
            w.close();
            return 0L;
        });
        return counts;
    }

    private static IndexWriterConfig config(Map<String, String> o, int threads) {
        ConcurrentMergeScheduler cms = new ConcurrentMergeScheduler();
        int mergeThreads = Integer.parseInt(o.getOrDefault("merge-threads", Integer.toString(Math.max(1, threads / 4))));
        cms.setMaxMergesAndThreads(mergeThreads + 5, mergeThreads);
        return new IndexWriterConfig(LogSchema.analyzer()).setOpenMode(IndexWriterConfig.OpenMode.CREATE)
                .setRAMBufferSizeMB(Double.parseDouble(o.getOrDefault("ram-mb", Integer.toString(Math.max(256, 96 * threads)))))
                .setUseCompoundFile(false).setMergeScheduler(cms).setCommitOnClose(true);
    }

    private static void report(Map<String, String> o, String run, int threads, List<LoadedSource> loaded,
                               List<Indexer.Chunk> chunks, Map<String, Indexer.Count> counts,
                               ByteBuffersDirectory ram) throws IOException {
        long bytes = loaded.stream().filter(l -> l.source().indexable()).mapToLong(l -> l.bytes().length).sum();
        Indexer.Count sum = counts.values().stream().reduce(new Indexer.Count("", 0, 0, 0), Indexer.Count::plus);
        Stream.of(new Object[] {"files_indexed", counts.size(), "count"}, new Object[] {"chunks", chunks.size(), "count"},
                new Object[] {"input_bytes", bytes, "bytes"}, new Object[] {"lines", sum.lines(), "count"},
                new Object[] {"docs", sum.docs(), "count"}, new Object[] {"truncated_lines", sum.truncated(), "count"},
                new Object[] {"index_bytes", Snapshot.bytes(ram), "bytes"},
                new Object[] {"jvm_available_processors", Runtime.getRuntime().availableProcessors(), "count"})
                .forEach(m -> LogSearchCli.bench(o, run, threads, (String) m[0], ((Number) m[1]).doubleValue(),
                        (String) m[2]));
        segments(o, run, threads, ram);
        LogSearchCli.OUT.println(run + " docs=" + sum.docs() + " bytes=" + bytes + " files=" + counts.size());
    }

    private static void segments(Map<String, String> o, String run, int threads, ByteBuffersDirectory ram)
            throws IOException {
        try (DirectoryReader r = DirectoryReader.open(ram)) {
            LogSearchCli.bench(o, run, threads, "segments", r.leaves().size(), "count");
            LogSearchCli.bench(o, run, threads, "max_doc", r.maxDoc(), "count");
        }
    }

    private static void snapshot(Map<String, String> o, String run, int threads, ByteBuffersDirectory ram)
            throws Exception {
        if (o.containsKey("snapshot")) {
            timed(o, run, threads, "snapshot_fs_ms", () -> Snapshot.save(ram, Path.of(o.get("snapshot"))));
        }
    }

    private static void suite(Map<String, String> o, String run, int threads, ByteBuffersDirectory ram)
            throws IOException {
        if (!o.containsKey("suite")) {
            return;
        }
        ExecutorService exec = Executors.newFixedThreadPool(threads);
        try (DirectoryReader reader = DirectoryReader.open(ram)) {
            LogSearchCli.summarize(o, run, threads, LogSearchCli.runSuite(o, new SearchEngine(reader, exec)));
        } finally {
            exec.shutdown();
        }
    }

    private static void inventory(Map<String, String> o, List<LoadedSource> loaded) throws IOException {
        if (!o.containsKey("ingest")) {
            return;
        }
        LocalDate today = LocalDate.now(Timestamps.ZONE);
        String rows = loaded.stream().map(l -> row(l, today)).collect(Collectors.joining());
        Files.writeString(Path.of(o.get("ingest")), "status\tcorpus\tlane\tpath\tkind\text\tcharset\tbytes\tlines"
                + "\tdocs\ttruncated_lines\tmtime\tmodified_today\n" + rows, StandardCharsets.UTF_8);
    }

    private static String row(LoadedSource l, LocalDate today) {
        SourceFile s = l.source();
        String[] c = l.charset().split("\\|", -1);
        return String.join("\t", s.status(), s.corpus(), s.lane(), s.path(), s.kind(), s.ext(), c[0],
                Long.toString(s.bytes()), c.length > 1 ? c[1] : "", c.length > 2 ? c[2] : "",
                c.length > 3 ? c[3] : "", Instant.ofEpochMilli(s.mtime()).toString(),
                Instant.ofEpochMilli(s.mtime()).atZone(Timestamps.ZONE).toLocalDate().equals(today) ? "1" : "0")
                + "\n";
    }

    private static LoadedSource withCounts(LoadedSource l, Map<String, Indexer.Count> counts) {
        Indexer.Count c = counts.get(l.source().path());
        String meta = c == null ? l.charset() + "|||" : l.charset() + "|" + c.lines() + "|" + c.docs() + "|"
                + c.truncated();
        return new LoadedSource(l.source(), new byte[0], meta, 0);
    }

    @FunctionalInterface
    interface Step<T> {
        T get() throws Exception;
    }

    private static <T> T timed(Map<String, String> o, String run, int threads, String metric, Step<T> step)
            throws Exception {
        long t0 = System.nanoTime();
        T v = step.get();
        LogSearchCli.bench(o, run, threads, metric, (System.nanoTime() - t0) / 1_000_000L, "ms");
        return v;
    }
}

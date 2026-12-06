/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.lucene.index.ConcurrentMergeScheduler;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.ByteBuffersDirectory;

/**
 * {@code code-ingest}: loads the CPU evidence, indexes every MANIFEST source file of both corpora into an
 * off-heap RAM directory with N threads, records heap (JMX), direct memory, index and query timings in
 * the telemetry TSV, optionally snapshots the index and runs a query suite.
 * <pre>
 * code-ingest --threads N --manifest MANIFEST.tsv --atoms ATOM_HASHES.tsv --clusters CLUSTERS.tsv
 *   --rules RULES.tsv --hits HITS_DIR --families FAMILIES.tsv --regen A.tsv;B.tsv
 *   --m3-src DIR --m3-wt DIR --synexia DIR --telemetry TELEMETRY.tsv [--diagnostics DIAGNOSTICS.tsv]
 *   [--cpu CPU.tsv] [--snapshot DIR]
 *   [--suite code-queries.tsv --queries-out OUT.tsv --results DIR --warmup W --reps R]
 * </pre>
 */
final class CodeRun {
    private CodeRun() {
    }

    static void run(Map<String, String> options) throws Exception {
        Map<String, String> o = new HashMap<>(options);
        o.put("bench", o.get("telemetry"));
        int threads = Integer.parseInt(o.get("threads"));
        String run = "code-t" + threads;
        try (CpuSampler cpu = new CpuSampler(Path.of(o.getOrDefault("cpu", "CPU_JVM_CODE.tsv")), run, 1000)) {
            cpu.phase("evidence");
            CodeEvidence ev = timed(o, run, threads, "evidence_load_ms", () -> new CodeEvidence(o));
            evidence(o, run, threads, ev);
            heap(o, run, threads, "after_evidence");
            ByteBuffersDirectory ram = Snapshot.ram();
            cpu.phase("index");
            index(o, run, threads, ev, ram, cpu);
            heap(o, run, threads, "after_index");
            cpu.phase("suite");
            suite(o, run, threads, ram);
            cpu.phase("snapshot");
            if (o.containsKey("snapshot")) {
                timed(o, run, threads, "snapshot_fs_ms", () -> Snapshot.save(ram, Path.of(o.get("snapshot"))));
            }
        }
    }

    private static void evidence(Map<String, String> o, String run, int t, CodeEvidence ev) {
        LogSearchCli.bench(o, run, t, "manifest_files", ev.files.size(), "count");
        LogSearchCli.bench(o, run, t, "atom_paths", ev.atoms.size(), "count");
        LogSearchCli.bench(o, run, t, "atoms", ev.atoms.values().stream().mapToLong(List::size).sum(), "count");
        LogSearchCli.bench(o, run, t, "clustered_atoms", ev.clusters.size(), "count");
        LogSearchCli.bench(o, run, t, "clusters", ev.clusterSize.size(), "count");
        LogSearchCli.bench(o, run, t, "census_rules", ev.rules.size(), "count");
        LogSearchCli.bench(o, run, t, "census_hit_paths", ev.hits.size(), "count");
        LogSearchCli.bench(o, run, t, "census_hits", ev.hits.values().stream().mapToLong(List::size).sum(), "count");
        LogSearchCli.bench(o, run, t, "family_paths", ev.families.size(), "count");
        LogSearchCli.bench(o, run, t, "regen_paths", ev.regen.size(), "count");
        LogSearchCli.bench(o, run, t, "diagnostics", ev.diags.values().stream().mapToLong(List::size).sum(), "count");
    }

    private static void index(Map<String, String> o, String run, int t, CodeEvidence ev, ByteBuffersDirectory ram,
                              CpuSampler cpu) throws Exception {
        IndexWriter w = new IndexWriter(ram, config(t));
        CodeIndexer.Roots roots = new CodeIndexer.Roots(Path.of(o.get("m3-src")), Path.of(o.get("m3-wt")),
                Path.of(o.get("synexia")));
        CodeIndexer ix = new CodeIndexer(ev, roots, w);
        timed(o, run, t, "index_ms", () -> {
            ix.run(t);
            ix.indexUnjoined();
            return 0;
        });
        cpu.phase("flush");
        timed(o, run, t, "parallel_flush_ms", () -> Indexer.flush(w, t));
        cpu.phase("commit");
        timed(o, run, t, "commit_ms", w::commit);
        timed(o, run, t, "close_merges_ms", () -> {
            w.close();
            return 0;
        });
        counters(o, run, t, ix.counters, ram);
    }

    private static IndexWriterConfig config(int threads) {
        ConcurrentMergeScheduler cms = new ConcurrentMergeScheduler();
        cms.setMaxMergesAndThreads(Math.max(1, threads / 4) + 5, Math.max(1, threads / 4));
        return new IndexWriterConfig(CodeSchema.SCHEMA.analyzer()).setOpenMode(IndexWriterConfig.OpenMode.CREATE)
                .setRAMBufferSizeMB(Math.max(256, 96 * threads)).setUseCompoundFile(false).setMergeScheduler(cms);
    }

    private static void counters(Map<String, String> o, String run, int t, CodeIndexer.Counters c,
                                 ByteBuffersDirectory ram) throws Exception {
        LogSearchCli.bench(o, run, t, "files_indexed", c.files().sum(), "count");
        LogSearchCli.bench(o, run, t, "atom_docs", c.atoms().sum(), "count");
        LogSearchCli.bench(o, run, t, "input_bytes", c.bytes().sum(), "bytes");
        LogSearchCli.bench(o, run, t, "files_missing", c.missing().sum(), "count");
        LogSearchCli.bench(o, run, t, "blob_mismatch", c.blobMismatch().sum(), "count");
        LogSearchCli.bench(o, run, t, "lexical_fallback", c.fallback().sum(), "count");
        LogSearchCli.bench(o, run, t, "diag_docs_joined", c.diags().sum(), "count");
        LogSearchCli.bench(o, run, t, "diag_docs_unjoined", c.unjoined().sum(), "count");
        LogSearchCli.bench(o, run, t, "index_bytes", Snapshot.bytes(ram), "bytes");
        try (DirectoryReader r = DirectoryReader.open(ram)) {
            LogSearchCli.bench(o, run, t, "max_doc", r.maxDoc(), "count");
            LogSearchCli.bench(o, run, t, "segments", r.leaves().size(), "count");
        }
    }

    /** Heap used (JMX MemoryMXBean) before and after a requested GC, committed, max and direct buffers. */
    static void heap(Map<String, String> o, String run, int t, String when) {
        var mem = ManagementFactory.getMemoryMXBean();
        LogSearchCli.bench(o, run, t, "heap_used_mb_" + when, mem.getHeapMemoryUsage().getUsed() >> 20, "MB");
        System.gc();
        LogSearchCli.bench(o, run, t, "heap_used_after_gc_mb_" + when, mem.getHeapMemoryUsage().getUsed() >> 20, "MB");
        LogSearchCli.bench(o, run, t, "heap_committed_mb_" + when, mem.getHeapMemoryUsage().getCommitted() >> 20, "MB");
        LogSearchCli.bench(o, run, t, "heap_max_mb", mem.getHeapMemoryUsage().getMax() >> 20, "MB");
        ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream().filter(b -> "direct".equals(b.getName()))
                .forEach(b -> LogSearchCli.bench(o, run, t, "direct_buffers_mb_" + when, b.getMemoryUsed() >> 20, "MB"));
    }

    private static void suite(Map<String, String> o, String run, int t, ByteBuffersDirectory ram) throws Exception {
        if (!o.containsKey("suite")) {
            return;
        }
        ExecutorService exec = Executors.newFixedThreadPool(t);
        try (DirectoryReader reader = DirectoryReader.open(ram)) {
            LogSearchCli.summarize(o, run, t, LogSearchCli.runSuite(o, new SearchEngine(reader, exec, CodeSchema.SCHEMA)));
        } finally {
            exec.shutdown();
        }
    }

    private static <T> T timed(Map<String, String> o, String run, int t, String metric, IngestRun.Step<T> step)
            throws Exception {
        long t0 = System.nanoTime();
        T v = step.get();
        LogSearchCli.bench(o, run, t, metric, (System.nanoTime() - t0) / 1_000_000L, "ms");
        return v;
    }
}

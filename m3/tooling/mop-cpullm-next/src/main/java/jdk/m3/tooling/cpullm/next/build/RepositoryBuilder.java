// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_next.py (build_repository; SCHEMA synexia.cpullm-next-state.v1, VERSION 1.0.0);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.build;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import jdk.m3.tooling.cpullm.next.core.Artifacts;
import jdk.m3.tooling.cpullm.next.core.Futures;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.core.SourceTree;
import jdk.m3.tooling.cpullm.next.lsem.JavaLsem;
import jdk.m3.tooling.cpullm.next.tree.FlldcimTree;

/** {@code build_repository}: compile a repository into persistent LSEM/FLLDCIM/index state. */
public final class RepositoryBuilder {
    /** {@code SCHEMA}. */
    public static final String SCHEMA = "synexia.cpullm-next-state.v1";
    /** {@code VERSION}. */
    public static final String VERSION = "1.0.0";
    /** Java-only persisted index of the {@code units} rows (replaces {@code index.sqlite}; see CONTRACT.md). */
    public static final String INDEX_FILE = "index.units.jsonl";

    private RepositoryBuilder() { }

    /** How {@code .py} sources are treated: the CPython-AST Python LSEM is not ported. */
    public enum PythonMode {
        /** Refuse to build when {@code .py} files exist (default; keeps parity claims honest). */
        HOLD,
        /** Build without Python LSEM records; the held file count is reported under {@code execution}. */
        SKIP
    }

    /** {@code build} options ({@code cpullm_next} defaults). */
    public record Options(int workers, int chunkBytes, int fanout, int keep, int nodeSummaryBytes, int projectionBytes,
            int lsemLeafBytes, String summaryPolicy, int ensembleFromDepth, PythonMode python, boolean writeCache,
            boolean keepFirstDuplicate) {
        /** Reference-faithful options: duplicate {@code unit_id}s fail the build as the SQLite primary key does. */
        public Options(int workers, int chunkBytes, int fanout, int keep, int nodeSummaryBytes, int projectionBytes,
                int lsemLeafBytes, String summaryPolicy, int ensembleFromDepth, PythonMode python, boolean writeCache) {
            this(workers, chunkBytes, fanout, keep, nodeSummaryBytes, projectionBytes, lsemLeafBytes, summaryPolicy,
                    ensembleFromDepth, python, writeCache, false);
        }
    }

    /** Raised as {@code CpuLlmError}. */
    public static final class CpuLlmException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /** @param message message */
        public CpuLlmException(String message) {
            super(message);
        }
    }

    /** The reference's {@code sqlite3.IntegrityError} on a duplicate {@code units.unit_id} (exit status 1). */
    public static final class IndexIntegrityException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /** @param message message */
        public IndexIntegrityException(String message) {
            super(message);
        }
    }

    /**
     * Builds state for {@code root} into {@code stateDir}.
     *
     * @param root repository root
     * @param stateDir state directory
     * @param o options
     * @param argv argv recorded in {@code execution.argv}
     * @param pool executor sized to {@code o.workers()}
     * @return the {@code state.json} receipt
     * @throws IOException on I/O failure
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> build(Path root, Path stateDir, Options o, List<String> argv, ExecutorService pool)
            throws IOException {
        Path rootPath = root.toRealPath();
        Path state = stateDir.toAbsolutePath().normalize();
        if (state.equals(rootPath) || state.startsWith(rootPath) && !SourceTree.EXCLUDE_DIRS.contains(
                state.getFileName().toString())) {
            throw new IllegalArgumentException("in-repository state_dir must be named .cpullm-next or be outside the repository");
        }
        Files.createDirectories(state);
        state = state.toRealPath();
        long started = System.nanoTime();
        List<Object> manifest = SourceTree.manifest(rootPath, pool);
        String manifestSha = Sha.json(manifest);
        List<Map<String, Object>> diagnostics = new ArrayList<>();
        List<Map<String, Object>> records = new ArrayList<>();
        Map<String, Object> parserReceipts = new LinkedHashMap<>();
        Map<String, Object> execution = new LinkedHashMap<>();
        int pyFiles = SourceTree.walk(rootPath, java.util.Set.of(".py")).size();
        if (pyFiles > 0 && o.python() == PythonMode.HOLD) {
            throw new CpuLlmException("PYTHON_LSEM_HOLD: " + pyFiles + " .py files; the CPython-ast Python LSEM is not "
                    + "ported (rerun with --python-lsem skip to build without Python records)");
        }
        Map<String, Object> javaReceipt = null;
        if (!SourceTree.walk(rootPath, java.util.Set.of(".java")).isEmpty()) {
            javaReceipt = JavaLsem.parseRepository(rootPath, state.resolve("cache").resolve("java"), o.writeCache(), pool);
            Map<String, Object> jr = new LinkedHashMap<>();
            jr.put("counts", javaReceipt.get("counts"));
            jr.put("repository_root_sha256", javaReceipt.get("repository_root_sha256"));
            jr.put("cache", javaReceipt.get("cache"));
            jr.put("receipt_sha256", javaReceipt.get("receipt_sha256"));
            parserReceipts.put("java", jr);
            records.addAll(RecordProjection.javaRecords(javaReceipt));
            for (Object f : (List<Object>) javaReceipt.get("files")) {
                Map<String, Object> file = (Map<String, Object>) f;
                for (Object d : (List<Object>) file.get("diagnostics")) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("path", file.get("path"));
                    row.putAll((Map<String, Object>) d);
                    diagnostics.add(row);
                }
            }
        }
        textRecords(rootPath, pool, records, diagnostics);
        records.sort(RecordProjection.RECORD_ORDER);
        if (records.isEmpty()) {
            throw new CpuLlmException("no parseable Python, Java, or text records found");
        }
        List<Map<String, Object>> treeRecords = RecordProjection.aggregate(records, o.lsemLeafBytes());
        String recordManifestSha = Sha.json(project(records, "byte_start", "byte_end", "source_sha256"));
        String treeRecordManifestSha = Sha.json(project(treeRecords, "byte_start", "byte_end", "member_root_sha256"));
        Map<String, Object> sourceIdentity = new LinkedHashMap<>();
        sourceIdentity.put("root", rootPath.toString());
        sourceIdentity.put("manifest_sha256", manifestSha);
        sourceIdentity.put("record_manifest_sha256", recordManifestSha);
        sourceIdentity.put("tree_record_manifest_sha256", treeRecordManifestSha);
        FlldcimTree.Options treeOptions = new FlldcimTree.Options(o.chunkBytes(), o.fanout(), o.keep(), 0.28,
                o.nodeSummaryBytes(), 12, "", "repository", o.summaryPolicy(), o.ensembleFromDepth());
        String identityText = JsonOut.canonical(sourceIdentity);
        String sourceSha = Sha.text(identityText);
        String configSha = Sha.json(configOf(treeOptions));
        Path treeCache = state.resolve("cache").resolve("tree").resolve(sourceSha.substring(0, 2))
                .resolve(sourceSha + "-" + configSha + ".json");
        Map<String, Object> tree = FlldcimTree.build(identityText, treeRecords, treeOptions, treeCache.toString(), pool,
                o.workers());
        if (o.writeCache()) {
            Map<String, Object> stableTree = new LinkedHashMap<>(tree);
            stableTree.remove("cache");
            Artifacts.writeJson(treeCache, stableTree, JsonOut.Style.CANONICAL);
        }
        Map<String, Object> projection = FlldcimTree.project(tree, o.projectionBytes());
        List<Callable<Map<String, Object>>> writes = new ArrayList<>();
        Path st = state;
        writes.add(() -> Artifacts.writeJsonl(st.resolve("records.jsonl"), records));
        writes.add(() -> Artifacts.writeJsonl(st.resolve("tree-records.jsonl"), treeRecords));
        writes.add(() -> Artifacts.writeJson(st.resolve("diagnostics.json"), diagnostics, JsonOut.Style.CANONICAL));
        writes.add(() -> Artifacts.writeJson(st.resolve("tree.json"), tree, JsonOut.Style.CANONICAL));
        writes.add(() -> Artifacts.writeJson(st.resolve("projection.json"), projection, JsonOut.Style.CANONICAL));
        List<Map<String, Object>> artifacts = new ArrayList<>(Futures.all(pool, writes));
        List<Object[]> rows = IndexRows.rows(records, tree);
        String duplicate = IndexRows.firstDuplicateId(rows);
        if (duplicate != null && o.keepFirstDuplicate()) {
            int before = rows.size();
            rows = IndexRows.keepFirst(rows);
            Map<String, Object> dropped = new LinkedHashMap<>();
            dropped.put("rows", before - rows.size());
            dropped.put("reason", "Java-only --index-duplicates keep-first (INSERT OR IGNORE); the reference fails");
            execution.put("index_duplicates_dropped", dropped);
        } else if (duplicate != null) {
            // The reference's units table has PRIMARY KEY(unit_id): executemany raises IntegrityError after the
            // tables were created, leaving an empty index and no state.json. Mirror that observable state.
            Artifacts.writeRows(st.resolve(INDEX_FILE), List.of());
            throw new IndexIntegrityException("UNIQUE constraint failed: units.unit_id (first duplicate " + duplicate + ")");
        }
        Map<String, Object> indexArtifact = Artifacts.writeRows(st.resolve(INDEX_FILE), rows);
        indexArtifact.put("rows", rows.size());
        indexArtifact.put("content_sha256", Sha.json(rows));
        artifacts.add(indexArtifact);
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("chunk_bytes", o.chunkBytes());
        config.put("fanout", o.fanout());
        config.put("keep", o.keep());
        config.put("node_summary_bytes", o.nodeSummaryBytes());
        config.put("projection_bytes", o.projectionBytes());
        config.put("lsem_leaf_bytes", o.lsemLeafBytes());
        config.put("summary_policy", o.summaryPolicy());
        config.put("ensemble_from_depth", o.ensembleFromDepth());
        Map<String, Object> parserIdentity = new LinkedHashMap<>();
        if (parserReceipts.containsKey("java")) {
            Map<String, Object> java = new LinkedHashMap<>();
            java.put("repository_root_sha256", javaReceipt.get("repository_root_sha256"));
            java.put("counts", javaReceipt.get("counts"));
            java.put("parser_version", JavaLsem.PARSER_VERSION);
            java.put("parser_source_sha256", JavaLsem.REFERENCE_SOURCE_SHA256);
            parserIdentity.put("java", java);
        }
        Map<String, Object> stateIdentity = new LinkedHashMap<>();
        stateIdentity.put("schema", SCHEMA);
        stateIdentity.put("version", VERSION);
        stateIdentity.put("source_manifest_sha256", manifestSha);
        stateIdentity.put("parser_identity", parserIdentity);
        stateIdentity.put("record_manifest_sha256", recordManifestSha);
        stateIdentity.put("tree_record_manifest_sha256", treeRecordManifestSha);
        stateIdentity.put("diagnostics_sha256", artifacts.get(2).get("sha256"));
        stateIdentity.put("tree_artifact_sha256", tree.get("artifact_sha256"));
        stateIdentity.put("tree_root_hash", tree.get("root_hash"));
        stateIdentity.put("projection_receipt_sha256", projection.get("receipt_sha256"));
        stateIdentity.put("index_content_sha256", artifacts.get(5).get("content_sha256"));
        stateIdentity.put("config", config);
        Map<String, Object> stable = new LinkedHashMap<>();
        stable.put("schema", SCHEMA);
        stable.put("version", VERSION);
        stable.put("root", rootPath.toString());
        stable.put("source_manifest", manifest);
        stable.put("source_manifest_sha256", manifestSha);
        stable.put("parsers", parserReceipts);
        stable.put("records", counted(records.size(), artifacts.get(0)));
        stable.put("tree_records", counted(treeRecords.size(), artifacts.get(1)));
        stable.put("diagnostics", counted(diagnostics.size(), artifacts.get(2)));
        Map<String, Object> treeBlock = new LinkedHashMap<>();
        treeBlock.put("root_hash", tree.get("root_hash"));
        treeBlock.put("artifact_sha256", tree.get("artifact_sha256"));
        treeBlock.put("leaf_count", tree.get("leaf_count"));
        treeBlock.put("node_count", tree.get("node_count"));
        treeBlock.put("tree_depth", tree.get("tree_depth"));
        treeBlock.putAll(artifacts.get(3));
        stable.put("tree", treeBlock);
        Map<String, Object> projBlock = new LinkedHashMap<>();
        projBlock.put("summary_bytes", projection.get("summary_bytes"));
        projBlock.put("coverage_ratio", projection.get("coverage_ratio"));
        projBlock.putAll(artifacts.get(4));
        stable.put("projection", projBlock);
        stable.put("index", artifacts.get(5));
        stable.put("config", config);
        execution.put("workers", o.workers());
        execution.put("elapsed_ns", System.nanoTime() - started);
        execution.put("tree_cache", tree.get("cache"));
        execution.put("argv", new ArrayList<Object>(argv));
        if (pyFiles > 0) {
            Map<String, Object> held = new LinkedHashMap<>();
            held.put("files", pyFiles);
            held.put("reason", "CPython-ast Python LSEM not ported (HOLD)");
            execution.put("python_lsem_hold", held);
        }
        stable.put("execution", execution);
        stable.put("state_identity", stateIdentity);
        stable.put("state_root_sha256", Sha.json(stateIdentity));
        stable.put("cpu_model_calls", 0);
        Map<String, Object> result = Sha.receipt(stable);
        Artifacts.writeJson(state.resolve("state.json"), result, JsonOut.Style.PRETTY);
        return result;
    }

    private static Map<String, Object> configOf(FlldcimTree.Options o) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("version", FlldcimTree.CONFIG_VERSION);
        c.put("boundaries", "all");
        c.put("preserve_markers", true);
        c.put("chunk_bytes", o.chunkBytes());
        c.put("fanout", o.fanout());
        c.put("keep", o.keep());
        c.put("target_ratio", o.targetRatio());
        c.put("node_summary_bytes", o.nodeSummaryBytes());
        c.put("max_depth", o.maxDepth());
        c.put("query", o.query());
        c.put("source_mode", o.sourceMode());
        c.put("summary_policy", o.summaryPolicy());
        c.put("ensemble_from_depth", o.ensembleFromDepth());
        return c;
    }

    private static Map<String, Object> counted(int count, Map<String, Object> artifact) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("count", count);
        m.putAll(artifact);
        return m;
    }

    private static List<Object> project(List<Map<String, Object>> rows, String start, String end, String last) {
        List<Object> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("unit_id", row.get("unit_id"));
            m.put("path", row.get("path"));
            m.put("kind", row.get("kind"));
            m.put(start, row.get(start));
            m.put(end, row.get(end));
            m.put(last, row.get(last));
            out.add(m);
        }
        return out;
    }

    private static void textRecords(Path root, ExecutorService pool, List<Map<String, Object>> records,
            List<Map<String, Object>> diagnostics) throws IOException {
        List<SourceTree.FileEntry> files = SourceTree.walk(root, SourceTree.TEXT_SUFFIXES);
        List<Callable<ParagraphRecords.Result>> tasks = new ArrayList<>(files.size());
        for (SourceTree.FileEntry f : files) {
            tasks.add(() -> ParagraphRecords.of(f.path(), Files.readAllBytes(f.file())));
        }
        for (ParagraphRecords.Result r : Futures.all(pool, tasks)) {
            records.addAll(r.records());
            diagnostics.addAll(r.diagnostics());
        }
    }
}

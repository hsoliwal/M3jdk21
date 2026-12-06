// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_retrieval.py (sqlite_search) and cpullm_next.py (retrieve, ask_state);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.ask;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jdk.m3.tooling.cpullm.next.build.RepositoryBuilder;
import jdk.m3.tooling.cpullm.next.core.JsonIn;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.qa.QaFirewall;
import jdk.m3.tooling.cpullm.next.summary.Libm;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/**
 * Loaded, in-RAM retrieval state: the {@code units} rows and their FTS5-equivalent index. One instance answers
 * any number of queries ({@code ask}) without reloading.
 */
public final class AskEngine {
    /** Retrieval backend label (the reference reports {@code sqlite-fts5-bm25}). */
    public static final String BACKEND = "sqlite-fts5-bm25-emulated";
    private static final String[] COLUMNS = {"unit_id", "path", "kind", "byte_start", "byte_end", "start_line",
        "end_line", "source_sha256", "text", "derived", "node_id"};
    private final Path state;
    private final Path dbPath;
    private final String dbSha256;
    private final List<List<Object>> rows;
    private final Fts5Index fts;
    private final Libm libm = Libm.platform();
    private final QaFirewall qa;

    private AskEngine(Path state, Path dbPath, String dbSha256, List<List<Object>> rows, Fts5Index fts, QaFirewall qa) {
        this.state = state;
        this.dbPath = dbPath;
        this.dbSha256 = dbSha256;
        this.rows = rows;
        this.fts = fts;
        this.qa = qa;
    }

    /** Loads {@code <state>/index.units.jsonl}. */
    public static AskEngine load(Path stateDir) throws IOException {
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors());
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            return load(stateDir, pool, QaFirewall.reference());
        } finally {
            pool.shutdownNow();
        }
    }

    /** Loads with an explicit executor and QA firewall. */
    @SuppressWarnings("unchecked")
    public static AskEngine load(Path stateDir, ExecutorService pool, QaFirewall qa) throws IOException {
        Path state = stateDir.toRealPath();
        Path db = state.resolve(RepositoryBuilder.INDEX_FILE).toRealPath();
        if (!Files.isRegularFile(db)) {
            throw new java.io.FileNotFoundException(db.toString());
        }
        List<List<Object>> rows = new ArrayList<>();
        try (BufferedReader in = Files.newBufferedReader(db, StandardCharsets.UTF_8)) {
            String line;
            while ((line = in.readLine()) != null) {
                if (!line.isEmpty()) {
                    rows.add((List<Object>) JsonIn.parse(line));
                }
            }
        }
        List<String> texts = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            texts.add((String) row.get(8));
        }
        return new AskEngine(state, db, Sha.file(db), rows, new Fts5Index(texts, pool), qa);
    }

    /** @return the FTS index (for vocabulary comparison) */
    public Fts5Index index() {
        return fts;
    }

    /** @return the libm profile used for {@code log} */
    public String libmProfile() {
        return libm.profile();
    }

    /** {@code retrieve(state, query, top=top)} with the SQLite authority emulated. */
    public Map<String, Object> retrieve(String query, int top) {
        if (PyText.isBlank(query)) {
            throw new IllegalArgumentException("query must not be empty");
        }
        Map<String, Object> compiled = QueryCompiler.compile(query);
        @SuppressWarnings("unchecked")
        List<Object> terms = (List<Object>) compiled.get("terms");
        List<Map<String, Object>> hits = new ArrayList<>();
        if (!terms.isEmpty()) {
            List<String> phrases = new ArrayList<>();
            for (Object t : terms) {
                phrases.add((String) t);
            }
            List<Fts5Index.Scored> scored = new ArrayList<>();
            for (Fts5Index.Scored s : fts.match(phrases, libm)) {
                if (((Number) rows.get(s.row()).get(9)).intValue() == 0) {
                    scored.add(s);
                }
            }
            java.util.Comparator<Fts5Index.Scored> order = (a, b) -> {
                int c = Double.compare(a.rank(), b.rank());
                if (c != 0) {
                    return c;
                }
                List<Object> ra = rows.get(a.row());
                List<Object> rb = rows.get(b.row());
                c = PyText.compareCodePoints((String) ra.get(1), (String) rb.get(1));
                if (c == 0) {
                    c = Long.compare(ra.get(3) == null ? -1 : ((Number) ra.get(3)).longValue(),
                            rb.get(3) == null ? -1 : ((Number) rb.get(3)).longValue());
                }
                return c != 0 ? c : PyText.compareCodePoints((String) ra.get(0), (String) rb.get(0));
            };
            scored = topK(scored, Math.max(1, top), order);
            int limit = Math.max(1, top);
            for (int i = 0; i < Math.min(limit, scored.size()); i++) {
                Fts5Index.Scored s = scored.get(i);
                List<Object> row = rows.get(s.row());
                Map<String, Object> hit = new LinkedHashMap<>();
                for (int c = 0; c < COLUMNS.length; c++) {
                    hit.put(COLUMNS[c], row.get(c));
                }
                hit.put("score", PyFloat.round(1.0 / (1.0 + Math.abs(s.rank())), 6));
                hit.put("retrieval_rank", i);
                hit.put("document_id", hit.get("path"));
                hit.put("chunk_id", hit.get("unit_id"));
                hits.add(hit);
            }
        }
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("schema", "synexia.cpullm.retrieval.v1");
        receipt.put("backend", BACKEND);
        receipt.put("db_path", dbPath.toString());
        receipt.put("db_sha256", dbSha256);
        receipt.put("query", query);
        receipt.put("query_compilation", compiled);
        receipt.put("include_derived", false);
        receipt.put("top", top);
        receipt.put("hits", hits);
        receipt.put("hit_count", hits.size());
        receipt.put("cpu_model_calls", 0);
        return Sha.receipt(receipt);
    }

    /**
     * The first {@code k} elements of {@code items} under {@code order} ({@code ORDER BY ... LIMIT k}); the order is
     * total (unit_id is unique), so a bounded heap gives exactly the prefix of the full sort.
     */
    static List<Fts5Index.Scored> topK(List<Fts5Index.Scored> items, int k, java.util.Comparator<Fts5Index.Scored> order) {
        if (items.size() <= k * 4) {
            List<Fts5Index.Scored> all = new ArrayList<>(items);
            all.sort(order);
            return all;
        }
        java.util.PriorityQueue<Fts5Index.Scored> heap = new java.util.PriorityQueue<>(k + 1, order.reversed());
        for (Fts5Index.Scored s : items) {
            heap.add(s);
            if (heap.size() > k) {
                heap.poll();
            }
        }
        List<Fts5Index.Scored> out = new ArrayList<>(heap);
        out.sort(order);
        return out;
    }

    /** {@code ask_state(state, query, top=top)}. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> ask(String query, int top) {
        Map<String, Object> retrieval = retrieve(query, top);
        List<Map<String, Object>> hits = (List<Map<String, Object>>) retrieval.get("hits");
        Map<String, Object> synthesis = EvidenceSynthesis.synthesize(query, hits, qa);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schema", "synexia.cpullm-next-answer.v1");
        out.put("state", state.toString());
        out.put("query", query);
        out.put("retrieval", hits);
        out.put("retrieval_receipt", retrieval);
        out.put("synthesis", synthesis);
        out.put("status", synthesis.get("status"));
        out.put("answer", synthesis.getOrDefault("answer", ""));
        out.put("cpu_model_calls", 0);
        return Sha.receipt(out);
    }
}

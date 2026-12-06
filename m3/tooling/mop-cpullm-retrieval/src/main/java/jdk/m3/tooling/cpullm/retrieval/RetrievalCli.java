// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Command line for the retrieval ports.
 *
 * <pre>
 * bm25-index  CHUNKS.json                 canonical index JSON (cpu_bm25_retrieve.build_bm25_index)
 * bm25-search CHUNKS.json QUERY [LIMIT]   ranked rows (search_bm25; LIMIT default 20)
 * bm25-parity CASES.json OUT.jsonl        one canonical JSON line per case (parity harness format)
 * libm                                    the math.log binding in use
 * --self-test                             fixed-input checks
 * </pre>
 */
public final class RetrievalCli {
    private RetrievalCli() { }

    /**
     * @param args command line
     * @throws IOException on I/O failure
     */
    public static void main(String[] args) throws IOException {
        PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true,
            StandardCharsets.UTF_8);
        System.exit(run(args, out));
    }

    static int run(String[] args, PrintStream out) throws IOException {
        if (args.length == 0) {
            out.println("usage: bm25-index|bm25-search|bm25-parity|libm|--self-test");
            return 2;
        }
        switch (args[0]) {
            case "--self-test" -> {
                out.println(selfTest());
                return 0;
            }
            case "libm" -> {
                out.println(Libm.platform().profile() + " exact=" + Libm.platform().exact());
                return 0;
            }
            case "bm25-index" -> {
                out.println(PyJson.canonical(Bm25Retrieve.buildBm25Index(read(args[1]))));
                return 0;
            }
            case "bm25-search" -> {
                Object limit = args.length > 3 ? (Object) Long.parseLong(args[3]) : (Object) 20L;
                out.println(PyJson.canonical(Bm25Retrieve.searchBm25(Bm25Retrieve.buildBm25Index(read(args[1])),
                    args[2], limit)));
                return 0;
            }
            case "bm25-parity" -> {
                parity(Path.of(args[1]), Path.of(args[2]));
                return 0;
            }
            case "retrieval-parity" -> {
                retrievalParity(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
                return 0;
            }
            case "sqlite-search" -> {
                long top = args.length > 3 ? Long.parseLong(args[3]) : 24L;
                out.println(PyJson.canonical(CpullmRetrieval.sqliteSearch(Path.of(args[1]), args[2], top, false, "auto")));
                return 0;
            }
            default -> {
                out.println("unknown command: " + args[0]);
                return 2;
            }
        }
    }

    static Object read(String path) throws IOException {
        return PyJson.loads(Files.readString(Path.of(path), StandardCharsets.UTF_8));
    }

    static String error(RuntimeException e) {
        return e instanceof PyError p ? p.describe() : e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    /**
     * Runs the parity harness: same structure as {@code tools/bm25_oracle.py}.
     *
     * @param cases cases JSON (list of {id, chunks, searches[{query, limit?}], expand[{hits|from_search, max_chars}]})
     * @param outFile output JSONL (UTF-8, LF)
     * @throws IOException on I/O failure
     */
    @SuppressWarnings("unchecked")
    public static void parity(Path cases, Path outFile) throws IOException {
        List<Object> all = (List<Object>) PyJson.loads(Files.readString(cases, StandardCharsets.UTF_8));
        try (OutputStream o = Files.newOutputStream(outFile)) {
            for (Object c : all) {
                o.write((PyJson.canonical(runCase((Map<String, Object>) c)) + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> runCase(Map<String, Object> c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", c.get("id"));
        Map<String, Object> index = null;
        Map<String, Object> build = new LinkedHashMap<>();
        try {
            index = Bm25Retrieve.buildBm25Index(c.get("chunks"));
            build.put("index", index);
            build.put("index_sha256", Bm25Retrieve.bm25IndexSha256(index));
        } catch (RuntimeException e) {
            build.put("error", error(e));
        }
        out.put("build", build);
        List<Object> searches = new ArrayList<>();
        List<Object> searchResults = new ArrayList<>();
        for (Object s : (List<Object>) c.getOrDefault("searches", List.of())) {
            if (index == null) {
                break;
            }
            Map<String, Object> sm = (Map<String, Object>) s;
            Map<String, Object> r = new LinkedHashMap<>();
            try {
                List<Map<String, Object>> res = Bm25Retrieve.searchBm25(index, sm.get("query"),
                    sm.containsKey("limit") ? sm.get("limit") : 20L);
                r.put("results", res);
                searchResults.add(res);
            } catch (RuntimeException e) {
                r.put("error", error(e));
                searchResults.add(List.of());
            }
            searches.add(r);
        }
        out.put("search", searches);
        List<Object> expands = new ArrayList<>();
        for (Object x : (List<Object>) c.getOrDefault("expand", List.of())) {
            Map<String, Object> xm = (Map<String, Object>) x;
            Map<String, Object> r = new LinkedHashMap<>();
            try {
                Object hits = xm.containsKey("hits") ? xm.get("hits")
                    : searchResults.size() > ((Number) xm.get("from_search")).intValue()
                        ? searchResults.get(((Number) xm.get("from_search")).intValue()) : List.of();
                r.put("chunks", Bm25Retrieve.expandRetrievalContext(c.get("chunks"), hits, xm.get("max_chars")));
            } catch (RuntimeException e) {
                r.put("error", error(e));
            }
            expands.add(r);
        }
        out.put("expand", expands);
        return out;
    }

    /**
     * Retrieval parity harness: same structure as {@code tools/retrieval_oracle.py}; the databases are the ones the
     * oracle wrote with the owner's {@code cpullm_next._create_index} (read-only here).
     *
     * @param cases cases JSON
     * @param dbDir directory holding {@code <id>.sqlite}
     * @param outFile output JSONL
     * @throws IOException on I/O failure
     */
    @SuppressWarnings("unchecked")
    public static void retrievalParity(Path cases, Path dbDir, Path outFile) throws IOException {
        List<Object> all = (List<Object>) PyJson.loads(Files.readString(cases, StandardCharsets.UTF_8));
        Path dir = dbDir.toRealPath();
        try (OutputStream o = Files.newOutputStream(outFile)) {
            for (Object c : all) {
                o.write((PyJson.canonical(runRetrievalCase((Map<String, Object>) c, dir)) + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> runRetrievalCase(Map<String, Object> c, Path dir) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", c.get("id"));
        if (Boolean.TRUE.equals(c.get("status"))) {
            out.put("nlp_status", CpullmNlp.status());
            out.put("retrieval_status", CpullmRetrieval.status());
        }
        Path db = dir.resolve(c.get("id") + ".sqlite");
        Map<String, Object> create = new LinkedHashMap<>();
        List<Object> rows = new ArrayList<>(new SqliteTableReader(db).rows("units"));
        create.put("path", db.toRealPath().toString());
        create.put("bytes", Files.size(db));
        create.put("sha256", CpullmCommon.shaFile(db));
        create.put("rows", (long) rows.size());
        create.put("content_sha256", CpullmCommon.shaJson(rows));
        out.put("create", create);
        List<Object> searches = new ArrayList<>();
        for (Object s : (List<Object>) c.getOrDefault("searches", List.of())) {
            Map<String, Object> sm = (Map<String, Object>) s;
            Map<String, Object> r = new LinkedHashMap<>();
            Path target = sm.containsKey("db") ? dir.resolve((String) sm.get("db")) : db;
            try {
                r.put("receipt", CpullmRetrieval.sqliteSearch(target, (String) sm.get("query"),
                    ((Number) sm.getOrDefault("top", 24L)).longValue(), Boolean.TRUE.equals(sm.get("include_derived")),
                    (String) sm.getOrDefault("nlp_backend", "auto")));
            } catch (RuntimeException e) {
                r.put("error", error(e));
            }
            searches.add(r);
        }
        out.put("search", searches);
        return out;
    }

    /** @return the self-test line */
    @SuppressWarnings("unchecked")
    static String selfTest() {
        List<Object> chunks = (List<Object>) PyJson.loads("["
            + "{\"chunk_id\":\"a1\",\"document_id\":\"a\",\"ordinal\":0,\"section_path\":[\"Intro\"],"
            + "\"text\":\"The quick brown fox jumps.\",\"keyphrases\":[\"fox\"],\"entities\":[]},"
            + "{\"chunk_id\":\"b1\",\"document_id\":\"b\",\"ordinal\":0,\"section_path\":[\"Other\"],"
            + "\"text\":\"Brown bears sleep; quick naps.\",\"keyphrases\":[],\"entities\":[\"Bear\"]}]");
        Map<String, Object> index = Bm25Retrieve.buildBm25Index(chunks);
        String sha = Bm25Retrieve.bm25IndexSha256(index);
        List<Object> reversed = new ArrayList<>(chunks);
        java.util.Collections.reverse(reversed);
        check(sha.equals(Bm25Retrieve.bm25IndexSha256(Bm25Retrieve.buildBm25Index(reversed))), "input-order invariance");
        List<Map<String, Object>> hits = Bm25Retrieve.searchBm25(index, "quick brown", 5L);
        check(hits.size() == 2 && "a1".equals(hits.get(0).get("chunk_id")), "ranking");
        check(Double.valueOf(1.0).equals(hits.get(0).get("proximity_bonus")), "exact phrase bonus");
        check(PyJson.canonical(hits).equals(PyJson.canonical(Bm25Retrieve.searchBm25(index, "quick brown", 5L))),
            "determinism");
        try {
            Bm25Retrieve.searchBm25(index, "x", -1L);
            check(false, "negative limit");
        } catch (PyError e) {
            check(e.describe().equals("ValueError: limit must be non-negative"), "negative limit message");
        }
        return "cpu_bm25_retrieve (java) --self-test OK | order-invariant index sha " + sha.substring(0, 12)
            + " + phrase ranking + deterministic + error text; libm " + Libm.platform().profile();
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new IllegalStateException("self-test failed: " + what);
        }
    }
}

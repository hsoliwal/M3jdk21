// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Parity job runner: the Java side of the lane's differential harness ({@code oracle_p3.py} is the Python
 * side). Reads a JSONL job file, loads every referenced input into RAM once, runs the jobs on a fixed thread
 * pool and writes {@code <outdir>/<id>.out}. Relative cache paths resolve against the process working
 * directory, which the harness sets to {@code <outdir>}.
 */
final class ParityJobs {
    private static final Map<String, String> TEXTS = new ConcurrentHashMap<>();

    private ParityJobs() { }

    /**
     * @param jobsFile JSONL jobs
     * @param outdir output directory
     * @param threads worker threads
     * @return exit status
     * @throws Exception on I/O failures
     */
    @SuppressWarnings("unchecked")
    static int run(Path jobsFile, Path outdir, int threads) throws Exception {
        List<Map<String, Object>> jobs = new ArrayList<>();
        for (String line : Files.readAllLines(jobsFile, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                jobs.add((Map<String, Object>) PyJsonLoads.loads(line));
            }
        }
        Files.createDirectories(outdir);
        for (Map<String, Object> j : jobs) {
            for (String k : List.of("file", "file_b", "chunks_file", "any_page")) {
                if (j.get(k) instanceof String p) {
                    text(p);
                }
            }
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Map<String, Object> j : jobs) {
                fs.add(pool.submit(() -> {
                    Files.write(outdir.resolve(j.get("id") + ".out"), one(j).getBytes(StandardCharsets.UTF_8));
                    return null;
                }));
            }
            for (Future<?> f : fs) {
                f.get();
            }
        } finally {
            pool.shutdown();
        }
        System.out.println("jobs " + jobs.size());
        return 0;
    }

    static String text(String path) throws IOException {
        String t = TEXTS.get(path);
        if (t == null) {
            t = PyIO.read(path, PyIO.Errors.REPLACE);
            TEXTS.put(path, t);
        }
        return t;
    }

    private static String pretty(Object v) {
        return PyJson.PRETTY.dumps(v);
    }

    private static String one(Map<String, Object> job) {
        try {
            String kind = (String) job.get("kind");
            return kind.startsWith("te.") ? textEngine(job) : kind.startsWith("hy.") ? hybrid(job) : web(job);
        } catch (PyException e) {
            return "ERROR " + e.pythonType() + ": " + e.getMessage() + "\n";
        } catch (Exception e) {
            return "JAVA-ERROR " + e + "\n";
        }
    }

    @SuppressWarnings("unchecked")
    private static String textEngine(Map<String, Object> job) throws Exception {
        String kind = (String) job.get("kind");
        if (kind.equals("te.cli")) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            int rc = TextEngineCli.main((List<String>) (List<?>) job.get("files"), new PrintStream(buf, true,
                    StandardCharsets.UTF_8));
            return lf(buf) + "EXIT " + rc + "\n";
        }
        try (TextEngine e = new TextEngine(text((String) job.get("file")), (String) job.getOrDefault("name", "doc"))) {
            switch (kind) {
                case "te.facets":
                    return pretty(e.facets());
                case "te.summary":
                    List<Object> sums = new ArrayList<>();
                    for (Object k : (List<?>) job.get("ks")) {
                        sums.add(new ArrayList<Object>(e.summary(((Long) k).intValue())));
                    }
                    return pretty(sums);
                case "te.outline":
                    return pretty(e.outline());
                case "te.search":
                    List<Object> res = new ArrayList<>();
                    for (Object q : (List<?>) job.get("queries")) {
                        List<?> qk = (List<?>) q;
                        res.add(new ArrayList<Object>(e.search((String) qk.get(0), ((Long) qk.get(1)).intValue())));
                    }
                    return pretty(res);
                case "te.sql":
                    return pretty(sql(e, (List<?>) job.get("queries")));
                default:
                    try (TextEngine b = new TextEngine(text((String) job.get("file_b")), "B")) {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("cosine_ab", e.cosine(b));
                        m.put("cosine_ba", b.cosine(e));
                        m.put("setops", e.setops(b));
                        return pretty(m);
                    }
            }
        }
    }

    private static List<Object> sql(TextEngine e, List<?> queries) {
        List<Object> out = new ArrayList<>();
        for (Object q : queries) {
            try {
                out.add(e.sql((String) q));
            } catch (FacetSql.SqlException x) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("error", x.getMessage());
                m.put("type", x.pythonType());
                out.add(m);
            }
        }
        return out;
    }

    private static String lf(ByteArrayOutputStream buf) {
        return buf.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String hybrid(Map<String, Object> job) throws Exception {
        long rrf = job.get("rrf_k") instanceof Long l ? l : 60L;
        HybridReranker r = new HybridReranker(Path.of((String) job.get("aliases")), (String) job.get("sha"),
                (int) rrf, PyDecimal.parseFinite((String) job.getOrDefault("k1", "1.5")),
                PyDecimal.parseFinite((String) job.getOrDefault("b", "0.75")));
        if (job.get("kind").equals("hy.registry")) {
            return "OK\n";
        }
        List<?> chunks = (List<?>) PyJsonLoads.loads(text((String) job.get("chunks_file")));
        byte[] body = HybridReranker.serialize(r.rerank((String) job.get("query"), chunks,
                ((Long) job.get("top_k")).intValue()));
        return new String(body, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static String web(Map<String, Object> job) throws Exception {
        List<String> fetches = Collections.synchronizedList(new ArrayList<>());
        WebSearchSummarizer s = new WebSearchSummarizer(lanes(job, fetches));
        String kind = (String) job.get("kind");
        if (kind.equals("web.extract")) {
            return WebSearchBackends.extractHtmlText(text((String) job.get("file")));
        }
        if (kind.equals("web.ddg") || kind.equals("web.bing")) {
            return lane(job, s, fetches);
        }
        String cacheRel = (String) job.get("cache_rel");
        if (cacheRel != null && job.get("cache_seed_file") instanceof String seed) {
            Path c = Path.of(cacheRel).toAbsolutePath();
            Files.createDirectories(c.getParent());
            Files.write(c, Files.readAllBytes(Path.of(seed)));
        }
        Map<String, Object> a = (Map<String, Object>) job.get("args");
        if (kind.equals("web.visual")) {
            Object records = PyJsonLoads.loads(text((String) a.get("records_file")));
            Map<String, Object> res = VisualEvidence.summarize(s, records, (String) a.get("source_id"),
                    (String) a.get("query"), toInt(a.get("top_sents")), toInt(a.get("target")), toInt(a.get("chunk")),
                    (String) a.get("boundaries"), a.get("size") == null ? null : toInt(a.get("size")),
                    (Boolean) a.get("facets"), cacheRel);
            return pretty(res) + cacheText(cacheRel);
        }
        if (kind.equals("web.cli")) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
            PrintStream err = new PrintStream(errBuf, true, StandardCharsets.UTF_8);
            int rc = WebSearchCli.main((List<String>) (List<?>) job.get("argv"), new PrintStream(buf, true,
                    StandardCharsets.UTF_8), err, s);
            String exit = rc == 1 ? "SystemExit(" + errBuf.toString(StandardCharsets.UTF_8).strip() + ")"
                    : rc == 2 && errBuf.size() > 0 ? "SystemExit(2)" : String.valueOf(rc);
            return lf(buf) + "EXIT " + exit + "\n----FETCHES----\n" + String.join("\n", fetches);
        }
        Map<String, Object> res = s.summarize(request(a, cacheRel));
        return pretty(res) + cacheText(cacheRel) + "----FETCHES----\n" + String.join("\n", fetches);
    }

    private static int toInt(Object v) {
        return ((Long) v).intValue();
    }

    @SuppressWarnings("unchecked")
    private static WebSearchSummarizer.Request request(Map<String, Object> a, String cacheRel) throws IOException {
        List<Object> sources = (List<Object>) a.get("sources");
        if (a.containsKey("source_files")) {
            sources = new ArrayList<>();
            for (Object o : (List<?>) a.get("source_files")) {
                Map<String, Object> src = new LinkedHashMap<>((Map<String, Object>) o);
                src.put("text", text((String) src.remove("file")));
                sources.add(src);
            }
        }
        return new WebSearchSummarizer.Request((String) a.get("query"), sources,
                toInt(a.getOrDefault("top_docs", 3L)), toInt(a.getOrDefault("top_sents", 5L)),
                toInt(a.getOrDefault("target", 6L)), toInt(a.getOrDefault("chunk", 40L)),
                (String) a.getOrDefault("boundaries", "sentence"),
                a.get("size") == null ? null : toInt(a.get("size")), (Boolean) a.getOrDefault("facets", false),
                (Boolean) a.getOrDefault("preserve_markers", false), toInt(a.getOrDefault("search_limit", 8L)),
                toInt(a.getOrDefault("timeout", 14L)), cacheRel, (Boolean) a.getOrDefault("refresh", false),
                a.get("search_backends"));
    }

    private static String cacheText(String rel) throws IOException {
        if (rel == null || !Files.exists(Path.of(rel).toAbsolutePath())) {
            return "\n----CACHE----\n<none>\n";
        }
        return "\n----CACHE----\n" + new String(Files.readAllBytes(Path.of(rel).toAbsolutePath()),
                StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static WebSearchBackends lanes(Map<String, Object> job, List<String> fetches) throws IOException {
        Map<String, String> pages = new LinkedHashMap<>();
        Map<String, Object> pageFiles = (Map<String, Object>) job.getOrDefault("pages", Map.of());
        for (Map.Entry<String, Object> e : (pageFiles == null ? Map.<String, Object>of() : pageFiles).entrySet()) {
            pages.put(e.getKey(), text((String) e.getValue()));
        }
        Map<String, Object> payloads = job.get("payloads") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        String anyPage = (String) job.get("any_page");
        Map<String, String> env = new LinkedHashMap<>();
        if (job.get("env") instanceof Map<?, ?> e) {
            e.forEach((k, v) -> env.put((String) k, (String) v));
        }
        WebSearchBackends.HttpGet get = (url, t, max) -> {
            fetches.add(url);
            if (anyPage != null) {
                return text(anyPage);
            }
            if (pages.containsKey(url)) {
                return pages.get(url);
            }
            throw new PyException("OSError", "fixture miss");
        };
        WebSearchBackends.HttpGetJson getJson = (url, t, headers) -> {
            fetches.add(url);
            if (payloads.containsKey(url)) {
                return PyJsonLoads.loads(PyJson.CANONICAL_ALLOW_NAN.dumps(payloads.get(url)));
            }
            throw new PyException("OSError", "fixture miss");
        };
        return new WebSearchBackends(get, getJson, env, () -> 1000.0);
    }

    @SuppressWarnings("unchecked")
    private static String lane(Map<String, Object> job, WebSearchSummarizer s, List<String> fetches)
            throws IOException {
        String page = text((String) job.get("any_page"));
        boolean ddg = job.get("kind").equals("web.ddg");
        Map<String, Object> out = new LinkedHashMap<>();
        Object anchors = null;
        if (ddg) {
            try {
                anchors = new ArrayList<Object>(WebSearchBackends.ddgAnchors(page));
            } catch (PyException e) {
                anchors = "ERROR " + e.pythonType() + ": " + e.getMessage() + "\n";
            }
        }
        out.put("anchors", anchors);
        Object res;
        try {
            res = new ArrayList<Object>(s.backends().searchers().get(ddg ? "duckduckgo" : "bing")
                    .search((String) job.get("query"), toInt(job.get("limit")), 1));
        } catch (PyException e) {
            res = "ERROR " + e.pythonType() + ": " + e.getMessage() + "\n";
        } catch (Exception e) {
            res = "JAVA-ERROR " + e + "\n";
        }
        out.put("results", res);
        out.put("fetches", new ArrayList<Object>(fetches));
        return pretty(out);
    }
}

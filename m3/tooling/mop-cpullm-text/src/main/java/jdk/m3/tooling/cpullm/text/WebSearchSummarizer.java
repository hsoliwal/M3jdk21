// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_web_search_summarize.py (web_search_summarize, _cache_key, _load_cache, _save_cache,
// _normalise_sources, _score_hits_from_doc, _normalize_for_summarizer, _search_web);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic search-and-summarize over supplied sources, cached results/documents, or pages and payloads
 * delivered by the injected effect leaves ({@code web_search_summarize}). Extraction, ranking (in-memory
 * {@link TextEngine} search), boundary normalisation and the fractal summary are all CPU-only.
 */
public final class WebSearchSummarizer {
    /** Cache schema id. */
    public static final String CACHE_SCHEMA = "synexia.cpu-web-search-cache.v1";
    static final int DEFAULT_DOC_BYTES = 250_000;
    static final int DEFAULT_DOC_CHARS = 60_000;

    /**
     * {@code web_search_summarize} arguments (Python defaults via {@link #defaults(String)}).
     *
     * @param query query text
     * @param sources supplied sources (list of dicts) or {@code null}
     * @param topDocs documents kept
     * @param topSents sentence hits per document
     * @param target summary sentence target
     * @param chunk fractal chunk size
     * @param boundaries boundary modes
     * @param size UTF-8 byte budget or {@code null}
     * @param facets include facets
     * @param preserveMarkers keep boundary markers
     * @param searchLimit search result limit
     * @param timeout timeout seconds
     * @param cachePath cache file path text or {@code null}
     * @param refresh ignore cached results
     * @param searchBackends backend selection ({@code null}, comma string or list)
     */
    public record Request(String query, List<?> sources, int topDocs, int topSents, int target, int chunk,
            String boundaries, Integer size, boolean facets, boolean preserveMarkers, int searchLimit, int timeout,
            String cachePath, boolean refresh, Object searchBackends) {
        /** @return the Python defaults for {@code query} */
        public static Request defaults(String query) {
            return new Request(query, null, 3, 5, 6, 40, "sentence", null, false, false, 8, 14, null, false, null);
        }
    }

    private final WebSearchBackends backends;
    private List<Map<String, Object>> lastTelemetry = new ArrayList<>();

    /** @param backends search lanes and effect leaves */
    public WebSearchSummarizer(WebSearchBackends backends) {
        this.backends = backends;
    }

    /** @return the search lanes */
    public WebSearchBackends backends() {
        return backends;
    }

    /** @return {@code _search_web(...)}; records {@code last_telemetry} */
    List<Map<String, Object>> searchWeb(String query, int limit, int timeout, Object selected) {
        WebSearchBackends.Fanout f = backends.searchBackends(query, limit, timeout, selected);
        lastTelemetry = f.telemetry();
        return f.merged();
    }

    /** @return {@code _cache_key(query, search_limit, top_docs, top_sents, backends)} */
    public String cacheKey(String query, int searchLimit, int topDocs, int topSents, Object selected) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema", CACHE_SCHEMA);
        payload.put("query", query);
        payload.put("search_limit", searchLimit);
        payload.put("top_docs", topDocs);
        payload.put("top_sents", topSents);
        payload.put("backends", new ArrayList<Object>(backends.normaliseBackends(selected)));
        String text = new PyJson(true, false, -1, ",", ":", true).dumps(payload);
        PyStrings.requireEncodable(text);
        return PyStrings.sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    /** @return {@code _load_cache(path)} */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> loadCache(String path) {
        if (path != null && !path.isEmpty()) {
            try {
                String text = PyText.universalNewlines(PyIO.decode(Files.readAllBytes(Path.of(path)),
                        PyIO.Errors.STRICT));
                Object raw = PyJsonLoads.loads(text);
                if (raw instanceof Map<?, ?> m && CACHE_SCHEMA.equals(m.get("schema"))
                        && m.get("queries") instanceof Map<?, ?>) {
                    return (Map<String, Object>) m;
                }
            } catch (IOException e) {
                // OSError and UnicodeDecodeError (CharacterCodingException): fall through to an empty cache
            } catch (PyException e) {
                if (!e.pythonType().equals("JSONDecodeError")) {
                    throw e;
                }
            }
        }
        Map<String, Object> empty = new LinkedHashMap<>();
        empty.put("schema", CACHE_SCHEMA);
        empty.put("queries", new LinkedHashMap<String, Object>());
        return empty;
    }

    /** {@code _save_cache(path, cache)}: atomic replace with canonical sorted JSON plus a newline. */
    public static void saveCache(String path, Map<String, Object> cache) throws IOException {
        if (path == null || path.isEmpty()) {
            return;
        }
        Path target = Path.of(path).toAbsolutePath();
        Files.createDirectories(target.getParent());
        String text = PyJson.CANONICAL_ALLOW_NAN.dumps(cache) + "\n";
        PyStrings.requireEncodable(text);
        Path tmp = Files.createTempFile(target.getParent(), "." + target.getFileName() + ".", ".tmp");
        try {
            Files.write(tmp, text.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** @return {@code _normalise_sources(sources)} */
    static List<Map<String, Object>> normaliseSources(List<?> sources) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (sources == null) {
            return out;
        }
        for (int index = 1; index <= sources.size(); index++) {
            if (!(sources.get(index - 1) instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> item = copy(raw);
            item.putIfAbsent("rank", (long) index);
            item.putIfAbsent("backend", "provided");
            Object url = item.containsKey("url") ? item.get("url") : "provided source";
            PyDict.setdefault(item, "title", PyValues.truthy(url) ? url : "provided source");
            if (!item.containsKey("text")) {
                for (String alias : List.of("content", "answer", "snippet", "description")) {
                    if (PyValues.truthy(item.get(alias))) {
                        item.put("text", PyValues.str(item.get(alias)));
                        break;
                    }
                }
            }
            if (!PyValues.truthy(item.get("url"))) {
                item.put("url", "evidence://provided/" + index);
            }
            out.add(item);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> copy(Object raw) {
        if (!(raw instanceof Map<?, ?>)) {
            throw PyException.typeError("cannot convert dictionary update sequence element #0 to a sequence");
        }
        return new LinkedHashMap<>((Map<String, Object>) raw);
    }

    /** @return {@code _score_hits_from_doc(query, text, url, title, rank, top_sents)} */
    static Map<String, Object> scoreHits(String query, String text, Object url, Object title, Object rank,
            int topSents) {
        List<Map<String, Object>> hits;
        try (TextEngine e = new TextEngine(text, "doc")) {
            hits = e.search(query, topSents);
        }
        long score = 0;
        for (Map<String, Object> h : hits) {
            score += (Long) h.get("score");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rank", rank);
        out.put("url", url);
        out.put("title", title);
        out.put("query_score", score);
        out.put("snippet_hits", new ArrayList<Object>(hits));
        return out;
    }

    /**
     * {@code web_search_summarize(...)}.
     *
     * @param r arguments
     * @return the response object (insertion-ordered as in Python)
     * @throws IOException when the cache cannot be written
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> summarize(Request r) throws IOException {
        if (PyText.strip(r.query()).isEmpty() && !PyValues.truthy(r.sources())) {
            throw PyException.valueError("query cannot be empty");
        }
        double start = backends.clock().time();
        Map<String, Object> cache = loadCache(r.cachePath());
        List<String> selected = backends.normaliseBackends(r.searchBackends());
        String key = cacheKey(r.query(), r.searchLimit(), r.topDocs(), r.topSents(), selected);
        Object entry = r.refresh() ? new LinkedHashMap<String, Object>()
                : PyDict.get(PyDict.get(cache, "queries", new LinkedHashMap<>()), key, new LinkedHashMap<>());
        boolean hit = PyValues.truthy(entry);
        boolean hasCachePath = r.cachePath() != null && !r.cachePath().isEmpty();
        List<Map<String, Object>> discovered = normaliseSources(r.sources());
        List<Object> telemetry = entry instanceof Map<?, ?> m
                ? PyValues.list(m.containsKey("backend_telemetry") ? m.get("backend_telemetry") : List.of())
                : new ArrayList<>();
        if (!discovered.isEmpty() && hasCachePath) {
            List<Object> results = new ArrayList<>();
            discovered.forEach(d -> results.add(new LinkedHashMap<>(d)));
            entry = storeEntry(cache, key, r.query(), results, null);
        }
        if (discovered.isEmpty()) {
            List<Object> cached = hit ? PyValues.list(PyDict.get(entry, "results", List.of())) : List.of();
            if (cached.isEmpty()) {
                discovered = searchWeb(r.query(), r.searchLimit(), r.timeout(), selected);
                telemetry = new ArrayList<>(lastTelemetry);
                if (!discovered.isEmpty() && hasCachePath) {
                    entry = storeEntry(cache, key, r.query(), new ArrayList<Object>(discovered), telemetry);
                }
            } else {
                discovered = new ArrayList<>();
                for (Object item : cached) {
                    discovered.add(copy(item));
                }
            }
        }
        Object cachedDocs = entry instanceof Map<?, ?> m ? PyDict.get(m, "documents", new LinkedHashMap<>())
                : new LinkedHashMap<>();
        int[] reused = {0};
        List<Map<String, Object>> docs = collect(r, discovered, cachedDocs, hasCachePath ? entry : null, reused);
        Map<String, Object> cacheInfo = new LinkedHashMap<>();
        cacheInfo.put("path", hasCachePath ? r.cachePath() : null);
        cacheInfo.put("key", key);
        cacheInfo.put("hit", hit);
        cacheInfo.put("reused_documents", reused[0]);
        List<Object> outTelemetry = PyValues.truthy(r.sources()) ? new ArrayList<>() : telemetry;
        if (docs.isEmpty()) {
            saveCache(r.cachePath(), cache);
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("query", r.query());
            resp.put("status", "NO_RESULTS");
            resp.put("summary", "");
            resp.put("sources", new ArrayList<Object>());
            resp.put("backend", discovered.isEmpty() ? "none" : PyDict.item(discovered.get(0), "backend"));
            resp.put("backend_telemetry", outTelemetry);
            resp.put("elapsed_ms", (long) ((backends.clock().time() - start) * 1000));
            resp.put("cache", cacheInfo);
            resp.put("note", "search worked but no readable document bodies were fetchable");
            return resp;
        }
        return respond(r, docs, discovered.get(0), outTelemetry, selected, cache, cacheInfo, start);
    }

    private static Map<String, Object> storeEntry(Map<String, Object> cache, String key, String query,
            List<Object> results, List<Object> telemetry) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("query", query);
        e.put("results", results);
        if (telemetry != null) {
            e.put("backend_telemetry", telemetry);
        }
        e.put("documents", new LinkedHashMap<String, Object>());
        @SuppressWarnings("unchecked")
        Map<String, Object> queries = (Map<String, Object>) PyDict.setdefault(cache, "queries",
                new LinkedHashMap<String, Object>());
        queries.put(key, e);
        return e;
    }

    /** The per-item document loop of {@code web_search_summarize}. */
    private List<Map<String, Object>> collect(Request r, List<Map<String, Object>> discovered, Object cachedDocs,
            Object entry, int[] reused) {
        List<Map<String, Object>> docs = new ArrayList<>();
        for (Map<String, Object> item : discovered) {
            Object urlValue = PyDict.item(item, "url");
            if (!(urlValue instanceof String url)) {
                throw new UnsupportedOperationException("held: non-str source url " + PyValues.repr(urlValue));
            }
            String text;
            boolean scored;
            if (item.containsKey("text")) {
                text = PyText.cpPrefix(PyValues.str(item.get("text")), DEFAULT_DOC_CHARS);
                if (PyText.isBlank(text)) {
                    continue;
                }
                scored = false;
            } else {
                Object cd = cachedDocs instanceof Map<?, ?> m ? m.get(url) : null;
                if (cd instanceof Map<?, ?> c && c.get("text") instanceof String t && !PyText.isBlank(t)) {
                    text = t;
                    reused[0]++;
                } else {
                    String page;
                    try {
                        page = backends.httpGet().get(url, r.timeout(), DEFAULT_DOC_BYTES);
                    } catch (Exception e) {
                        continue;
                    }
                    text = WebSearchBackends.extractHtmlText(page);
                    if (text.isEmpty()) {
                        continue;
                    }
                    text = PyText.cpPrefix(text, DEFAULT_DOC_CHARS);
                }
                scored = true;
            }
            if (text.isEmpty()) {
                continue;
            }
            Map<String, Object> se;
            if (scored) {
                se = scoreHits(r.query(), text, url, PyDict.item(item, "title"), PyDict.item(item, "rank"),
                        r.topSents());
            } else {
                se = new LinkedHashMap<>();
                se.put("rank", PyDict.item(item, "rank"));
                se.put("url", url);
                se.put("title", PyDict.item(item, "title"));
                se.put("query_score", 0L);
                se.put("snippet_hits", new ArrayList<Object>());
            }
            se.put("text", text);
            docs.add(se);
            if (entry != null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> documents = (Map<String, Object>) PyDict.setdefault(entry, "documents",
                        new LinkedHashMap<String, Object>());
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("text", text);
                doc.put("text_sha256", PyStrings.sha256(PyStrings.utf8Ignore(text)));
                documents.put(url, doc);
            }
            if (docs.size() >= r.topDocs() * 2 && !PyValues.truthy(r.sources())) {
                break;
            }
        }
        return docs;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> respond(Request r, List<Map<String, Object>> all, Map<String, Object> first,
            List<Object> telemetry, List<String> selected, Map<String, Object> cache, Map<String, Object> cacheInfo,
            double start) throws IOException {
        List<Map<String, Object>> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> {
            int c = Long.compare((Long) b.get("query_score"), (Long) a.get("query_score"));
            return c != 0 ? c : PyValues.compare(a.get("rank"), b.get("rank"));
        });
        List<Map<String, Object>> docs = PySlice.head(sorted, r.topDocs());
        List<String> lines = new ArrayList<>();
        for (Map<String, Object> d : docs) {
            List<Object> hits = (List<Object>) d.get("snippet_hits");
            hits.forEach(h -> lines.add((String) ((Map<String, Object>) h).get("text")));
            if (hits.isEmpty() && PyValues.truthy(d.get("text"))) {
                lines.add(String.join(" ", PySlice.head(PyText.splitWhitespace((String) d.get("text")), 40)));
            }
            d.remove("text");
        }
        List<String> cleaned = new ArrayList<>();
        lines.stream().filter(x -> !x.isEmpty() && !PyText.isBlank(x))
                .forEach(x -> cleaned.add(WebSearchBackends.cleanWs(x)));
        String sourceText = String.join("\n\n", cleaned);
        if (PyText.isBlank(sourceText)) {
            List<String> titles = new ArrayList<>();
            docs.forEach(d -> titles.add(WebSearchBackends.cleanWs(titleText(d.get("title")))));
            sourceText = String.join("\n\n", titles);
        }
        TextUnits.Split split = TextUnits.splitByBoundaries(sourceText, r.boundaries(), r.preserveMarkers(), false);
        sourceText = String.join("\n", split.units());
        saveCache(r.cachePath(), cache);
        String synthesis = r.size() != null
                ? FractalSummarizer.summarizeToSize(sourceText, r.size(), r.boundaries(), Math.max(1, r.chunk()))
                : FractalSummarizer.summarize(sourceText, r.target(), r.chunk(), r.boundaries());
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("query", r.query());
        resp.put("status", "OK");
        resp.put("backend", PyDict.item(first, "backend"));
        resp.put("backend_telemetry", telemetry);
        resp.put("backends_requested", new ArrayList<Object>(selected));
        resp.put("summary", synthesis);
        resp.put("summary_plan", null);
        Map<String, Object> targets = new LinkedHashMap<>();
        targets.put("target_sentences", r.target());
        targets.put("chunk", r.chunk());
        targets.put("boundaries", r.boundaries());
        targets.put("size_bytes", r.size());
        targets.put("preserve_boundary_markers", r.preserveMarkers());
        resp.put("targets", targets);
        List<Object> sources = new ArrayList<>();
        for (Map<String, Object> d : docs) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("title", d.get("title"));
            s.put("url", d.get("url"));
            s.put("query_score", d.get("query_score"));
            s.put("rank", d.get("rank"));
            s.put("hits", d.get("snippet_hits"));
            sources.add(s);
        }
        resp.put("sources", sources);
        resp.put("elapsed_ms", (long) ((backends.clock().time() - start) * 1000));
        resp.put("cache", cacheInfo);
        Map<String, Object> prov = new LinkedHashMap<>();
        prov.put("source_sha256", PyStrings.sha256(PyStrings.utf8Ignore(sourceText)));
        prov.put("source_len_chars", PyText.cpLen(sourceText));
        prov.put("boundary_plan", split.plan());
        resp.put("provenance", prov);
        if (r.facets()) {
            resp.put("facets", facets(sourceText, r.target()));
        }
        return resp;
    }

    private static String titleText(Object title) {
        if (!(title instanceof String s)) {
            throw new PyException("AttributeError", "'" + PyValues.typeName(title)
                    + "' object has no attribute 'replace'");
        }
        return s;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> facets(String sourceText, int target) {
        Map<String, Object> f = FractalFacets.deriveAll(sourceText, Math.min(12, Math.max(3, target + 1)));
        List<Object> sentences = (List<Object>) f.get("sentence_buffer");
        List<Object> bigrams = new ArrayList<>();
        for (int i = 0; i + 1 < sentences.size(); i++) {
            Map<String, Object> bg = new LinkedHashMap<>();
            bg.put("bigram", sentences.get(i) + " " + sentences.get(i + 1));
            bg.put("count", 1);
            bigrams.add(bg);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chars", f.get("chars"));
        out.put("words", f.get("words"));
        out.put("sentences", f.get("sentences"));
        out.put("top_terms", new ArrayList<>(PySlice.head((List<Object>) f.get("top_terms"), 12)));
        out.put("top_bigrams", new ArrayList<>(PySlice.head(bigrams, 8)));
        int n = Math.min(3, sentences.size());
        out.put("head", new ArrayList<>(sentences.subList(0, n)));
        out.put("tail", sentences.isEmpty() ? new ArrayList<>() : new ArrayList<>(PySlice.tailFromNegative(
                sentences, n)));
        return out;
    }

    /** Reports whether a decode failure is CPython's {@code UnicodeDecodeError}. */
    static boolean isDecodeError(Exception e) {
        return e instanceof CharacterCodingException;
    }
}

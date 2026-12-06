// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_web_search_summarize.py (_DDGAnchorParser, _clean_ws, _extract_html_text,
// _normalize_search_result, _search_* lanes, _normalise_backends, _search_backends);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The offline half of the search lanes: page/payload parsing, result normalisation, backend selection and
 * deterministic fan-in. Network access is not part of this port: every page or JSON payload comes from the
 * injected {@link HttpGet} / {@link HttpGetJson} leaves (the default leaves refuse with an {@code OSError}).
 */
public final class WebSearchBackends {
    /** Fixed backend order. */
    public static final List<String> SEARCH_BACKEND_ORDER = List.of("duckduckgo", "bing", "brave", "google",
            "serpapi", "searxng", "google-ai");
    private static final BigInteger BIG = BigInteger.TEN.pow(9);
    private static final Pattern SCRIPTY = Pattern.compile(
            "<script.*?</script>|<style.*?</style>|<noscript.*?</noscript>|<svg.*?</svg>",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    private static final Pattern BR = PyRegex.compileIgnoreCase("<br" + PyRegex.S + "*/?>");
    private static final Pattern BLOCK_END = PyRegex.compileIgnoreCase(
            "</(?:p|div|li|h[1-6]|section|article|blockquote|pre|code)>");
    private static final Pattern TAG = Pattern.compile("<[^>]+>", Pattern.DOTALL);
    private static final Pattern NO_RESULTS = PyRegex.compileIgnoreCase(
            PyRegex.S + "*\\(No results found\\.\\)" + PyRegex.S + "*");
    private static final Pattern BING = Pattern.compile("<h2><a href=\"([^\"]+)\"[^>]*>(.*?)</a></h2>",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);

    /** {@code _http_get(url, timeout, max_bytes)}: the page-fetch effect leaf. */
    @FunctionalInterface
    public interface HttpGet {
        /** Refuses: the Java port performs no network access. */
        HttpGet OFFLINE = (url, timeout, maxBytes) -> {
            throw new PyException("OSError", "offline port: no network leaf");
        };

        /**
         * @param url URL
         * @param timeout timeout seconds
         * @param maxBytes byte cap
         * @return decoded page text
         * @throws Exception on any failure (callers treat it as Python's {@code except Exception})
         */
        String get(String url, int timeout, int maxBytes) throws Exception;
    }

    /** {@code _http_get_json(url, timeout, headers)}: the JSON-fetch effect leaf. */
    @FunctionalInterface
    public interface HttpGetJson {
        /** Refuses: the Java port performs no network access. */
        HttpGetJson OFFLINE = (url, timeout, headers) -> {
            throw new PyException("OSError", "offline port: no network leaf");
        };

        /**
         * @param url URL
         * @param timeout timeout seconds
         * @param headers extra request headers (may be empty)
         * @return the decoded JSON value
         * @throws Exception on any failure
         */
        Object get(String url, int timeout, Map<String, String> headers) throws Exception;
    }

    /** One search lane ({@code _SEARCHERS[name]}). */
    @FunctionalInterface
    public interface Searcher {
        /**
         * @param query query
         * @param limit result limit
         * @param timeout timeout seconds
         * @return result rows
         * @throws Exception lane failure ({@link PyException} types drive the telemetry status)
         */
        List<Map<String, Object>> search(String query, int limit, int timeout) throws Exception;
    }

    /** Wall clock in seconds ({@code time.time()}). */
    @FunctionalInterface
    public interface Clock {
        /** System clock. */
        Clock SYSTEM = () -> System.currentTimeMillis() / 1000.0;

        /** @return seconds since the epoch */
        double time();
    }

    /**
     * Search fan-out result.
     *
     * @param merged deduplicated, re-ranked results
     * @param telemetry one entry per selected backend
     */
    public record Fanout(List<Map<String, Object>> merged, List<Map<String, Object>> telemetry) { }

    private final HttpGet httpGet;
    private final HttpGetJson httpGetJson;
    private final Map<String, String> env;
    private final Clock clock;
    private final Map<String, Searcher> searchers = new LinkedHashMap<>();

    /**
     * @param httpGet page leaf
     * @param httpGetJson JSON leaf
     * @param env environment variables ({@code os.environ})
     * @param clock clock
     */
    public WebSearchBackends(HttpGet httpGet, HttpGetJson httpGetJson, Map<String, String> env, Clock clock) {
        this.httpGet = httpGet;
        this.httpGetJson = httpGetJson;
        this.env = env;
        this.clock = clock;
        searchers.put("duckduckgo", this::searchDuckDuckGo);
        searchers.put("bing", this::searchBing);
        searchers.put("brave", this::searchBrave);
        searchers.put("google", this::searchGoogle);
        searchers.put("serpapi", this::searchSerpapi);
        searchers.put("searxng", this::searchSearxng);
        searchers.put("google-ai", (q, l, t) -> {
            throw new PyException("_SourceOnlyLane",
                    "google-ai is browser-source-only; pass captured cards through sources=");
        });
    }

    /** @return the mutable searcher table ({@code _SEARCHERS}); tests may replace lanes */
    public Map<String, Searcher> searchers() {
        return searchers;
    }

    /** @return the page leaf */
    HttpGet httpGet() {
        return httpGet;
    }

    /** @return the clock */
    Clock clock() {
        return clock;
    }

    /** @return {@code _clean_ws(text)} */
    public static String cleanWs(String text) {
        return String.join(" ", PyText.splitWhitespace(text.replace('\u00a0', ' ')));
    }

    /** @return {@code _extract_html_text(raw)} */
    public static String extractHtmlText(String raw) {
        String s = SCRIPTY.matcher(raw).replaceAll(" ");
        s = BR.matcher(s).replaceAll("\n");
        s = BLOCK_END.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll(" ");
        s = HtmlUnescape.unescape(s);
        s = NO_RESULTS.matcher(s).replaceAll(" ");
        return cleanWs(s);
    }

    private static boolean isHttpUrl(String value) {
        String u = PyText.lower(value);
        return u.startsWith("http://") || u.startsWith("https://");
    }

    private static boolean isDdgRedirect(String href) {
        return href.startsWith("/l/?uddg=") || href.startsWith("https://duckduckgo.com/l/?uddg=");
    }

    /** @return {@code _decode_ddg_redirect(url)} */
    static String decodeDdgRedirect(String url) {
        Map<String, List<String>> qs = PyUrl.parseQs(PyUrl.query(url));
        return qs.containsKey("uddg") ? PyUrl.unquote(qs.get("uddg").get(0)) : url;
    }

    private static String domain(String url) {
        try {
            String h = PyUrl.hostname(url);
            return h == null ? "" : h;
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** @return {@code _normalize_search_result(href, title, rank)}, or {@code null} for Python's None */
    public static Map<String, Object> normalizeSearchResult(String href, String title, Object rank) {
        String raw = PyText.strip(href);
        if (isDdgRedirect(raw)) {
            raw = decodeDdgRedirect(raw);
        }
        if (!isHttpUrl(raw)) {
            return null;
        }
        String d = domain(raw);
        if (d.equals("duckduckgo.com") || d.equals("www.duckduckgo.com")) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rank", rank);
        out.put("url", HtmlUnescape.unescape(raw));
        String t = PyText.cpPrefix(cleanWs(HtmlUnescape.unescape(title)), 320);
        out.put("title", t.isEmpty() ? "untitled" : t);
        return out;
    }

    /** {@code urllib.parse.urlencode(pairs)} with {@code quote_plus} and str values. */
    static String urlencode(List<String[]> pairs) {
        List<String> parts = new ArrayList<>();
        for (String[] p : pairs) {
            parts.add(quotePlus(p[0]) + "=" + quotePlus(p[1]));
        }
        return String.join("&", parts);
    }

    private static String quotePlus(String s) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '.'
                    || c == '-' || c == '~') {
                b.append((char) c);
            } else if (c == ' ') {
                b.append('+');
            } else {
                b.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 15, 16)));
            }
        }
        return b.toString();
    }

    /** @return DDG anchors {@code [{"href", "class", "title"}]} found in {@code raw} ({@code _DDGAnchorParser}) */
    public static List<Map<String, Object>> ddgAnchors(String raw) {
        DdgAnchorParser p = new DdgAnchorParser();
        p.feed(raw);
        return p.items;
    }

    /** @return {@code _search_duckduckgo} over a page already fetched */
    public static List<Map<String, Object>> parseDuckDuckGo(String raw, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<Map<String, Object>> items = ddgAnchors(raw);
        for (int rank = 0; rank < items.size(); rank++) {
            if (out.size() >= limit) {
                break;
            }
            Map<String, Object> it = items.get(rank);
            addUnique(out, seen, normalizeSearchResult((String) it.get("href"), (String) it.get("title"),
                    (long) rank + 1));
        }
        return out;
    }

    /** @return {@code _search_bing} over a page already fetched */
    public static List<Map<String, Object>> parseBing(String raw, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        Matcher m = BING.matcher(raw);
        for (long rank = 1; m.find(); rank++) {
            if (out.size() >= limit) {
                break;
            }
            addUnique(out, seen, normalizeSearchResult(m.group(1), m.group(2), rank));
        }
        return out;
    }

    private static void addUnique(List<Map<String, Object>> out, java.util.Set<String> seen,
            Map<String, Object> norm) {
        if (norm != null && seen.add(PyText.lower((String) norm.get("url")))) {
            out.add(norm);
        }
    }

    private List<Map<String, Object>> searchDuckDuckGo(String query, int limit, int timeout) throws Exception {
        if (limit <= 0) {
            return new ArrayList<>();
        }
        String url = "https://duckduckgo.com/html/?" + urlencode(List.<String[]>of(new String[] {"q", query}));
        return parseDuckDuckGo(httpGet.get(url, timeout, 350_000), limit);
    }

    private List<Map<String, Object>> searchBing(String query, int limit, int timeout) throws Exception {
        if (limit <= 0) {
            return new ArrayList<>();
        }
        String url = "https://www.bing.com/search?" + urlencode(List.<String[]>of(new String[] {"q", query}));
        return parseBing(httpGet.get(url, timeout, 350_000), limit);
    }

    private String envValue(String name) {
        return PyText.strip(env.getOrDefault(name, ""));
    }

    private List<Map<String, Object>> searchBrave(String query, int limit, int timeout) throws Exception {
        String key = envValue("BRAVE_SEARCH_API_KEY");
        if (key.isEmpty()) {
            throw new PyException("LookupError", "BRAVE_SEARCH_API_KEY is not configured");
        }
        String url = "https://api.search.brave.com/res/v1/web/search?" + urlencode(List.of(new String[] {"q", query},
                new String[] {"count", String.valueOf(Math.max(1, Math.min(20, limit)))}));
        Object payload = httpGetJson.get(url, timeout, Map.of("X-Subscription-Token", key));
        Object web = PyDict.get(payload, "web", null);
        Object rows = PyDict.get(PyValues.truthy(web) ? web : new LinkedHashMap<String, Object>(), "results", null);
        return jsonRows(rows, "url", limit);
    }

    private List<Map<String, Object>> searchGoogle(String query, int limit, int timeout) throws Exception {
        String key = envValue("GOOGLE_CUSTOM_SEARCH_API_KEY");
        String cx = envValue("GOOGLE_CUSTOM_SEARCH_CX");
        if (key.isEmpty() || cx.isEmpty()) {
            throw new PyException("LookupError",
                    "GOOGLE_CUSTOM_SEARCH_API_KEY and GOOGLE_CUSTOM_SEARCH_CX are not configured");
        }
        String url = "https://www.googleapis.com/customsearch/v1?" + urlencode(List.of(new String[] {"key", key},
                new String[] {"cx", cx}, new String[] {"q", query},
                new String[] {"num", String.valueOf(Math.max(1, Math.min(10, limit)))}));
        return jsonRows(PyDict.get(httpGetJson.get(url, timeout, Map.of()), "items", null), "link", limit);
    }

    private List<Map<String, Object>> searchSerpapi(String query, int limit, int timeout) throws Exception {
        String key = envValue("SERPAPI_KEY");
        if (key.isEmpty()) {
            throw new PyException("LookupError", "SERPAPI_KEY is not configured");
        }
        String url = "https://serpapi.com/search.json?" + urlencode(List.of(new String[] {"engine", "google"},
                new String[] {"api_key", key}, new String[] {"q", query},
                new String[] {"num", String.valueOf(Math.max(1, Math.min(20, limit)))}));
        return jsonRows(PyDict.get(httpGetJson.get(url, timeout, Map.of()), "organic_results", null), "link",
                limit);
    }

    private List<Map<String, Object>> searchSearxng(String query, int limit, int timeout) throws Exception {
        String base = PyText.rstrip(envValue("SEARXNG_URL"), "/");
        if (base.isEmpty()) {
            throw new PyException("LookupError", "SEARXNG_URL is not configured");
        }
        String url = base + "/search?" + urlencode(List.of(new String[] {"q", query},
                new String[] {"format", "json"}, new String[] {"language", "all"}, new String[] {"safesearch", "0"}));
        return jsonRows(PyDict.get(httpGetJson.get(url, timeout, Map.of()), "results", null), "url", limit);
    }

    /** The shared row loop of the JSON lanes: {@code for rank, row in enumerate(rows or [], start=1)}. */
    private static List<Map<String, Object>> jsonRows(Object rows, String urlKey, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (!PyValues.truthy(rows)) {
            return out;
        }
        long rank = 0;
        for (Object row : PyValues.list(rows)) {
            rank++;
            if (!(row instanceof Map<?, ?>)) {
                continue;
            }
            Map<String, Object> norm = normalizeSearchResult(PyValues.str(PyDict.get(row, urlKey, "")),
                    PyValues.str(PyDict.get(row, "title", "")), rank);
            if (norm != null) {
                out.add(norm);
            }
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    /** @return {@code _normalise_backends(backends)} for {@code null}, a comma string, or a list */
    public List<String> normaliseBackends(Object backends) {
        List<String> raw = new ArrayList<>();
        if (backends == null) {
            raw.addAll(SEARCH_BACKEND_ORDER);
        } else if (backends instanceof String s) {
            PyText.split(s, ",").forEach(p -> raw.add(PyText.lower(PyText.strip(p))));
        } else {
            ((List<?>) backends).forEach(p -> raw.add(PyText.lower(PyText.strip(PyValues.str(p)))));
        }
        List<String> out = new ArrayList<>();
        raw.stream().filter(n -> !n.isEmpty() && !out.contains(n)).forEach(out::add);
        List<String> unknown = out.stream().filter(n -> !searchers.containsKey(n)).toList();
        if (!unknown.isEmpty()) {
            throw PyException.valueError("unknown search backend(s): " + String.join(", ", unknown));
        }
        return out;
    }

    /** @return {@code _search_backends(query, limit, timeout, backends)} */
    public Fanout searchBackends(String query, int limit, int timeout, Object backends) {
        List<String> selected = normaliseBackends(backends);
        List<Map<String, Object>> telemetry = new ArrayList<>();
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            String backend = selected.get(i);
            double started = clock.time();
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("backend", backend);
            try {
                List<Map<String, Object>> rows = searchers.get(backend).search(query, limit, timeout);
                rows = rows == null ? List.of() : rows;
                for (Map<String, Object> row : rows) {
                    Map<String, Object> item = new LinkedHashMap<>(row);
                    item.put("backend", backend);
                    item.put("backend_index", (long) i);
                    candidates.add(item);
                }
                t.put("status", rows.isEmpty() ? "NO_RESULTS" : "OK");
                t.put("results", rows.size());
            } catch (Exception e) {
                failure(t, e);
            }
            t.put("elapsed_ms", (long) ((clock.time() - started) * 1000));
            telemetry.add(t);
        }
        return new Fanout(fanIn(candidates), telemetry);
    }

    private static void failure(Map<String, Object> t, Exception e) {
        String type = e instanceof PyException p ? p.pythonType() : e.getClass().getSimpleName();
        boolean lookup = type.equals("LookupError") || type.equals("KeyError") || type.equals("IndexError");
        t.put("status", type.equals("_SourceOnlyLane") ? "SKIPPED_SOURCE_ONLY" : lookup ? "SKIPPED_UNCONFIGURED"
                : "ERROR");
        t.put("results", 0);
        t.put("reason", type.equals("_SourceOnlyLane") || lookup ? e.getMessage() : type);
    }

    /** Keeps the best {@code (rank, backend_index, url)} per URL key, then re-ranks 1..n. */
    private static List<Map<String, Object>> fanIn(List<Map<String, Object>> candidates) {
        Map<String, Object[]> byUrl = new LinkedHashMap<>();
        for (Map<String, Object> item : candidates) {
            String url = PyText.strip(PyValues.str(item.getOrDefault("url", "")));
            if (url.isEmpty()) {
                continue;
            }
            String key = PyText.rstrip(PyText.lower(url), "/");
            Object[] cand = {PyValues.toInt(item.getOrDefault("rank", BIG)),
                PyValues.toInt(item.getOrDefault("backend_index", BIG)), url, item};
            Object[] inc = byUrl.get(key);
            if (inc == null || compareKey(cand, inc) < 0) {
                byUrl.put(key, cand);
            }
        }
        List<Object[]> pairs = new ArrayList<>(byUrl.values());
        pairs.sort(WebSearchBackends::compareKey);
        List<Map<String, Object>> merged = new ArrayList<>();
        for (int i = 0; i < pairs.size(); i++) {
            @SuppressWarnings("unchecked")
            Map<String, Object> item = (Map<String, Object>) pairs.get(i)[3];
            item.put("rank", (long) i + 1);
            item.remove("backend_index");
            merged.add(item);
        }
        return merged;
    }

    private static int compareKey(Object[] a, Object[] b) {
        int c = ((BigInteger) a[0]).compareTo((BigInteger) b[0]);
        if (c == 0) {
            c = ((BigInteger) a[1]).compareTo((BigInteger) b[1]);
        }
        return c != 0 ? c : PyText.compareCodePoints((String) a[2], (String) b[2]);
    }

    /** {@code _DDGAnchorParser}. */
    static final class DdgAnchorParser extends PyHtmlParser {
        private Map<String, Object> current;
        private List<String> parts;
        private int stack;
        final List<Map<String, Object>> items = new ArrayList<>();

        @Override
        protected void handleStartTag(String tag, List<String[]> attrs) {
            if (!tag.equals("a")) {
                return;
            }
            Map<String, String> d = new LinkedHashMap<>();
            attrs.forEach(a -> d.put(a[0], a[1]));
            String href = d.get("href");
            String cls = d.containsKey("class") ? d.get("class") : "";
            if (href == null || href.isEmpty()) {
                return;
            }
            if (isDdgRedirect(href)) {
                open(href, cls);
                return;
            }
            if (href.startsWith("http://") || href.startsWith("https://")) {
                if (cls == null) {
                    throw new PyException("AttributeError", "'NoneType' object has no attribute 'lower'");
                }
                if (!PyText.lower(cls).contains("logo") && !PyText.lower(cls).contains("header")) {
                    open(href, cls);
                }
            }
        }

        private void open(String href, String cls) {
            current = new LinkedHashMap<>();
            current.put("href", href);
            current.put("class", cls);
            parts = new ArrayList<>();
            stack = 1;
        }

        @Override
        protected void handleData(String data) {
            if (current != null) {
                parts.add(data);
            }
        }

        @Override
        protected void handleEndTag(String tag) {
            if (!tag.equals("a") || current == null) {
                return;
            }
            stack = Math.max(0, stack - 1);
            if (stack > 0) {
                return;
            }
            String text = cleanWs(String.join("", parts));
            if (!text.isEmpty()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("href", current.get("href"));
                item.put("class", current.get("class"));
                item.put("title", text);
                items.add(item);
            }
            current = null;
        }
    }
}

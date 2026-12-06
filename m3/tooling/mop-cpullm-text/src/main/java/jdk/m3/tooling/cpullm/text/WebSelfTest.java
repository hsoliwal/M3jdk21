// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_web_search_summarize.py (_self_test); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** The offline self-test of the web search summarizer, with fake lanes and pages as in Python. */
final class WebSelfTest {
    private static final String PAGE = "<h1>Kitchen safety</h1>"
            + "<p>Kitchen fire hearth safety rules keep fire from spreading.</p>"
            + "<p>Suppression tools and exit routes must be clear.</p>";

    private WebSelfTest() { }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new PyException("AssertionError", what);
        }
    }

    private static Map<String, Object> row(long rank, String url, String title) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rank", rank);
        m.put("url", url);
        m.put("title", title);
        return m;
    }

    /** Runs {@code _self_test()}; throws on the first failed assertion. */
    @SuppressWarnings("unchecked")
    static void run() throws IOException {
        List<Map<String, Object>> items = WebSearchBackends.ddgAnchors(
                "<a href=\"/l/?uddg=https%3A//example.com/a\" class=\"result__a\">Example A</a>"
                + "<a href=\"https://example.com/b\" class=\"result__a\">Example B</a>");
        check(items.size() == 2, "ddg items");
        Map<String, Object> first = WebSearchBackends.normalizeSearchResult((String) items.get(0).get("href"),
                (String) items.get(0).get("title"), 1L);
        check(first != null && "https://example.com/a".equals(first.get("url")), "ddg redirect");
        WebSearchBackends lanes = new WebSearchBackends(WebSearchBackends.HttpGet.OFFLINE,
                WebSearchBackends.HttpGetJson.OFFLINE, Map.of(), WebSearchBackends.Clock.SYSTEM);
        lanes.searchers().put("duckduckgo", (q, l, t) -> new ArrayList<>(List.of(
                row(1, "https://example.com/shared", "DDG shared"), row(2, "https://example.com/ddg", "DDG only"))));
        lanes.searchers().put("bing", (q, l, t) -> new ArrayList<>(List.of(
                row(1, "https://example.com/shared", "Bing shared"), row(2, "https://example.com/bing", "Bing only"))));
        WebSearchBackends.Fanout f = lanes.searchBackends("fanout", 4, 1, "duckduckgo,bing");
        check(f.merged().stream().map(m -> m.get("url")).toList().equals(List.of("https://example.com/shared",
                "https://example.com/ddg", "https://example.com/bing")), "fan-in order");
        check(f.telemetry().stream().allMatch(t -> "OK".equals(t.get("status"))), "telemetry");
        check(WebSearchBackends.extractHtmlText("<h1>X</h1><script>a</script>Hi. <b>there</b>.").equals(
                "X Hi. there ."), "extract");
        check(!FractalSummarizer.summarize("The kitchen governs fire in the southeast. Fire anchors the hearth.", 1,
                40, "auto").isEmpty(), "summary");
        WebSearchBackends fake = new WebSearchBackends((url, t, m) -> PAGE, WebSearchBackends.HttpGetJson.OFFLINE,
                Map.of(), WebSearchBackends.Clock.SYSTEM);
        fake.searchers().put("duckduckgo", (q, l, t) -> {
            Map<String, Object> a = row(1, "https://example.com/a", "Example A");
            Map<String, Object> b = row(2, "https://example.com/b", "Example B");
            return new ArrayList<>(List.of(a, b));
        });
        WebSearchSummarizer s = new WebSearchSummarizer(fake);
        WebSearchSummarizer.Request base = new WebSearchSummarizer.Request("kitchen fire hearth", null, 1, 2, 2, 40,
                "sentence", null, true, false, 8, 1, null, false, "duckduckgo");
        Map<String, Object> res = s.summarize(base);
        check("OK".equals(res.get("status")) && !((String) res.get("summary")).isEmpty(), "summary ok");
        check(((Map<String, Object>) res.get("provenance")).get("boundary_plan") != null, "boundary plan");
        Path td = Files.createTempDirectory("cpu-web-cache-");
        try {
            String cache = td.resolve("search-cache.json").toString();
            WebSearchSummarizer.Request cached = new WebSearchSummarizer.Request("kitchen fire hearth", null, 1, 2, 2,
                    40, "sentence", null, false, false, 8, 1, cache, false, "duckduckgo");
            Map<String, Object> one = s.summarize(cached);
            fake.searchers().put("duckduckgo", (q, l, t) -> {
                throw new PyException("AssertionError", "cache miss unexpectedly searched remote backend");
            });
            Map<String, Object> two = s.summarize(cached);
            check(one.get("summary").equals(two.get("summary")), "cache summary");
            Map<String, Object> ci = (Map<String, Object>) two.get("cache");
            check((boolean) ci.get("hit") && (int) ci.get("reused_documents") >= 1, "cache reuse");
        } finally {
            deleteTree(td);
        }
        Map<String, Object> local = row(1, "file:///tmp/local.txt", "Local fixture");
        local.put("text", "First line. 1) First item. * item B. # Heading. End.");
        local.put("backend", "file");
        Map<String, Object> lr = s.summarize(new WebSearchSummarizer.Request("", List.of(local), 1, 2, 2, 30,
                "heading,numbered,bullet", null, true, false, 8, 14, null, false, null));
        check("OK".equals(lr.get("status")), "local status");
        visual(s);
    }

    @SuppressWarnings("unchecked")
    private static void visual(WebSearchSummarizer s) throws IOException {
        Map<String, Object> r1 = new LinkedHashMap<>();
        r1.put("source_id", "img-a");
        r1.put("box", List.of(20L, 10L, 120L, 24L));
        r1.put("type", "button");
        r1.put("ocr_text", "Open report");
        r1.put("confidence", 0.98);
        r1.put("image_sha256", "img-hash");
        Map<String, Object> r2 = new LinkedHashMap<>();
        r2.put("source_id", "img-a");
        r2.put("box", List.of(20L, 50L, 220L, 24L));
        r2.put("type", "text");
        r2.put("text", "Account settings");
        r2.put("confidence", 0.96);
        r2.put("image_sha256", "img-hash");
        Path td = Files.createTempDirectory("cpu-visual-cache-");
        try {
            String cache = td.resolve("visual-cache.json").toString();
            Map<String, Object> v = VisualEvidence.summarize(s, List.of(r1, r2), "img-a", "visual evidence", 2, 2, 40,
                    "all", null, true, cache);
            Map<String, Object> second = s.summarize(new WebSearchSummarizer.Request("visual evidence", null, 1, 2, 2,
                    40, "sentence", null, false, false, 8, 14, cache, false, null));
            check("OK".equals(v.get("status")), "visual status");
            check(((String) ((Map<String, Object>) ((List<Object>) v.get("sources")).get(0)).get("url"))
                    .startsWith("visual://"), "visual url");
            check(Integer.valueOf(2).equals(((Map<String, Object>) v.get("visual_provenance")).get("record_count")),
                    "visual count");
            check((boolean) ((Map<String, Object>) second.get("cache")).get("hit"), "visual cache hit");
        } finally {
            deleteTree(td);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}

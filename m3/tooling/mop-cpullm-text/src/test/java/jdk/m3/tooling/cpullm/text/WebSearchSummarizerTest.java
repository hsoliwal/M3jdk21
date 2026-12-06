// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Offline web summarizer against CPython's {@code cpu_web_search_summarize} (values from CPython 3.15.2). */
class WebSearchSummarizerTest {
    @Test
    void selfTestPasses() throws Exception {
        WebSelfTest.run();
    }

    @Test
    void extractsHtmlTextLikePython() {
        assertEquals("A&B c D A\u00a9", WebSearchBackends.extractHtmlText(
                "<p>A&amp;B&nbsp;c</p><SCRIPT>x</SCRIPT><br/>D &#x41;&copy (no results found.)"));
    }

    @Test
    void suppliedSourceResponseMatchesPython() throws Exception {
        Map<String, Object> src = new LinkedHashMap<>();
        src.put("url", "u1");
        src.put("title", "T1");
        src.put("text", "Parity test one. Second sentence here. Third one about parity.");
        WebSearchSummarizer s = new WebSearchSummarizer(new WebSearchBackends(WebSearchBackends.HttpGet.OFFLINE,
                WebSearchBackends.HttpGetJson.OFFLINE, Map.of(), () -> 1000.0));
        WebSearchSummarizer.Request d = WebSearchSummarizer.Request.defaults("parity test");
        Map<String, Object> res = s.summarize(new WebSearchSummarizer.Request(d.query(), List.of(src), d.topDocs(),
                d.topSents(), d.target(), d.chunk(), d.boundaries(), d.size(), true, d.preserveMarkers(),
                d.searchLimit(), d.timeout(), d.cachePath(), d.refresh(), d.searchBackends()));
        assertEquals("612a047d7f3d3c1f4d6335eed38099b3ddac70bc31b9e7c4a332ebb61bd4c7f2",
                PyStrings.sha256(PyJson.PRETTY.dumps(res).getBytes(StandardCharsets.UTF_8)));
    }
}

// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_text_engine.py (main, _self_test); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** {@code python cpu_text_engine.py A.txt [B.txt]} and {@code --self-test}. */
final class TextEngineCli {
    private TextEngineCli() { }

    /**
     * @param argv arguments after the tool name
     * @param out standard output
     * @return exit status
     * @throws IOException when an input cannot be read
     */
    static int main(List<String> argv, PrintStream out) throws IOException {
        if (argv.contains("--self-test")) {
            selfTest();
            PyIO.print(out, "cpu_text_engine --self-test OK | in-memory: facets+summary+outline (comprehend), "
                    + "cosine+setops (compare), search+sql (retrieve). Analysis half of an LLM as math; generation "
                    + "stays with a model.");
            return 0;
        }
        List<String> files = argv.stream().filter(x -> !x.startsWith("--")).toList();
        if (files.isEmpty()) {
            PyIO.print(out, ToolDocs.TEXT_ENGINE);
            return 2;
        }
        PyIO.print(out, PyJson.PRETTY.dumps(report(files)));
        return 0;
    }

    /** @return the JSON object {@code main} prints for {@code files} */
    static Map<String, Object> report(List<String> files) throws IOException {
        try (TextEngine a = new TextEngine(PyIO.read(files.get(0), PyIO.Errors.IGNORE), basename(files.get(0)))) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", a.name());
            Map<String, Object> f = new LinkedHashMap<>();
            for (String k : List.of("chars", "words", "sentences", "total_tokens", "unique_tokens",
                    "lexical_diversity")) {
                f.put(k, a.facets().get(k));
            }
            out.put("facets", f);
            out.put("summary", new ArrayList<Object>(a.summary(5)));
            if (files.size() > 1) {
                try (TextEngine b = new TextEngine(PyIO.read(files.get(1), PyIO.Errors.IGNORE),
                        basename(files.get(1)))) {
                    out.put("cosine_AB", a.cosine(b));
                    @SuppressWarnings("unchecked")
                    Map<String, Object> terms = (Map<String, Object>) a.setops(b).get("terms");
                    out.put("terms_A_missing_in_B", new ArrayList<>(PySlice.head((List<?>) terms.get("a_minus_b"),
                            20)));
                }
            }
            return out;
        }
    }

    /** {@code os.path.basename} on Windows ({@code ntpath}): drive dropped, last {@code /} or {@code \}. */
    static String basename(String path) {
        String p = path.length() >= 2 && path.charAt(1) == ':' ? path.substring(2) : path;
        int cut = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
        return p.substring(cut + 1);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new PyException("AssertionError", what);
        }
    }

    /** {@code _self_test()}. */
    @SuppressWarnings("unchecked")
    static void selfTest() {
        TextEngine a = new TextEngine("The kitchen governs fire in the southeast zone. Fire energy anchors the hearth.",
                "A");
        TextEngine b = new TextEngine("The bedroom governs rest in the southwest zone. Rest anchors stability.", "B");
        TextEngine c = new TextEngine("The kitchen fire sits in the southeast. Fire and the hearth hold energy.", "C");
        check(a.cosine(a) == 1.0, "cosine self");
        check(a.cosine(c) > a.cosine(b), "cosine order");
        Map<String, Object> so = (Map<String, Object>) a.setops(b).get("terms");
        check(((List<?>) so.get("a_minus_b")).contains("kitchen") && ((List<?>) so.get("intersection"))
                .contains("governs"), "setops");
        List<Map<String, Object>> hits = a.search("fire energy hearth", 5);
        check(!hits.isEmpty() && PyText.lower((String) hits.get(0).get("text")).contains("hearth"), "search");
        try {
            Map<String, Object> rows = a.sql("SELECT term, count FROM term ORDER BY count DESC LIMIT 3");
            check(!((List<?>) rows.get("rows")).isEmpty() && rows.get("columns").equals(List.of("term", "count")),
                    "sql");
        } catch (FacetSql.SqlException e) {
            throw new PyException("AssertionError", e.getMessage());
        }
        check(!a.summary(1).isEmpty() && !((String) a.facets().get("source_sha256")).isEmpty(), "comprehension");
        check(TextEngine.textCosine("fire in the southeast", "fire in the southeast") == 1.0, "text_cosine");
        check(!((String) TextEngine.textFacets("kitchen fire hearth").get("source_sha256")).isEmpty(), "text_facets");
        check(!((String) TextEngine.textSearch("fire energy hearth", "hearth", 5).get(0).get("text")).isEmpty(),
                "text_search");
        check(((List<?>) TextEngine.textSql("k fire", "SELECT term FROM term LIMIT 1").get("columns"))
                .contains("term"), "text_sql");
        check(!((Map<?, ?>) TextEngine.textSetops("a kitchen", "a bedroom").get("terms")).isEmpty(), "text_setops");
        a.close();
        b.close();
        c.close();
    }
}

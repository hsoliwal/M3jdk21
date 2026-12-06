// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Parity with the CPython oracle (tools/retrieval_oracle.py) on a database written by cpullm_next._create_index. */
class CpullmRetrievalTest {
    @TempDir
    Path tmp;

    private Path database() throws IOException {
        Path db = tmp.resolve("units.sqlite");
        try (InputStream in = getClass().getResourceAsStream("cpullm-units-e01.sqlite")) {
            Files.copy(in, db);
        }
        return db;
    }

    private static List<String[]> expected() throws IOException {
        try (InputStream in = CpullmRetrievalTest.class.getResourceAsStream("cpullm-retrieval-expected.tsv")) {
            List<String[]> rows = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (!line.isEmpty() && (!line.startsWith("#") || line.startsWith("#content") || line.startsWith("#nlp")
                        || line.startsWith("#retrieval"))) {
                    rows.add(line.split("\t", -1));
                }
            }
            return rows;
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchesMatchTheOracle() throws IOException {
        Path db = database();
        int checked = 0;
        for (String[] e : expected()) {
            switch (e[0]) {
                case "#content_sha256" -> {
                    List<Object> rows = new ArrayList<>(new SqliteTableReader(db).rows("units"));
                    assertEquals(e[1] + " " + e[2], CpullmCommon.shaJson(rows) + " " + rows.size());
                }
                case "#nlp_status" -> assertEquals(e[1], CpullmNlp.status().get("receipt_sha256"));
                case "#retrieval_status" -> assertEquals(e[1], CpullmRetrieval.status().get("receipt_sha256"));
                default -> {
                    String query = (String) PyJson.loads(e[0]);
                    try {
                        Map<String, Object> r = CpullmRetrieval.sqliteSearch(db, query, Long.parseLong(e[1]),
                            Boolean.parseBoolean(e[2]), e[3]);
                        assertEquals(e[4], PyJson.sha256Hex(PyJson.canonical(r.get("hits"))), "hits of " + e[0]);
                        assertEquals(e[5], ((Map<String, Object>) r.get("query_compilation")).get("receipt_sha256"),
                            "query_compilation of " + e[0]);
                    } catch (PyError err) {
                        assertEquals("-", e[4], "unexpected error for " + e[0] + ": " + err.describe());
                        assertEquals(e[5], err.describe());
                    }
                    checked++;
                }
            }
        }
        assertTrue(checked >= 25);
    }

    @Test
    void fts5TokenizerFoldsAndDropsDiacritics() {
        assertEquals(List.of("cafe", "naive", "resume"), Fts5Unicode61.tokenize("Caf\u00e9 na\u00efve r\u00e9sume\u0301"));
        assertEquals(List.of("foo", "bar"), Fts5Unicode61.tokenize("foo.bar"));
    }

    @Test
    void stdlibTermsSplitIdentifiers() {
        assertEquals(List.of("parsequeryterms", "parse", "query", "terms", "cpullm.nlp", "cpullm", "nlp"),
            CpullmNlp.stdlibAnalyze("parseQueryTerms the cpullm.nlp").get("terms"));
    }
}

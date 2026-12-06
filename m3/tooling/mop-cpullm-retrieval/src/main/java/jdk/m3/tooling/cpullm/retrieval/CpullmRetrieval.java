// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Port of the owner's {@code cpullm_retrieval} (CpuLLM Next retrieval adapter): {@code sqlite_search} over the
 * {@code units} table of the index written by {@code cpullm_next._create_index}, {@code status} and the Lucene lane
 * availability check. JDK-only: the database is read with {@link SqliteTableReader} and FTS5 {@code bm25()} is
 * recomputed exactly (unicode61 tokens of the indexed {@code text} column, phrase instances, IDF floor 1e-6,
 * {@code -score} rank, the owner's ORDER BY) instead of calling SQLite.
 */
public final class CpullmRetrieval {
    private CpullmRetrieval() { }

    static final List<String> UNIT_COLUMNS = List.of("unit_id", "path", "kind", "byte_start", "byte_end", "start_line",
        "end_line", "source_sha256", "text", "derived", "node_id");
    private static final double K1 = 1.2;
    private static final double B = 0.75;

    private static int instances(List<String> doc, List<String> phrase) {
        if (phrase.isEmpty()) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i + phrase.size() <= doc.size(); i++) {
            boolean all = true;
            for (int k = 0; k < phrase.size() && all; k++) {
                all = doc.get(i + k).equals(phrase.get(k));
            }
            if (all) {
                n++;
            }
        }
        return n;
    }

    /**
     * {@code sqlite_search(db_path, query, top=..., include_derived=..., nlp_backend=...)}.
     *
     * @param dbPath index database
     * @param query query text
     * @param top result limit ({@code max(1, top)} rows)
     * @param includeDerived admit derived (summary) rows
     * @param nlpBackend query compiler backend
     * @return retrieval receipt
     * @throws IOException on I/O failure
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> sqliteSearch(Path dbPath, String query, long top, boolean includeDerived,
            String nlpBackend) throws IOException {
        Path db;
        try {
            db = dbPath.toRealPath();
        } catch (NoSuchFileException e) {
            throw new PyError("FileNotFoundError", dbPath.toAbsolutePath().normalize().toString());
        }
        if (!Files.isRegularFile(db)) {
            throw new PyError("FileNotFoundError", db.toString());
        }
        Map<String, Object> compiled = CpullmNlp.compileQuery(query, nlpBackend);
        List<Object> terms = (List<Object>) compiled.get("terms");
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!terms.isEmpty()) {
            List<List<Object>> units = new SqliteTableReader(db).rows("units");
            List<List<String>> phrases = new ArrayList<>();
            for (Object t : terms) {
                phrases.add(Fts5Unicode61.tokenize((String) t));
            }
            List<List<String>> docs = new ArrayList<>();
            long nToken = 0;
            for (List<Object> u : units) {
                List<String> toks = Fts5Unicode61.tokenize((String) u.get(8));
                docs.add(toks);
                nToken += toks.size();
            }
            long nRow = units.size();
            double avgdl = (double) nToken / (double) nRow;
            int[][] freq = new int[units.size()][phrases.size()];
            double[] idf = new double[phrases.size()];
            for (int p = 0; p < phrases.size(); p++) {
                long nHit = 0;
                for (int d = 0; d < docs.size(); d++) {
                    freq[d][p] = instances(docs.get(d), phrases.get(p));
                    nHit += freq[d][p] > 0 ? 1 : 0;
                }
                double v = Libm.platform().log(((double) (nRow - nHit) + 0.5) / ((double) nHit + 0.5));
                idf[p] = v <= 0.0 ? 1e-6 : v;
            }
            List<Object[]> scored = new ArrayList<>();
            for (int d = 0; d < docs.size(); d++) {
                boolean match = false;
                for (int p = 0; p < phrases.size(); p++) {
                    match |= freq[d][p] > 0;
                }
                if (!match || (!includeDerived && ((Long) units.get(d).get(9)) != 0L)) {
                    continue;
                }
                double dl = docs.get(d).size();
                double score = 0.0;
                for (int p = 0; p < phrases.size(); p++) {
                    double f = freq[d][p];
                    score += idf[p] * ((f * (K1 + 1.0)) / (f + K1 * (1 - B + B * dl / avgdl)));
                }
                scored.add(new Object[] {-1.0 * score, units.get(d)});
            }
            scored.sort((x, y) -> {
                int c = Double.compare((Double) x[0], (Double) y[0]);
                List<Object> a = (List<Object>) x[1];
                List<Object> b = (List<Object>) y[1];
                if (c == 0) {
                    c = PyUnicode.compare((String) a.get(1), (String) b.get(1));
                }
                if (c == 0) {
                    c = Long.compare(a.get(3) == null ? -1L : (Long) a.get(3), b.get(3) == null ? -1L : (Long) b.get(3));
                }
                return c != 0 ? c : PyUnicode.compare((String) a.get(0), (String) b.get(0));
            });
            long limit = Math.max(1, top);
            for (int i = 0; i < scored.size() && i < limit; i++) {
                List<Object> u = (List<Object>) scored.get(i)[1];
                Map<String, Object> row = new LinkedHashMap<>();
                for (int k = 0; k < UNIT_COLUMNS.size(); k++) {
                    row.put(UNIT_COLUMNS.get(k), u.get(k));
                }
                double rank = (Double) scored.get(i)[0];
                row.put("score", PyFloat.round(1.0 / (1.0 + Math.abs(rank)), 6));
                row.put("retrieval_rank", (long) i);
                row.put("document_id", row.get("path"));
                row.put("chunk_id", row.get("unit_id"));
                rows.add(row);
            }
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("schema", "synexia.cpullm.retrieval.v1");
        p.put("backend", "sqlite-fts5-bm25");
        p.put("db_path", db.toString());
        p.put("db_sha256", CpullmCommon.shaFile(db));
        p.put("query", query);
        p.put("query_compilation", compiled);
        p.put("include_derived", includeDerived);
        p.put("top", top);
        p.put("hits", rows);
        p.put("hit_count", (long) rows.size());
        p.put("cpu_model_calls", 0L);
        return CpullmCommon.receipt(p);
    }

    /**
     * {@code lucene_available()}: the Lucene donor lane ({@code cpu_mem_lucene} + JPype) is not part of this port.
     *
     * @return {@code [false, "cpu_mem_lucene_missing"]}
     */
    public static List<Object> luceneAvailable() {
        return List.of(false, "cpu_mem_lucene_missing");
    }

    /**
     * {@code status()}.
     *
     * @return receipt
     */
    public static Map<String, Object> status() {
        List<Object> lucene = luceneAvailable();
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("schema", "synexia.cpullm.retrieval-status.v1");
        p.put("sqlite_fts5_ready", true);
        p.put("lucene_ready", lucene.get(0));
        p.put("lucene_reason", lucene.get(1));
        p.put("default_backend", "sqlite-fts5-bm25");
        return CpullmCommon.receipt(p);
    }
}

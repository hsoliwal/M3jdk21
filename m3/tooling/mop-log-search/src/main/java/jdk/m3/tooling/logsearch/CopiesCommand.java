/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.TopFieldDocs;
import org.apache.lucene.util.BytesRef;

/**
 * {@code <atom query> | copies [plane=EXACT|LOGIC|STRUCTURE|SIMHASH|ALL] [seeds=N] [| head N]}: the
 * plane clusters of the matched atoms (first N in path/line order) and every member atom of those
 * clusters, i.e. all copies / near-copies of the atoms in one query. Rows are ordered by (cluster, path,
 * symbol).
 */
final class CopiesCommand {
    private static final List<String> HEADER = List.of("cluster", "path", "line", "symbol", "corpus_class", "module");
    private static final int FETCH = 100_000;

    private CopiesCommand() {
    }

    static SearchEngine.Result run(SearchEngine engine, Query q, Pipeline p) throws IOException {
        String plane = p.option("plane", "EXACT").toUpperCase(Locale.ROOT);
        IndexSearcher s = engine.searcher();
        StoredFields sf = s.storedFields();
        TopFieldDocs seeds = s.search(q, Integer.parseInt(p.option("seeds", "200")), CodeSchema.SCHEMA.hitOrder());
        Set<String> ids = Arrays.stream(seeds.scoreDocs).flatMap(sd -> Stream.of(doc(sf, sd.doc).getValues(CodeSchema.CLUSTER)))
                .filter(c -> "ALL".equals(plane) || c.startsWith(plane + "-")).collect(Collectors.toCollection(TreeSet::new));
        if (ids.isEmpty()) {
            return new SearchEngine.Result(0, HEADER, List.of());
        }
        Query members = new TermInSetQuery(CodeSchema.CLUSTER, ids.stream().map(BytesRef::new).toList());
        TopFieldDocs m = s.search(members, FETCH, CodeSchema.SCHEMA.hitOrder());
        List<List<String>> rows = Arrays.stream(m.scoreDocs).map(sd -> row(doc(sf, sd.doc), ids))
                .sorted(Comparator.comparing((List<String> r) -> r.get(0)).thenComparing(r -> r.get(1))
                        .thenComparing(r -> r.get(3))).toList();
        return new SearchEngine.Result(s.count(members), HEADER, SearchEngine.limit(rows, p.head() > 0 ? p.head() : 1000));
    }

    private static List<String> row(Document d, Set<String> ids) {
        String cluster = Stream.of(d.getValues(CodeSchema.CLUSTER)).filter(ids::contains).collect(Collectors.joining(","));
        return List.of(cluster, value(d, CodeSchema.PATH), value(d, CodeSchema.LINE), value(d, CodeSchema.SYMBOL),
                value(d, CodeSchema.CORPUS_CLASS), value(d, CodeSchema.MODULE));
    }

    private static String value(Document d, String f) {
        return String.join(",", d.getValues(f));
    }

    private static Document doc(StoredFields sf, int id) {
        try {
            return sf.document(id);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.queryparser.flexible.core.QueryNodeException;
import org.apache.lucene.queryparser.flexible.standard.StandardQueryParser;
import org.apache.lucene.queryparser.flexible.standard.config.StandardQueryConfigHandler;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TopFieldDocs;

/**
 * Executes {@link Pipeline}s over one index with a concurrent {@link IndexSearcher}. Output order is
 * deterministic: stats/transaction by key, top by count desc then key, rare by count asc then key,
 * timechart by bucket then key, density by ratio desc then size desc then key, plain search by the
 * schema's hit order. {@code copies} is delegated to {@link CopiesCommand}.
 */
final class SearchEngine {
    /** A tabular result: matched documents and rows under a header. */
    record Result(long hits, List<String> header, List<List<String>> rows) {
        String tsv() {
            return Stream.concat(Stream.of(header), rows.stream())
                    .map(r -> String.join("\t", r.stream().map(SearchEngine::cell).toList()))
                    .reduce(new StringBuilder(), (b, l) -> b.append(l).append('\n'), StringBuilder::append).toString();
        }
    }

    private final IndexSearcher searcher;
    private final IndexSchema schema;

    SearchEngine(IndexReader reader, Executor executor) {
        this(reader, executor, LogSchema.SCHEMA);
    }

    SearchEngine(IndexReader reader, Executor executor, IndexSchema schema) {
        this.searcher = new IndexSearcher(reader, executor);
        this.schema = schema;
    }

    IndexSearcher searcher() {
        return searcher;
    }

    Query query(String text) {
        if (text.isBlank() || "*".equals(text.strip())) {
            return new MatchAllDocsQuery();
        }
        StandardQueryParser parser = new StandardQueryParser(schema.analyzer());
        parser.setDefaultOperator(StandardQueryConfigHandler.Operator.AND);
        parser.setAllowLeadingWildcard(true);
        parser.setPointsConfigMap(schema.points());
        try {
            return parser.parse(text, schema.defaultField());
        } catch (QueryNodeException e) {
            throw new IllegalArgumentException("query: " + text + ": " + e.getMessage(), e);
        }
    }

    Result run(String pipelineText) throws IOException {
        Pipeline p = Pipeline.parse(pipelineText);
        Query q = query(p.query());
        return switch (p.command()) {
            case "search" -> hits(q, p.head() > 0 ? p.head() : 10);
            case "count" -> new Result(searcher.count(q), List.of("count"), List.of(List.of(
                    Long.toString(searcher.count(q)))));
            case "stats" -> stats(q, p);
            case "top", "rare" -> topRare(q, p);
            case "timechart" -> timechart(q, p);
            case "transaction" -> transaction(q, p);
            case "density" -> density(q, p);
            case "copies" -> CopiesCommand.run(this, q, p);
            default -> throw new IllegalArgumentException("unknown command: " + p.command());
        };
    }

    GroupCollector.Grouped group(Query q, GroupSpec spec) throws IOException {
        return searcher.search(q, new GroupCollector.Manager(spec.validate(schema.keywords())));
    }

    Result hits(Query q, int n) throws IOException {
        TopFieldDocs top = searcher.search(q, n, schema.hitOrder());
        StoredFields stored = searcher.storedFields();
        List<List<String>> rows = Arrays.stream(top.scoreDocs).map(sd -> row(stored, sd)).toList();
        return new Result(searcher.count(q), schema.hitFields(), rows);
    }

    private List<String> row(StoredFields stored, ScoreDoc sd) {
        try {
            Document d = stored.document(sd.doc);
            return schema.hitFields().stream().map(f -> String.join(",", d.getValues(f))).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Result stats(Query q, Pipeline p) throws IOException {
        GroupSpec spec = new GroupSpec(p.byFields(), p.distinct(), 0, LogSchema.TIME, false);
        GroupCollector.Grouped r = group(q, spec);
        List<String> header = Stream.concat(spec.by().stream(), Stream.of("count")).toList();
        header = spec.distinct().isEmpty() ? header
                : Stream.concat(header.stream(), Stream.of("dc(" + spec.distinct() + ")")).toList();
        List<List<String>> rows = r.groups().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(SearchEngine::compareKeys))
                .map(e -> statsRow(e.getKey(), e.getValue(), !spec.distinct().isEmpty())).toList();
        return new Result(r.matched(), header, limit(rows, p.head()));
    }

    private static List<String> statsRow(List<String> key, GroupCollector.Acc a, boolean dc) {
        Stream<String> values = Stream.concat(key.stream(), Stream.of(Long.toString(a.count)));
        return (dc ? Stream.concat(values, Stream.of(Integer.toString(a.distinct.size()))) : values).toList();
    }

    private Result topRare(Query q, Pipeline p) throws IOException {
        GroupSpec spec = new GroupSpec(p.fields(), "", 0, LogSchema.TIME, false);
        GroupCollector.Grouped r = group(q, spec);
        long total = r.groups().values().stream().mapToLong(a -> a.count).sum();
        Comparator<Map.Entry<List<String>, GroupCollector.Acc>> byCount =
                Comparator.comparingLong(e -> e.getValue().count);
        byCount = "top".equals(p.command()) ? byCount.reversed() : byCount;
        List<List<String>> rows = r.groups().entrySet().stream()
                .sorted(byCount.thenComparing(Map.Entry.comparingByKey(SearchEngine::compareKeys)))
                .limit(p.limit(10)).map(e -> Stream.concat(e.getKey().stream(), Stream.of(
                        Long.toString(e.getValue().count), percent(e.getValue().count, total))).toList()).toList();
        return new Result(r.matched(), Stream.concat(spec.by().stream(), Stream.of("count", "percent")).toList(), rows);
    }

    private Result timechart(Query q, Pipeline p) throws IOException {
        GroupSpec spec = new GroupSpec(p.byFields(), "", Pipeline.spanMillis(p.option("span", "1h")),
                p.option("field", LogSchema.TIME), false);
        GroupCollector.Grouped r = group(q, spec);
        List<List<String>> rows = r.groups().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(SearchEngine::compareKeys))
                .map(e -> Stream.concat(Stream.concat(Stream.of(iso(Long.parseLong(e.getKey().get(0)))),
                        e.getKey().stream().skip(1)), Stream.of(Long.toString(e.getValue().count))).toList()).toList();
        List<String> header = Stream.concat(Stream.concat(Stream.of("_time"), spec.by().stream()),
                Stream.of("count")).toList();
        return new Result(r.matched(), header, limit(rows, p.head()));
    }

    private Result transaction(Query q, Pipeline p) throws IOException {
        GroupSpec spec = new GroupSpec(p.fields(), "", 0, p.option("field", LogSchema.TIME), true);
        GroupCollector.Grouped r = group(q, spec);
        List<List<String>> rows = r.groups().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(SearchEngine::compareKeys))
                .map(e -> transactionRow(e.getKey(), e.getValue())).toList();
        return new Result(r.matched(), Stream.concat(spec.by().stream(), Stream.of("eventcount", "start", "end",
                "duration_s", "paths", "errors")).toList(), limit(rows, p.head()));
    }

    private static List<String> transactionRow(List<String> key, GroupCollector.Acc a) {
        boolean timed = a.minTime != Long.MAX_VALUE;
        return Stream.concat(key.stream(), Stream.of(Long.toString(a.count), timed ? iso(a.minTime) : "",
                timed ? iso(a.maxTime) : "", timed ? Long.toString((a.maxTime - a.minTime) / 1000) : "",
                Integer.toString(a.distinct.size()), Long.toString(a.errors))).toList();
    }

    /** {@code density <group-field> <flag-field> [min=N]}: share of documents per group carrying the flag. */
    private Result density(Query q, Pipeline p) throws IOException {
        List<String> f = p.fields();
        int min = Integer.parseInt(p.option("min", "1"));
        GroupSpec spec = new GroupSpec(List.of(f.get(0)), "", 0, LogSchema.TIME, false, f.get(1));
        GroupCollector.Grouped r = group(q, spec);
        Comparator<Map.Entry<List<String>, GroupCollector.Acc>> order = Comparator
                .comparingDouble((Map.Entry<List<String>, GroupCollector.Acc> e) -> ratio(e.getValue())).reversed()
                .thenComparing(Comparator.comparingLong(
                        (Map.Entry<List<String>, GroupCollector.Acc> e) -> e.getValue().count).reversed())
                .thenComparing(Map.Entry.comparingByKey(SearchEngine::compareKeys));
        List<List<String>> rows = r.groups().entrySet().stream().filter(e -> e.getValue().count >= min).sorted(order)
                .map(e -> List.of(e.getKey().get(0), Long.toString(e.getValue().count),
                        Long.toString(e.getValue().flagged), percent(e.getValue().flagged, e.getValue().count))).toList();
        return new Result(r.matched(), List.of(f.get(0), "docs", "with_" + f.get(1), "density_pct"), limit(rows, p.head()));
    }

    private static double ratio(GroupCollector.Acc a) {
        return a.count == 0 ? 0 : (double) a.flagged / a.count;
    }

    static int compareKeys(List<String> a, List<String> b) {
        return Arrays.compare(a.toArray(String[]::new), b.toArray(String[]::new));
    }

    static List<List<String>> limit(List<List<String>> rows, int head) {
        return head > 0 ? rows.stream().limit(head).toList() : rows;
    }

    private static String percent(long count, long total) {
        return String.format(Locale.ROOT, "%.4f", total == 0 ? 0.0 : 100.0 * count / total);
    }

    static String iso(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis).atZone(Timestamps.ZONE).toOffsetDateTime().toString();
    }

    static String joined(List<String> values) {
        return values.stream().collect(Collectors.joining(","));
    }

    private static String cell(String v) {
        String s = v.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}

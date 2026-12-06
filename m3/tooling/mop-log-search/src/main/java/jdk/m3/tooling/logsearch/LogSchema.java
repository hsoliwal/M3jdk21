/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.core.KeywordAnalyzer;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.LongPoint;
import org.apache.lucene.document.NumericDocValuesField;
import org.apache.lucene.document.SortedDocValuesField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.queryparser.flexible.standard.config.PointsConfig;
import org.apache.lucene.search.Sort;
import org.apache.lucene.search.SortField;
import org.apache.lucene.util.BytesRef;

/**
 * Typed index schema. Keyword fields are exact-match {@link StringField}s with sorted doc values for
 * grouping; numeric fields are points + doc values + stored; {@code message} and {@code raw} are
 * full-text ({@link StandardAnalyzer}, no stop words); {@code message} is added only when structure
 * extraction produced a message different from the line. {@code time} is the line timestamp when one was
 * parsed, else the file mtime (Splunk {@code _time}).
 */
final class LogSchema {
    static final String CORPUS = "corpus", LANE = "lane", PATH = "path", KIND = "kind", EXT = "ext",
            SEVERITY = "severity", TOOL = "tool", RULE = "rule", FILE = "file", SIG = "sig";
    static final String LINE_NO = "line_no", LINE = "line", COLUMN = "column";
    static final String TIMESTAMP = "timestamp", MTIME = "mtime", TIME = "time";
    static final String MESSAGE = "message", RAW = "raw";
    static final List<String> KEYWORDS = List.of(CORPUS, LANE, PATH, KIND, EXT, SEVERITY, TOOL, RULE, FILE, SIG);
    static final List<String> INTS = List.of(LINE_NO, LINE, COLUMN);
    static final List<String> LONGS = List.of(TIMESTAMP, MTIME, TIME);
    static final int MAX_RAW = 32_768;
    private static final int MAX_KEYWORD = 1_000;
    /** Log index: hits in (path, line_no) order. */
    static final IndexSchema SCHEMA = new IndexSchema("log", analyzer(), points(), KEYWORDS, RAW,
            new Sort(new SortField(PATH, SortField.Type.STRING), new SortField(LINE_NO, SortField.Type.INT)),
            List.of(LANE, PATH, LINE_NO, SEVERITY, TOOL, RULE, RAW));

    private LogSchema() {
    }

    static Analyzer analyzer() {
        Map<String, Analyzer> perField = KEYWORDS.stream()
                .collect(Collectors.toMap(Function.identity(), f -> new KeywordAnalyzer()));
        return new PerFieldAnalyzerWrapper(new StandardAnalyzer(CharArraySet.EMPTY_SET), perField);
    }

    static Map<String, PointsConfig> points() {
        DecimalFormat plain = new DecimalFormat("0", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return Stream.concat(INTS.stream().map(f -> Map.entry(f, new PointsConfig(plain, Integer.class))),
                        LONGS.stream().map(f -> Map.entry(f, new PointsConfig(plain, Long.class))))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    static Document document(SourceFile s, int lineNo, LogRecord r, String raw) {
        Document d = new Document();
        keyword(d, CORPUS, s.corpus());
        keyword(d, LANE, s.lane());
        keyword(d, PATH, s.path());
        keyword(d, KIND, s.kind());
        keyword(d, EXT, s.ext());
        structured(d, r);
        intField(d, LINE_NO, lineNo);
        longField(d, MTIME, s.mtime());
        longField(d, TIME, r.timestamp() >= 0 ? r.timestamp() : s.mtime());
        if (!r.message().equals(raw)) {
            d.add(new TextField(MESSAGE, r.message(), Field.Store.YES));
        }
        d.add(new TextField(RAW, raw, Field.Store.YES));
        return d;
    }

    private static void structured(Document d, LogRecord r) {
        keyword(d, SEVERITY, r.severity());
        keyword(d, TOOL, r.tool());
        keyword(d, RULE, r.rule());
        keyword(d, FILE, r.file());
        keyword(d, SIG, r.signature());
        intField(d, LINE, r.line());
        intField(d, COLUMN, r.column());
        longField(d, TIMESTAMP, r.timestamp());
    }

    private static void keyword(Document d, String name, String value) {
        if (!value.isEmpty()) {
            String v = value.length() > MAX_KEYWORD ? value.substring(0, MAX_KEYWORD) : value;
            d.add(new StringField(name, v, Field.Store.YES));
            d.add(new SortedDocValuesField(name, new BytesRef(v)));
        }
    }

    private static void intField(Document d, String name, int value) {
        if (value >= 0) {
            d.add(new IntPoint(name, value));
            d.add(new NumericDocValuesField(name, value));
            d.add(new StoredField(name, value));
        }
    }

    private static void longField(Document d, String name, long value) {
        if (value >= 0) {
            d.add(new LongPoint(name, value));
            d.add(new NumericDocValuesField(name, value));
            d.add(new StoredField(name, value));
        }
    }
}

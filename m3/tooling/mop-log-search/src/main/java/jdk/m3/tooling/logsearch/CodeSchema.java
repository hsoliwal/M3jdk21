/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.core.FlattenGraphFilter;
import org.apache.lucene.analysis.core.KeywordAnalyzer;
import org.apache.lucene.analysis.miscellaneous.LengthFilter;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.analysis.miscellaneous.WordDelimiterGraphFilter;
import org.apache.lucene.analysis.pattern.SimplePatternTokenizer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.NumericDocValuesField;
import org.apache.lucene.document.SortedDocValuesField;
import org.apache.lucene.document.SortedSetDocValuesField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.queryparser.flexible.standard.config.PointsConfig;
import org.apache.lucene.search.Sort;
import org.apache.lucene.search.SortField;
import org.apache.lucene.util.BytesRef;

/**
 * Code index schema: one FILE document per source file and one ATOM document per type/method atom of
 * the mop2 census. {@code code} is code-aware full text (identifier tokenizer, camelCase / snake_case /
 * digit splits with the original kept, lower-cased); {@code ident} holds the file's or atom's exact
 * identifiers for case-sensitive term and regexp queries. Single-valued keywords carry sorted doc values,
 * multi-valued ones sorted-set doc values; both group in {@link GroupCollector}.
 */
final class CodeSchema {
    static final String DOC_TYPE = "doc_type", CORPUS = "corpus", CORPUS_CLASS = "corpus_class", MODULE = "module",
            AREA = "area", PATH = "path", EXT = "ext", PACKAGE = "package", PKG = "pkg", CLASS = "class",
            METHOD = "method", IDENT = "ident", ANNOTATION = "annotation", ANNOTATION_Q = "annotation_q",
            ANNOTATION_ARGS = "annotation_args", PATTERN = "pattern", PATTERN_CATEGORY = "pattern_category",
            PATTERN_NAME = "pattern_name", CLUSTER = "cluster", FAMILY = "family", FAMILY_ROLE = "family_role",
            TEMPLATED = "templated", TEMPLATE = "template", SPP_TYPE = "spp_type", BLOB_MATCH = "blob_match",
            RESIDUE = "residue", ATOM_KIND = "atom_kind", SYMBOL = "symbol", ATOM_NAME = "atom_name",
            OWNER = "owner", HASH_EXACT = "hash_exact", CODE = "code";
    /** Lint diagnostics (DIAG documents) joined to files and atoms. */
    static final String DIAG_KEY = "diag_key", LINT_CATEGORY = "lint_category", DIAG_CLASS = "diag_class",
            FIRST_PARTY = "first_party", DIAG_KIND = "diag_kind", DOCLINT_KEY = "doclint_key",
            DIAG_MODULE = "diag_module", SOURCE_ERROR = "source_error", JOINED = "joined",
            DIAG_MESSAGE = "diag_message", COLUMN = "column";
    static final List<String> PLANES = List.of("EXACT", "LOGIC", "STRUCTURE", "SIMHASH");
    static final String LINE = "line", END_LINE = "end_line", TOKENS = "tokens", LINES = "lines", BYTES = "bytes",
            ATOMS = "atoms", COPIES = "copies_";
    /** Groupable single-valued keywords. */
    static final List<String> SINGLE = List.of(DOC_TYPE, CORPUS, CORPUS_CLASS, MODULE, AREA, PATH, EXT, PACKAGE,
            TEMPLATED, TEMPLATE, SPP_TYPE, BLOB_MATCH, RESIDUE, ATOM_KIND, ATOM_NAME, OWNER, FAMILY_ROLE,
            "cluster_exact", "cluster_logic", "cluster_structure", "cluster_simhash", DIAG_KEY, LINT_CATEGORY,
            DIAG_CLASS, FIRST_PARTY, DIAG_KIND, DOCLINT_KEY, DIAG_MODULE, SOURCE_ERROR, JOINED);
    /** Groupable multi-valued keywords. */
    static final List<String> MULTI = List.of(PKG, CLASS, ANNOTATION, ANNOTATION_Q, PATTERN, PATTERN_CATEGORY,
            PATTERN_NAME, CLUSTER, FAMILY);
    static final List<String> INTS = List.of(LINE, END_LINE, TOKENS, LINES, ATOMS, "copies_exact", "copies_logic",
            "copies_structure", "copies_simhash", "column");
    private static final int MAX_KEYWORD = 1_000;
    private static final int MAX_TOKEN = 255;
    private static final int WDGF = WordDelimiterGraphFilter.GENERATE_WORD_PARTS
            | WordDelimiterGraphFilter.GENERATE_NUMBER_PARTS | WordDelimiterGraphFilter.SPLIT_ON_CASE_CHANGE
            | WordDelimiterGraphFilter.SPLIT_ON_NUMERICS | WordDelimiterGraphFilter.PRESERVE_ORIGINAL;

    static final IndexSchema SCHEMA = new IndexSchema("code", analyzer(), points(), keywords(), CODE,
            new Sort(new SortField(PATH, SortField.Type.STRING), new SortField(LINE, SortField.Type.INT)),
            List.of(DOC_TYPE, CORPUS_CLASS, MODULE, PATH, LINE, SYMBOL, PACKAGE, PATTERN, CLUSTER, ANNOTATION,
                    FAMILY, TEMPLATE, DIAG_KEY, DIAG_CLASS));

    private CodeSchema() {
    }

    static List<String> keywords() {
        return java.util.stream.Stream.concat(SINGLE.stream(), MULTI.stream()).toList();
    }

    /**
     * Identifier tokenizer, tokens above {@link #MAX_TOKEN} chars dropped (generated sources carry
     * identifiers of 49,901 chars, beyond Lucene's 32,766-byte term limit), word-delimiter split
     * (original kept), flattened, lower-cased.
     */
    static Analyzer codeAnalyzer() {
        return new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String field) {
                Tokenizer t = new SimplePatternTokenizer("[A-Za-z_$][A-Za-z0-9_$]*|[0-9]+");
                TokenStream s = new LowerCaseFilter(new FlattenGraphFilter(new WordDelimiterGraphFilter(
                        new LengthFilter(t, 1, MAX_TOKEN), WDGF, null)));
                return new TokenStreamComponents(t, s);
            }
        };
    }

    static Analyzer analyzer() {
        Map<String, Analyzer> perField = java.util.stream.Stream.concat(keywords().stream(),
                        java.util.stream.Stream.of(IDENT, SYMBOL, HASH_EXACT, METHOD))
                .distinct().collect(Collectors.toMap(Function.identity(), f -> new KeywordAnalyzer()));
        return new PerFieldAnalyzerWrapper(codeAnalyzer(), perField);
    }

    static Map<String, PointsConfig> points() {
        DecimalFormat plain = new DecimalFormat("0", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return INTS.stream().collect(Collectors.toMap(Function.identity(), f -> new PointsConfig(plain, Integer.class)));
    }

    static void single(Document d, String name, String value) {
        if (!value.isEmpty()) {
            String v = cut(value);
            d.add(new StringField(name, v, Field.Store.YES));
            d.add(new SortedDocValuesField(name, new BytesRef(v)));
        }
    }

    static void multi(Document d, String name, Collection<String> values) {
        values.stream().filter(v -> !v.isEmpty()).map(CodeSchema::cut).distinct().sorted().forEach(v -> {
            d.add(new StringField(name, v, Field.Store.YES));
            d.add(new SortedSetDocValuesField(name, new BytesRef(v)));
        });
    }

    /** Indexed-only exact terms (no doc values, not stored). */
    static void terms(Document d, String name, Set<String> values) {
        values.stream().filter(v -> !v.isEmpty() && v.length() <= MAX_KEYWORD)
                .forEach(v -> d.add(new StringField(name, v, Field.Store.NO)));
    }

    static void stored(Document d, String name, String value) {
        if (!value.isEmpty()) {
            d.add(new StringField(name, cut(value), Field.Store.YES));
        }
    }

    static void number(Document d, String name, long value) {
        if (value >= 0) {
            int v = (int) Math.min(Integer.MAX_VALUE, value);
            d.add(new IntPoint(name, v));
            d.add(new NumericDocValuesField(name, v));
            d.add(new StoredField(name, v));
        }
    }

    static void text(Document d, String name, String value) {
        if (!value.isEmpty()) {
            d.add(new TextField(name, value, Field.Store.NO));
        }
    }

    private static String cut(String v) {
        return v.length() > MAX_KEYWORD ? v.substring(0, MAX_KEYWORD) : v;
    }
}

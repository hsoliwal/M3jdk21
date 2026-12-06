// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.retrieval;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Port of the owner's {@code cpu_bm25_retrieve.py} (synexia CpuLLM, 2026-11-17): deterministic
 * structure-aware positional BM25 over chunk records, using the Python value model of {@link PyJson}
 * ({@link Map}, {@link List}, {@link String}, {@link Long}/{@link BigInteger}, {@link Double}, {@link Boolean}).
 *
 * <p>Inputs are validated with the owner's exact error types and messages ({@link PyError}); the index
 * serializes to the same canonical bytes ({@link #canonicalIndexBytes}); scores use CPython float
 * arithmetic in the owner's evaluation order, {@code math.log} through {@link Libm} and {@code round(x, 12)}
 * through {@link PyFloat#round}.
 */
public final class Bm25Retrieve {
    /** {@code INDEX_SCHEMA}. */
    public static final String INDEX_SCHEMA = "synexia.cpu-bm25-retrieve.index.v1";
    static final double K1 = 1.2;
    static final double B = 0.75;
    static final double SECTION_PATH_WEIGHT = 0.35;
    static final double KEYPHRASE_WEIGHT = 0.25;
    static final double ENTITY_WEIGHT = 0.25;
    static final double COVERAGE_WEIGHT = 0.50;
    static final int SCORE_DECIMALS = 12;
    static final String[] METADATA_FIELDS = {"section_path", "keyphrases", "entities"};
    private static final List<String> REQUIRED = List.of("chunk_id", "document_id", "ordinal", "section_path", "text",
        "keyphrases", "entities");

    private Bm25Retrieve() { }

    static double metadataWeight(String field) {
        return switch (field) {
            case "section_path" -> SECTION_PATH_WEIGHT;
            case "keyphrases" -> KEYPHRASE_WEIGHT;
            default -> ENTITY_WEIGHT;
        };
    }

    /**
     * {@code canonical_index_bytes(index)}.
     *
     * @param index index mapping
     * @return locked canonical UTF-8 serialization
     */
    public static byte[] canonicalIndexBytes(Map<String, Object> index) {
        return PyJson.canonical(index).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * {@code bm25_index_sha256(index)}.
     *
     * @param index index mapping
     * @return hex SHA-256 of the canonical index bytes
     */
    public static String bm25IndexSha256(Map<String, Object> index) {
        return PyJson.sha256Hex(canonicalIndexBytes(index));
    }

    /**
     * {@code tokenize(text)}.
     *
     * @param text {@code str} value
     * @return tokens
     */
    public static List<String> tokenize(Object text) {
        if (!(text instanceof String s)) {
            throw new PyError("TypeError", "text must be str");
        }
        return Bm25Tokenizer.tokenize(s);
    }

    static boolean isInt(Object v) {
        return v instanceof Long || v instanceof Integer || v instanceof BigInteger;
    }

    static BigInteger big(Object v) {
        return v instanceof BigInteger b ? b : BigInteger.valueOf(((Number) v).longValue());
    }

    static int cmpInt(Object a, Object b) {
        if (a instanceof Long x && b instanceof Long y) {
            return Long.compare(x, y);
        }
        return big(a).compareTo(big(b));
    }

    private static String requireString(Object value, String field, boolean nonempty) {
        if (!(value instanceof String s)) {
            throw new PyError("TypeError", field + " must be str");
        }
        if (nonempty && s.isEmpty()) {
            throw new PyError("ValueError", field + " must not be empty");
        }
        return s;
    }

    private static List<Object> requireStringList(Object value, String field) {
        if (!(value instanceof List<?> list)) {
            throw new PyError("TypeError", field + " must be list[str]");
        }
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String)) {
                throw new PyError("TypeError", field + "[" + i + "] must be str");
            }
            out.add(list.get(i));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> canonicalChunk(Object raw) {
        if (!(raw instanceof Map<?, ?>)) {
            throw new PyError("TypeError", "each chunk must be a mapping");
        }
        Map<String, Object> chunk = (Map<String, Object>) raw;
        List<String> missing = new ArrayList<>();
        for (String f : REQUIRED) {
            if (!chunk.containsKey(f)) {
                missing.add(f);
            }
        }
        if (!missing.isEmpty()) {
            missing.sort(PyUnicode::compare);
            throw new PyError("ValueError", "chunk missing required fields: " + String.join(", ", missing));
        }
        Object ordinal = chunk.get("ordinal");
        if (!isInt(ordinal)) {
            throw new PyError("TypeError", "ordinal must be int");
        }
        if (big(ordinal).signum() < 0) {
            throw new PyError("ValueError", "ordinal must be non-negative");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chunk_id", requireString(chunk.get("chunk_id"), "chunk_id", true));
        out.put("document_id", requireString(chunk.get("document_id"), "document_id", true));
        out.put("ordinal", ordinal);
        out.put("section_path", requireStringList(chunk.get("section_path"), "section_path"));
        out.put("text", requireString(chunk.get("text"), "text", false));
        out.put("keyphrases", requireStringList(chunk.get("keyphrases"), "keyphrases"));
        out.put("entities", requireStringList(chunk.get("entities"), "entities"));
        return out;
    }

    private static List<Map<String, Object>> canonicalChunks(Object chunks) {
        if (!(chunks instanceof List<?> list)) {
            throw new PyError("TypeError", "chunks must be a sequence of mappings");
        }
        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Object c : list) {
            normalized.add(canonicalChunk(c));
        }
        normalized.sort((x, y) -> {
            int c = PyUnicode.compare((String) x.get("document_id"), (String) y.get("document_id"));
            if (c == 0) {
                c = cmpInt(x.get("ordinal"), y.get("ordinal"));
            }
            return c != 0 ? c : PyUnicode.compare((String) x.get("chunk_id"), (String) y.get("chunk_id"));
        });
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> c : normalized) {
            String id = (String) c.get("chunk_id");
            if (!seen.add(id)) {
                throw new PyError("ValueError", "duplicate chunk_id: " + id);
            }
        }
        return normalized;
    }

    private static List<Object> metadataTokens(List<Object> values) {
        TreeSet<String> terms = new TreeSet<>(PyUnicode::compare);
        for (Object v : values) {
            terms.addAll(Bm25Tokenizer.tokenize((String) v));
        }
        return new ArrayList<>(terms);
    }

    /**
     * {@code build_bm25_index(chunks)}: input-order-invariant positional BM25 index.
     *
     * @param chunks list of chunk mappings
     * @return index mapping
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> buildBm25Index(Object chunks) {
        List<Map<String, Object>> ordered = canonicalChunks(chunks);
        Map<String, TreeMap<Integer, List<Long>>> postingsWork = new HashMap<>();
        Map<String, Map<String, List<Long>>> metadataWork = new LinkedHashMap<>();
        for (String f : METADATA_FIELDS) {
            metadataWork.put(f, new HashMap<>());
        }
        List<Object> documents = new ArrayList<>();
        long total = 0;
        for (int docNo = 0; docNo < ordered.size(); docNo++) {
            Map<String, Object> chunk = ordered.get(docNo);
            List<String> body = Bm25Tokenizer.tokenize((String) chunk.get("text"));
            total += body.size();
            Map<String, List<Long>> positions = new HashMap<>();
            for (int p = 0; p < body.size(); p++) {
                positions.computeIfAbsent(body.get(p), k -> new ArrayList<>()).add((long) p);
            }
            for (Map.Entry<String, List<Long>> e : positions.entrySet()) {
                postingsWork.computeIfAbsent(e.getKey(), k -> new TreeMap<>()).put(docNo, e.getValue());
            }
            Map<String, Object> metadataTerms = new LinkedHashMap<>();
            for (String f : METADATA_FIELDS) {
                List<Object> terms = metadataTokens((List<Object>) chunk.get(f));
                metadataTerms.put(f, terms);
                for (Object t : terms) {
                    metadataWork.get(f).computeIfAbsent((String) t, k -> new ArrayList<>()).add((long) docNo);
                }
            }
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("doc_no", (long) docNo);
            doc.put("chunk_id", chunk.get("chunk_id"));
            doc.put("document_id", chunk.get("document_id"));
            doc.put("ordinal", chunk.get("ordinal"));
            doc.put("section_path", chunk.get("section_path"));
            doc.put("text", chunk.get("text"));
            doc.put("keyphrases", chunk.get("keyphrases"));
            doc.put("entities", chunk.get("entities"));
            doc.put("document_length", (long) body.size());
            doc.put("metadata_terms", metadataTerms);
            documents.add(doc);
        }
        Map<String, Object> postings = new TreeMap<>(PyUnicode::compare);
        Map<String, Object> df = new TreeMap<>(PyUnicode::compare);
        for (Map.Entry<String, TreeMap<Integer, List<Long>>> e : postingsWork.entrySet()) {
            List<Object> rows = new ArrayList<>();
            for (Map.Entry<Integer, List<Long>> d : e.getValue().entrySet()) {
                rows.add(List.of((long) d.getKey(), (long) d.getValue().size(), new ArrayList<Object>(d.getValue())));
            }
            postings.put(e.getKey(), rows);
            df.put(e.getKey(), (long) rows.size());
        }
        Map<String, Object> metadataPostings = new LinkedHashMap<>();
        for (String f : METADATA_FIELDS) {
            Map<String, Object> m = new TreeMap<>(PyUnicode::compare);
            metadataWork.get(f).forEach((term, docs) -> m.put(term, new ArrayList<Object>(docs)));
            metadataPostings.put(f, m);
        }
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("k1", K1);
        parameters.put("b", B);
        parameters.put("section_path_weight", SECTION_PATH_WEIGHT);
        parameters.put("keyphrase_weight", KEYPHRASE_WEIGHT);
        parameters.put("entity_weight", ENTITY_WEIGHT);
        parameters.put("coverage_weight", COVERAGE_WEIGHT);
        parameters.put("score_decimals", (long) SCORE_DECIMALS);
        int count = documents.size();
        Map<String, Object> index = new LinkedHashMap<>();
        index.put("schema", INDEX_SCHEMA);
        index.put("parameters", parameters);
        index.put("document_count", (long) count);
        index.put("total_document_length", total);
        index.put("average_document_length", count == 0 ? 0.0 : (double) total / count);
        index.put("documents", documents);
        index.put("document_frequency", df);
        index.put("postings", postings);
        index.put("metadata_postings", metadataPostings);
        return index;
    }

    private static String pyRepr(Object v) {
        if (v == null) {
            return "None";
        }
        if (v instanceof String s) {
            String q = s.contains("'") && !s.contains("\"") ? "\"" : "'";
            StringBuilder b = new StringBuilder(q);
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\\') {
                    b.append("\\\\");
                } else if (String.valueOf(c).equals(q)) {
                    b.append('\\').append(c);
                } else if (c == '\n') {
                    b.append("\\n");
                } else if (c == '\r') {
                    b.append("\\r");
                } else if (c == '\t') {
                    b.append("\\t");
                } else {
                    b.append(c);
                }
            }
            return b.append(q).toString();
        }
        return String.valueOf(v);
    }

    @SuppressWarnings("unchecked")
    private static void validateIndex(Object raw) {
        if (!(raw instanceof Map<?, ?>)) {
            throw new PyError("TypeError", "index must be a mapping");
        }
        Map<String, Object> index = (Map<String, Object>) raw;
        if (!INDEX_SCHEMA.equals(index.get("schema"))) {
            throw new PyError("ValueError", "unsupported index schema: " + pyRepr(index.get("schema")));
        }
        Object documents = index.get("documents");
        if (!(documents instanceof List<?> docs)) {
            throw new PyError("ValueError", "index documents must be a list");
        }
        if (!(index.get("postings") instanceof Map<?, ?>)) {
            throw new PyError("ValueError", "index postings must be a mapping");
        }
        if (!(index.get("metadata_postings") instanceof Map<?, ?>)) {
            throw new PyError("ValueError", "index metadata_postings must be a mapping");
        }
        if (!pyEqualsInt(index.get("document_count"), docs.size())) {
            throw new PyError("ValueError", "document_count does not match documents");
        }
        for (int i = 0; i < docs.size(); i++) {
            if (!(docs.get(i) instanceof Map<?, ?> d)) {
                throw new PyError("ValueError", "index document must be a mapping");
            }
            if (!pyEqualsInt(d.get("doc_no"), i)) {
                throw new PyError("ValueError", "doc_no sequence is not canonical");
            }
        }
    }

    /** Python {@code v == n} for an int {@code n} ({@code True == 1}, {@code 3.0 == 3}). */
    static boolean pyEqualsInt(Object v, long n) {
        if (v instanceof Boolean b) {
            return (b ? 1 : 0) == n;
        }
        if (isInt(v)) {
            return big(v).equals(BigInteger.valueOf(n));
        }
        return v instanceof Double d && d == (double) n && (long) (double) d == n;
    }

    /**
     * {@code _idf(document_count, document_frequency)}.
     *
     * @param n document count
     * @param df document frequency
     * @return {@code math.log(1.0 + (n - df + 0.5) / (df + 0.5))}
     */
    static double idf(long n, long df) {
        return Libm.platform().pyLog(1.0 + ((double) (n - df) + 0.5) / ((double) df + 0.5));
    }

    static double roundScore(double value) {
        double rounded = PyFloat.round(value, SCORE_DECIMALS);
        return rounded == 0.0 ? 0.0 : rounded;
    }

    static int bisectRight(long[] a, long x) {
        int lo = 0;
        int hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (x < a[mid]) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return lo;
    }

    static int bisectLeft(List<Long> a, long x) {
        int lo = 0;
        int hi = a.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a.get(mid) < x) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static final long[] NONE = new long[0];

    static boolean hasExactPhrase(List<String> q, Map<String, long[]> positions) {
        long[] first = positions.getOrDefault(q.get(0), NONE);
        if (first.length == 0) {
            return false;
        }
        Map<String, Set<Long>> sets = new HashMap<>();
        for (String t : q) {
            Set<Long> s = new HashSet<>();
            for (long p : positions.getOrDefault(t, NONE)) {
                s.add(p);
            }
            sets.put(t, s);
        }
        for (long start : first) {
            boolean all = true;
            for (int off = 0; off < q.size() && all; off++) {
                all = sets.get(q.get(off)).contains(start + off);
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    static boolean hasOrderedWindow(List<String> q, Map<String, long[]> positions, int maximumSpan) {
        long[] first = positions.getOrDefault(q.get(0), NONE);
        if (first.length == 0) {
            return false;
        }
        for (long start : first) {
            long previous = start;
            boolean admitted = true;
            for (String term : q.subList(1, q.size())) {
                long[] cands = positions.getOrDefault(term, NONE);
                int off = bisectRight(cands, previous);
                if (off >= cands.length) {
                    admitted = false;
                    break;
                }
                previous = cands[off];
            }
            if (admitted && previous - start <= maximumSpan) {
                return true;
            }
        }
        return false;
    }

    static boolean hasBoundedAdjacentChain(List<String> q, Map<String, long[]> positions, int maximumGap) {
        List<Long> reachable = new ArrayList<>();
        for (long p : positions.getOrDefault(q.get(0), NONE)) {
            reachable.add(p);
        }
        if (reachable.isEmpty()) {
            return false;
        }
        for (String term : q.subList(1, q.size())) {
            List<Long> next = new ArrayList<>();
            for (long c : positions.getOrDefault(term, NONE)) {
                if (bisectLeft(reachable, c - maximumGap) < bisectLeft(reachable, c)) {
                    next.add(c);
                }
            }
            if (next.isEmpty()) {
                return false;
            }
            reachable = next;
        }
        return true;
    }

    static double proximityBonus(List<String> q, Map<String, long[]> positions) {
        if (q.size() < 2) {
            return 0.0;
        }
        for (String t : q) {
            if (positions.getOrDefault(t, NONE).length == 0) {
                return 0.0;
            }
        }
        if (hasExactPhrase(q, positions)) {
            return 1.0;
        }
        if (hasOrderedWindow(q, positions, 8)) {
            return 0.4;
        }
        if (hasBoundedAdjacentChain(q, positions, 5)) {
            return 0.15;
        }
        return 0.0;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> zeroResult(Map<String, Object> document) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("chunk_id", document.get("chunk_id"));
        r.put("document_id", document.get("document_id"));
        r.put("ordinal", document.get("ordinal"));
        r.put("section_path", new ArrayList<>((List<Object>) document.get("section_path")));
        r.put("text", document.get("text"));
        r.put("keyphrases", new ArrayList<>((List<Object>) document.get("keyphrases")));
        r.put("entities", new ArrayList<>((List<Object>) document.get("entities")));
        r.put("score", 0.0);
        r.put("bm25_score", 0.0);
        r.put("metadata_boost", 0.0);
        r.put("coverage", 0.0);
        r.put("coverage_bonus", 0.0);
        r.put("proximity_bonus", 0.0);
        r.put("matched_distinct_query_terms", 0L);
        r.put("matched_query_terms", new ArrayList<>());
        return r;
    }

    private static long limitOf(Object limit, String name) {
        if (!isInt(limit)) {
            throw new PyError("TypeError", name + " must be int");
        }
        BigInteger b = big(limit);
        if (b.signum() < 0) {
            throw new PyError("ValueError", name + " must be non-negative");
        }
        return b.bitLength() < 63 ? b.longValue() : Long.MAX_VALUE;
    }

    /**
     * {@code search_bm25(index, query, limit)}.
     *
     * @param index index from {@link #buildBm25Index}
     * @param query {@code str}
     * @param limit {@code int}
     * @return ranked result rows
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> searchBm25(Object index, Object query, Object limit) {
        validateIndex(index);
        if (!(query instanceof String q)) {
            throw new PyError("TypeError", "query must be str");
        }
        long lim = limitOf(limit, "limit");
        if (lim == 0) {
            return new ArrayList<>();
        }
        Map<String, Object> idx = (Map<String, Object>) index;
        List<String> queryTokens = Bm25Tokenizer.tokenize(q);
        if (queryTokens.isEmpty()) {
            return new ArrayList<>();
        }
        Map<String, Integer> qf = new HashMap<>();
        queryTokens.forEach(t -> qf.merge(t, 1, Integer::sum));
        List<String> queryTerms = new ArrayList<>(qf.keySet());
        queryTerms.sort(PyUnicode::compare);
        long documentCount = ((Number) idx.get("document_count")).longValue();
        double avg = ((Number) idx.get("average_document_length")).doubleValue();
        double avgForFormula = avg > 0.0 ? avg : 1.0;
        Map<String, Object> postings = (Map<String, Object>) idx.get("postings");
        Map<String, Object> metaPostings = (Map<String, Object>) idx.get("metadata_postings");
        Map<String, Map<Long, Object[]>> bodyByTerm = new HashMap<>();
        Map<String, Long> documentFrequency = new HashMap<>();
        TreeSet<Long> candidates = new TreeSet<>();
        for (String term : queryTerms) {
            List<Object> rows = (List<Object>) postings.getOrDefault(term, List.of());
            Map<Long, Object[]> byDoc = new HashMap<>();
            for (Object r : rows) {
                List<Object> row = (List<Object>) r;
                List<Object> pos = (List<Object>) row.get(2);
                long[] ps = new long[pos.size()];
                for (int i = 0; i < ps.length; i++) {
                    ps[i] = ((Number) pos.get(i)).longValue();
                }
                byDoc.put(((Number) row.get(0)).longValue(), new Object[] {((Number) row.get(1)).longValue(), ps});
            }
            bodyByTerm.put(term, byDoc);
            documentFrequency.put(term, (long) rows.size());
            candidates.addAll(byDoc.keySet());
            for (String field : METADATA_FIELDS) {
                Map<String, Object> fm = (Map<String, Object>) metaPostings.getOrDefault(field, Map.of());
                for (Object d : (List<Object>) fm.getOrDefault(term, List.of())) {
                    candidates.add(((Number) d).longValue());
                }
            }
        }
        List<Object> documents = (List<Object>) idx.get("documents");
        List<Map<String, Object>> results = new ArrayList<>();
        Map<Long, Double> idfCache = new HashMap<>();
        for (long docNo : candidates) {
            Map<String, Object> document = (Map<String, Object>) documents.get((int) docNo);
            long dl = ((Number) document.get("document_length")).longValue();
            Map<String, Object> mt = (Map<String, Object>) document.get("metadata_terms");
            Map<String, Set<Object>> metadataTerms = new HashMap<>();
            for (String field : METADATA_FIELDS) {
                metadataTerms.put(field, new HashSet<>((List<Object>) mt.get(field)));
            }
            TreeSet<String> matched = new TreeSet<>(PyUnicode::compare);
            double bodyScore = 0.0;
            double metadataScore = 0.0;
            Map<String, long[]> bodyPositions = new HashMap<>();
            for (String term : queryTerms) {
                long dfv = documentFrequency.get(term);
                double idf = idfCache.computeIfAbsent(dfv, k -> idf(documentCount, k));
                Object[] posting = bodyByTerm.get(term).get(docNo);
                if (posting != null) {
                    long tf = (Long) posting[0];
                    matched.add(term);
                    bodyPositions.put(term, (long[]) posting[1]);
                    double denominator = (double) tf + K1 * (1.0 - B + B * (double) dl / avgForFormula);
                    bodyScore += (double) Math.min(qf.get(term), 3) * idf * (double) tf * (K1 + 1.0) / denominator;
                }
                for (String field : METADATA_FIELDS) {
                    if (metadataTerms.get(field).contains(term)) {
                        matched.add(term);
                        metadataScore += metadataWeight(field) * idf;
                    }
                }
            }
            double coverage = (double) matched.size() / queryTerms.size();
            double coverageBonus = COVERAGE_WEIGHT * coverage;
            double proximity = proximityBonus(queryTokens, bodyPositions);
            double score = roundScore(bodyScore + metadataScore + coverageBonus + proximity);
            Map<String, Object> row = zeroResult(document);
            row.put("score", score);
            row.put("bm25_score", roundScore(bodyScore));
            row.put("metadata_boost", roundScore(metadataScore));
            row.put("coverage", roundScore(coverage));
            row.put("coverage_bonus", roundScore(coverageBonus));
            row.put("proximity_bonus", roundScore(proximity));
            row.put("matched_distinct_query_terms", (long) matched.size());
            row.put("matched_query_terms", new ArrayList<Object>(matched));
            results.add(row);
        }
        results.sort((x, y) -> {
            int c = Double.compare((Double) y.get("score"), (Double) x.get("score"));
            if (c == 0) {
                c = Long.compare((Long) y.get("matched_distinct_query_terms"), (Long) x.get("matched_distinct_query_terms"));
            }
            if (c == 0) {
                c = PyUnicode.compare((String) x.get("document_id"), (String) y.get("document_id"));
            }
            if (c == 0) {
                c = cmpInt(x.get("ordinal"), y.get("ordinal"));
            }
            return c != 0 ? c : PyUnicode.compare((String) x.get("chunk_id"), (String) y.get("chunk_id"));
        });
        if (results.size() < lim) {
            for (Object d : documents) {
                Map<String, Object> document = (Map<String, Object>) d;
                if (candidates.contains(((Number) document.get("doc_no")).longValue())) {
                    continue;
                }
                results.add(zeroResult(document));
                if (results.size() >= lim) {
                    break;
                }
            }
        }
        return new ArrayList<>(results.subList(0, (int) Math.min(results.size(), lim)));
    }

    /**
     * {@code expand_retrieval_context(chunks, hits, max_chars)}: ranked anchors expanded to bounded
     * same-section sibling context.
     *
     * @param chunks chunk mappings
     * @param hits hit mappings (each with {@code chunk_id})
     * @param maxChars character budget (code points)
     * @return selected chunks in canonical order
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> expandRetrievalContext(Object chunks, Object hits, Object maxChars) {
        long max = limitOf(maxChars, "max_chars");
        if (!(hits instanceof List<?> hitList)) {
            throw new PyError("TypeError", "hits must be a sequence of mappings");
        }
        if (max == 0 || hitList.isEmpty()) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> ordered = canonicalChunks(chunks);
        Map<String, Map<String, Object>> byId = new HashMap<>();
        Map<List<Object>, List<Map<String, Object>>> groups = new HashMap<>();
        for (Map<String, Object> c : ordered) {
            byId.put((String) c.get("chunk_id"), c);
            List<Object> key = new ArrayList<>();
            key.add(c.get("document_id"));
            key.add(c.get("section_path"));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        Set<String> selected = new HashSet<>();
        long used = 0;
        boolean exhausted = false;
        for (Object h : hitList) {
            if (!(h instanceof Map<?, ?> hit)) {
                throw new PyError("TypeError", "each hit must be a mapping");
            }
            Object id = hit.get("chunk_id");
            if (!(id instanceof String chunkId) || chunkId.isEmpty()) {
                throw new PyError("ValueError", "each hit must contain a non-empty chunk_id");
            }
            Map<String, Object> anchor = byId.get(chunkId);
            if (anchor == null) {
                throw new PyError("ValueError", "hit references unknown chunk_id: " + chunkId);
            }
            List<Object> key = new ArrayList<>();
            key.add(anchor.get("document_id"));
            key.add(anchor.get("section_path"));
            List<Map<String, Object>> siblings = groups.get(key);
            int anchorPos = 0;
            while (!siblings.get(anchorPos).get("chunk_id").equals(chunkId)) {
                anchorPos++;
            }
            List<Integer> offsets = new ArrayList<>();
            offsets.add(0);
            for (int d = 1; d < siblings.size(); d++) {
                offsets.add(-d);
                offsets.add(d);
            }
            for (int off : offsets) {
                int p = anchorPos + off;
                if (p < 0 || p >= siblings.size()) {
                    continue;
                }
                Map<String, Object> cand = siblings.get(p);
                String cid = (String) cand.get("chunk_id");
                if (selected.contains(cid)) {
                    continue;
                }
                int chars = PyUnicode.len((String) cand.get("text"));
                if (used + chars > max) {
                    exhausted = true;
                    break;
                }
                selected.add(cid);
                used += chars;
            }
            if (exhausted) {
                break;
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> c : ordered) {
            if (selected.contains((String) c.get("chunk_id"))) {
                out.add(c);
            }
        }
        return out;
    }
}

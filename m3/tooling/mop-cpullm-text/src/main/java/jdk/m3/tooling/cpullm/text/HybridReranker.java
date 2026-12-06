// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_hybrid_rerank.py (CpuHybridReranker, _build_units, _bm25_ranks, _rrf, _coverage,
// _redundancy, serialize_ranked_results); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * Deterministic concept-aware CPU hybrid reranking ({@code synexia.cpullm.cpu-hybrid-rerank.v1}): pinned
 * concept-alias BM25 plus word BM25, reciprocal-rank fusion, evidence admission, exact content dedupe with
 * provenance, and MMR selection. All scoring uses 50-digit {@code ROUND_HALF_EVEN} decimal arithmetic, as the
 * Python original does with {@code decimal}.
 */
public final class HybridReranker {
    /** Algorithm id. */
    public static final String ALGORITHM_ID = "synexia.cpullm.cpu-hybrid-rerank.v1";
    /** Result schema id. */
    public static final String RESULT_SCHEMA = "synexia.cpullm.cpu-hybrid-rerank-results.v1";
    /** SHA-256 of the default {@code concept_aliases.tsv} pinned by the Python module. */
    public static final String DEFAULT_CONCEPT_ALIAS_SHA256 =
            "6db7d381daaa9e6cb888e1d749b6dd9fed0d96049e764eb965ec8bdeef7eac15";
    /** System property naming the default alias registry file (Python: next to the module). */
    public static final String DEFAULT_ALIAS_PROPERTY = "jdk.m3.tooling.cpullm.text.concept_aliases";

    static final MathContext MC = new MathContext(50, RoundingMode.HALF_EVEN);
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal WORD_WEIGHT = new BigDecimal("0.62");
    private static final BigDecimal CONCEPT_WEIGHT = new BigDecimal("0.28");
    private static final BigDecimal COVERAGE_WEIGHT = new BigDecimal("0.08");
    private static final BigDecimal EXACT_WEIGHT = new BigDecimal("0.02");
    private static final BigDecimal MMR_RELEVANCE = new BigDecimal("0.82");
    private static final BigDecimal MMR_REDUNDANCY = new BigDecimal("0.18");

    /** Stopwords frozen by the Python module's source hash (applied after concept extraction). */
    public static final Set<String> STOPWORDS = Set.of("a", "an", "and", "are", "as", "at", "be", "been", "being",
            "by", "can", "could", "did", "do", "does", "for", "from", "had", "has", "have", "how", "i", "if", "in",
            "is", "it", "its", "of", "on", "or", "should", "that", "the", "their", "then", "there", "these",
            "this", "those", "to", "was", "were", "what", "when", "where", "which", "who", "why", "will", "with",
            "would", "you", "your");

    /**
     * One caller-owned chunk with a persistent identity.
     *
     * @param chunkId chunk id
     * @param documentId document id
     * @param text chunk text
     * @param sourceLocator locator or {@code null}
     */
    public record Chunk(String chunkId, String documentId, String text, String sourceLocator) { }

    /**
     * Provenance of one source occurrence.
     *
     * @param occurrenceId occurrence id
     * @param chunkId chunk id
     * @param documentId document id
     * @param sourceLocator locator
     */
    public record OccurrenceRef(String occurrenceId, String chunkId, String documentId, String sourceLocator) { }

    /**
     * One deduplicated retrieval unit selected by MMR.
     *
     * @param rank 1-based rank
     * @param chunkId representative chunk id
     * @param documentId representative document id
     * @param sourceLocator representative locator
     * @param text canonical text
     * @param contentId SHA-256 of the canonical text
     * @param representativeOccurrenceId representative occurrence id
     * @param provenance all occurrences, sorted by id
     * @param wordRank word-lane BM25 rank or {@code null}
     * @param conceptRank concept-lane BM25 rank or {@code null}
     * @param wordOverlapCount shared query words
     * @param conceptOverlapCount shared query concepts
     * @param coverage query atom coverage
     * @param exactPhrase whether the query word sequence occurs contiguously
     * @param fusedScore fused score
     * @param mmrScore MMR score at selection
     */
    public record RankedChunk(int rank, String chunkId, String documentId, String sourceLocator, String text,
            String contentId, String representativeOccurrenceId, List<OccurrenceRef> provenance, Integer wordRank,
            Integer conceptRank, int wordOverlapCount, int conceptOverlapCount, BigDecimal coverage,
            boolean exactPhrase, BigDecimal fusedScore, BigDecimal mmrScore) { }

    private record Unit(String contentId, String text, OccurrenceRef representative, List<OccurrenceRef> provenance,
            List<String> wordTokens, List<String> concepts, Set<Object> features) { }

    private record Candidate(Unit unit, Integer wordRank, Integer conceptRank, int wordOverlap, int conceptOverlap,
            BigDecimal coverage, boolean exactPhrase, BigDecimal fused) { }

    private final Path aliasPath;
    private final String aliasSha256;
    private final int rrfK;
    private final BigDecimal k1;
    private final BigDecimal b;
    private final ConceptAliases.Trie trie;

    /**
     * {@code CpuHybridReranker(alias_path, alias_sha256=..., rrf_k=..., bm25_k1=..., bm25_b=...)}.
     *
     * @param aliasPath registry path, or {@code null} for the default registry
     * @param aliasSha256 pinned SHA-256, or {@code null} (allowed only for the default registry)
     * @param rrfK RRF constant (positive)
     * @param k1 BM25 k1 (positive)
     * @param b BM25 b in [0, 1]
     * @throws IOException when the registry cannot be read
     */
    public HybridReranker(Path aliasPath, String aliasSha256, int rrfK, BigDecimal k1, BigDecimal b)
            throws IOException {
        if (rrfK <= 0) {
            throw PyException.valueError("rrf_k must be a positive integer");
        }
        if (k1.signum() <= 0) {
            throw PyException.valueError("bm25_k1 must be greater than zero");
        }
        if (b.signum() < 0 || b.compareTo(BigDecimal.ONE) > 0) {
            throw PyException.valueError("bm25_b must be in [0, 1]");
        }
        Path defaultPath = Path.of(System.getProperty(DEFAULT_ALIAS_PROPERTY, "concept_aliases.tsv"));
        Path selected = aliasPath == null ? defaultPath : aliasPath;
        String sha;
        if (aliasSha256 == null) {
            if (aliasPath != null && !selected.toAbsolutePath().normalize()
                    .equals(defaultPath.toAbsolutePath().normalize())) {
                throw PyException.valueError("custom alias_path requires explicit alias_sha256");
            }
            sha = DEFAULT_CONCEPT_ALIAS_SHA256;
        } else {
            sha = ConceptAliases.validateSha256(aliasSha256, "alias_sha256");
        }
        this.aliasPath = selected;
        this.aliasSha256 = sha;
        this.rrfK = rrfK;
        this.k1 = k1;
        this.b = b;
        this.trie = ConceptAliases.compile(ConceptAliases.load(Files.readAllBytes(selected), sha));
    }

    /**
     * Returns the registry path in use.
     *
     * @return the path
     */
    public Path aliasPath() {
        return aliasPath;
    }

    /**
     * Returns the pinned registry SHA-256 in use.
     *
     * @return lowercase hex digest
     */
    public String aliasSha256() {
        return aliasSha256;
    }

    /**
     * Evidence-admitted, exact-deduplicated chunks in MMR order.
     *
     * @param query query text
     * @param chunks {@link Chunk} or {@code Map<String, Object>} values
     * @param topK maximum results (non-negative)
     * @return ranked results
     */
    public List<RankedChunk> rerank(String query, List<?> chunks, int topK) {
        PyStrings.requireText(query, "query", false);
        if (topK < 0) {
            throw PyException.valueError("top_k must be a non-negative integer");
        }
        if (topK == 0) {
            return List.of();
        }
        List<String> qAll = tokens(query);
        List<String> qWordSeq = wordTokens(qAll);
        Set<String> qWords = new HashSet<>(qWordSeq);
        Set<String> qConcepts = new HashSet<>(trie.extract(qAll));
        if (qWords.isEmpty() && qConcepts.isEmpty()) {
            return List.of();
        }
        List<Unit> units = buildUnits(chunks);
        if (units.isEmpty()) {
            return List.of();
        }
        Map<String, List<String>> wordDocs = new HashMap<>();
        Map<String, List<String>> conceptDocs = new HashMap<>();
        units.forEach(u -> {
            wordDocs.put(u.contentId(), u.wordTokens());
            conceptDocs.put(u.contentId(), u.concepts());
        });
        Map<String, Integer> wordRanks = Bm25.ranks(wordDocs, qWords, k1, b);
        Map<String, Integer> conceptRanks = Bm25.ranks(conceptDocs, qConcepts, k1, b);
        List<Candidate> candidates = new ArrayList<>();
        for (Unit u : units) {
            Candidate c = candidate(u, qWords, qConcepts, qWordSeq, wordRanks, conceptRanks);
            if (c != null) {
                candidates.add(c);
            }
        }
        candidates.sort((x, y) -> {
            int c = y.fused().compareTo(x.fused());
            return c != 0 ? c : x.unit().contentId().compareTo(y.unit().contentId());
        });
        return select(candidates, Math.min(topK, candidates.size()));
    }

    private Candidate candidate(Unit u, Set<String> qWords, Set<String> qConcepts, List<String> qWordSeq,
            Map<String, Integer> wordRanks, Map<String, Integer> conceptRanks) {
        Set<String> dWords = new HashSet<>(u.wordTokens());
        Set<String> dConcepts = new HashSet<>(u.concepts());
        int wordOverlap = (int) qWords.stream().filter(dWords::contains).count();
        int conceptOverlap = (int) qConcepts.stream().filter(dConcepts::contains).count();
        boolean exact = containsSequence(u.wordTokens(), qWordSeq);
        if (!(exact || wordOverlap > 0 || conceptOverlap > 0)) {
            return null;
        }
        BigDecimal coverage = coverage(qWords, qConcepts, dWords, dConcepts);
        Integer wr = wordRanks.get(u.contentId());
        Integer cr = conceptRanks.get(u.contentId());
        BigDecimal fused = WORD_WEIGHT.multiply(rrf(wr), MC).add(CONCEPT_WEIGHT.multiply(rrf(cr), MC), MC)
                .add(COVERAGE_WEIGHT.multiply(coverage, MC), MC)
                .add(EXACT_WEIGHT.multiply(exact ? BigDecimal.ONE : BigDecimal.ZERO, MC), MC);
        return new Candidate(u, wr, cr, wordOverlap, conceptOverlap, coverage, exact, fused);
    }

    private List<RankedChunk> select(List<Candidate> candidates, int limit) {
        List<Candidate> selected = new ArrayList<>();
        List<BigDecimal> selectedMmr = new ArrayList<>();
        Set<String> selectedIds = new HashSet<>();
        while (selected.size() < limit) {
            Candidate best = null;
            BigDecimal bestMmr = BigDecimal.ZERO;
            for (Candidate c : candidates) {
                if (selectedIds.contains(c.unit().contentId())) {
                    continue;
                }
                BigDecimal red = BigDecimal.ZERO;
                for (Candidate prior : selected) {
                    BigDecimal r = redundancy(c.unit(), prior.unit());
                    red = r.compareTo(red) > 0 ? r : red;
                }
                BigDecimal mmr = MMR_RELEVANCE.multiply(c.fused(), MC)
                        .subtract(MMR_REDUNDANCY.multiply(red, MC), MC);
                if (best == null || better(mmr, c, bestMmr, best)) {
                    best = c;
                    bestMmr = mmr;
                }
            }
            if (best == null) {
                break;
            }
            selected.add(best);
            selectedMmr.add(bestMmr);
            selectedIds.add(best.unit().contentId());
        }
        List<RankedChunk> out = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            Candidate c = selected.get(i);
            Unit u = c.unit();
            OccurrenceRef rep = u.representative();
            out.add(new RankedChunk(i + 1, rep.chunkId(), rep.documentId(), rep.sourceLocator(), u.text(),
                    u.contentId(), rep.occurrenceId(), u.provenance(), c.wordRank(), c.conceptRank(), c.wordOverlap(),
                    c.conceptOverlap(), c.coverage(), c.exactPhrase(), c.fused(), selectedMmr.get(i)));
        }
        return out;
    }

    /** Key order {@code (-mmr, -fused, content_id)}: larger MMR, then larger fused, then smaller id. */
    private static boolean better(BigDecimal mmr, Candidate c, BigDecimal bestMmr, Candidate best) {
        int x = mmr.compareTo(bestMmr);
        if (x != 0) {
            return x > 0;
        }
        int y = c.fused().compareTo(best.fused());
        if (y != 0) {
            return y > 0;
        }
        return c.unit().contentId().compareTo(best.unit().contentId()) < 0;
    }

    private BigDecimal rrf(Integer rank) {
        return rank == null ? BigDecimal.ZERO : BigDecimal.ONE.divide(PyDecimal.of((long) rrfK + rank), MC);
    }

    private static boolean containsSequence(List<String> haystack, List<String> needle) {
        if (needle.isEmpty() || needle.size() > haystack.size()) {
            return false;
        }
        for (int s = 0; s + needle.size() <= haystack.size(); s++) {
            if (haystack.subList(s, s + needle.size()).equals(needle)) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal coverage(Set<String> qWords, Set<String> qConcepts, Set<String> dWords,
            Set<String> dConcepts) {
        int total = qWords.size() + qConcepts.size();
        if (total == 0) {
            return BigDecimal.ZERO;
        }
        long hit = qWords.stream().filter(dWords::contains).count() + qConcepts.stream().filter(dConcepts::contains)
                .count();
        return PyDecimal.of(hit).divide(PyDecimal.of(total), MC);
    }

    private static BigDecimal redundancy(Unit left, Unit right) {
        if (left.contentId().equals(right.contentId())) {
            return BigDecimal.ONE;
        }
        Set<Object> l = left.wordTokens().size() < 3 || right.wordTokens().size() < 3
                ? new HashSet<>(left.wordTokens()) : left.features();
        Set<Object> r = left.wordTokens().size() < 3 || right.wordTokens().size() < 3
                ? new HashSet<>(right.wordTokens()) : right.features();
        Set<Object> union = new HashSet<>(l);
        union.addAll(r);
        if (union.isEmpty()) {
            return BigDecimal.ZERO;
        }
        long inter = l.stream().filter(r::contains).count();
        return PyDecimal.of(inter).divide(PyDecimal.of(union.size()), MC);
    }

    /** @return {@code _tokens(text)}: NFKC, casefold, then {@code [^\W_]+} runs */
    static List<String> tokens(String text) {
        return PyUnicode.alnumRuns(PyUnicode.casefold(PyUnicode.nfkc(text)));
    }

    private static List<String> wordTokens(List<String> tokens) {
        return tokens.stream().filter(t -> !STOPWORDS.contains(t)).toList();
    }

    private List<Unit> buildUnits(List<?> chunks) {
        Map<String, Map<String, OccurrenceRef>> groups = new HashMap<>();
        Map<String, String> texts = new HashMap<>();
        for (Object raw : chunks) {
            Chunk ch = coerce(raw);
            String canonical = ch.text().replace("\r\n", "\n").replace("\r", "\n");
            String contentId = PyStrings.sha256(canonical.getBytes(StandardCharsets.UTF_8));
            String locator = ch.sourceLocator() == null || ch.sourceLocator().isEmpty() ? ch.chunkId()
                    : ch.sourceLocator();
            String occId = PyStrings.sha256(concat(frame(ch.documentId()), frame(locator), frame(contentId)));
            OccurrenceRef ref = new OccurrenceRef(occId, ch.chunkId(), ch.documentId(), locator);
            Map<String, OccurrenceRef> occ = groups.computeIfAbsent(contentId, k -> new HashMap<>());
            String priorText = texts.putIfAbsent(contentId, canonical);
            if (priorText != null && !priorText.equals(canonical)) {
                throw new PyException("ContentHashCollisionError",
                        "SHA-256 collision detected for content_id " + contentId);
            }
            OccurrenceRef prior = occ.get(occId);
            if (prior != null && !prior.equals(ref)) {
                throw new PyException("IdentityConflictError", "conflicting metadata for occurrence_id " + occId);
            }
            occ.put(occId, ref);
        }
        List<Unit> units = new ArrayList<>();
        for (String contentId : new TreeSet<>(groups.keySet())) {
            List<OccurrenceRef> prov = List.copyOf(new TreeMap<>(groups.get(contentId)).values());
            String text = texts.get(contentId);
            List<String> all = tokens(text);
            List<String> words = wordTokens(all);
            units.add(new Unit(contentId, text, prov.get(0), prov, words, trie.extract(all), trigrams(words)));
        }
        return units;
    }

    private static Set<Object> trigrams(List<String> words) {
        Set<Object> out = new HashSet<>();
        for (int i = 0; i + 3 <= words.size(); i++) {
            out.add(List.copyOf(words.subList(i, i + 3)));
        }
        return out;
    }

    /** {@code _coerce_chunk}: a {@link Chunk} or a mapping with the Python field names. */
    static Chunk coerce(Object value) {
        Chunk ch;
        if (value instanceof Chunk c) {
            ch = c;
        } else if (value instanceof Map<?, ?> m) {
            List<String> missing = new ArrayList<>();
            for (String f : List.of("chunk_id", "document_id", "text")) {
                if (!m.containsKey(f)) {
                    missing.add(f);
                }
            }
            if (!missing.isEmpty()) {
                throw PyException.valueError("chunk mapping missing required fields: " + String.join(", ", missing));
            }
            Object loc = m.get("source_locator");
            if (loc != null && !(loc instanceof String)) {
                throw PyException.typeError("source_locator must be str or None");
            }
            Object id = PyStrings.requireText(m.get("chunk_id"), "chunk_id", true);
            Object doc = PyStrings.requireText(m.get("document_id"), "document_id", true);
            Object text = PyStrings.requireText(m.get("text"), "text", false);
            ch = new Chunk((String) id, (String) doc, (String) text, (String) loc);
        } else {
            throw PyException.typeError("chunks must contain Chunk or Mapping values");
        }
        PyStrings.requireText(ch.chunkId(), "chunk_id", true);
        PyStrings.requireText(ch.documentId(), "document_id", true);
        PyStrings.requireText(ch.text(), "text", false);
        if (ch.sourceLocator() != null) {
            PyStrings.requireText(ch.sourceLocator(), "source_locator", true);
        }
        return ch;
    }

    private static byte[] frame(String value) {
        byte[] raw = value.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[8 + raw.length];
        long n = raw.length;
        for (int i = 7; i >= 0; i--) {
            out[i] = (byte) n;
            n >>>= 8;
        }
        System.arraycopy(raw, 0, out, 8, raw.length);
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) {
            n += p.length;
        }
        byte[] out = new byte[n];
        int at = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }

    /**
     * {@code ranked_chunk_payload(result)}.
     *
     * @param r one result
     * @return the payload, insertion-ordered like the sorted keys
     */
    public static Map<String, Object> payload(RankedChunk r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("chunk_id", r.chunkId());
        m.put("concept_overlap_count", r.conceptOverlapCount());
        m.put("concept_rank", r.conceptRank());
        m.put("content_id", r.contentId());
        m.put("coverage", PyDecimal.fixed(r.coverage(), 18));
        m.put("document_id", r.documentId());
        m.put("exact_phrase", r.exactPhrase());
        m.put("fused_score", PyDecimal.fixed(r.fusedScore(), 18));
        m.put("mmr_score", PyDecimal.fixed(r.mmrScore(), 18));
        List<Object> prov = new ArrayList<>();
        for (OccurrenceRef o : r.provenance()) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("chunk_id", o.chunkId());
            p.put("document_id", o.documentId());
            p.put("occurrence_id", o.occurrenceId());
            p.put("source_locator", o.sourceLocator());
            prov.add(p);
        }
        m.put("provenance", prov);
        m.put("rank", r.rank());
        m.put("representative_occurrence_id", r.representativeOccurrenceId());
        m.put("source_locator", r.sourceLocator());
        m.put("text", r.text());
        m.put("word_overlap_count", r.wordOverlapCount());
        m.put("word_rank", r.wordRank());
        return m;
    }

    /**
     * {@code serialize_ranked_results(results)}.
     *
     * @param results ranked results
     * @return canonical UTF-8 JSON bytes with a final newline
     */
    public static byte[] serialize(List<RankedChunk> results) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("algorithm", ALGORITHM_ID);
        List<Object> rows = new ArrayList<>();
        results.forEach(r -> rows.add(payload(r)));
        m.put("results", rows);
        m.put("schema", RESULT_SCHEMA);
        return (PyJson.CANONICAL.dumps(m) + "\n").getBytes(StandardCharsets.UTF_8);
    }
}

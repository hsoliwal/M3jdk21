// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Port of {@code cpu_rag_multidoc_synthesize.py}: extractive multi-document synthesis with one
 * citation per clause, refusing unresolved conflicts ({@code ABSTAIN_CONFLICT}). Spans are the
 * decoded JSON objects themselves, so the conflict hash re-serializes every key they carry.
 */
public final class MultidocSynthesizer {
    /** Default {@code min_score}. */
    public static final double MIN_SCORE = 0.1;
    /** Default {@code conflict_tol}. */
    public static final double CONFLICT_TOL = 0.2;
    static final Set<String> STOP = Set.of(("the a an and or but of to in on at for is are was were be been this that it as by with "
            + "from we you they has have had will would can could should may do does did").split(" "));

    private MultidocSynthesizer() { }

    /** {@return {@code _canon_tokens(text)}} */
    static Set<String> canonTokens(String text) {
        Set<String> out = new HashSet<>();
        PyRegexScan.words(PyUnicode.lower(PyNormalizer.nfc(text))).stream()
                .filter(t -> !STOP.contains(t) && PyText.cpLen(t) > 1).forEach(out::add);
        return out;
    }

    static double jaccard(Set<String> a, Set<String> b) {
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        if (union.isEmpty()) {
            return 0.0;
        }
        long inter = a.stream().filter(b::contains).count();
        return (double) inter / union.size();
    }

    /** {@return {@code _claim_key(text)} as {@code [subject, predicate, object, "NEG"|"POS"]}, or {@code null}} */
    static List<String> claimKey(String text) {
        ClaimLedger.Template m = ClaimLedger.matchTemplate(ClaimLedger.tokenize(ClaimLedger.normalize(text)));
        if (m == null) {
            return null;
        }
        return List.of(ClaimLedger.phraseLemma(m.subject()), ClaimLedger.lemma(m.predicate()),
                ClaimLedger.phraseLemma(m.object()), m.negated() ? "NEG" : "POS");
    }

    /** {@code _UF}: union-find with path halving; {@code union} evaluates {@code find(b)} first. */
    private static final class UnionFind {
        private final int[] p;

        UnionFind(int n) {
            p = new int[n];
            Arrays.setAll(p, i -> i);
        }

        int find(int x) {
            while (p[x] != x) {
                p[x] = p[p[x]];
                x = p[x];
            }
            return x;
        }

        void union(int a, int b) {
            int rb = find(b);
            p[find(a)] = rb;
        }
    }

    /**
     * A scored cluster.
     *
     * @param members member indexes (sorted by span key)
     * @param quality {@code support * (1 + log2(independence))}
     * @param independence distinct documents
     * @param support Python {@code sum(min(1.0, score))}
     * @param canonical sorted canonical tokens of the first member
     */
    private record Cluster(List<Integer> members, double quality, int independence, Object support, String canonical) { }

    /**
     * {@code synthesize(spans, min_score, conflict_tol)}.
     *
     * @param input decoded JSON list of {@code {claim_text, doc_id, chunk_id, start, end, score}}
     * @param minScore {@code min_score}
     * @param conflictTol {@code conflict_tol}
     * @return the result dict
     */
    public static Map<String, Object> synthesize(List<?> input, double minScore, double conflictTol) {
        List<Object> spans = PyObjects.sortedBy(new ArrayList<Object>(input), MultidocSynthesizer::spanKey);
        int n = spans.size();
        List<Set<String>> toks = new ArrayList<>();
        List<List<String>> keys = new ArrayList<>();
        for (Object s : spans) {
            toks.add(canonTokens(text(s)));
        }
        for (Object s : spans) {
            keys.add(claimKey(text(s)));
        }
        Map<String, Object> conflict = conflictPass(spans, keys, conflictTol);
        if (conflict != null) {
            return conflict;
        }
        UnionFind uf = new UnionFind(n);
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (jaccard(toks.get(i), toks.get(j)) >= 0.60 || keys.get(i) != null && keys.get(i).equals(keys.get(j))) {
                    uf.union(i, j);
                }
            }
        }
        Map<Integer, List<Integer>> clusters = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            clusters.computeIfAbsent(uf.find(i), k -> new ArrayList<>()).add(i);
        }
        List<Cluster> scored = new ArrayList<>();
        clusters.values().forEach(members -> scored.add(score(spans, toks, members)));
        scored.sort((a, b) -> PyObjects.ORDER.compare(
                PyObjects.Tuple.of(-a.quality(), -a.independence(), a.canonical()),
                PyObjects.Tuple.of(-b.quality(), -b.independence(), b.canonical())));
        return answer(spans, scored, minScore);
    }

    private static PyObjects.Tuple spanKey(Object s) {
        return PyObjects.Tuple.of(PyObjects.item(s, "doc_id"), PyObjects.item(s, "chunk_id"), PyObjects.item(s, "start"));
    }

    private static String text(Object s) {
        return PyObjects.asStr(PyObjects.item(s, "claim_text"));
    }

    /** Global conflict pass: same subject+predicate, different object or polarity, near-equal score. */
    private static Map<String, Object> conflictPass(List<Object> spans, List<List<String>> keys, double tol) {
        Map<List<String>, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            if (keys.get(i) != null) {
                groups.computeIfAbsent(keys.get(i).subList(0, 2), k -> new ArrayList<>()).add(i);
            }
        }
        for (List<Integer> members : groups.values()) {
            for (int a : members) {
                for (int b : members) {
                    if (a < b && differs(keys.get(a), keys.get(b)) && closeScores(spans.get(a), spans.get(b), tol)) {
                        return conflictResult(spans.get(a), spans.get(b));
                    }
                }
            }
        }
        return null;
    }

    private static boolean differs(List<String> x, List<String> y) {
        return !x.get(2).equals(y.get(2)) || !x.get(3).equals(y.get(3));
    }

    private static boolean closeScores(Object a, Object b, double tol) {
        Object diff = PyObjects.abs(PyObjects.sub(PyObjects.item(a, "score"), PyObjects.item(b, "score")));
        return PyObjects.le(diff, tol);
    }

    private static Map<String, Object> conflictResult(Object a, Object b) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "ABSTAIN_CONFLICT");
        out.put("conflict", List.of(text(a), text(b)));
        out.put("synthesis_hash", PyJson.DEFAULT_SORTED.sha256(Arrays.asList(a, b)));
        return out;
    }

    private static Cluster score(List<Object> spans, List<Set<String>> toks, List<Integer> unsorted) {
        List<Integer> members = PyObjects.sortedBy(unsorted, m -> spanKey(spans.get(m)));
        Set<Object> docs = new HashSet<>();
        List<Object> mins = new ArrayList<>();
        for (int m : members) {
            docs.add(PyObjects.hashKey(PyObjects.item(spans.get(m), "doc_id")));
            mins.add(PyObjects.min(1.0, PyObjects.item(spans.get(m), "score")));
        }
        Object support = PyObjects.sum(mins);
        int independence = docs.size();
        double quality = independence > 0
                ? PyObjects.toDouble(support) * (1 + Libm.platform().pyLog2(independence)) : 0.0;
        Set<String> sortedTokens = new TreeSet<>(PyText.CODE_POINT_ORDER);
        sortedTokens.addAll(toks.get(members.get(0)));
        return new Cluster(members, quality, independence, support, String.join(" ", sortedTokens));
    }

    private static Map<String, Object> answer(List<Object> spans, List<Cluster> scored, double minScore) {
        List<String> parts = new ArrayList<>();
        List<Object> citations = new ArrayList<>();
        for (Cluster r : scored) {
            if (r.members().size() == 1 && PyObjects.lt(r.support(), minScore)) {
                continue;
            }
            int nucleus = nucleus(spans, r.members());
            Set<String> used = new HashSet<>();
            List<Integer> ordered = new ArrayList<>();
            ordered.add(nucleus);
            r.members().stream().filter(m -> m != nucleus).forEach(ordered::add);
            for (int m : ordered) {
                Object s = spans.get(m);
                Set<String> ctoks = canonTokens(text(s));
                if (m != nucleus && used.containsAll(ctoks)) {
                    continue;
                }
                used.addAll(ctoks);
                String cite = "[" + PyObjects.str(PyObjects.item(s, "doc_id")) + ":" + PyObjects.str(PyObjects.item(s, "chunk_id"))
                        + ":" + PyObjects.str(PyObjects.item(s, "start")) + "-" + PyObjects.str(PyObjects.item(s, "end")) + "]";
                parts.add(PyText.strip(text(s)) + " " + cite);
                citations.add(cite);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", parts.isEmpty() ? "ABSTAIN" : "ANSWER");
        result.put("answer", String.join(" ", parts));
        result.put("citations", citations);
        result.put("clusters", scored.size());
        result.put("synthesis_hash", PyJson.SORTED_UNICODE.sha256(result));
        return result;
    }

    /** {@code max(members, key=lambda m: (score, -m))}: the first strictly greatest key wins. */
    private static int nucleus(List<Object> spans, List<Integer> members) {
        int best = members.get(0);
        for (int m : members.subList(1, members.size())) {
            PyObjects.Tuple km = PyObjects.Tuple.of(PyObjects.item(spans.get(m), "score"), -m);
            PyObjects.Tuple kb = PyObjects.Tuple.of(PyObjects.item(spans.get(best), "score"), -best);
            if (PyObjects.lt(kb, km)) {
                best = m;
            }
        }
        return best;
    }
}

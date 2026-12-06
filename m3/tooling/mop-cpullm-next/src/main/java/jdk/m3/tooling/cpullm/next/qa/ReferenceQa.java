// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_rag_multidoc_synthesize.py (synthesize) and cpu_answerability_gate.py (gate);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.qa;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.PyStrSet;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.Libm;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Interim port of the QA firewall used by {@code ask} (see {@link QaFirewall}). */
final class ReferenceQa implements QaFirewall {
    static final ReferenceQa INSTANCE = new ReferenceQa();
    private static final Pattern WORD = PyRegex.compile(PyRegex.W + "+");
    private static final Set<String> MD_STOP = Set.of(("the a an and or but of to in on at for is are was were be been "
            + "this that it as by with from we you they has have had will would can could should may do does did").split(" "));
    private static final Pattern NUM = PyRegex.compile("[-+]?" + PyRegex.D + "+(?:\\." + PyRegex.D + "+)?%?");
    private static final Pattern ISO_DATE = PyRegex.compile(PyRegex.B + PyRegex.D + "{4}-" + PyRegex.D + "{2}-"
            + PyRegex.D + "{2}" + PyRegex.B);
    private static final List<String> MONTHS = List.of("january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december");
    private static final Pattern QUOTED = PyRegex.compile("[\"']([^\"']{2,})[\"']");
    private static final Set<String> NEGATION = Set.of("no", "not", "never", "without", "except", "neither", "cannot",
            "n't");
    private static final Set<String> GATE_STOP = Set.of(("the a an and or but of to in on at for is are was were be "
            + "been being this that it its as by with from we you they he she i our your their has have had will would "
            + "can could should may might do does did what which who whom whose when where why how").split(" "));
    private static final Pattern SENT_SPLIT = PyRegex.compile("(?<=[.!?])" + PyRegex.S + "+");

    private ReferenceQa() { }

    @Override
    public List<Map<String, Object>> extractClaims(List<Map<String, Object>> chunks) {
        return ClaimLedger.extractClaims(chunks);
    }

    private static Set<String> canonTokens(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = WORD.matcher(PyStr.lower(Normalizer.normalize(text, Normalizer.Form.NFC)));
        while (m.find()) {
            String t = m.group();
            if (!MD_STOP.contains(t) && PyStr.len(t) > 1) {
                out.add(t);
            }
        }
        return out;
    }

    private static List<String> claimKey(String text) {
        ClaimLedger.Template m = ClaimLedger.matchTemplate(ClaimLedger.tokenize(ClaimLedger.normalize(text)));
        if (m == null) {
            return null;
        }
        return List.of(ClaimLedger.phraseLemma(m.subject()), ClaimLedger.lemma(m.predicate()),
                ClaimLedger.phraseLemma(m.object()), m.negated() ? "NEG" : "POS");
    }

    private static int find(int[] p, int x) {
        while (p[x] != x) {
            p[x] = p[p[x]];
            x = p[x];
        }
        return x;
    }

    private static double score(Map<String, Object> span) {
        return ((Number) span.get("score")).doubleValue();
    }

    @Override
    public Map<String, Object> synthesize(List<Map<String, Object>> input) {
        List<Map<String, Object>> spans = new ArrayList<>(input);
        spans.sort((a, b) -> {
            int c = PyText.compareCodePoints((String) a.get("doc_id"), (String) b.get("doc_id"));
            if (c == 0) {
                c = PyText.compareCodePoints((String) a.get("chunk_id"), (String) b.get("chunk_id"));
            }
            return c != 0 ? c : Long.compare(((Number) a.get("start")).longValue(), ((Number) b.get("start")).longValue());
        });
        int n = spans.size();
        List<Set<String>> toks = new ArrayList<>(n);
        List<List<String>> keys = new ArrayList<>(n);
        for (Map<String, Object> s : spans) {
            toks.add(canonTokens((String) s.get("claim_text")));
            keys.add(claimKey((String) s.get("claim_text")));
        }
        Map<List<String>, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            if (keys.get(i) != null) {
                groups.computeIfAbsent(keys.get(i).subList(0, 2), k -> new ArrayList<>()).add(i);
            }
        }
        for (List<Integer> members : groups.values()) {
            for (int a : members) {
                for (int b : members) {
                    if (a < b && (!keys.get(a).get(2).equals(keys.get(b).get(2))
                            || !keys.get(a).get(3).equals(keys.get(b).get(3)))
                            && Math.abs(score(spans.get(a)) - score(spans.get(b))) <= 0.2) {
                        Map<String, Object> out = new LinkedHashMap<>();
                        out.put("status", "ABSTAIN_CONFLICT");
                        out.put("conflict", List.of(spans.get(a).get("claim_text"), spans.get(b).get("claim_text")));
                        out.put("synthesis_hash", Sha.text(JsonOut.spacedAscii(List.of(spans.get(a), spans.get(b)))));
                        return out;
                    }
                }
            }
        }
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (jaccard(toks.get(i), toks.get(j)) >= 0.60 || keys.get(i) != null && keys.get(i).equals(keys.get(j))) {
                    parent[find(parent, i)] = find(parent, j);
                }
            }
        }
        Map<Integer, List<Integer>> clusters = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            clusters.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(i);
        }
        Libm libm = Libm.platform();
        List<Object[]> scored = new ArrayList<>();
        for (List<Integer> members : clusters.values()) {
            Set<Object> docs = new LinkedHashSet<>();
            PyFloat.Sum support = new PyFloat.Sum();
            for (int m : members) {
                docs.add(spans.get(m).get("doc_id"));
                support.add(Math.min(1.0, score(spans.get(m))));
            }
            double sup = members.isEmpty() ? 0.0 : support.value();
            int independence = docs.size();
            double quality = independence != 0 ? sup * (1 + libm.log2(independence)) : 0.0;
            TreeSet<String> sortedToks = new TreeSet<>(PyText.CODE_POINT_ORDER);
            sortedToks.addAll(toks.get(members.get(0)));
            String canonical = String.join(" ", sortedToks);
            scored.add(new Object[] {members, quality, independence, sup, canonical});
        }
        scored.sort((x, y) -> {
            int c = Double.compare(-(double) x[1], -(double) y[1]);
            if (c == 0) {
                c = Integer.compare(-(int) x[2], -(int) y[2]);
            }
            return c != 0 ? c : PyText.compareCodePoints((String) x[4], (String) y[4]);
        });
        List<String> parts = new ArrayList<>();
        List<Object> citations = new ArrayList<>();
        for (Object[] r : scored) {
            @SuppressWarnings("unchecked")
            List<Integer> members = (List<Integer>) r[0];
            if (members.size() == 1 && (double) r[3] < 0.1) {
                continue;
            }
            int nucleus = members.get(0);
            for (int m : members) {
                double sm = score(spans.get(m));
                double sn = score(spans.get(nucleus));
                if (sm > sn || sm == sn && -m > -nucleus) {
                    nucleus = m;
                }
            }
            Set<String> used = new java.util.HashSet<>();
            List<Integer> ordered = new ArrayList<>();
            ordered.add(nucleus);
            for (int m : members) {
                if (m != nucleus) {
                    ordered.add(m);
                }
            }
            for (int m : ordered) {
                Map<String, Object> s = spans.get(m);
                Set<String> ctoks = toks.get(m);
                if (m != nucleus && used.containsAll(ctoks)) {
                    continue;
                }
                used.addAll(ctoks);
                String cite = "[" + s.get("doc_id") + ":" + s.get("chunk_id") + ":" + s.get("start") + "-" + s.get("end") + "]";
                parts.add(PyStr.strip((String) s.get("claim_text")) + " " + cite);
                citations.add(cite);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", parts.isEmpty() ? "ABSTAIN" : "ANSWER");
        result.put("answer", String.join(" ", parts));
        result.put("citations", citations);
        result.put("clusters", scored.size());
        result.put("synthesis_hash", Sha.text(JsonOut.spaced(result)));
        return result;
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        Set<String> union = new java.util.HashSet<>(a);
        union.addAll(b);
        if (union.isEmpty()) {
            return 0.0;
        }
        Set<String> inter = new java.util.HashSet<>(a);
        inter.retainAll(b);
        return (double) inter.size() / union.size();
    }

    private static List<String> normTokens(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(PyStr.casefold(Normalizer.normalize(s, Normalizer.Form.NFKC)));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private static List<String> content(List<String> tokens) {
        List<String> out = new ArrayList<>();
        for (String t : tokens) {
            if (!GATE_STOP.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    private static String nfkcFold(String s) {
        return PyStr.casefold(Normalizer.normalize(s, Normalizer.Form.NFKC));
    }

    @Override
    public Map<String, Object> gate(String query, String answer, String evidence, double threshold, double minCoverage) {
        List<String> qtok = normTokens(query);
        List<String> etok = normTokens(evidence);
        List<String> atok = normTokens(answer);
        List<String> qcontent = content(qtok);
        Set<String> eset = new java.util.HashSet<>(etok);
        Set<String> reasons = new TreeSet<>(PyText.CODE_POINT_ORDER);
        String q = nfkcFold(query);
        Set<String> nums = new LinkedHashSet<>(findAll(NUM, q));
        Set<String> dates = new LinkedHashSet<>(findAll(ISO_DATE, q));
        for (String month : MONTHS) {
            if (q.contains(month)) {
                dates.add(month);
            }
        }
        Set<String> quotes = new LinkedHashSet<>();
        Matcher qm = QUOTED.matcher(query);
        while (qm.find()) {
            quotes.add(PyStr.lower(qm.group(1)));
        }
        String etext = nfkcFold(evidence);
        Set<String> numsDates = new LinkedHashSet<>(nums);
        numsDates.addAll(dates);
        for (String req : numsDates) {
            if (!etext.contains(req)) {
                reasons.add("missing_constraint:" + req);
            }
        }
        for (String ph : quotes) {
            if (!etext.contains(ph)) {
                reasons.add("missing_quote:" + ph);
            }
        }
        List<String> acontent = content(atok);
        if (acontent.isEmpty()) {
            reasons.add("answer_only_stopwords");
        }
        boolean qNeg = qtok.stream().anyMatch(NEGATION::contains);
        boolean eNeg = etok.stream().anyMatch(NEGATION::contains);
        int negationOk = qNeg == eNeg ? 1 : 0;
        if (negationOk == 0) {
            reasons.add("negation_mismatch");
        }
        if (!PyText.isBlank(answer) && !etext.contains(nfkcFold(answer)) && !eset.containsAll(acontent)) {
            reasons.add("answer_outside_evidence");
        }
        List<String> sents = new ArrayList<>();
        for (String s : PyRegex.split(SENT_SPLIT, evidence)) {
            if (!PyText.isBlank(s)) {
                sents.add(s);
            }
        }
        int nSent = Math.max(1, sents.size());
        Map<String, Integer> df = new HashMap<>();
        for (String s : sents) {
            for (String t : new LinkedHashSet<>(normTokens(s))) {
                df.merge(t, 1, Integer::sum);
            }
        }
        Libm libm = Libm.platform();
        List<String> matched = new ArrayList<>();
        for (String t : qcontent) {
            if (eset.contains(t)) {
                matched.add(t);
            }
        }
        List<String> qset = PyStrSet.order(qcontent);
        List<String> mset = PyStrSet.order(matched);
        double coverage = qcontent.isEmpty() ? 0.0 : (double) mset.size() / qset.size();
        double sumIdf = idfSum(qset, df, nSent, libm);
        if (sumIdf == 0.0) {
            sumIdf = 1.0;
        }
        double idfCoverage = idfSum(mset, df, nSent, libm) / sumIdf;
        Set<String> mlookup = new java.util.HashSet<>(mset);
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int i = 0; i < etok.size(); i++) {
            if (mlookup.contains(etok.get(i))) {
                min = Math.min(min, i);
                max = Math.max(max, i);
            }
        }
        int window = min == Integer.MAX_VALUE ? 999999 : max - min + 1;
        double proximity = 1.0 / (1 + window);
        Set<String> req = new LinkedHashSet<>(numsDates);
        req.addAll(quotes);
        int matchedConstraints = 0;
        for (String c : req) {
            matchedConstraints += etext.contains(c) ? 1 : 0;
        }
        double constraint = req.isEmpty() ? 1.0 : (double) matchedConstraints / req.size();
        int supported = 0;
        for (String t : acontent) {
            supported += eset.contains(t) ? 1 : 0;
        }
        double answerSupport = acontent.isEmpty() ? 0.0 : Math.min(1.0, (double) supported / acontent.size());
        double score = 0.30 * idfCoverage + 0.20 * coverage + 0.20 * constraint + 0.15 * answerSupport
                + 0.15 * proximity;
        boolean near = false;
        if (!acontent.isEmpty()) {
            int a0 = etok.indexOf(acontent.get(0));
            if (a0 >= 0) {
                Set<String> qlookup = new java.util.HashSet<>(qcontent);
                for (int i = 0; i < etok.size() && !near; i++) {
                    near = qlookup.contains(etok.get(i)) && Math.abs(i - a0) <= 12;
                }
            }
        }
        boolean decide = reasons.isEmpty() && score >= threshold && coverage >= minCoverage && near;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("decision", decide ? "ANSWER" : "ABSTAIN");
        out.put("score_millionths", (long) Math.rint(score * 1_000_000));
        out.put("coverage", PyFloat.round(coverage, 6));
        out.put("idf_coverage", PyFloat.round(idfCoverage, 6));
        out.put("constraint", PyFloat.round(constraint, 6));
        out.put("answer_support", PyFloat.round(answerSupport, 6));
        out.put("proximity", PyFloat.round(proximity, 6));
        out.put("negation_ok", negationOk);
        out.put("reasons", new ArrayList<Object>(reasons));
        out.put("evidence_sha256", Sha.text(evidence));
        return out;
    }

    private static double idfSum(List<String> terms, Map<String, Integer> df, int nSent, Libm libm) {
        if (terms.isEmpty()) {
            return 0.0;
        }
        PyFloat.Sum sum = new PyFloat.Sum();
        for (String t : terms) {
            sum.add(libm.log((double) (nSent + 1) / (df.getOrDefault(t, 0) + 1)) + 1);
        }
        return sum.value();
    }

    private static List<String> findAll(Pattern p, String s) {
        List<String> out = new ArrayList<>();
        Matcher m = p.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}

// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Port of {@code cpu_answerability_gate.py}: deterministic ANSWER/ABSTAIN from query, answer and
 * evidence agreement (idf coverage, coverage, constraints, answer support, proximity, negation parity).
 *
 * <p>The two idf sums iterate Python sets, whose order follows per-process string hashes; CPython
 * 3.12+ {@code sum()} is Neumaier-compensated, which makes these short sums of positive terms
 * order-independent in practice. The port sums in first-occurrence order with the same algorithm
 * (the parity run repeats the oracle under several {@code PYTHONHASHSEED} values).
 */
public final class AnswerabilityGate {
    /** Default {@code threshold}. */
    public static final double THRESHOLD = 0.62;
    /** Default {@code min_coverage}. */
    public static final double MIN_COVERAGE = 0.45;
    static final List<String> MONTHS = List.of("january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december");
    static final Set<String> NEGATION = Set.of("no", "not", "never", "without", "except", "neither", "cannot", "n't");
    static final Set<String> STOP = Set.of(("the a an and or but of to in on at for is are was were be been being this that it its "
            + "as by with from we you they he she i our your their has have had will would can could "
            + "should may might do does did what which who whom whose when where why how").split(" "));

    private AnswerabilityGate() { }

    static String fold(String s) {
        return PyUnicode.casefold(PyNormalizer.nfkc(s));
    }

    static List<String> normTokens(String s) {
        return PyRegexScan.words(fold(s));
    }

    static List<String> content(List<String> tokens) {
        return tokens.stream().filter(t -> !STOP.contains(t)).toList();
    }

    /**
     * {@code gate(query, answer, evidence, threshold, min_coverage)}.
     *
     * @param query the question
     * @param answer the candidate answer
     * @param evidence the evidence text
     * @param threshold minimum score to answer
     * @param minCoverage minimum query-term coverage to answer
     * @return the result dict (keys as in Python; JSON output sorts them)
     */
    public static Map<String, Object> gate(String query, String answer, String evidence, double threshold,
            double minCoverage) {
        List<String> qtok = normTokens(query);
        List<String> etok = normTokens(evidence);
        List<String> atok = normTokens(answer);
        List<String> qcontent = content(qtok);
        Set<String> eset = new LinkedHashSet<>(etok);
        String etext = fold(evidence);
        Set<String> constraints = constraints(query);
        List<String> reasons = hardRejects(query, answer, etok, atok, qtok, eset, etext);
        int negationOk = qtok.stream().anyMatch(NEGATION::contains) == etok.stream().anyMatch(NEGATION::contains) ? 1 : 0;

        Idf idf = Idf.of(evidence);
        Set<String> qset = new LinkedHashSet<>(qcontent);
        Set<String> matched = new LinkedHashSet<>();
        qcontent.stream().filter(eset::contains).forEach(matched::add);
        double coverage = qcontent.isEmpty() ? 0.0 : (double) matched.size() / qset.size();
        Object sumQ = idf.sum(qset);
        double sumIdf = sumQ instanceof Double d && d != 0.0 ? d : 1.0;
        double idfCoverage = PyObjects.toDouble(idf.sum(matched)) / sumIdf;
        double proximity = 1.0 / (1 + window(etok, matched));
        long hits = constraints.stream().filter(etext::contains).count();
        double constraint = constraints.isEmpty() ? 1.0 : (double) hits / constraints.size();
        List<String> acontent = content(atok);
        double answerSupport = acontent.isEmpty() ? 0.0
                : Math.min(1.0, (double) acontent.stream().filter(eset::contains).count() / acontent.size());
        double score = 0.30 * idfCoverage + 0.20 * coverage + 0.20 * constraint + 0.15 * answerSupport
                + 0.15 * proximity;
        boolean near = near(acontent, etok, qset);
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
        out.put("reasons", new ArrayList<>(sortedSet(reasons)));
        out.put("evidence_sha256", PyJson.sha256Hex(evidence));
        return out;
    }

    /** {@return {@code nums | dates | quotes} of {@code _query_constraints}} */
    static Set<String> constraints(String query) {
        Set<String> all = new LinkedHashSet<>(numsAndDates(query));
        PyRegexScan.quoted(query).forEach(m -> all.add(PyUnicode.lower(m)));
        return all;
    }

    private static Set<String> numsAndDates(String query) {
        String q = fold(query);
        Set<String> out = new LinkedHashSet<>(PyRegexScan.signedNumbers(q));
        out.addAll(PyRegexScan.isoDates(q));
        MONTHS.stream().filter(q::contains).forEach(out::add);
        return out;
    }

    private static List<String> hardRejects(String query, String answer, List<String> etok, List<String> atok,
            List<String> qtok, Set<String> eset, String etext) {
        List<String> reasons = new ArrayList<>();
        numsAndDates(query).stream().filter(r -> !etext.contains(r)).forEach(r -> reasons.add("missing_constraint:" + r));
        PyRegexScan.quoted(query).stream().map(PyUnicode::lower).filter(p -> !etext.contains(p))
                .forEach(p -> reasons.add("missing_quote:" + p));
        List<String> acontent = content(atok);
        if (acontent.isEmpty()) {
            reasons.add("answer_only_stopwords");
        }
        if (qtok.stream().anyMatch(NEGATION::contains) != etok.stream().anyMatch(NEGATION::contains)) {
            reasons.add("negation_mismatch");
        }
        if (!PyText.isBlank(answer) && !etext.contains(fold(answer)) && !acontent.stream().allMatch(eset::contains)) {
            reasons.add("answer_outside_evidence");
        }
        return reasons;
    }

    /**
     * Local idf over the evidence sentences.
     *
     * @param df sentence document frequency per token
     * @param n {@code N = max(1, len(sents))}
     */
    private record Idf(Map<String, Integer> df, int n) {
        /** {@return df over {@code [s for s in re.split(r"(?<=[.!?])\s+", evidence) if s.strip()]}} */
        static Idf of(String evidence) {
            Map<String, Integer> df = new HashMap<>();
            List<String> sents = PyRegexScan.splitSentences(evidence).stream().filter(s -> !PyText.isBlank(s)).toList();
            sents.forEach(s -> new LinkedHashSet<>(normTokens(s)).forEach(t -> df.merge(t, 1, Integer::sum)));
            return new Idf(df, Math.max(1, sents.size()));
        }

        /** {@return {@code sum(idf(t) for t in terms)} with {@code idf(t) = log((N + 1) / (df.get(t, 0) + 1)) + 1}} */
        Object sum(Set<String> terms) {
            Libm libm = Libm.platform();
            List<Object> items = new ArrayList<>();
            terms.forEach(t -> items.add(libm.pyLog((double) (n + 1) / (df.getOrDefault(t, 0) + 1)) + 1));
            return PyObjects.sum(items);
        }
    }

    private static int window(List<String> etok, Set<String> matched) {
        int min = -1;
        int max = -1;
        for (int i = 0; i < etok.size(); i++) {
            if (matched.contains(etok.get(i))) {
                min = min < 0 ? i : min;
                max = i;
            }
        }
        return min < 0 ? 999999 : max - min + 1;
    }

    private static boolean near(List<String> acontent, List<String> etok, Set<String> qset) {
        if (acontent.isEmpty()) {
            return false;
        }
        int a0 = etok.indexOf(acontent.get(0));
        if (a0 < 0) {
            return false;
        }
        for (int i = 0; i < etok.size(); i++) {
            if (qset.contains(etok.get(i)) && Math.abs(i - a0) <= 12) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> sortedSet(List<String> items) {
        Set<String> out = new TreeSet<>(PyText.CODE_POINT_ORDER);
        out.addAll(items);
        return out;
    }

    /**
     * {@code _self_test()} of the Python tool, re-asserted on the port.
     *
     * @return the line the Python tool prints
     */
    public static String selfTest() {
        Map<String, Object> res = gate("Population in 1999?", "", "The sky is blue and calm.", THRESHOLD, MIN_COVERAGE);
        check("ABSTAIN".equals(res.get("decision")), res);
        List<?> reasons = (List<?>) res.get("reasons");
        check(reasons.contains("missing_constraint:1999"), reasons);
        check(reasons.contains("answer_only_stopwords"), reasons);
        String sha = (String) res.get("evidence_sha256");
        check(sha.length() == 64 && sha.chars().allMatch(c -> "0123456789abcdef".indexOf(c) >= 0), sha);
        check(res.equals(gate("Population in 1999?", "", "The sky is blue and calm.", THRESHOLD, MIN_COVERAGE)),
                "gate not deterministic");
        return "cpu_answerability_gate --self-test OK | missing numeric constraint + empty answer -> ABSTAIN "
                + "(missing_constraint:1999, answer_only_stopwords); evidence_sha256 64-hex; deterministic";
    }

    private static void check(boolean ok, Object detail) {
        if (!ok) {
            throw new AssertionError(String.valueOf(detail));
        }
    }
}

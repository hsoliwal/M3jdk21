// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.cpullm.qa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Port of {@code cpu_claim_ledger.py}: deterministic atomic-claim extraction (three lexical
 * templates over NFKC-casefolded tokens) and contradiction grouping by (subject, predicate).
 * Offsets ({@code byte_start}/{@code byte_end}) are code point indexes, as in the Python tool.
 */
public final class ClaimLedger {
    static final Set<String> COPULA = Set.of("is", "are", "was", "were");
    static final Set<String> HAVE = Set.of("has", "have", "contains", "includes");
    static final Set<String> NEG = Set.of("no", "not", "never", "without", "cannot", "n't");
    static final Set<String> POSSIBLE = Set.of("may", "might", "could", "possibly");
    static final Set<String> ARTICLES = Set.of("the", "a", "an");
    /** {@code ABBR}; ASCII, at most 5 code points. */
    static final List<String> ABBR = List.of("mr.", "mrs.", "dr.", "e.g.", "i.e.", "etc.", "vs.", "no.", "fig.");
    private static final List<String> SUFFIXES = List.of("ing", "ed", "es", "s");
    /** {@code {lemma(w) for w in COPULA}} (no copula is long enough to lose a suffix). */
    private static final Set<String> COPULA_LEMMAS = Set.of("is", "are", "was", "were");
    private static final int ABBR_WINDOW = 16;

    private ClaimLedger() { }

    /**
     * A sentence and its code point span.
     *
     * @param text stripped sentence
     * @param start start offset
     * @param end end offset (exclusive)
     */
    public record Sentence(String text, int start, int end) { }

    /**
     * {@code match_template} result.
     *
     * @param subject subject tokens
     * @param predicate predicate token
     * @param object object tokens
     * @param negated negation flag
     * @param rank template rank (1, 2 or 4)
     */
    public record Template(List<String> subject, String predicate, List<String> object, boolean negated, int rank) { }

    /**
     * {@return {@code split_sentences(text)}}
     *
     * @param text the text
     */
    public static List<Sentence> splitSentences(String text) {
        int[] cps = PyText.codePoints(text);
        int n = cps.length;
        List<Sentence> out = new ArrayList<>();
        int start = 0;
        int depth = 0;
        for (int i = 0; i < n; i++) {
            int ch = cps[i];
            if (ch == '(' || ch == '[' || ch == '{') {
                depth++;
            } else if (ch == ')' || ch == ']' || ch == '}') {
                depth = Math.max(0, depth - 1);
            } else if ((ch == '.' || ch == '?' || ch == '!' || ch == ';') && depth == 0) {
                int nxt = i + 1 < n ? cps[i + 1] : ' ';
                if (ch == '.' && i > 0 && PyUnicode.isDigit(cps[i - 1]) && PyUnicode.isDigit(nxt)) {
                    continue;
                }
                if (endsWithAbbreviation(cps, start, i + 1)) {
                    continue;
                }
                if (PyUnicode.isSpace(nxt) || i + 1 == n) {
                    addSegment(out, cps, start, i + 1);
                    start = i + 1;
                }
            }
        }
        addSegment(out, cps, start, n);
        return out;
    }

    private static void addSegment(List<Sentence> out, int[] cps, int start, int end) {
        String seg = PyText.stripSlice(cps, start, end);
        if (PyText.cpLen(seg) > 3) {
            out.add(new Sentence(seg, start, end));
        }
    }

    /**
     * {@code any(text[start:end].strip().lower().endswith(a) for a in ABBR)}. The slice ends at the
     * punctuation (never stripped); {@code lower()} maps each code point to one or more code points
     * independently except U+03A3, whose two images are both non-ASCII; the ASCII suffixes therefore
     * depend only on the last {@value #ABBR_WINDOW} code points after the left strip.
     */
    private static boolean endsWithAbbreviation(int[] cps, int start, int end) {
        int a = start;
        while (a < end && PyUnicode.isSpace(cps[a])) {
            a++;
        }
        String tail = PyUnicode.lower(new String(cps, Math.max(a, end - ABBR_WINDOW), end - Math.max(a, end - ABBR_WINDOW)));
        return ABBR.stream().anyMatch(tail::endsWith);
    }

    /**
     * {@return {@code normalize(s)}: NFKC, casefold, whitespace runs to one space, strip}
     *
     * @param s the string
     */
    public static String normalize(String s) {
        return PyText.strip(PyRegexScan.collapseSpace(PyUnicode.casefold(PyNormalizer.nfkc(s))));
    }

    /**
     * {@return {@code tokenize(s)}}
     *
     * @param s the string
     */
    public static List<String> tokenize(String s) {
        return PyRegexScan.ledgerTokens(s);
    }

    /**
     * {@return {@code lemma(tok)}}
     *
     * @param tok the token
     */
    public static String lemma(String tok) {
        if (PyRegexScan.isNumber(tok)) {
            return tok;
        }
        int len = PyText.cpLen(tok);
        for (String suf : SUFFIXES) {
            if (tok.endsWith(suf) && len - suf.length() >= 3) {
                return tok.substring(0, tok.length() - suf.length());
            }
        }
        return tok;
    }

    /**
     * {@return {@code _phrase_lemma(toks)}}
     *
     * @param toks the tokens
     */
    public static String phraseLemma(List<String> toks) {
        List<String> out = new ArrayList<>();
        toks.stream().filter(t -> !ARTICLES.contains(t)).forEach(t -> out.add(lemma(t)));
        return String.join(" ", out);
    }

    static List<String> stripArticles(List<String> toks) {
        int i = 0;
        while (i < toks.size() && ARTICLES.contains(toks.get(i))) {
            i++;
        }
        return toks.subList(i, toks.size());
    }

    /**
     * {@return {@code match_template(toks)}, or {@code null} for Python's {@code None}}
     *
     * @param toks the tokens
     */
    public static Template matchTemplate(List<String> toks) {
        int n = toks.size();
        for (int i = 1; i < n - 1; i++) {
            if (COPULA.contains(toks.get(i))) {
                List<String> obj = toks.subList(i + 1, n);
                boolean neg = !obj.isEmpty() && NEG.contains(obj.get(0));
                obj = neg ? obj.subList(1, obj.size()) : obj;
                List<String> subj = stripArticles(toks.subList(0, i));
                if (!subj.isEmpty() && !obj.isEmpty()) {
                    return new Template(subj, toks.get(i), obj, neg, 1);
                }
            }
        }
        for (int i = 1; i < n - 1; i++) {
            if (HAVE.contains(toks.get(i))) {
                List<String> subj = stripArticles(toks.subList(0, i));
                List<String> obj = toks.subList(i + 1, n);
                boolean neg = toks.subList(Math.max(0, i - 4), i).stream().anyMatch(NEG::contains);
                if (!subj.isEmpty() && !obj.isEmpty()) {
                    return new Template(subj, toks.get(i), obj, neg, 2);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            String p = i + 2 < n ? toks.get(i + 2) : "";
            if (PyRegexScan.isNumber(toks.get(i)) && i + 3 < n && ("per".equals(p) || "for".equals(p))) {
                return new Template(stripArticles(toks.subList(i + 3, n)), p, toks.subList(i, i + 2), false, 4);
            }
        }
        return null;
    }

    /**
     * {@return {@code modality(toks)}}
     *
     * @param toks the tokens
     */
    public static String modality(List<String> toks) {
        return toks.stream().anyMatch(POSSIBLE::contains) ? "POSSIBLE" : "ASSERTED";
    }

    /**
     * {@code extract_claims(chunks)}: one map per claim, keyed as the Python dict.
     *
     * @param chunks decoded JSON list of {@code {document_id?, chunk_id?, text}}
     * @return claims in ledger order, with {@code contradiction_group} on conflicting groups
     */
    public static List<Map<String, Object>> extractClaims(List<?> chunks) {
        List<Object> sorted = PyObjects.sortedBy(new ArrayList<Object>(chunks), ClaimLedger::chunkKey);
        List<Map<String, Object>> claims = new ArrayList<>();
        for (Object c : sorted) {
            String text = PyObjects.asStr(PyObjects.item(c, "text"));
            for (Sentence s : splitSentences(text)) {
                Map<String, Object> claim = claim(c, s);
                if (claim != null) {
                    claims.add(claim);
                }
            }
        }
        List<Map<String, Object>> ordered = PyObjects.sortedBy(claims, ClaimLedger::claimKey);
        markContradictions(ordered);
        return ordered;
    }

    private static PyObjects.Tuple chunkKey(Object c) {
        return PyObjects.Tuple.of(PyObjects.get(c, "document_id", ""), PyObjects.get(c, "chunk_id", ""));
    }

    private static PyObjects.Tuple claimKey(Map<String, Object> k) {
        return PyObjects.Tuple.of(k.get("claim_key"), k.get("polarity"), "ASSERTED".equals(k.get("modality")) ? 0 : 1,
                k.get("document_id"), k.get("chunk_id"), k.get("byte_start"));
    }

    private static Map<String, Object> claim(Object chunk, Sentence s) {
        List<String> toks = tokenize(normalize(s.text()));
        Template m = matchTemplate(toks);
        if (m == null) {
            return null;
        }
        String sl = phraseLemma(m.subject());
        String pl = lemma(m.predicate());
        String ol = phraseLemma(m.object());
        Map<String, Object> claim = new LinkedHashMap<>();
        claim.put("claim", s.text());
        claim.put("subject", sl);
        claim.put("predicate", pl);
        claim.put("object", ol);
        claim.put("polarity", m.negated() ? "NEGATED" : "POSITIVE");
        claim.put("modality", modality(toks));
        claim.put("claim_key", PyJson.sha256Hex(sl + "\0" + pl + "\0" + ol));
        claim.put("document_id", PyObjects.get(chunk, "document_id", ""));
        claim.put("chunk_id", PyObjects.get(chunk, "chunk_id", ""));
        claim.put("byte_start", s.start());
        claim.put("byte_end", s.end());
        claim.put("confidence", PyFloat.round(m.rank() / 3.0, 4));
        claim.put("obj_numeric", m.object().stream().filter(PyRegexScan::isNumber).findFirst().orElse(null));
        claim.put("obj_unit", m.object().stream().filter(t -> !PyRegexScan.isNumber(t)).findFirst().orElse(null));
        return claim;
    }

    /** The {@code groups} pass: every member of a conflicting (subject, predicate) group gets the group id. */
    private static void markContradictions(List<Map<String, Object>> claims) {
        Map<PyObjects.Tuple, List<Map<String, Object>>> groups = new TreeMap<>(PyObjects.ORDER::compare);
        for (Map<String, Object> cl : claims) {
            groups.computeIfAbsent(PyObjects.Tuple.of(cl.get("subject"), cl.get("predicate")), k -> new ArrayList<>()).add(cl);
        }
        int gid = 0;
        for (Map.Entry<PyObjects.Tuple, List<Map<String, Object>>> e : groups.entrySet()) {
            String pred = (String) e.getKey().items().get(1);
            if (conflicting(e.getValue(), pred)) {
                gid++;
                for (Map<String, Object> m : e.getValue()) {
                    m.put("contradiction_group", gid);
                }
            }
        }
    }

    private static boolean conflicting(List<Map<String, Object>> members, String pred) {
        for (int a = 0; a < members.size(); a++) {
            for (int b = a + 1; b < members.size(); b++) {
                if (pairConflicts(members.get(a), members.get(b), pred)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * {@code _self_test()} of the Python tool, re-asserted on the port.
     *
     * @return the line the Python tool prints
     */
    public static String selfTest() {
        List<Sentence> out = splitSentences("The cat sat. The dog ran.");
        check(out.size() == 2, out);
        check("The cat sat.".equals(out.get(0).text()), out);
        check("The dog ran.".equals(out.get(1).text()), out);
        check(splitSentences("Dr. Smith is here.").size() == 1, "abbreviation guard");
        check(splitSentences("The cat sat. The dog ran.").equals(out), "not deterministic");
        return "cpu_claim_ledger --self-test OK | split_sentences count/verbatim/tuple-shape + abbr-guard + deterministic";
    }

    private static void check(boolean ok, Object detail) {
        if (!ok) {
            throw new AssertionError(String.valueOf(detail));
        }
    }

    private static boolean pairConflicts(Map<String, Object> x, Map<String, Object> y, String pred) {
        Object xn = x.get("obj_numeric");
        Object yn = y.get("obj_numeric");
        if (!x.get("polarity").equals(y.get("polarity")) && x.get("object").equals(y.get("object"))) {
            return true;
        }
        if (xn != null && yn != null && java.util.Objects.equals(x.get("obj_unit"), y.get("obj_unit")) && !xn.equals(yn)) {
            return true;
        }
        return COPULA_LEMMAS.contains(pred) && !x.get("object").equals(y.get("object"))
                && "POSITIVE".equals(x.get("polarity")) && "POSITIVE".equals(y.get("polarity")) && xn != null && yn != null;
    }
}

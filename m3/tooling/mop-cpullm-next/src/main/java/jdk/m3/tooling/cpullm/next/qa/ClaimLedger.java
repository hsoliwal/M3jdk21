// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_claim_ledger.py (split_sentences, normalize, tokenize, lemma, match_template, modality,
// extract_claims); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.qa;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Deterministic atomic-claim extraction and contradiction grouping. */
public final class ClaimLedger {
    private static final String NOT_W_OR_UNDERSCORE = "[\\p{L}\\p{N}]";
    private static final Pattern TOKEN = PyRegex.compile(NOT_W_OR_UNDERSCORE + "+(?:[-']" + NOT_W_OR_UNDERSCORE
            + "+)*|" + PyRegex.D + "+(?:\\." + PyRegex.D + "+)?");
    private static final Pattern NUM = PyRegex.compile(PyRegex.D + "+(?:\\." + PyRegex.D + "+)?");
    private static final Pattern SPACES = PyRegex.compile(PyRegex.S + "+");
    static final Set<String> COPULA = Set.of("is", "are", "was", "were");
    static final Set<String> HAVE = Set.of("has", "have", "contains", "includes");
    static final Set<String> NEG = Set.of("no", "not", "never", "without", "cannot", "n't");
    private static final Set<String> POSSIBLE = Set.of("may", "might", "could", "possibly");
    private static final Set<String> ASSERTED = Set.of("must", "always", "is", "are", "has", "does");
    private static final Set<String> ARTICLES = Set.of("the", "a", "an");
    private static final List<String> ABBR = List.of("mr.", "mrs.", "dr.", "e.g.", "i.e.", "etc.", "vs.", "no.", "fig.");
    private static final Set<String> COPULA_LEMMAS = Set.of(lemma("is"), lemma("are"), lemma("was"), lemma("were"));

    private ClaimLedger() { }

    /** One sentence with code-point bounds. */
    public record Sentence(String text, int start, int end) { }

    /** {@code split_sentences(text)}. */
    public static List<Sentence> splitSentences(String text) {
        int[] t = PyStr.cps(text);
        List<Sentence> out = new ArrayList<>();
        int n = t.length;
        int start = 0;
        int depth = 0;
        for (int i = 0; i < n; i++) {
            int ch = t[i];
            if (ch == '(' || ch == '[' || ch == '{') {
                depth++;
            } else if (ch == ')' || ch == ']' || ch == '}') {
                depth = Math.max(0, depth - 1);
            } else if ((ch == '.' || ch == '?' || ch == '!' || ch == ';') && depth == 0) {
                int nxt = i + 1 < n ? t[i + 1] : ' ';
                if (ch == '.' && i > 0 && PyStr.isDigit(t[i - 1]) && PyStr.isDigit(nxt)) {
                    continue;
                }
                String tail = PyStr.lower(PyStr.strip(PyStr.slice(t, start, i + 1)));
                boolean abbr = false;
                for (String a : ABBR) {
                    abbr |= tail.endsWith(a);
                }
                if (abbr) {
                    continue;
                }
                if (PyStr.isSpace(nxt) || i + 1 == n) {
                    String seg = PyStr.strip(PyStr.slice(t, start, i + 1));
                    if (PyStr.len(seg) > 3) {
                        out.add(new Sentence(seg, start, i + 1));
                    }
                    start = i + 1;
                }
            }
        }
        String seg = PyStr.strip(PyStr.slice(t, start, n));
        if (PyStr.len(seg) > 3) {
            out.add(new Sentence(seg, start, n));
        }
        return out;
    }

    /** {@code normalize(s)}. */
    public static String normalize(String s) {
        String folded = PyStr.casefold(Normalizer.normalize(s, Normalizer.Form.NFKC));
        return PyStr.strip(SPACES.matcher(folded).replaceAll(" "));
    }

    /** {@code tokenize(s)}. */
    public static List<String> tokenize(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = TOKEN.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    static boolean isNum(String tok) {
        return NUM.matcher(tok).matches();
    }

    /** {@code lemma(tok)}. */
    public static String lemma(String tok) {
        if (isNum(tok)) {
            return tok;
        }
        for (String suf : new String[] {"ing", "ed", "es", "s"}) {
            if (tok.endsWith(suf) && PyStr.len(tok) - suf.length() >= 3) {
                return tok.substring(0, tok.length() - suf.length());
            }
        }
        return tok;
    }

    /** {@code _phrase_lemma(toks)}. */
    public static String phraseLemma(List<String> toks) {
        List<String> out = new ArrayList<>();
        for (String t : toks) {
            if (!ARTICLES.contains(t)) {
                out.add(lemma(t));
            }
        }
        return String.join(" ", out);
    }

    private static List<String> stripArticles(List<String> toks) {
        int i = 0;
        while (i < toks.size() && ARTICLES.contains(toks.get(i))) {
            i++;
        }
        return toks.subList(i, toks.size());
    }

    /** {@code match_template} result. */
    public record Template(List<String> subject, String predicate, List<String> object, boolean negated, int rank) { }

    /** {@code match_template(toks)}, or {@code null}. */
    public static Template matchTemplate(List<String> toks) {
        for (int i = 0; i < toks.size(); i++) {
            String t = toks.get(i);
            if (COPULA.contains(t) && i > 0 && i < toks.size() - 1) {
                List<String> obj = toks.subList(i + 1, toks.size());
                boolean neg = !obj.isEmpty() && NEG.contains(obj.get(0));
                if (neg) {
                    obj = obj.subList(1, obj.size());
                }
                List<String> subj = stripArticles(toks.subList(0, i));
                if (!subj.isEmpty() && !obj.isEmpty()) {
                    return new Template(subj, t, obj, neg, 1);
                }
            }
        }
        for (int i = 0; i < toks.size(); i++) {
            String t = toks.get(i);
            if (HAVE.contains(t) && i > 0 && i < toks.size() - 1) {
                List<String> subj = stripArticles(toks.subList(0, i));
                List<String> obj = toks.subList(i + 1, toks.size());
                boolean neg = false;
                for (int k = Math.max(0, i - 4); k < i; k++) {
                    neg |= NEG.contains(toks.get(k));
                }
                if (!subj.isEmpty() && !obj.isEmpty()) {
                    return new Template(subj, t, obj, neg, 2);
                }
            }
        }
        for (int i = 0; i < toks.size(); i++) {
            String t = toks.get(i);
            if (isNum(t) && i + 3 < toks.size() && ("per".equals(toks.get(i + 2)) || "for".equals(toks.get(i + 2)))) {
                return new Template(stripArticles(toks.subList(i + 3, toks.size())), toks.get(i + 2),
                        toks.subList(i, i + 2), false, 4);
            }
        }
        return null;
    }

    private static String modality(List<String> toks) {
        for (String t : toks) {
            if (POSSIBLE.contains(t)) {
                return "POSSIBLE";
            }
        }
        return "ASSERTED";
    }

    /** {@code extract_claims(chunks)}. */
    public static List<Map<String, Object>> extractClaims(List<Map<String, Object>> chunks) {
        List<Map<String, Object>> sorted = new ArrayList<>(chunks);
        sorted.sort((a, b) -> {
            int c = PyText.compareCodePoints(str(a.getOrDefault("document_id", "")), str(b.getOrDefault("document_id", "")));
            return c != 0 ? c : PyText.compareCodePoints(str(a.getOrDefault("chunk_id", "")),
                    str(b.getOrDefault("chunk_id", "")));
        });
        List<Map<String, Object>> claims = new ArrayList<>();
        for (Map<String, Object> c : sorted) {
            for (Sentence s : splitSentences(str(c.get("text")))) {
                List<String> toks = tokenize(normalize(s.text()));
                Template m = matchTemplate(toks);
                if (m == null) {
                    continue;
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
                claim.put("claim_key", Sha.text(sl + "\0" + pl + "\0" + ol));
                claim.put("document_id", c.getOrDefault("document_id", ""));
                claim.put("chunk_id", c.getOrDefault("chunk_id", ""));
                claim.put("byte_start", s.start());
                claim.put("byte_end", s.end());
                claim.put("confidence", PyFloat.round(m.rank() / 3.0, 4));
                claim.put("obj_numeric", m.object().stream().filter(ClaimLedger::isNum).findFirst().orElse(null));
                claim.put("obj_unit", m.object().stream().filter(t -> !isNum(t)).findFirst().orElse(null));
                claims.add(claim);
            }
        }
        claims.sort((a, b) -> {
            int c = PyText.compareCodePoints(str(a.get("claim_key")), str(b.get("claim_key")));
            if (c == 0) {
                c = PyText.compareCodePoints(str(a.get("polarity")), str(b.get("polarity")));
            }
            if (c == 0) {
                c = Integer.compare("ASSERTED".equals(a.get("modality")) ? 0 : 1, "ASSERTED".equals(b.get("modality")) ? 0 : 1);
            }
            if (c == 0) {
                c = PyText.compareCodePoints(str(a.get("document_id")), str(b.get("document_id")));
            }
            if (c == 0) {
                c = PyText.compareCodePoints(str(a.get("chunk_id")), str(b.get("chunk_id")));
            }
            return c != 0 ? c : Integer.compare((Integer) a.get("byte_start"), (Integer) b.get("byte_start"));
        });
        Map<List<String>, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> cl : claims) {
            groups.computeIfAbsent(List.of(str(cl.get("subject")), str(cl.get("predicate"))), k -> new ArrayList<>())
                    .add(cl);
        }
        List<List<String>> keys = new ArrayList<>(groups.keySet());
        keys.sort((a, b) -> {
            int c = PyText.compareCodePoints(a.get(0), b.get(0));
            return c != 0 ? c : PyText.compareCodePoints(a.get(1), b.get(1));
        });
        int gid = 0;
        for (List<String> key : keys) {
            List<Map<String, Object>> members = groups.get(key);
            boolean conflict = false;
            for (int a = 0; a < members.size(); a++) {
                for (int b = a + 1; b < members.size(); b++) {
                    Map<String, Object> x = members.get(a);
                    Map<String, Object> y = members.get(b);
                    if (!x.get("polarity").equals(y.get("polarity")) && x.get("object").equals(y.get("object"))) {
                        conflict = true;
                    } else if (truthy(x.get("obj_numeric")) && truthy(y.get("obj_numeric"))
                            && java.util.Objects.equals(x.get("obj_unit"), y.get("obj_unit"))
                            && !x.get("obj_numeric").equals(y.get("obj_numeric"))) {
                        conflict = true;
                    } else if (COPULA_LEMMAS.contains(key.get(1)) && !x.get("object").equals(y.get("object"))
                            && "POSITIVE".equals(x.get("polarity")) && "POSITIVE".equals(y.get("polarity"))
                            && truthy(x.get("obj_numeric")) && truthy(y.get("obj_numeric"))) {
                        conflict = true;
                    }
                }
            }
            if (conflict) {
                gid++;
                for (Map<String, Object> m : members) {
                    m.put("contradiction_group", gid);
                }
            }
        }
        return claims;
    }

    private static boolean truthy(Object v) {
        return v != null && !(v instanceof String s && s.isEmpty());
    }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }
}

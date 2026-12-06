// SPDX-License-Identifier: Apache-2.0 OR EPL-2.0
// Copied from m3/tooling/mop-cpu-summary (lane J3, branch mop/cpu-summary-java-20261206, commit edbbd81d),
// package jdk.m3.tooling.summary; repackaged for mop-cpullm-next without semantic change.
// Translated from cpu_summarizer_final.py (lexicon, tokenizer, stemmer, anchors, flags);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.summary;

import static jdk.m3.tooling.cpullm.next.summary.PyRegex.B;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.D;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.S;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.WORD;
import static jdk.m3.tooling.cpullm.next.summary.PyRegex.WS;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Token, stem, anchor and flag rules of {@code cpu_summarizer_final}. */
public final class Lexicon {
    /** Stop words dropped by {@link #tokenize(String)}. */
    public static final Set<String> STOP = Set.of((
            "a an and are as at be been being but by can could did do does for from had has have "
            + "he her hers him his how i if in into is it its itself may me might my no nor of on once "
            + "only or our ours ourselves she should so some such than that the their theirs them themselves "
            + "then there these they this those through to too under until up very was we were what when where "
            + "which while who whom why will with would you your yours yourself yourselves").split(" "));
    /** Negation tokens removed from contradiction signatures. */
    public static final Set<String> NEGATION_TOKENS = Set.of("not", "never", "none", "without", "cannot",
            "can't", "mustn't", "shouldn't", "won't", "isn't", "aren't", "wasn't", "weren't", "doesn't",
            "didn't", "don't");
    /** Auxiliary verbs removed from contradiction signatures. */
    public static final Set<String> AUXILIARY_TOKENS = Set.of("is", "are", "was", "were", "be", "been", "do",
            "does", "did", "has", "have", "had");
    /** Edmundson bonus cue words. */
    public static final Set<String> BONUS_CUES = Set.of("therefore", "conclusion", "result", "important",
            "critical", "must", "shall", "required", "because", "hence", "thus", "finally", "key", "invariant",
            "proof", "verified");
    /** Edmundson stigma cue words. */
    public static final Set<String> STIGMA_CUES = Set.of("example", "background", "illustration", "aside",
            "perhaps", "maybe", "placeholder", "demo");

    static final Pattern WORD_RE = PyRegex.compile("[A-Za-z0-9][A-Za-z0-9_./:'+-]*");
    static final Pattern NORMATIVE_RE = PyRegex.compileIgnoreCase(B + "(MUST(?:" + S + "+NOT)?|SHALL(?:" + S
            + "+NOT)?|SHOULD(?:" + S + "+NOT)?|REQUIRED|MAY" + S + "+NOT)" + B);
    static final Pattern FAILURE_RE = PyRegex.compileIgnoreCase(B + "(ERROR|FAILED?|FAILURE|FATAL|REJECTED?|"
            + "DENIED|INVALID|CORRUPT(?:ED|ION)?|MISMATCH|TIMEOUT|UNAVAILABLE|BLOCKED|BROKEN|UNSAFE|ABORTED?)" + B);
    static final Pattern EXCEPTION_RE = PyRegex.compileIgnoreCase(B + "(EXCEPT(?:ION)?|HOWEVER|UNLESS|CAVEAT|"
            + "LIMITATION|EDGE" + S + "+CASE|BUT" + S + "+NOT|ON" + S + "+THE" + S + "+OTHER" + S + "+HAND)" + B);
    static final Pattern CORRECTION_RE = PyRegex.compileIgnoreCase(B + "(ACTUALLY|CORRECTION|CORRECTED|INSTEAD|"
            + "REVISED|SUPERSED(?:E|ED|ES)|NO[, :]" + S + "*(?:THAT|I" + S + "+MEANT)|NOT" + S + "+WHAT" + S
            + "+I" + S + "+MEANT|SCRATCH" + S + "+THAT)" + B);
    static final Pattern NEGATION_RE = PyRegex.compileIgnoreCase(B + "(no|not|never|none|without|cannot|can't|"
            + "mustn't|shouldn't|won't|isn't|aren't|wasn't|weren't|doesn't|didn't|don't)" + B);
    static final Pattern URL_RE = PyRegex.compileIgnoreCase(B + "https?://[^" + WS + "<>\\]\\[(){}]+");
    static final Pattern PATH_RE = PyRegex.compile("(?<![" + WORD + "])(?:[A-Za-z]:[\\\\/][^" + WS
            + "<>\"']+|/(?:[^/" + WS + "]+/)*[^/" + WS + "]+)");
    static final Pattern HASH_RE = PyRegex.compile(B + "(?:sha(?:1|224|256|384|512)[:= ]*)?[a-fA-F0-9]{32,128}" + B);
    static final Pattern DATE_RE = PyRegex.compile(B + "(?:19|20)" + D + "{2}[-/]" + D + "{1,2}[-/]" + D + "{1,2}"
            + B + "|" + B + D + "{1,2}[-/]" + D + "{1,2}[-/]" + D + "{2,4}" + B);
    static final Pattern TIME_RE = PyRegex.compile(B + D + "{1,2}:" + D + "{2}(?::" + D + "{2})?(?:" + S
            + "*[APap][Mm])?" + B);
    static final Pattern NUMBER_RE = PyRegex.compileIgnoreCase("(?<![" + WORD + ".])[-+]?" + D + "+(?:," + D
            + "{3})*(?:\\." + D + "+)?(?:%|ms|s|m|h|d|KB|MB|GB|TB|x)?" + B);
    static final Pattern IDENT_RE = PyRegex.compile(B + "(?:[A-Z][A-Z0-9_-]{2,}|[A-Za-z_][A-Za-z0-9_]*\\."
            + "[A-Za-z_][A-Za-z0-9_.]*)" + B);
    private static final List<Pattern> ANCHOR_PATTERNS = List.of(URL_RE, PATH_RE, HASH_RE, DATE_RE, TIME_RE,
            IDENT_RE, NUMBER_RE);
    private static final Map<String, String> IRREGULAR = Map.ofEntries(
            Map.entry("failed", "fail"), Map.entry("fails", "fail"), Map.entry("failing", "fail"),
            Map.entry("published", "publish"), Map.entry("publishes", "publish"),
            Map.entry("publishing", "publish"), Map.entry("records", "record"), Map.entry("processes", "process"),
            Map.entry("processed", "process"), Map.entry("verified", "verify"), Map.entry("verifies", "verify"),
            Map.entry("verifying", "verify"), Map.entry("checks", "check"), Map.entry("passed", "pass"),
            Map.entry("passes", "pass"));

    private Lexicon() { }

    /** @return {@code _stem(token)} */
    public static String stem(String token) {
        String value = PyText.strip(PyText.lower(token), "'\"");
        String irregular = IRREGULAR.get(value);
        if (irregular != null) {
            return irregular;
        }
        int n = value.length();
        if (n > 5 && value.endsWith("ies")) {
            return value.substring(0, n - 3) + "y";
        }
        if (n > 5 && (value.endsWith("sses") || value.endsWith("shes") || value.endsWith("ches")
                || value.endsWith("xes") || value.endsWith("zes"))) {
            return value.substring(0, n - 2);
        }
        if (n > 5 && value.endsWith("ing")) {
            String base = value.substring(0, n - 3);
            int b = base.length();
            return b > 2 && base.charAt(b - 1) == base.charAt(b - 2) ? base.substring(0, b - 1) : base;
        }
        if (n > 4 && value.endsWith("ed")) {
            return value.substring(0, n - 2);
        }
        if (n > 4 && value.endsWith("s") && !value.endsWith("ss")) {
            return value.substring(0, n - 1);
        }
        return value;
    }

    /** @return {@code _tokenize(text)}: stemmed tokens without stop words */
    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD_RE.matcher(text);
        while (m.find()) {
            String raw = PyText.strip(PyText.lower(m.group()), ".,;:!?()[]{}\"'`");
            if (raw.isEmpty()) {
                continue;
            }
            String stemmed = stem(raw);
            if (!STOP.contains(raw) && !STOP.contains(stemmed)) {
                out.add(stemmed);
            }
        }
        return out;
    }

    /** @return {@code _anchors(text)}: distinct normalized anchors in pattern-then-position order */
    public static List<String> anchors(String text) {
        Set<String> seen = new LinkedHashSet<>();
        for (Pattern p : ANCHOR_PATTERNS) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                String normalized = PyText.strip(m.group(), ".,;:()[]{}");
                if (!normalized.isEmpty()) {
                    seen.add(normalized);
                }
            }
        }
        return List.copyOf(seen);
    }

    /** @return {@code _flags(kind, text)} */
    public static Set<String> flags(String kind, String text) {
        Set<String> flags = new TreeSet<>();
        addIf(flags, "normative", NORMATIVE_RE, text);
        addIf(flags, "failure", FAILURE_RE, text);
        addIf(flags, "exception", EXCEPTION_RE, text);
        addIf(flags, "correction", CORRECTION_RE, text);
        addIf(flags, "negated", NEGATION_RE, text);
        addIf(flags, "url", URL_RE, text);
        addIf(flags, "path", PATH_RE, text);
        addIf(flags, "hash", HASH_RE, text);
        if (PyRegex.search(DATE_RE, text) || PyRegex.search(TIME_RE, text)) {
            flags.add("temporal");
        }
        addIf(flags, "numeric", NUMBER_RE, text);
        if ("heading".equals(kind)) {
            flags.add("heading");
        }
        return flags;
    }

    private static void addIf(Set<String> flags, String flag, Pattern p, String text) {
        if (PyRegex.search(p, text)) {
            flags.add(flag);
        }
    }
}

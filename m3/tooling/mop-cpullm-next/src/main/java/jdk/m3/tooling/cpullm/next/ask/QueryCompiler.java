// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_nlp.py (stdlib_analyze, _identifier_parts, _record, compile_query; the "auto" backend
// resolves to stdlib when nltk is absent, as on the oracle host); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.ask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;

/** Bounded NLP adapter: exact regex spans, deterministic identifier splitting, query term compilation. */
public final class QueryCompiler {
    private static final Pattern WORD = PyRegex.compile("[A-Za-z0-9_.$:/-]+");
    private static final Pattern SENTENCE = PyRegex.compile("(?<=[.!?])" + PyRegex.S + "+|\\n+");
    private static final Pattern CAMEL = PyRegex.compile("([a-z0-9])([A-Z])");
    private static final Pattern PART_SPLIT = PyRegex.compile("[_.$:/-]+|" + PyRegex.S + "+");
    static final Set<String> STOP = Set.of("a", "an", "and", "are", "as", "at", "be", "by", "did", "do", "does",
            "for", "from", "had", "has", "have", "how", "i", "in", "is", "it", "of", "on", "or", "that", "the", "their",
            "then", "this", "to", "was", "we", "were", "what", "when", "where", "which", "who", "why", "with", "you");

    private QueryCompiler() { }

    private static int[] byteOffsets(int[] cps) {
        int[] offsets = new int[cps.length + 1];
        int used = 0;
        for (int i = 0; i < cps.length; i++) {
            int cp = cps[i];
            used += cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            offsets[i + 1] = used;
        }
        return offsets;
    }

    private static Map<String, Object> record(int[] cps, int[] offsets, int start, int end, String kind) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", kind);
        r.put("text", PyStr.slice(cps, start, end));
        r.put("char_start", start);
        r.put("char_end", end);
        r.put("byte_start", offsets[start]);
        r.put("byte_end", offsets[end]);
        return r;
    }

    /** {@code _identifier_parts(token)}. */
    static List<String> identifierParts(String token) {
        String camel = CAMEL.matcher(token).replaceAll("$1 $2");
        List<String> out = new ArrayList<>();
        for (String part : PyRegex.split(PART_SPLIT, camel)) {
            if (PyStr.len(part) >= 2) {
                out.add(PyStr.lower(part));
            }
        }
        return out;
    }

    /** {@code stdlib_analyze(text)}. */
    static Map<String, Object> analyze(String text) {
        int[] cps = PyStr.cps(text);
        int[] offsets = byteOffsets(cps);
        int[] charIndex = charToCp(text);
        List<Object> sentences = new ArrayList<>();
        int cursor = 0;
        Matcher m = SENTENCE.matcher(text);
        while (m.find()) {
            int ms = charIndex[m.start()];
            int me = charIndex[m.end()];
            if (ms > cursor && !blank(cps, cursor, ms)) {
                sentences.add(trimmed(cps, offsets, cursor, ms));
            }
            cursor = me;
        }
        if (cursor < cps.length && !blank(cps, cursor, cps.length)) {
            sentences.add(trimmed(cps, offsets, cursor, cps.length));
        }
        if (sentences.isEmpty() && cps.length > 0) {
            sentences.add(record(cps, offsets, 0, cps.length, "sentence"));
        }
        List<Object> tokens = new ArrayList<>();
        List<Object> terms = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher w = WORD.matcher(text);
        while (w.find()) {
            String raw = w.group();
            int s = charIndex[w.start()];
            int e = charIndex[w.end()];
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "token");
            row.put("text", raw);
            row.put("char_start", s);
            row.put("char_end", e);
            row.put("byte_start", offsets[s]);
            row.put("byte_end", offsets[e]);
            tokens.add(row);
            List<String> candidates = new ArrayList<>();
            candidates.add(PyStr.lower(raw));
            candidates.addAll(identifierParts(raw));
            for (String term : candidates) {
                if (PyStr.len(term) >= 2 && !STOP.contains(term) && seen.add(term)) {
                    terms.add(term);
                }
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema", "synexia.cpullm.nlp.v1");
        payload.put("backend", "stdlib");
        payload.put("source_sha256", Sha.text(text));
        payload.put("sentences", sentences);
        payload.put("tokens", tokens);
        payload.put("terms", terms);
        payload.put("diagnostics", new ArrayList<Object>());
        payload.put("cpu_model_calls", 0);
        return Sha.receipt(payload);
    }

    private static int[] charToCp(String text) {
        int[] index = new int[text.length() + 1];
        int cp = 0;
        for (int i = 0; i < text.length(); i++) {
            index[i] = cp;
            if (!(Character.isHighSurrogate(text.charAt(i)) && i + 1 < text.length()
                    && Character.isLowSurrogate(text.charAt(i + 1)))) {
                cp++;
            }
        }
        index[text.length()] = cp;
        return index;
    }

    private static boolean blank(int[] cps, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!PyStr.isSpace(cps[i])) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, Object> trimmed(int[] cps, int[] offsets, int left, int right) {
        while (left < right && PyStr.isSpace(cps[left])) {
            left++;
        }
        while (right > left && PyStr.isSpace(cps[right - 1])) {
            right--;
        }
        return record(cps, offsets, left, right, "sentence");
    }

    /** {@code compile_query(text, backend="auto")}. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> compile(String text) {
        Map<String, Object> result = analyze(text);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema", "synexia.cpullm.query-compile.v2");
        payload.put("query", text);
        payload.put("query_sha256", Sha.text(text));
        payload.put("query_view", text);
        payload.put("query_view_sha256", Sha.text(text));
        payload.put("query_transform", null);
        payload.put("backend", result.get("backend"));
        payload.put("terms", result.get("terms"));
        payload.put("token_count", ((List<Object>) result.get("tokens")).size());
        payload.put("diagnostics", result.get("diagnostics"));
        payload.put("nlp_receipt_sha256", result.get("receipt_sha256"));
        payload.put("cpu_model_calls", 0);
        return Sha.receipt(payload);
    }
}

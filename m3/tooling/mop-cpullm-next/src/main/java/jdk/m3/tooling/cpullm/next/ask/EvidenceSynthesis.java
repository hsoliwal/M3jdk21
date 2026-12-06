// SPDX-License-Identifier: Apache-2.0
// Translated from cpullm_synthesis.py (_chunks_from_hits, _lex_terms, CODE_KINDS, _code_frontier,
// synthesize_evidence); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.ask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.qa.QaFirewall;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyRegex;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Source-bound answer synthesis or deterministic abstention over retrieved hits. */
public final class EvidenceSynthesis {
    private static final Pattern LEX = PyRegex.compile("[A-Za-z0-9_.$:/-]{2,}");
    private static final Pattern CAMEL = PyRegex.compile("([a-z0-9])([A-Z])");
    private static final Pattern PART_SPLIT = PyRegex.compile("[_.$:/-]+|" + PyRegex.S + "+");
    static final Set<String> CODE_KINDS = Set.of("module", "import", "import_from", "class", "function",
            "async_function", "assignment", "annotated_assignment", "type_alias", "call", "attribute_reference",
            "global", "nonlocal", "lambda", "comprehension", "match", "case", "except_handler", "docstring", "comment",
            "java_type", "java_method", "java_constructor", "java_field");
    private static final Set<String> LITERAL = Set.of("paragraph", "heading", "list", "code");
    private static final Map<String, Integer> PRIORITY = priority();

    private EvidenceSynthesis() { }

    private static Map<String, Integer> priority() {
        Map<String, Integer> p = new HashMap<>();
        p.put("docstring", 12);
        p.put("comment", 10);
        p.put("module", 9);
        p.put("class", 9);
        p.put("java_type", 9);
        p.put("function", 8);
        p.put("async_function", 8);
        p.put("java_method", 8);
        p.put("java_constructor", 8);
        p.put("assignment", 5);
        p.put("annotated_assignment", 5);
        p.put("java_field", 5);
        p.put("call", 3);
        p.put("attribute_reference", 2);
        return p;
    }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    /** {@code _lex_terms(text)}. */
    static Set<String> lexTerms(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = LEX.matcher(text == null ? "" : text);
        while (m.find()) {
            String raw = m.group();
            out.add(PyStr.lower(raw));
            String camel = CAMEL.matcher(raw).replaceAll("$1 $2");
            for (String part : PyRegex.split(PART_SPLIT, camel)) {
                if (PyStr.len(part) >= 2) {
                    out.add(PyStr.lower(part));
                }
            }
        }
        return out;
    }

    private static double floatOf(Object v, double fallback) {
        return v == null ? fallback : ((Number) v).doubleValue();
    }

    private static boolean isCode(Map<String, Object> hit) {
        String kind = str(hit.get("kind"));
        return CODE_KINDS.contains(kind) || kind.startsWith("java_");
    }

    private static Map<String, Object> codeFrontier(String query, List<Map<String, Object>> hits, int maxClauses) {
        Set<String> qterms = lexTerms(query);
        List<Object[]> ranked = new ArrayList<>();
        for (int index = 0; index < hits.size(); index++) {
            Map<String, Object> hit = hits.get(index);
            String text = PyStr.strip(str(hit.getOrDefault("text", "")));
            Set<String> terms = lexTerms(text);
            int overlap = 0;
            for (String t : qterms) {
                overlap += terms.contains(t) ? 1 : 0;
            }
            double score = overlap * 20 + PRIORITY.getOrDefault(str(hit.getOrDefault("kind", "")), 4)
                    + floatOf(hit.getOrDefault("score", 0), 0);
            ranked.add(new Object[] {-score, index, hit, text});
        }
        ranked.sort((a, b) -> {
            int c = Double.compare((double) a[0], (double) b[0]);
            if (c == 0) {
                c = Integer.compare((int) a[1], (int) b[1]);
            }
            return c;
        });
        List<Map<String, Object>> selected = new ArrayList<>();
        Map<String, Integer> perPath = new HashMap<>();
        Set<List<String>> seen = new java.util.HashSet<>();
        for (Object[] row : ranked) {
            @SuppressWarnings("unchecked")
            Map<String, Object> hit = (Map<String, Object>) row[2];
            String text = (String) row[3];
            String path = str(hit.getOrDefault("path", ""));
            List<String> key = List.of(path, text);
            if (text.isEmpty() || seen.contains(key)) {
                continue;
            }
            if (perPath.getOrDefault(path, 0) >= 4) {
                continue;
            }
            seen.add(key);
            perPath.merge(path, 1, Integer::sum);
            selected.add(hit);
            if (selected.size() >= maxClauses) {
                break;
            }
        }
        List<String> lines = new ArrayList<>();
        Set<String> evidenceTerms = new java.util.HashSet<>();
        for (Map<String, Object> hit : selected) {
            String text = PyStr.strip(str(hit.getOrDefault("text", "")));
            evidenceTerms.addAll(lexTerms(text));
            String cite = "[" + str(hit.getOrDefault("path", "")) + ":" + pyStr(hit.getOrDefault("byte_start", "?"))
                    + "-" + pyStr(hit.getOrDefault("byte_end", "?")) + "]";
            lines.add(text + " " + cite);
        }
        int covered = 0;
        for (String t : qterms) {
            covered += evidenceTerms.contains(t) ? 1 : 0;
        }
        double coverage = (double) covered / Math.max(1, qterms.size());
        String status = !lines.isEmpty() && coverage >= 0.15 ? "ANSWER" : "ABSTAIN";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schema", "synexia.cpullm.code-frontier-synthesis.v1");
        out.put("mode", "code-frontier");
        out.put("query", query);
        out.put("status", status);
        out.put("citation_coordinate_system", "SOURCE_UNIT_UTF8");
        out.put("citation_precision", "ENCLOSING_UNIT_ONLY");
        out.put("answer", "ANSWER".equals(status) ? String.join("\n", lines) : "");
        out.put("selected_count", selected.size());
        out.put("query_coverage", PyFloat.round(coverage, 6));
        List<Object> sel = new ArrayList<>();
        for (Map<String, Object> hit : selected) {
            sel.add(new LinkedHashMap<>(hit));
        }
        out.put("selected", sel);
        out.put("cpu_model_calls", 0);
        return Sha.receipt(out);
    }

    /** Python {@code str()} of a JSON scalar (ints print plainly; {@code None} as "None"). */
    static String pyStr(Object v) {
        return v == null ? "None" : v.toString();
    }

    private static List<Map<String, Object>> chunksFromHits(List<Map<String, Object>> hits) {
        List<Map<String, Object>> chunks = new ArrayList<>();
        Map<List<String>, Map<String, Object>> identities = new HashMap<>();
        for (int index = 0; index < hits.size(); index++) {
            Map<String, Object> hit = hits.get(index);
            String raw = str(hit.getOrDefault("text", ""));
            String text = PyStr.strip(raw);
            if (text.isEmpty()) {
                continue;
            }
            Object start = hit.containsKey("byte_start") ? hit.get("byte_start") : hit.get("start_byte");
            Object end = hit.containsKey("byte_end") ? hit.get("byte_end") : hit.get("end_byte");
            boolean bound = start != null || end != null;
            if (bound && (!(start instanceof Number s) || !(end instanceof Number e) || s.longValue() < 0
                    || e.longValue() - s.longValue() != PyStr.utf8Len(raw))) {
                throw new IllegalArgumentException("retrieved text has inconsistent source byte bounds; rebuild the index");
            }
            String leading = raw.substring(0, raw.length() - PyStr.lstrip(raw).length());
            long startByte = bound ? ((Number) start).longValue() + PyStr.utf8Len(leading) : 0;
            Map<String, Object> chunk = new LinkedHashMap<>();
            Object doc = truthy(hit.get("document_id")) ? hit.get("document_id") : truthy(hit.get("path"))
                    ? hit.get("path") : truthy(hit.get("url")) ? hit.get("url") : "doc-" + index;
            Object cid = truthy(hit.get("chunk_id")) ? hit.get("chunk_id") : truthy(hit.get("unit_id"))
                    ? hit.get("unit_id") : index;
            chunk.put("document_id", str(doc));
            chunk.put("chunk_id", str(cid));
            chunk.put("text", text);
            chunk.put("score", floatOf(hit.getOrDefault("score", 1.0), 1.0));
            chunk.put("start_byte", startByte);
            chunk.put("end_byte", startByte + PyStr.utf8Len(text));
            chunk.put("coordinate_system", bound ? "SOURCE_UTF8" : "CHUNK_TEXT_UTF8");
            chunk.put("source_sha256", truthy(hit.get("source_sha256")) ? str(hit.get("source_sha256")) : "");
            List<String> identity = List.of((String) chunk.get("document_id"), (String) chunk.get("chunk_id"));
            Map<String, Object> prior = identities.get(identity);
            if (prior != null) {
                if (!prior.equals(chunk)) {
                    throw new IllegalArgumentException("retrieved chunk identity has conflicting evidence");
                }
                continue;
            }
            identities.put(identity, chunk);
            chunks.add(chunk);
        }
        return chunks;
    }

    private static boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof String s) {
            return !s.isEmpty();
        }
        if (v instanceof Number n) {
            return n.doubleValue() != 0;
        }
        return true;
    }

    /** {@code synthesize_evidence(query, hits, max_clauses=12)}. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> synthesize(String query, List<Map<String, Object>> hits, QaFirewall qa) {
        int maxClauses = 12;
        int codeCount = 0;
        for (Map<String, Object> hit : hits) {
            codeCount += isCode(hit) ? 1 : 0;
        }
        if (!hits.isEmpty() && (double) codeCount / hits.size() >= 0.5) {
            return codeFrontier(query, hits, maxClauses);
        }
        List<Map<String, Object>> nonLiteral = new ArrayList<>();
        for (Map<String, Object> hit : hits) {
            boolean anyBound = false;
            for (String k : List.of("byte_start", "byte_end", "start_byte", "end_byte")) {
                anyBound |= hit.get(k) != null;
            }
            if (isCode(hit) || anyBound && !LITERAL.contains(hit.get("kind"))) {
                nonLiteral.add(hit);
            }
        }
        if (!nonLiteral.isEmpty()) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("schema", "synexia.cpullm.evidence-synthesis.v1");
            out.put("query", query);
            out.put("status", "ABSTAIN");
            out.put("answer", "");
            out.put("reason", "NON_LITERAL_SOURCE_UNIT");
            List<Object> units = new ArrayList<>();
            for (Map<String, Object> hit : nonLiteral) {
                Map<String, Object> u = new LinkedHashMap<>();
                u.put("document_id", hit.containsKey("document_id") ? hit.get("document_id") : hit.getOrDefault("path", ""));
                u.put("chunk_id", hit.containsKey("chunk_id") ? hit.get("chunk_id") : hit.getOrDefault("unit_id", ""));
                u.put("kind", hit.getOrDefault("kind", ""));
                units.add(u);
            }
            out.put("unresolved_units", units);
            out.put("cpu_model_calls", 0);
            return Sha.receipt(out);
        }
        List<Map<String, Object>> chunks = chunksFromHits(hits);
        List<Map<String, Object>> claims = qa.extractClaims(chunks);
        List<Map<String, Object>> spans = new ArrayList<>();
        for (Map<String, Object> claim : claims) {
            Map<String, Object> chunk = null;
            for (Map<String, Object> row : chunks) {
                if (row.get("document_id").equals(claim.get("document_id")) && row.get("chunk_id").equals(claim.get("chunk_id"))) {
                    chunk = row;
                    break;
                }
            }
            if (chunk == null) {
                throw new IllegalArgumentException("claim has no retrieved source chunk");
            }
            String text = (String) chunk.get("text");
            int[] cps = PyStr.cps(text);
            int cs = ((Number) claim.get("byte_start")).intValue();
            int ce = ((Number) claim.get("byte_end")).intValue();
            if (!(0 <= cs && cs < ce && ce <= cps.length)) {
                throw new IllegalArgumentException("claim has invalid retrieved source coordinates");
            }
            String fragment = PyStr.slice(cps, cs, ce);
            if (!PyStr.strip(fragment).equals(claim.get("claim"))) {
                throw new IllegalArgumentException("claim does not match its retrieved source slice");
            }
            cs += PyStr.len(fragment) - PyStr.len(PyStr.lstrip(fragment));
            ce -= PyStr.len(fragment) - PyStr.len(PyStr.rstrip(fragment));
            long base = ((Number) chunk.get("start_byte")).longValue();
            claim.put("byte_start", base + PyStr.utf8Len(PyStr.slice(cps, 0, cs)));
            claim.put("byte_end", base + PyStr.utf8Len(PyStr.slice(cps, 0, ce)));
            claim.put("coordinate_system", chunk.get("coordinate_system"));
            claim.put("chunk_text_sha256", Sha.text(text));
            claim.put("source_sha256", chunk.get("source_sha256"));
            double baseScore = ((Number) chunk.get("score")).doubleValue();
            Map<String, Object> span = new LinkedHashMap<>();
            span.put("claim_text", claim.get("claim"));
            span.put("doc_id", claim.get("document_id"));
            span.put("chunk_id", claim.get("chunk_id"));
            span.put("start", claim.get("byte_start"));
            span.put("end", claim.get("byte_end"));
            span.put("score", baseScore * Math.max(0.1, ((Number) claim.get("confidence")).doubleValue()));
            spans.add(span);
        }
        Map<String, Object> reconciled;
        if (!spans.isEmpty()) {
            reconciled = qa.synthesize(spans.subList(0, Math.min(spans.size(), Math.max(1, maxClauses * 8))));
        } else {
            reconciled = new LinkedHashMap<>();
            reconciled.put("status", "ABSTAIN");
            reconciled.put("answer", "");
            reconciled.put("citations", new ArrayList<Object>());
            reconciled.put("clusters", 0);
        }
        StringBuilder evidenceText = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            if (i > 0) {
                evidenceText.append('\n');
            }
            evidenceText.append((String) chunks.get(i).get("text"));
        }
        String evidence = evidenceText.toString();
        String plain = plainAnswer(str(reconciled.getOrDefault("answer", "")));
        if (plain.isEmpty() && !chunks.isEmpty() && claims.isEmpty()) {
            Map<String, Object> first = chunks.get(0);
            plain = (String) first.get("text");
            String citation = "[" + first.get("document_id") + ":" + first.get("chunk_id") + ":" + first.get("start_byte")
                    + "-" + first.get("end_byte") + "]";
            reconciled = new LinkedHashMap<>();
            reconciled.put("status", "EXTRACTIVE_FALLBACK");
            reconciled.put("answer", plain + " " + citation);
            reconciled.put("citations", new ArrayList<Object>(List.of(citation)));
            reconciled.put("clusters", 0);
        }
        Map<String, Object> gate;
        if (!chunks.isEmpty()) {
            gate = qa.gate(query, plain, evidence, 0.48, 0.30);
        } else {
            gate = new LinkedHashMap<>();
            gate.put("decision", "ABSTAIN");
            gate.put("reasons", new ArrayList<Object>(List.of("no_evidence")));
            gate.put("evidence_sha256", Sha.bytes(new byte[0]));
        }
        Object rstatus = reconciled.get("status");
        boolean admitted = !"ABSTAIN".equals(rstatus) && !"ABSTAIN_CONFLICT".equals(rstatus)
                && "ANSWER".equals(gate.get("decision"));
        String status = admitted ? "ANSWER" : "ABSTAIN_CONFLICT".equals(rstatus) ? "ABSTAIN_CONFLICT" : "ABSTAIN";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schema", "synexia.cpullm.evidence-synthesis.v1");
        out.put("query", query);
        out.put("query_sha256", Sha.text(query));
        out.put("status", status);
        out.put("answer", admitted ? reconciled.getOrDefault("answer", "") : "");
        out.put("candidate_answer", reconciled.getOrDefault("answer", ""));
        out.put("claims", new ArrayList<Object>(claims));
        out.put("claim_count", claims.size());
        out.put("retrieved_count", chunks.size());
        List<Object> sources = new ArrayList<>();
        for (Map<String, Object> chunk : chunks) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("document_id", chunk.get("document_id"));
            s.put("chunk_id", chunk.get("chunk_id"));
            s.put("coordinate_system", chunk.get("coordinate_system"));
            s.put("byte_start", chunk.get("start_byte"));
            s.put("byte_end", chunk.get("end_byte"));
            s.put("chunk_text_sha256", Sha.text((String) chunk.get("text")));
            s.put("source_sha256", chunk.get("source_sha256"));
            sources.add(s);
        }
        out.put("citation_sources", sources);
        out.put("reconciliation", reconciled);
        out.put("answerability", gate);
        out.put("evidence_sha256", Sha.text(evidence));
        out.put("cpu_model_calls", 0);
        return Sha.receipt(out);
    }

    /** {@code " ".join(part.rsplit(" [", 1)[0] for part in answer.split("] ") if part).strip()}. */
    static String plainAnswer(String answer) {
        List<String> parts = new ArrayList<>();
        int from = 0;
        while (true) {
            int idx = answer.indexOf("] ", from);
            String part = idx < 0 ? answer.substring(from) : answer.substring(from, idx);
            if (!part.isEmpty()) {
                int cut = part.lastIndexOf(" [");
                parts.add(cut < 0 ? part : part.substring(0, cut));
            }
            if (idx < 0) {
                break;
            }
            from = idx + 2;
        }
        return PyStr.strip(String.join(" ", parts));
    }

    /** @return whether two values are equal as Python {@code ==} would treat the JSON scalars here */
    static boolean same(Object a, Object b) {
        return Objects.equals(a, b);
    }

    static int compare(String a, String b) {
        return PyText.compareCodePoints(a, b);
    }
}

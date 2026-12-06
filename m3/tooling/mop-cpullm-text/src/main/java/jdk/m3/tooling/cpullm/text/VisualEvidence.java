// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_web_search_summarize.py (visual_evidence_summarize);
// Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Projects OCR/geometry records into the ordinary source-bound summary leaf ({@code visual_evidence_summarize}):
 * records are canonicalised, bound to a content hash, rendered as one text source and summarised by
 * {@link WebSearchSummarizer}. It adapts records; it does not recognise images.
 */
public final class VisualEvidence {
    private VisualEvidence() { }

    /**
     * {@code visual_evidence_summarize(records, source_id=..., query=..., top_sents=..., target=..., chunk=...,
     * boundaries=..., size=..., facets=..., cache_path=...)}.
     *
     * @param summarizer summarizer (its effect leaves are not used: the source carries its text)
     * @param records a list of record dicts, or one record
     * @param sourceId source id
     * @param query query ({@code ""} means {@code "visual evidence"})
     * @param topSents hits per document
     * @param target summary sentence target
     * @param chunk chunk size
     * @param boundaries boundary modes
     * @param size byte budget or {@code null}
     * @param facets include facets
     * @param cachePath cache path or {@code null}
     * @return the summary response with {@code visual_provenance}
     * @throws IOException when the cache cannot be written
     */
    public static Map<String, Object> summarize(WebSearchSummarizer summarizer, Object records, String sourceId,
            String query, int topSents, int target, int chunk, String boundaries, Integer size, boolean facets,
            String cachePath) throws IOException {
        List<?> raw = records instanceof List<?> l ? l : List.of(records);
        List<Map<String, Object>> canonical = new ArrayList<>();
        for (Object r : raw) {
            if (r instanceof Map<?, ?> m) {
                canonical.add(canonicalise(m, sourceId));
            }
        }
        canonical.sort(VisualEvidence::compareRecords);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schema", "synexia.visual-evidence-source.v1");
        payload.put("source_id", sourceId);
        payload.put("records", canonical);
        String payloadText = PyJson.CANONICAL_ALLOW_NAN.dumps(payload);
        String digest = PyStrings.sha256(payloadText.getBytes(StandardCharsets.UTF_8));
        List<String> lines = new ArrayList<>();
        canonical.forEach(item -> lines.add(line(item)));
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("rank", 1L);
        source.put("backend", "visual");
        source.put("url", "visual://" + digest);
        source.put("title", "Visual evidence " + sourceId);
        String text = String.join("\n", lines);
        source.put("text", text.isEmpty() ? "visual evidence has no recognized text" : text);
        source.put("visual_payload_sha256", digest);
        WebSearchSummarizer.Request req = new WebSearchSummarizer.Request(query.isEmpty() ? "visual evidence" : query,
                List.of(source), 1, topSents, target, chunk, boundaries, size, facets, false, 8, 14, cachePath, false,
                null);
        Map<String, Object> result = summarizer.summarize(req);
        Map<String, Object> prov = new LinkedHashMap<>();
        prov.put("schema", "synexia.visual-evidence-source.v1");
        prov.put("source_id", sourceId);
        prov.put("record_count", canonical.size());
        prov.put("payload_sha256", digest);
        result.put("visual_provenance", prov);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> canonicalise(Map<?, ?> m, String sourceId) {
        Map<String, Object> item = new LinkedHashMap<>((Map<String, Object>) m);
        Object bbox = item.containsKey("bbox") ? item.get("bbox") : List.of();
        Object box = item.containsKey("box") ? item.get("box") : bbox;
        List<Object> ints = new ArrayList<>();
        if (box instanceof List<?> l) {
            for (Object v : l) {
                ints.add(PyValues.toInt(v));
            }
        }
        item.put("box", ints);
        item.put("source_id", PyValues.str(item.containsKey("source_id") ? item.get("source_id") : sourceId));
        Object ocr = item.containsKey("ocr_text") ? item.get("ocr_text") : "";
        item.put("text", WebSearchBackends.cleanWs(PyValues.str(item.containsKey("text") ? item.get("text") : ocr)));
        Object comp = item.containsKey("component_type") ? item.get("component_type") : "unknown";
        item.put("type", PyValues.str(item.containsKey("type") ? item.get("type") : comp));
        return item;
    }

    private static int compareRecords(Map<String, Object> a, Map<String, Object> b) {
        int c = PyText.compareCodePoints((String) a.get("source_id"), (String) b.get("source_id"));
        if (c == 0) {
            c = compareBoxes((List<?>) a.get("box"), (List<?>) b.get("box"));
        }
        if (c == 0) {
            c = PyText.compareCodePoints((String) a.get("type"), (String) b.get("type"));
        }
        if (c == 0) {
            c = PyText.compareCodePoints((String) a.get("text"), (String) b.get("text"));
        }
        return c != 0 ? c : PyText.compareCodePoints(PyValues.str(a.getOrDefault("image_sha256", "")),
                PyValues.str(b.getOrDefault("image_sha256", "")));
    }

    private static int compareBoxes(List<?> a, List<?> b) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int c = ((BigInteger) a.get(i)).compareTo((BigInteger) b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    private static String line(Map<String, Object> item) {
        StringBuilder b = new StringBuilder();
        b.append("source=").append(item.get("source_id")).append(" box=").append(PyValues.tupleRepr(
                (List<?>) item.get("box"))).append(" type=").append(item.get("type")).append(" text=")
                .append(item.get("text"));
        if (item.get("confidence") != null) {
            b.append(" confidence=").append(PyValues.str(item.get("confidence")));
        }
        if (PyValues.truthy(item.get("image_sha256"))) {
            b.append(" image_sha256=").append(PyValues.str(item.get("image_sha256")));
        }
        return b.toString();
    }
}

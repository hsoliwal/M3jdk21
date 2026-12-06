// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_flldcim_tree.py (_source_spans, _node_identity_payload, _leaf_node, _annotated_child_text,
// _selected_children, _fast_parent_summary, _parent_node); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.tree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.PyStrSet;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.CpuSummarizer;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyText;
import jdk.m3.tooling.cpullm.next.summary.SummaryConfig;

/** Leaf and parent nodes of the FLLDCIM summary tree. */
final class TreeNodes {
    static final String SCHEMA = "synexia.flldcim-summary-tree.v1";
    private static final Map<String, Double> ENSEMBLE_WEIGHTS = ensembleWeights();

    private TreeNodes() { }

    private static Map<String, Double> ensembleWeights() {
        Map<String, Double> w = new LinkedHashMap<>();
        w.put("structure", 0.22);
        w.put("query", 0.16);
        w.put("rare_anchor", 0.12);
        w.put("luhn", 0.09);
        w.put("edmundson", 0.09);
        w.put("sumbasic", 0.08);
        w.put("lexrank", 0.07);
        w.put("textrank", 0.06);
        w.put("lsa", 0.05);
        w.put("centroid", 0.06);
        return w;
    }

    /** Parameters shared by every parent node of one tree. */
    record Params(String configSha256, String query, double targetRatio, int keep, int nodeSummaryBytes,
            String summaryPolicy, int ensembleFromDepth) { }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    static boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Number n) {
            return n.doubleValue() != 0;
        }
        if (v instanceof String s) {
            return !s.isEmpty();
        }
        if (v instanceof List<?> l) {
            return !l.isEmpty();
        }
        if (v instanceof Map<?, ?> m) {
            return !m.isEmpty();
        }
        if (v instanceof Boolean b) {
            return b;
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> variants(Map<String, Object> node) {
        Object v = node.get("variants");
        return v instanceof Map<?, ?> ? (Map<String, Object>) v : Map.of();
    }

    static boolean mandatory(Map<String, Object> node) {
        return truthy(variants(node).get("mandatory_cues"));
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Map<String, Object> node, String key) {
        Object v = node.get(key);
        return v instanceof List<?> ? (List<Object>) v : List.of();
    }

    private static Object getOr(Map<String, Object> m, String key, String alt) {
        return m.containsKey(key) ? m.get(key) : m.get(alt);
    }

    private static Map<String, Object> identityPayload(Map<String, Object> node) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("kind", node.get("kind"));
        p.put("depth", node.get("depth"));
        p.put("ordinal", node.get("ordinal"));
        p.put("child_hashes", node.getOrDefault("child_hashes", List.of()));
        p.put("source_leaf_ids", node.getOrDefault("source_leaf_ids", List.of()));
        p.put("capsule_sha256", node.get("capsule_sha256"));
        p.put("selected_child_ids", node.getOrDefault("selected_child_ids", List.of()));
        p.put("omitted_mandatory_child_ids", node.getOrDefault("omitted_mandatory_child_ids", List.of()));
        p.put("config_sha256", node.get("config_sha256"));
        return p;
    }

    /** {@code _leaf_node(record, ordinal, config_sha256)}. */
    static Map<String, Object> leaf(Map<String, Object> record, int ordinal, String configSha256) {
        String raw = str(record.containsKey("raw_text") ? record.get("raw_text") : record.getOrDefault("text", ""));
        String capsule = Facets.normDerived(str(record.containsKey("text") ? record.get("text") : raw));
        Object rawShaField = record.get("raw_sha256");
        String sourceLeafId;
        if (truthy(record.get("unit_id"))) {
            sourceLeafId = str(record.get("unit_id"));
        } else {
            Map<String, Object> idp = new LinkedHashMap<>();
            idp.put("byte_start", record.get("byte_start"));
            idp.put("byte_end", record.get("byte_end"));
            idp.put("raw_sha256", truthy(rawShaField) ? rawShaField : Sha.text(raw));
            sourceLeafId = Sha.json(idp);
        }
        Object byteStart = getOr(record, "byte_start", "start_byte");
        Object byteEnd = getOr(record, "byte_end", "end_byte");
        if (byteStart == null) {
            byteStart = record.get("char_start");
        }
        if (byteEnd == null) {
            byteEnd = record.get("char_end");
        }
        Map<String, Object> span = new LinkedHashMap<>();
        span.put("unit_id", sourceLeafId);
        span.put("path", record.get("path"));
        span.put("boundary", str(record.containsKey("boundary") ? record.get("boundary")
                : record.getOrDefault("kind", "record")));
        span.put("section_path", new ArrayList<Object>(list(record, "section_path")));
        span.put("symbol_path", new ArrayList<Object>(list(record, "symbol_path")));
        span.put("char_start", record.get("char_start"));
        span.put("char_end", record.get("char_end"));
        span.put("byte_start", byteStart);
        span.put("byte_end", byteEnd);
        span.put("start_line", record.get("start_line"));
        span.put("end_line", record.get("end_line"));
        Object rawSha = truthy(rawShaField) ? rawShaField
                : truthy(record.get("source_sha256")) ? record.get("source_sha256") : Sha.text(raw);
        span.put("raw_sha256", str(rawSha));
        boolean bounded = byteStart != null && byteEnd != null;
        long spanBytes = bounded ? ((Number) byteEnd).longValue() - ((Number) byteStart).longValue() : 0;
        long inputBytes;
        if (truthy(record.get("chunk_weight_bytes"))) {
            inputBytes = ((Number) record.get("chunk_weight_bytes")).longValue();
        } else if (truthy(record.get("byte_len"))) {
            inputBytes = ((Number) record.get("byte_len")).longValue();
        } else {
            inputBytes = bounded ? spanBytes : PyStr.utf8Len(raw);
        }
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("schema", SCHEMA);
        node.put("kind", "leaf");
        node.put("depth", 0);
        node.put("ordinal", ordinal);
        node.put("config_sha256", configSha256);
        node.put("children", new ArrayList<Object>());
        node.put("child_hashes", new ArrayList<Object>());
        node.put("source_leaf_ids", new ArrayList<Object>(List.of(sourceLeafId)));
        node.put("source_spans", new ArrayList<Object>(List.of(span)));
        node.put("section_path", new ArrayList<Object>(list(record, "section_path")));
        node.put("input_bytes", inputBytes);
        node.put("source_span_bytes", bounded ? (Object) spanBytes : null);
        node.put("capsule", capsule);
        node.put("capsule_bytes", PyStr.utf8Len(capsule));
        node.put("capsule_sha256", Sha.text(capsule));
        node.put("selected_child_ids", new ArrayList<Object>());
        Map<String, Object> variants = new LinkedHashMap<>();
        variants.put("summary", capsule);
        variants.putAll(Facets.facets(raw));
        node.put("variants", variants);
        node.put("summary_receipt_sha256", null);
        node.put("source_bound", true);
        String hash = JsonOut.shaPrefixed("FLLDCIM_LEAF_V1\0", identityPayload(node));
        node.put("node_hash", hash);
        node.put("node_id", hash);
        return node;
    }

    /** Annotated synthetic text and code-point ranges of each child line. */
    record Annotated(String text, List<int[]> ranges) { }

    static Annotated annotate(List<Map<String, Object>> children) {
        StringBuilder text = new StringBuilder();
        List<int[]> ranges = new ArrayList<>();
        int cursor = 0;
        for (int i = 0; i < children.size(); i++) {
            Map<String, Object> child = children.get(i);
            String shortId = str(child.get("node_id")).substring(0, 12);
            String line = "[N:" + shortId + "]" + (mandatory(child) ? "[M] MUST preserve: " : " ")
                    + Facets.normDerived(str(child.get("capsule")));
            if (i > 0) {
                cursor += 1;
                text.append('\n');
            }
            int start = cursor;
            text.append(line);
            cursor += PyStr.len(line);
            ranges.add(new int[] {start, cursor});
        }
        return new Annotated(text.toString(), ranges);
    }

    /** {@code _selected_children(summary_receipt, ranges, children)}. */
    static List<Object> selectedChildren(Map<String, Object> receipt, List<int[]> ranges,
            List<Map<String, Object>> children) {
        Set<String> selected = new LinkedHashSet<>();
        Map<String, String> shortToId = new HashMap<>();
        for (Map<String, Object> child : children) {
            String id = str(child.get("node_id"));
            shortToId.put(id.substring(0, 12), id);
        }
        for (Object o : (List<?>) receipt.getOrDefault("selected", List.of())) {
            Map<?, ?> row = (Map<?, ?>) o;
            Matcher m = Facets.NODE_TAG.matcher(str(row.get("text")));
            while (m.find()) {
                String full = shortToId.get(m.group(1));
                if (full != null) {
                    selected.add(full);
                }
            }
            int start = row.get("start") == null ? -1 : ((Number) row.get("start")).intValue();
            int end = row.get("end") == null ? -1 : ((Number) row.get("end")).intValue();
            if (start >= 0 && end >= start) {
                for (int k = 0; k < ranges.size(); k++) {
                    if (start < ranges.get(k)[1] && end > ranges.get(k)[0]) {
                        selected.add(str(children.get(k).get("node_id")));
                    }
                }
            }
        }
        if (selected.isEmpty() && !children.isEmpty()) {
            Set<String> summaryTokens = Facets.tokens(str(receipt.get("summary")));
            double bestScore = 0;
            Map<String, Object> best = null;
            for (Map<String, Object> child : children) {
                Set<String> childTokens = Facets.tokens(str(child.get("capsule")));
                Set<String> inter = new LinkedHashSet<>(summaryTokens);
                inter.retainAll(childTokens);
                Set<String> union = new LinkedHashSet<>(summaryTokens);
                union.addAll(childTokens);
                double score = (double) inter.size() / Math.max(1, union.size());
                if (best == null || score > bestScore || score == bestScore && compareOrdinalId(child, best) < 0) {
                    best = child;
                    bestScore = score;
                }
            }
            selected.add(str(best.get("node_id")));
        }
        for (Map<String, Object> child : children) {
            if (mandatory(child)) {
                selected.add(str(child.get("node_id")));
            }
        }
        List<Object> out = new ArrayList<>();
        for (Map<String, Object> child : children) {
            if (selected.contains(str(child.get("node_id")))) {
                out.add(str(child.get("node_id")));
            }
        }
        return out;
    }

    private static int compareOrdinalId(Map<String, Object> a, Map<String, Object> b) {
        int c = Long.compare(((Number) a.get("ordinal")).longValue(), ((Number) b.get("ordinal")).longValue());
        return c != 0 ? c : PyText.compareCodePoints(str(a.get("node_id")), str(b.get("node_id")));
    }

    /** Fast structural summary: summary text, selected ids, receipt. */
    record Fast(String summary, List<Object> selected, Map<String, Object> receipt) { }

    /** {@code _fast_parent_summary(children, query=..., keep=..., max_bytes=...)}. */
    static Fast fastSummary(List<Map<String, Object>> children, String query, int keep, int maxBytes) {
        Set<String> qterms = Facets.tokens(query);
        Map<String, Integer> tokenCounts = new HashMap<>();
        List<String> texts = new ArrayList<>();
        List<List<String>> termOrders = new ArrayList<>();
        for (Map<String, Object> child : children) {
            String text = Facets.normDerived(str(child.get("capsule")));
            List<String> terms = PyStrSet.order(Facets.tokenList(text));
            for (String t : terms) {
                tokenCounts.merge(t, 1, Integer::sum);
            }
            texts.add(text);
            termOrders.add(terms);
        }
        int n = children.size();
        double[] scores = new double[n];
        boolean[] mand = new boolean[n];
        int mandatoryCount = 0;
        for (int index = 0; index < n; index++) {
            Map<String, Object> child = children.get(index);
            String text = texts.get(index);
            mand[index] = mandatory(child);
            mandatoryCount += mand[index] ? 1 : 0;
            PyFloat.Sum rare = new PyFloat.Sum();
            int queryScore = 0;
            for (String t : termOrders.get(index)) {
                rare.add(1.0 / Math.max(1, tokenCounts.getOrDefault(t, 0)));
                if (qterms.contains(t)) {
                    queryScore++;
                }
            }
            int anchors = Facets.findAll(Facets.URL, text).size() + Facets.findAll(Facets.PATH, text).size()
                    + Facets.findAll(Facets.HASH, text).size();
            int action = Facets.ACTION.matcher(text).find() ? 1 : 0;
            double rareSum = termOrders.get(index).isEmpty() ? 0.0 : rare.value();
            double score = (mand[index] ? 1000.0 : 0.0) + queryScore * 20.0 + anchors * 5.0 + action * 2.0 + rareSum
                    + 1.0 / (1 + index);
            scores[index] = score;
        }
        int target = Math.max(1, Math.min(n, Math.max(keep, mandatoryCount)));
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        order.sort((a, b) -> {
            int c = Double.compare(-scores[a], -scores[b]);
            if (c != 0) {
                return c;
            }
            c = Integer.compare(a, b);
            return c != 0 ? c : PyText.compareCodePoints(str(children.get(a).get("node_id")),
                    str(children.get(b).get("node_id")));
        });
        List<Integer> chosen = new ArrayList<>(order.subList(0, target));
        chosen.sort(Integer::compare);
        List<String> lines = new ArrayList<>();
        List<Object> selected = new ArrayList<>();
        List<Object> omitted = new ArrayList<>();
        int used = 0;
        for (int index : chosen) {
            String text = texts.get(index);
            if (text.isEmpty()) {
                continue;
            }
            int encoded = (lines.isEmpty() ? 0 : 1) + PyStr.utf8Len(text);
            String id = str(children.get(index).get("node_id"));
            if (used + encoded <= maxBytes) {
                lines.add(text);
                used += encoded;
                selected.add(id);
            } else if (mand[index]) {
                omitted.add(id);
                if (lines.isEmpty()) {
                    String clipped = PyStr.strip(PyStr.utf8Prefix(text, maxBytes));
                    if (!clipped.isEmpty()) {
                        lines.add(clipped);
                        used = PyStr.utf8Len(clipped);
                        selected.add(id);
                    }
                }
            }
        }
        String summary = String.join("\n", lines);
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("schema", "synexia.flldcim-fast-summary.v1");
        receipt.put("summary", summary);
        receipt.put("selected_child_ids", selected);
        receipt.put("omitted_mandatory_child_ids", omitted);
        receipt.put("engine", "structural-frequency");
        Map<String, Object> rid = new LinkedHashMap<>();
        rid.put("summary", summary);
        rid.put("selected", selected);
        rid.put("omitted", omitted);
        receipt.put("receipt_sha256", Sha.json(rid));
        receipt.put("status", omitted.isEmpty() ? "OK" : "BUDGET_CONFLICT");
        return new Fast(summary, selected, receipt);
    }

    /** {@code _parent_node(children, kind=..., depth=..., ordinal=..., ...)}. */
    static Map<String, Object> parent(List<Map<String, Object>> children, String kind, int depth, int ordinal,
            Params p) {
        Annotated annotated = annotate(children);
        String synthetic = annotated.text();
        int inputBytes = PyStr.utf8Len(synthetic);
        double structuralRatio = Math.min(1.0, Math.max(p.targetRatio(),
                (double) Math.min(children.size(), Math.max(1, p.keep())) / Math.max(1, children.size())));
        int budget = inputBytes != 0 ? Math.min(p.nodeSummaryBytes(), Math.max(96, (int) (inputBytes * structuralRatio)))
                : p.nodeSummaryBytes();
        budget = Math.max(1, budget);
        boolean useEnsemble = "ensemble".equals(p.summaryPolicy())
                || "adaptive".equals(p.summaryPolicy()) && ("root".equals(kind) || depth >= p.ensembleFromDepth());
        Map<String, Object> receipt;
        String capsule;
        List<Object> selectedChildIds;
        String engine;
        if (useEnsemble) {
            SummaryConfig base = SummaryConfig.of(Math.max(1, Math.min(p.keep(), Math.max(1, children.size()))),
                    OptionalInt.of(budget), OptionalDouble.empty(), p.query()).withWeights(ENSEMBLE_WEIGHTS);
            SummaryConfig config = new SummaryConfig(base.target(), base.sizeBytes(), base.ratio(), base.query(),
                    base.weights(), base.mmrPenalty(), base.klWeight(), 0.18, 0.70);
            receipt = CpuSummarizer.summarizeReceipt(synthetic, config);
            capsule = Facets.stripNodeTags(str(receipt.get("summary")));
            selectedChildIds = selectedChildren(receipt, annotated.ranges(), children);
            engine = "classical-ensemble";
        } else {
            Fast fast = fastSummary(children, p.query(), p.keep(), budget);
            capsule = fast.summary();
            selectedChildIds = fast.selected();
            receipt = fast.receipt();
            engine = "structural-frequency";
        }
        if (capsule.isEmpty()) {
            capsule = children.isEmpty() ? "" : Facets.normDerived(str(children.get(0).get("capsule")));
        }
        List<String> mandatoryLines = new ArrayList<>();
        List<String> mandatoryIds = new ArrayList<>();
        for (Map<String, Object> child : children) {
            if (mandatory(child)) {
                mandatoryLines.add(Facets.normDerived(str(child.get("capsule"))));
                mandatoryIds.add(str(child.get("node_id")));
            }
        }
        List<String> candidates = new ArrayList<>();
        for (String line : mandatoryLines) {
            if (!line.isEmpty()) {
                candidates.add(line);
            }
        }
        for (String line : PyStr.splitlines(capsule)) {
            if (!PyText.isBlank(line) && !mandatoryLines.contains(PyStr.strip(line))) {
                candidates.add(line);
            }
        }
        List<String> fitted = new ArrayList<>();
        List<Object> omittedMandatory = new ArrayList<>();
        int used = 0;
        for (int index = 0; index < candidates.size(); index++) {
            String line = candidates.get(index);
            int encoded = (fitted.isEmpty() ? 0 : 1) + PyStr.utf8Len(line);
            if (used + encoded <= p.nodeSummaryBytes()) {
                fitted.add(line);
                used += encoded;
                continue;
            }
            if (index < mandatoryLines.size()) {
                omittedMandatory.add(mandatoryIds.get(index));
            }
            if (fitted.isEmpty() && index < mandatoryLines.size()) {
                String clipped = PyStr.strip(PyStr.utf8Prefix(line, p.nodeSummaryBytes()));
                if (!clipped.isEmpty()) {
                    fitted.add(clipped);
                    used = PyStr.utf8Len(clipped);
                }
            }
        }
        capsule = !fitted.isEmpty() ? String.join("\n", fitted) : PyStr.strip(PyStr.utf8Prefix(capsule,
                p.nodeSummaryBytes()));
        List<Object> leafIds = new ArrayList<>();
        Set<String> seenLeaves = new java.util.HashSet<>();
        for (Map<String, Object> child : children) {
            for (Object leafId : list(child, "source_leaf_ids")) {
                if (seenLeaves.add(str(leafId))) {
                    leafIds.add(str(leafId));
                }
            }
        }
        List<String> cues = new ArrayList<>();
        for (Map<String, Object> child : children) {
            Object c = variants(child).get("mandatory_cues");
            if (c instanceof List<?> l) {
                for (Object cue : l) {
                    cues.add(str(cue));
                }
            }
        }
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("schema", SCHEMA);
        node.put("kind", kind);
        node.put("depth", depth);
        node.put("ordinal", ordinal);
        node.put("config_sha256", p.configSha256());
        List<Object> childIds = new ArrayList<>();
        List<Object> childHashes = new ArrayList<>();
        for (Map<String, Object> child : children) {
            childIds.add(str(child.get("node_id")));
            childHashes.add(str(child.get("node_hash")));
        }
        node.put("children", childIds);
        node.put("child_hashes", childHashes);
        node.put("source_leaf_ids", leafIds);
        node.put("source_spans", sourceSpans(children));
        node.put("section_path", sharedSection(children));
        node.put("input_bytes", inputBytes);
        node.put("capsule", capsule);
        node.put("capsule_bytes", PyStr.utf8Len(capsule));
        node.put("capsule_sha256", Sha.text(capsule));
        node.put("selected_child_ids", selectedChildIds);
        node.put("omitted_mandatory_child_ids", omittedMandatory);
        Map<String, Object> variants = new LinkedHashMap<>();
        variants.put("summary", capsule);
        variants.putAll(Facets.facets(synthetic));
        variants.put("mandatory_cues", Facets.sortedByLower(cues));
        node.put("variants", variants);
        node.put("summary_receipt_sha256", receipt.get("receipt_sha256"));
        node.put("summary_engine", engine);
        node.put("summary_status", omittedMandatory.isEmpty() ? receipt.get("status") : "BUDGET_CONFLICT");
        node.put("omitted_mandatory", receipt.containsKey("omitted_mandatory") ? receipt.get("omitted_mandatory")
                : new ArrayList<Object>());
        boolean bound = true;
        for (Map<String, Object> child : children) {
            bound &= truthy(child.get("source_bound"));
        }
        node.put("source_bound", bound);
        String hash = JsonOut.shaPrefixed("FLLDCIM_NODE_V1\0", identityPayload(node));
        node.put("node_hash", hash);
        node.put("node_id", hash);
        return node;
    }

    private static List<Object> sharedSection(List<Map<String, Object>> children) {
        if (children.isEmpty()) {
            return new ArrayList<>();
        }
        Object first = children.get(0).get("section_path");
        for (Map<String, Object> child : children) {
            if (!java.util.Objects.equals(child.get("section_path"), first)) {
                return new ArrayList<>();
            }
        }
        return new ArrayList<>(list(children.get(0), "section_path"));
    }

    /** {@code _source_spans(children)}. */
    @SuppressWarnings("unchecked")
    static List<Object> sourceSpans(List<Map<String, Object>> children) {
        List<Map<String, Object>> spans = new ArrayList<>();
        for (Map<String, Object> child : children) {
            for (Object s : list(child, "source_spans")) {
                spans.add(new LinkedHashMap<>((Map<String, Object>) s));
            }
        }
        spans.sort((a, b) -> {
            int c = Long.compare(spanKey(a, "byte_start", "char_start"), spanKey(b, "byte_start", "char_start"));
            if (c == 0) {
                c = Long.compare(spanKey(a, "byte_end", "char_end"), spanKey(b, "byte_end", "char_end"));
            }
            return c != 0 ? c : PyText.compareCodePoints(str(a.getOrDefault("unit_id", "")),
                    str(b.getOrDefault("unit_id", "")));
        });
        return new ArrayList<>(spans);
    }

    /** @return {@code int(row.get(a) or row.get(b) or 0)} */
    private static long spanKey(Map<String, Object> row, String a, String b) {
        Object v = truthy(row.get(a)) ? row.get(a) : truthy(row.get(b)) ? row.get(b) : 0;
        return ((Number) v).longValue();
    }
}

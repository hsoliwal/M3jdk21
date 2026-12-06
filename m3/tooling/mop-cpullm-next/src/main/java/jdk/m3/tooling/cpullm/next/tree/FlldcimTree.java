// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_flldcim_tree.py (_group_leaf_nodes, _build_level, build_tree, choose_projection;
// CONFIG_VERSION 1.1.0); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.tree;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import jdk.m3.tooling.cpullm.next.core.Futures;
import jdk.m3.tooling.cpullm.next.core.JsonOut;
import jdk.m3.tooling.cpullm.next.core.PyStr;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.PyFloat;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Parse-once, content-addressed FLLDCIM summary tree over provided records ({@code records=} mode). */
public final class FlldcimTree {
    /** {@code CONFIG_VERSION}. */
    public static final String CONFIG_VERSION = "1.1.0";

    private FlldcimTree() { }

    /** {@code build_tree} keyword arguments used by {@code cpullm_next}. */
    public record Options(int chunkBytes, int fanout, int keep, double targetRatio, int nodeSummaryBytes, int maxDepth,
            String query, String sourceMode, String summaryPolicy, int ensembleFromDepth) { }

    /** @return the {@code config} block of the tree */
    static Map<String, Object> config(Options o) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("version", CONFIG_VERSION);
        c.put("boundaries", "all");
        c.put("preserve_markers", true);
        c.put("chunk_bytes", o.chunkBytes());
        c.put("fanout", o.fanout());
        c.put("keep", o.keep());
        c.put("target_ratio", o.targetRatio());
        c.put("node_summary_bytes", o.nodeSummaryBytes());
        c.put("max_depth", o.maxDepth());
        c.put("query", o.query());
        c.put("source_mode", o.sourceMode());
        c.put("summary_policy", o.summaryPolicy());
        c.put("ensemble_from_depth", o.ensembleFromDepth());
        return c;
    }

    /**
     * {@code build_tree(text, records=records, ...)} with a cold cache.
     *
     * @param text source identity text
     * @param records provided records (copied and re-sorted as the reference does)
     * @param o options
     * @param cachePath cache file path reported in {@code cache} (or {@code null})
     * @param pool executor for level construction
     * @param workers worker count ({@code <= 1}: sequential, as the reference)
     * @return the tree with {@code cache} appended
     */
    public static Map<String, Object> build(String text, List<Map<String, Object>> records, Options o, String cachePath,
            ExecutorService pool, int workers) {
        if (o.chunkBytes() < 1 || o.fanout() < 2 || o.keep() < 1 || o.nodeSummaryBytes() < 1 || o.maxDepth() < 1) {
            throw new IllegalArgumentException("chunk_bytes/node_summary_bytes/keep/max_depth must be positive and fanout >= 2");
        }
        byte[] sourceRaw = text.getBytes(StandardCharsets.UTF_8);
        String sourceSha = Sha.bytes(sourceRaw);
        Map<String, Object> config = config(o);
        String configSha = Sha.json(config);
        List<Map<String, Object>> boundary = new ArrayList<>(records.size());
        for (Map<String, Object> r : records) {
            boundary.add(new LinkedHashMap<>(r));
        }
        boundary.sort(TreeOrder.BOUNDARY_ORDER);
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("schema", "provided-records");
        plan.put("boundary_modes", List.of("records"));
        plan.put("unit_count", boundary.size());
        plan.put("source_sha256", sourceSha);
        plan.put("input_bytes", sourceRaw.length);
        plan.put("record_root_sha256", Sha.json(boundary));
        List<Callable<Map<String, Object>>> leafTasks = new ArrayList<>();
        int slice = Math.max(1, boundary.size() / Math.max(1, workers * 4));
        List<Map<String, Object>> leaves = new ArrayList<>(boundary.size());
        for (int from = 0; from < boundary.size(); from += slice) {
            int a = from;
            int b = Math.min(boundary.size(), from + slice);
            leafTasks.add(() -> {
                List<Map<String, Object>> part = new ArrayList<>(b - a);
                for (int k = a; k < b; k++) {
                    part.add(TreeNodes.leaf(boundary.get(k), k, configSha));
                }
                Map<String, Object> holder = new LinkedHashMap<>();
                holder.put("part", part);
                return holder;
            });
        }
        for (Map<String, Object> holder : Futures.all(pool, leafTasks)) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> part = (List<Map<String, Object>>) holder.get("part");
            leaves.addAll(part);
        }
        if (leaves.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("unit_id", Sha.text("EMPTY"));
            empty.put("boundary", "empty");
            empty.put("text", "");
            empty.put("raw_text", "");
            empty.put("byte_start", 0);
            empty.put("byte_end", 0);
            empty.put("byte_len", 0);
            empty.put("char_start", 0);
            empty.put("char_end", 0);
            empty.put("raw_sha256", Sha.text(""));
            empty.put("section_path", new ArrayList<Object>());
            leaves.add(TreeNodes.leaf(empty, 0, configSha));
        }
        TreeNodes.Params params = new TreeNodes.Params(configSha, o.query(), o.targetRatio(), o.keep(),
                o.nodeSummaryBytes(), o.summaryPolicy(), o.ensembleFromDepth());
        List<Map<String, Object>> chunks = level(groupLeaves(leaves, o.chunkBytes()), "chunk", 1, params, pool,
                workers);
        List<List<Map<String, Object>>> levels = new ArrayList<>();
        levels.add(leaves);
        levels.add(chunks);
        List<Map<String, Object>> current = chunks;
        int depth = 2;
        while (current.size() > 1 && depth <= o.maxDepth()) {
            List<List<Map<String, Object>>> groups = new ArrayList<>();
            for (int i = 0; i < current.size(); i += o.fanout()) {
                groups.add(current.subList(i, Math.min(current.size(), i + o.fanout())));
            }
            current = level(groups, groups.size() == 1 ? "root" : "branch", depth, params, pool, workers);
            levels.add(current);
            depth++;
        }
        if (current.size() > 1) {
            current = level(List.of(current), "root", depth, params, pool, 1);
            levels.add(current);
        }
        Map<String, Object> root = current.get(0);
        Map<String, Object> nodesById = new LinkedHashMap<>();
        int nodeCount = 0;
        Set<Object> uniqueHashes = new HashSet<>();
        for (List<Map<String, Object>> lvl : levels) {
            for (Map<String, Object> node : lvl) {
                nodesById.put((String) node.get("node_id"), node);
                uniqueHashes.add(node.get("node_hash"));
                nodeCount++;
            }
        }
        StringBuilder merkle = new StringBuilder("FLLDCIM_SOURCE_MERKLE_V1\0");
        for (Map<String, Object> leaf : leaves) {
            merkle.append((String) leaf.get("node_hash"));
        }
        Map<String, Object> stable = new LinkedHashMap<>();
        stable.put("schema", TreeNodes.SCHEMA);
        stable.put("config", config);
        stable.put("config_sha256", configSha);
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("sha256", sourceSha);
        source.put("bytes", sourceRaw.length);
        source.put("chars", PyStr.len(text));
        source.put("mode", o.sourceMode());
        stable.put("source", source);
        stable.put("boundaries", plan);
        stable.put("source_merkle_root", Sha.text(merkle.toString()));
        stable.put("root_id", root.get("node_id"));
        stable.put("root_hash", root.get("node_hash"));
        stable.put("root_summary", root.get("capsule"));
        stable.put("root_summary_sha256", root.get("capsule_sha256"));
        stable.put("root_summary_bytes", root.get("capsule_bytes"));
        stable.put("tree_depth", levels.size() - 1);
        stable.put("leaf_count", leaves.size());
        stable.put("chunk_count", chunks.size());
        stable.put("node_count", nodeCount);
        stable.put("unique_node_count", uniqueHashes.size());
        List<Object> levelCounts = new ArrayList<>();
        List<Object> bottomUp = new ArrayList<>();
        for (List<Map<String, Object>> lvl : levels) {
            levelCounts.add(lvl.size());
            List<Object> ids = new ArrayList<>(lvl.size());
            for (Map<String, Object> node : lvl) {
                ids.add(node.get("node_id"));
            }
            bottomUp.add(ids);
        }
        stable.put("level_counts", levelCounts);
        stable.put("levels_bottom_up", bottomUp);
        stable.put("cpu_model_calls", 0);
        stable.put("worker_invariant_fields", "worker count and cache telemetry excluded from stable identity");
        stable.put("nodes", nodesById);
        stable.put("artifact_sha256", Sha.json(stable));
        Map<String, Object> result = new LinkedHashMap<>(stable);
        Map<String, Object> cache = new LinkedHashMap<>();
        cache.put("status", "MISS");
        cache.put("path", cachePath);
        result.put("cache", cache);
        return result;
    }

    /** {@code _group_leaf_nodes(leaves, chunk_bytes)}. */
    static List<List<Map<String, Object>>> groupLeaves(List<Map<String, Object>> leaves, int chunkBytes) {
        List<List<Map<String, Object>>> groups = new ArrayList<>();
        List<Map<String, Object>> current = new ArrayList<>();
        long used = 0;
        List<Object> currentSection = null;
        for (Map<String, Object> leaf : leaves) {
            long size = Math.max(1, ((Number) leaf.get("input_bytes")).longValue());
            List<Object> section = TreeNodes.list(leaf, "section_path");
            boolean sectionBreak = !current.isEmpty() && currentSection != null && !currentSection.isEmpty()
                    && !section.isEmpty() && !section.equals(currentSection);
            boolean byteBreak = !current.isEmpty() && used + size > chunkBytes;
            if (sectionBreak || byteBreak) {
                groups.add(current);
                current = new ArrayList<>();
                used = 0;
                currentSection = null;
            }
            current.add(leaf);
            used += size;
            if (currentSection == null) {
                currentSection = section;
            }
        }
        if (!current.isEmpty()) {
            groups.add(current);
        }
        return groups;
    }

    private static List<Map<String, Object>> level(List<List<Map<String, Object>>> groups, String kind, int depth,
            TreeNodes.Params params, ExecutorService pool, int workers) {
        List<Callable<Map<String, Object>>> tasks = new ArrayList<>(groups.size());
        for (int ordinal = 0; ordinal < groups.size(); ordinal++) {
            int ord = ordinal;
            List<Map<String, Object>> children = groups.get(ordinal);
            tasks.add(() -> TreeNodes.parent(children, kind, depth, ord, params));
        }
        List<Map<String, Object>> rows;
        if (workers <= 1 || tasks.size() <= 1) {
            rows = new ArrayList<>(tasks.size());
            for (Callable<Map<String, Object>> t : tasks) {
                try {
                    rows.add(t.call());
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        } else {
            rows = new ArrayList<>(Futures.all(pool, tasks));
        }
        rows.sort((a, b) -> {
            int c = Long.compare(((Number) a.get("ordinal")).longValue(), ((Number) b.get("ordinal")).longValue());
            return c != 0 ? c : PyText.compareCodePoints((String) a.get("node_id"), (String) b.get("node_id"));
        });
        return rows;
    }

    /** {@code choose_projection(tree, max_bytes=maxBytes)}. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> project(Map<String, Object> tree, int maxBytes) {
        Map<String, Map<String, Object>> nodes = (Map<String, Map<String, Object>>) tree.get("nodes");
        if (maxBytes < 1) {
            throw new IllegalArgumentException("max_bytes must be >= 1");
        }
        List<String> frontier = new ArrayList<>(List.of((String) tree.get("root_id")));
        while (true) {
            double bestGain = 0;
            int bestSize = 0;
            String bestId = null;
            List<String> bestExpanded = null;
            for (String nodeId : new ArrayList<>(frontier)) {
                Map<String, Object> node = nodes.get(nodeId);
                List<Object> childIds = TreeNodes.list(node, "children");
                if (childIds.isEmpty()) {
                    continue;
                }
                List<String> expanded = new ArrayList<>();
                for (String v : frontier) {
                    if (!v.equals(nodeId)) {
                        expanded.add(v);
                    }
                }
                for (Object c : childIds) {
                    expanded.add((String) c);
                }
                int size = PyStr.utf8Len(render(nodes, expanded));
                if (size > maxBytes) {
                    continue;
                }
                Set<String> childTokens = new LinkedHashSet<>();
                int mandatoryGain = 0;
                for (Object c : childIds) {
                    Map<String, Object> child = nodes.get((String) c);
                    childTokens.addAll(Facets.tokens(TreeNodes.str(child.get("capsule"))));
                    mandatoryGain += TreeNodes.mandatory(child) ? 1 : 0;
                }
                childTokens.removeAll(Facets.tokens(TreeNodes.str(node.get("capsule"))));
                double gain = childTokens.size() + mandatoryGain * 20;
                boolean better = bestId == null || gain > bestGain
                        || gain == bestGain && (size > bestSize
                        || size == bestSize && PyText.compareCodePoints(nodeId, bestId) < 0);
                if (better) {
                    bestGain = gain;
                    bestSize = size;
                    bestId = nodeId;
                    bestExpanded = expanded;
                }
            }
            if (bestId == null) {
                break;
            }
            frontier = bestExpanded;
        }
        String summary = render(nodes, frontier);
        String status = "OK";
        if (PyStr.utf8Len(summary) > maxBytes) {
            summary = PyStr.strip(PyStr.utf8Prefix(summary, maxBytes));
            status = "BUDGET_CONFLICT";
        }
        Set<String> covered = new HashSet<>();
        for (String id : frontier) {
            for (Object leaf : TreeNodes.list(nodes.get(id), "source_leaf_ids")) {
                covered.add(TreeNodes.str(leaf));
            }
        }
        int leafCount = ((Number) tree.getOrDefault("leaf_count", 0)).intValue();
        Map<String, Object> packet = new LinkedHashMap<>();
        packet.put("schema", "synexia.flldcim-projection.v1");
        packet.put("tree_artifact_sha256", tree.get("artifact_sha256"));
        packet.put("root_hash", tree.get("root_hash"));
        packet.put("max_bytes", maxBytes);
        packet.put("status", status);
        packet.put("selected_node_ids", new ArrayList<Object>(frontier));
        packet.put("summary", summary);
        packet.put("summary_bytes", PyStr.utf8Len(summary));
        packet.put("summary_sha256", Sha.text(summary));
        packet.put("covered_leaf_count", covered.size());
        packet.put("total_leaf_count", leafCount);
        packet.put("coverage_ratio", PyFloat.round((double) covered.size() / Math.max(1, leafCount), 6));
        packet.put("cpu_model_calls", 0);
        packet.put("receipt_sha256", JsonOut.sha(packet));
        return packet;
    }

    private static String render(Map<String, Map<String, Object>> nodes, List<String> ids) {
        List<Map<String, Object>> ordered = new ArrayList<>(ids.size());
        for (String id : ids) {
            ordered.add(nodes.get(id));
        }
        ordered.sort(TreeOrder.RENDER_ORDER);
        StringBuilder out = new StringBuilder();
        boolean first = true;
        for (Map<String, Object> node : ordered) {
            String capsule = TreeNodes.str(node.get("capsule"));
            if (!PyText.isBlank(capsule)) {
                if (!first) {
                    out.append('\n');
                }
                out.append(capsule);
                first = false;
            }
        }
        return out.toString();
    }
}

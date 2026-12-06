// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_java_lsem.py (parse_repository, _package_tree); Copyright (c) 2026 Synexia,
// Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.next.lsem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import jdk.m3.tooling.cpullm.next.core.Sha;
import jdk.m3.tooling.cpullm.next.summary.PyText;

/** Repository-level assembly of the Java LSEM receipt: type owners, edges, templates, counts, identities. */
final class JavaRepository {
    private JavaRepository() { }

    @SuppressWarnings("unchecked")
    static Map<String, Object> assemble(Path root, Path cacheDir, List<Map<String, Object>> files) {
        Map<String, Map<String, Object>> typeOwner = new HashMap<>();
        for (Map<String, Object> file : files) {
            String pkg = (String) file.get("package");
            for (Object nameObj : (List<Object>) file.get("declared_types")) {
                String name = (String) nameObj;
                String qualified = pkg.isEmpty() ? name : pkg + "." + name;
                Map<String, Object> owner = owner(file, pkg, name);
                typeOwner.put(qualified, owner);
                typeOwner.putIfAbsent(name, owner(file, pkg, name));
            }
        }
        Map<List<String>, Map<String, Object>> edgeKeyed = new LinkedHashMap<>();
        for (Map<String, Object> file : files) {
            String from = (String) file.get("path");
            for (Object importedObj : (List<Object>) file.get("imports")) {
                String target = (String) ((Map<String, Object>) importedObj).get("name");
                Map<String, Object> owner = typeOwner.get(target);
                if (owner == null) {
                    int dot = target.lastIndexOf('.');
                    owner = typeOwner.get(dot < 0 ? target : target.substring(dot + 1));
                }
                String to = owner != null ? (String) owner.get("path") : target;
                edgeKeyed.put(List.of("import", from, to), edge("import", from, to, owner != null));
            }
            for (Object refObj : (List<Object>) file.get("referenced_types")) {
                Map<String, Object> owner = typeOwner.get(((Map<String, Object>) refObj).get("name"));
                if (owner != null && !owner.get("path").equals(from)) {
                    String to = (String) owner.get("path");
                    edgeKeyed.put(List.of("type_reference", from, to), edge("type_reference", from, to, true));
                }
            }
        }
        List<List<String>> edgeKeys = new ArrayList<>(edgeKeyed.keySet());
        edgeKeys.sort(JavaRepository::compareKeys);
        List<Object> edges = new ArrayList<>();
        for (List<String> key : edgeKeys) {
            edges.add(edgeKeyed.get(key));
        }
        Map<List<String>, Integer> templateCounts = new LinkedHashMap<>();
        Map<List<String>, Object> templateExamples = new HashMap<>();
        for (Map<String, Object> file : files) {
            for (Object rowObj : (List<Object>) file.get("template_catalog")) {
                Map<String, Object> row = (Map<String, Object>) rowObj;
                List<String> key = List.of((String) row.get("kind"), (String) row.get("template"),
                        (String) row.get("regex_seed"));
                templateCounts.merge(key, ((Number) row.get("count")).intValue(), Integer::sum);
                templateExamples.putIfAbsent(key, row.get("example"));
            }
        }
        List<Object> templates = JavaLsem.catalogRows(templateCounts, templateExamples);
        Map<String, Object> repository = new LinkedHashMap<>();
        repository.put("schema", JavaLsem.REPOSITORY_SCHEMA);
        repository.put("parser_version", JavaLsem.PARSER_VERSION);
        repository.put("root", root.toString());
        Map<String, Object> cache = new LinkedHashMap<>();
        cache.put("path", cacheDir.toString());
        cache.put("hits", 0);
        cache.put("misses", files.size());
        cache.put("parse_once", true);
        repository.put("cache", cache);
        repository.put("counts", counts(files, templates.size(), edges.size()));
        repository.put("packages", packageTree(files));
        repository.put("edges", edges);
        repository.put("template_catalog", templates);
        repository.put("files", new ArrayList<Object>(files));
        List<Object> identity = new ArrayList<>();
        for (Map<String, Object> file : files) {
            identity.add(List.of(file.get("path"), file.get("source_sha256"), file.get("skeleton_sha256")));
        }
        repository.put("repository_root_sha256", Sha.json(identity));
        repository.put("receipt_sha256", Sha.json(repository));
        return repository;
    }

    private static int compareKeys(List<String> a, List<String> b) {
        for (int i = 0; i < 3; i++) {
            int c = PyText.compareCodePoints(a.get(i), b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    private static Map<String, Object> owner(Map<String, Object> file, String pkg, String name) {
        Map<String, Object> owner = new LinkedHashMap<>();
        owner.put("path", file.get("path"));
        owner.put("package", pkg);
        owner.put("name", name);
        return owner;
    }

    private static Map<String, Object> edge(String kind, String from, String to, boolean resolved) {
        Map<String, Object> edge = new LinkedHashMap<>();
        edge.put("kind", kind);
        edge.put("from", from);
        edge.put("to", to);
        edge.put("resolved", resolved);
        return edge;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> counts(List<Map<String, Object>> files, int templates, int edges) {
        Set<String> packages = new LinkedHashSet<>();
        long[] sums = new long[6];
        String[] keys = {"types", "members", "methods", "fields", "calls", "diagnostics"};
        for (Map<String, Object> file : files) {
            String pkg = (String) file.get("package");
            packages.add(pkg == null || pkg.isEmpty() ? "<default>" : pkg);
            Map<String, Object> c = (Map<String, Object>) file.get("counts");
            for (int i = 0; i < keys.length; i++) {
                sums[i] += ((Number) c.get(keys[i])).longValue();
            }
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("files", files.size());
        counts.put("packages", packages.size());
        for (int i = 0; i < keys.length; i++) {
            counts.put(keys[i], sums[i]);
        }
        counts.put("templates", templates);
        counts.put("edges", edges);
        return counts;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> packageTree(List<Map<String, Object>> files) {
        Map<String, List<Map<String, Object>>> packages = new TreeMap<>(PyText.CODE_POINT_ORDER);
        for (Map<String, Object> file : files) {
            String pkg = (String) file.get("package");
            packages.computeIfAbsent(pkg == null || pkg.isEmpty() ? "<default>" : pkg, k -> new ArrayList<>()).add(file);
        }
        List<Object> out = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : packages.entrySet()) {
            List<Map<String, Object>> packageFiles = new ArrayList<>(e.getValue());
            packageFiles.sort((a, b) -> PyText.compareCodePoints((String) a.get("path"), (String) b.get("path")));
            List<Object> rows = new ArrayList<>();
            for (Map<String, Object> file : packageFiles) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("path", file.get("path"));
                row.put("skeleton_sha256", file.get("skeleton_sha256"));
                row.put("declared_types", file.get("declared_types"));
                row.put("counts", file.get("counts"));
                rows.add(row);
            }
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("package", e.getKey());
            entry.put("files", rows);
            out.add(entry);
        }
        return out;
    }
}

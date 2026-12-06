/*
 * SPDX-License-Identifier: Apache-2.0
 */
package jdk.m3.tooling.logsearch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Read-only CPU evidence joined into the code index, all keyed by the mop2 logical path
 * ({@code m3jdk21/...}, {@code synexia/...}): MANIFEST (corpus_class, module, git blob), ATOM_HASHES
 * (atoms with lines and plane hashes), CLUSTERS (plane cluster ids per atom), census RULES + hits,
 * type-specialization families and Spp REGEN_PROOF rows.
 */
final class CodeEvidence {
    record FileMeta(String path, String corpus, String area, String module, String corpusClass, String gitBlob,
                    int atoms) {
    }

    record Atom(String path, String kind, String symbol, int tokens, String exact, int line, int endLine) {
        String key() {
            return path + "#" + symbol;
        }
    }

    record Rule(String id, String category, String name, String canonical) {
    }

    record Hit(int line, String rule) {
    }

    record Family(String id, int variants, String methodKey, int params, String repSymbol) {
    }

    record Regen(String family, String type, String identical, String template) {
    }

    /** One lint diagnostic of the all-errors census (path made logical: m3jdk21/ + file). */
    record Diag(String module, String path, int line, int column, String kind, String key, String category,
                String message, String firstParty, String cls, String doclintKey, String counted) {
    }

    final List<FileMeta> files;
    final Map<String, List<Atom>> atoms;
    final Map<String, String[]> clusters = new ConcurrentHashMap<>();
    final Map<String, Integer> clusterSize = new ConcurrentHashMap<>();
    final Map<String, Rule> rules;
    final Map<String, List<Hit>> hits;
    final Map<String, List<Family>> families;
    final Map<String, Regen> regen;
    final Map<String, List<Diag>> diags;

    CodeEvidence(Map<String, String> o) throws IOException {
        files = lines(o.get("manifest")).filter(l -> !l.startsWith("path\t")).map(l -> l.split("\t", -1))
                .map(c -> new FileMeta(c[0], c[1], c[2], c[3], c[4], c[7], Integer.parseInt(c[8]))).toList();
        atoms = lines(o.get("atoms")).parallel().filter(l -> !l.startsWith("path\t")).map(l -> l.split("\t", -1))
                .map(c -> new Atom(c[0], c[1], c[2], Integer.parseInt(c[3]), c[4], Integer.parseInt(c[8]),
                        Integer.parseInt(c[9]))).collect(Collectors.groupingByConcurrent(Atom::path));
        lines(o.get("clusters")).parallel().filter(l -> !l.startsWith("plane\t")).forEach(this::cluster);
        rules = lines(o.get("rules")).filter(l -> !l.startsWith("id\t")).map(l -> l.split("\t", -1))
                .map(c -> new Rule(c[0], c[1], c[2], c[4])).collect(Collectors.toMap(Rule::id, Function.identity()));
        hits = rules.keySet().stream().flatMap(id -> hits(Path.of(o.get("hits"), id + ".txt"), id))
                .collect(Collectors.groupingBy(e -> e.getKey(), Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        families = lines(o.get("families")).map(l -> l.split("\t", -1)).filter(c -> c.length >= 5).map(CodeEvidence::family)
                .collect(Collectors.groupingBy(e -> e.getKey(), Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
        regen = Arrays.stream(o.get("regen").split(";")).flatMap(CodeEvidence::regenRows)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
        diags = !o.containsKey("diagnostics") ? Map.of() : lines(o.get("diagnostics")).filter(l -> !l.startsWith("module\t"))
                .map(l -> l.split("\t", -1)).filter(c -> c.length >= 15).map(CodeEvidence::diag)
                .collect(Collectors.groupingBy(Diag::path));
    }

    private static Stream<String> lines(String file) {
        try {
            return Files.lines(Path.of(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void cluster(String line) {
        String[] c = line.split("\t", -1);
        int plane = CodeSchema.PLANES.indexOf(c[0]);
        String id = c[0] + "-" + c[1];
        clusterSize.put(id, Integer.parseInt(c[3]));
        Arrays.stream(c[5].split("\\|")).forEach(m -> clusters.computeIfAbsent(m, k -> new String[4])[plane] = id);
    }

    private static Stream<Map.Entry<String, Hit>> hits(Path file, String rule) {
        if (!Files.exists(file)) {
            return Stream.empty();
        }
        return lines(file.toString()).map(l -> l.strip()).filter(l -> l.lastIndexOf(':') > 0).flatMap(l -> {
            String line = l.substring(l.lastIndexOf(':') + 1);
            return line.chars().allMatch(Character::isDigit) && !line.isEmpty()
                    ? Stream.of(Map.entry("m3jdk21/" + l.substring(0, l.lastIndexOf(':')),
                    new Hit(Integer.parseInt(line), rule))) : Stream.empty();
        });
    }

    private static Map.Entry<String, Family> family(String[] c) {
        String atom = c[4];
        String path = "m3jdk21/" + atom.substring(0, atom.indexOf('#'));
        String symbol = atom.substring(atom.indexOf('#') + 1);
        String methodKey = symbol.substring(0, symbol.indexOf('('));
        String simple = methodKey.substring(methodKey.lastIndexOf('.') + 1);
        return Map.entry(path, new Family(c[3] + "." + simple, Integer.parseInt(c[1]), methodKey, params(symbol), symbol));
    }

    /** Number of top-level parameters of {@code Owner.name(T1,Map<K,V>,...)}. */
    static int params(String symbol) {
        String p = symbol.substring(symbol.indexOf('(') + 1, symbol.lastIndexOf(')'));
        int[] depth = {0};
        return p.isBlank() ? 0 : 1 + (int) p.chars().filter(ch -> {
            depth[0] += ch == '<' ? 1 : ch == '>' ? -1 : 0;
            return ch == ',' && depth[0] == 0;
        }).count();
    }

    private static Diag diag(String[] c) {
        String path = "-".equals(c[1]) || c[1].isEmpty() ? "-" : "m3jdk21/" + c[1].replace('\\', '/');
        return new Diag(c[0], path, num(c[2]), num(c[3]), c[4], c[5], c[6], c[7], c[8], c[9], c[11], c[14]);
    }

    private static int num(String v) {
        return !v.isEmpty() && v.length() <= 9 && v.chars().allMatch(Character::isDigit) ? Integer.parseInt(v) : -1;
    }

    private static Stream<Map.Entry<String, Regen>> regenRows(String file) {
        return lines(file).filter(l -> !l.startsWith("family\t")).map(l -> l.split("\t", -1)).filter(c -> c.length > 7)
                .map(c -> Map.entry("m3jdk21/src/" + c[7], new Regen(c[0], c[1], c[4], c[6])));
    }
}

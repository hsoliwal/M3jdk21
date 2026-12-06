// SPDX-License-Identifier: Apache-2.0
// Translated from cpu_hybrid_rerank.py (_load_aliases, _compile_alias_trie, _extract_concepts,
// _validate_sha256); Copyright (c) 2026 Synexia, Hitesh Soliwal and others.
package jdk.m3.tooling.cpullm.text;

import java.math.BigDecimal;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The pinned concept-alias registry: a strictly sorted, SHA-256 pinned TSV of
 * {@code concept_id<TAB>alias<TAB>weight} rows, compiled into a token trie for longest-match extraction.
 */
final class ConceptAliases {
    /**
     * One registry row.
     *
     * @param conceptId concept id ({@code [a-z0-9_]+})
     * @param aliasText canonical alias text
     * @param tokens alias tokens
     * @param weight weight in (0, 1]
     */
    record Alias(String conceptId, String aliasText, List<String> tokens, BigDecimal weight) { }

    private static final Comparator<Alias> TERMINAL_ORDER = Comparator.<Alias, BigDecimal>comparing(Alias::weight)
            .reversed().thenComparing(Alias::conceptId, PyText.CODE_POINT_ORDER)
            .thenComparing(Alias::aliasText, PyText.CODE_POINT_ORDER);

    private ConceptAliases() { }

    /** {@code _validate_sha256}: casefolded, then exactly 64 lowercase hex digits. */
    static String validateSha256(String value, String field) {
        String n = PyUnicode.casefold(value);
        if (!n.matches("[0-9a-f]{64}")) {
            throw PyException.valueError(field + " must be 64 lowercase hexadecimal characters");
        }
        return n;
    }

    /** {@code _load_aliases(path, expected_sha256)} over the registry bytes. */
    static List<Alias> load(byte[] raw, String expectedSha256) {
        String actual = PyStrings.sha256(raw);
        if (!actual.equals(expectedSha256)) {
            throw new PyException("AliasRegistryError", "concept alias SHA-256 mismatch: expected "
                    + expectedSha256 + ", got " + actual);
        }
        String text;
        try {
            text = PyIO.decode(raw, PyIO.Errors.STRICT);
        } catch (CharacterCodingException e) {
            throw new PyException("AliasRegistryError", "concept alias registry is not strict UTF-8");
        }
        List<Alias> aliases = new ArrayList<>();
        String prevConcept = null;
        String prevAlias = null;
        Set<List<String>> seen = new HashSet<>();
        List<String> lines = PyText.splitlines(text, false);
        for (int n = 1; n <= lines.size(); n++) {
            String line = lines.get(n - 1);
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            List<String> parts = PyText.split(line, "\t");
            if (parts.size() != 3) {
                throw registry(n, "expected concept_id<TAB>alias<TAB>weight");
            }
            String conceptId = parts.get(0);
            String aliasText = parts.get(1);
            if (!conceptId.matches("[a-z0-9_]+")) {
                throw registry(n, "invalid concept_id");
            }
            List<String> tokens = HybridReranker.tokens(aliasText);
            if (tokens.isEmpty() || !aliasText.equals(String.join(" ", tokens))) {
                throw registry(n, "alias must already be canonical token text");
            }
            if (prevConcept != null && compareKey(conceptId, aliasText, prevConcept, prevAlias) <= 0) {
                throw registry(n, "registry rows are not strictly sorted");
            }
            if (!seen.add(List.of(conceptId, aliasText))) {
                throw registry(n, "duplicate concept alias");
            }
            BigDecimal weight;
            try {
                weight = PyDecimal.parseFinite(parts.get(2));
            } catch (NumberFormatException e) {
                throw PyException.valueError("line " + n + " weight must be a finite decimal");
            }
            if (!(weight.signum() > 0 && weight.compareTo(BigDecimal.ONE) <= 0)) {
                throw registry(n, "weight must be in (0, 1]");
            }
            aliases.add(new Alias(conceptId, aliasText, tokens, weight));
            prevConcept = conceptId;
            prevAlias = aliasText;
        }
        if (aliases.isEmpty()) {
            throw new PyException("AliasRegistryError", "concept alias registry contains no aliases");
        }
        return aliases;
    }

    private static int compareKey(String c1, String a1, String c2, String a2) {
        int c = PyText.compareCodePoints(c1, c2);
        return c != 0 ? c : PyText.compareCodePoints(a1, a2);
    }

    private static PyException registry(int line, String message) {
        return new PyException("AliasRegistryError", "line " + line + ": " + message);
    }

    /** {@code _compile_alias_trie}. */
    static Trie compile(List<Alias> aliases) {
        Trie root = new Trie();
        for (Alias a : aliases) {
            Trie node = root;
            for (String t : a.tokens()) {
                node = node.children.computeIfAbsent(t, k -> new Trie());
            }
            node.terminals.add(a);
        }
        root.sortTerminals();
        return root;
    }

    /** Alias trie node. */
    static final class Trie {
        private final Map<String, Trie> children = new HashMap<>();
        private final List<Alias> terminals = new ArrayList<>();

        private void sortTerminals() {
            terminals.sort(TERMINAL_ORDER);
            children.values().forEach(Trie::sortTerminals);
        }

        /**
         * {@code _extract_concepts}: greedy left-to-right longest match; among matches the longest span, then
         * the highest weight, then the smallest concept id and alias text.
         *
         * @param tokens text tokens
         * @return sorted unique {@code __concept__:<id>} atoms
         */
        List<String> extract(List<String> tokens) {
            TreeSet<String> found = new TreeSet<>(PyText.CODE_POINT_ORDER);
            int start = 0;
            while (start < tokens.size()) {
                Trie node = this;
                Alias winner = null;
                int winnerSpan = 0;
                for (int end = start; end < tokens.size(); end++) {
                    node = node.children.get(tokens.get(end));
                    if (node == null) {
                        break;
                    }
                    for (Alias a : node.terminals) {
                        int span = end + 1 - start;
                        if (winner == null || span > winnerSpan
                                || span == winnerSpan && TERMINAL_ORDER.compare(a, winner) < 0) {
                            winner = a;
                            winnerSpan = span;
                        }
                    }
                }
                if (winner == null) {
                    start++;
                    continue;
                }
                found.add("__concept__:" + winner.conceptId());
                start += winnerSpan;
            }
            return List.copyOf(found);
        }
    }
}

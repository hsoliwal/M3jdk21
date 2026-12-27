/*
 * Copyright (c) 2026, Hitesh Soliwal and Contributors to the Synexia Project.
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary PrimitiveTrie refuses a suffix allocation without publishing partial nodes or edges
 * @modules jdk.m3.collections/jdk.m3.algorithm
 * @run main/othervm -Xmx32m -XX:+UseSerialGC PrimitiveTrieSuffixAdmissionTest
 */
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import jdk.m3.algorithm.PrimitiveTrie;

public final class PrimitiveTrieSuffixAdmissionTest {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        PrimitiveTrie trie = new PrimitiveTrie();
        trie.add("keep");
        trie.add("kernel");
        trie.add("");
        trie.add("keep");
        int beforeNodes = trie.nodeCount();
        int beforeEdges = trie.edgeCount();
        // Allocate the argument first. Its compact string is about 3 MB; the five
        // primitive lanes required by a four-million-slot trie exceed the 32 MB heap.
        String oversized = "z".repeat(3_000_000);
        boolean refused = false;
        try {
            trie.add(oversized);
        } catch (OutOfMemoryError expected) {
            refused = true;
        }
        check(refused, "test did not exercise allocation refusal");
        check(trie.nodeCount() == beforeNodes, "refusal leaked nodes");
        check(trie.edgeCount() == beforeEdges, "refusal leaked edges");
        check(!trie.hasPrefix("z"), "refusal published a partial prefix");
        check(trie.contains("keep") && trie.contains("kernel") && trie.contains(""),
                "refusal damaged existing values");
        check(trie.longestStoredPrefixLength("keepx") == 4, "refusal changed prefix");
        oversized = "keep" + oversized;
        refused = false;
        try {
            trie.add(oversized);
        } catch (OutOfMemoryError expected) {
            refused = true;
        }
        check(refused && trie.nodeCount() == beforeNodes && trie.edgeCount() == beforeEdges,
                "shared-prefix refusal leaked nodes or edges");
        check(!trie.hasPrefix("keepz"), "shared-prefix refusal published a child");
        trie.add("z");
        check(trie.contains("z"), "retry did not publish");
        check(trie.nodeCount() == beforeNodes + 1 && trie.edgeCount() == beforeEdges + 1,
                "retry counts incorrect");

        Set<String> values = new HashSet<>(Set.of("", "keep", "kernel", "z"));
        Set<String> prefixes = new HashSet<>();
        for (String s : values) for (int i = 0; i <= s.length(); i++) {
            prefixes.add(s.substring(0, i));
        }
        for (String s : new String[] {"\uD83D", "\uD83D\uDE00", "\uDC00", "a\u0000b"}) {
            trie.add(s);
            values.add(s);
            for (int i = 0; i <= s.length(); i++) prefixes.add(s.substring(0, i));
            check(trie.contains(s), "UTF-16 membership");
        }
        Random random = new Random(83921L);
        for (int trial = 0; trial < 5_000; trial++) {
            StringBuilder builder = new StringBuilder();
            for (int i = random.nextInt(10); i > 0; i--) {
                builder.append((char) ('a' + random.nextInt(8)));
            }
            String s = builder.toString();
            if (random.nextBoolean()) {
                trie.add(s);
                values.add(s);
                for (int i = 0; i <= s.length(); i++) prefixes.add(s.substring(0, i));
            }
            check(trie.contains(s) == values.contains(s), "membership " + trial);
            check(trie.hasPrefix(s) == prefixes.contains(s), "prefix " + trial);
            int best = -1;
            for (int i = 0; i <= s.length(); i++) {
                if (values.contains(s.substring(0, i))) best = i;
            }
            check(trie.longestStoredPrefixLength(s) == best, "longest prefix " + trial);
            check(trie.nodeCount() == prefixes.size(), "logical nodes " + trial);
            check(trie.edgeCount() == prefixes.size() - 1, "logical edges " + trial);
        }
        System.out.println("M3_TRIE_SUFFIX_ADMISSION_PASS checks=" + checks);
    }
}

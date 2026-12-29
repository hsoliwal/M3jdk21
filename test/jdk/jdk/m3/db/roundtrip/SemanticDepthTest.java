/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */
/*
 * @test
 * @summary A semantic index can be as deep as memory allows, a cycle is still refused, and a
 *          feature with an unpaired surrogate has its own fingerprint
 * @modules java.base/jdk.m3.db
 * @run main SemanticDepthTest
 */

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jdk.m3.db.SemanticEdge;
import jdk.m3.db.SemanticFingerprint;
import jdk.m3.db.SemanticIndex;
import jdk.m3.db.SemanticKind;
import jdk.m3.db.SemanticNode;

public final class SemanticDepthTest {
    private static final SemanticKind KIND = SemanticKind.FILE;
    private static final int DEPTH = 50_000;

    private SemanticDepthTest() { }

    public static void main(String[] args) {
        chain();
        sharedChild();
        cycles();
        features();
    }

    /** Each node gets the fingerprint composed of the one below it. */
    private static void chain() {
        for (int depth : new int[] {1, 2, 3, DEPTH}) {
            SemanticIndex index = index(depth, edges(depth));
            SemanticFingerprint below = index.require(id(depth - 1)).fingerprint();
            for (int i = depth - 2; i >= 0; i--) {
                SemanticNode node = index.require(id(i));
                below = SemanticFingerprint.compose(node.kind() + ":" + node.semanticKey(),
                        List.of(new SemanticFingerprint.Component("NEXT", below)));
                if (!below.equals(node.fingerprint())) {
                    throw new AssertionError("node " + i + " of " + depth);
                }
            }
        }
    }

    /** Two parents of one child, met again after it was composed. */
    private static void sharedChild() {
        SemanticIndex index = index(4, List.of(edge(0, 1), edge(0, 2, 1), edge(1, 3), edge(2, 3)));
        SemanticFingerprint leaf = index.require(id(3)).fingerprint();
        List<SemanticFingerprint.Component> parents = new ArrayList<>();
        for (int i = 1; i <= 2; i++) {
            SemanticFingerprint composed = SemanticFingerprint.compose(KIND + ":k" + i,
                    List.of(new SemanticFingerprint.Component("NEXT", leaf)));
            if (!composed.equals(index.require(id(i)).fingerprint())) {
                throw new AssertionError("parent " + i);
            }
            parents.add(new SemanticFingerprint.Component("NEXT", composed));
        }
        SemanticFingerprint root = index.require(id(0)).fingerprint();
        if (!root.equals(SemanticFingerprint.compose(KIND + ":k0", parents))) {
            throw new AssertionError("root");
        }
    }

    private static void cycles() {
        for (int depth : new int[] {2, 3, DEPTH}) {
            for (int back : new int[] {0, depth / 2}) {
                if (back == depth - 1) continue;
                List<SemanticEdge> edges = edges(depth);
                edges.add(edge(depth - 1, back));
                try {
                    index(depth, edges);
                } catch (IllegalArgumentException expected) {
                    if (!expected.getMessage().startsWith("cyclic semantic composition at ")) {
                        throw expected;
                    }
                    continue;
                }
                throw new AssertionError("cycle of " + depth + " back to " + back);
            }
        }
    }

    private static void features() {
        List<String> texts = List.of("?", "\ud800", "\udc00", "a?", "a\ud800", "\u00ff", "\u00e9");
        Set<String> seen = new HashSet<>();
        for (String text : texts) {
            SemanticFingerprint f =
                    SemanticFingerprint.leaf("ATOM", List.of(text), List.of(text), "x");
            if (!seen.add("structure " + f.structuralSha256())
                    || !seen.add("structure " + f.structuralHash64())
                    || !seen.add("logic " + f.logicSha256())
                    || !seen.add("logic " + f.logicHash64())) {
                throw new AssertionError("text " + texts.indexOf(text) + " has no own hash");
            }
        }
        // The values before ill-formed text got its own ones.
        SemanticFingerprint f = SemanticFingerprint.leaf(
                "ATOM", List.of("\u00e9"), List.of("\ud83d\ude00"), "x");
        String all = f.structuralSha256().substring(0, 16) + ' ' + f.logicSha256().substring(0, 16)
                + ' ' + Long.toHexString(f.structuralHash64())
                + ' ' + Long.toHexString(f.logicHash64())
                + ' ' + Long.toHexString(f.simHash64());
        if (!all.equals("a58a0407dc015aa6 d3fb3d03a721ca78 4f55e8bab1cae65b b806a508f672d5d5 "
                + "18b6efb490dc3f4a")) throw new AssertionError(all);
    }

    private static List<SemanticEdge> edges(int depth) {
        List<SemanticEdge> edges = new ArrayList<>();
        for (int i = 1; i < depth; i++) edges.add(edge(i - 1, i));
        return edges;
    }

    private static SemanticEdge edge(int parent, int child) {
        return edge(parent, child, 0);
    }

    private static SemanticEdge edge(int parent, int child, int ordinal) {
        return new SemanticEdge(id(parent), id(child), "NEXT", ordinal);
    }

    private static String id(int number) {
        return SemanticIndex.nodeId(KIND, "k" + number);
    }

    private static SemanticIndex index(int size, List<SemanticEdge> edges) {
        SemanticFingerprint leaf =
                SemanticFingerprint.leaf("ATOM", List.of("node"), List.of("logic"), "x");
        List<SemanticNode> nodes = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            nodes.add(new SemanticNode(id(i), KIND, "k" + i, "path", "symbol", leaf));
        }
        return SemanticIndex.of(nodes, edges);
    }
}

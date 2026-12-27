// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0
package jdk.m3.algorithm;

import java.util.Arrays;
import java.util.Objects;

/**
 * UTF-16 code-unit trie using primitive adjacency arrays instead of one object/map per node.
 *
 * <p>Edges are stored as linked primitive records. This favors compact deterministic storage
 * and simple serialization over hash-table lookup at each node.</p>
 */
//FLLDCIM: RELOCATE - donor blob 0a6ffb762d2e at commit 3385d79a2968 (repository, path, URL and digests: m3/algorithms/recipe/algorithm-extras-20261106/PROVENANCE.tsv); recipe m3/algorithms/recipe/algorithm-extras-20261106/relocate.py v1
public final class PrimitiveTrie {
    private int[] firstEdge;
    private boolean[] terminal;
    private char[] edgeLabel;
    private int[] edgeTarget;
    private int[] edgeNext;
    private int nodes = 1;
    private int edges;

    public PrimitiveTrie() {
        firstEdge = new int[16];
        Arrays.fill(firstEdge, -1);
        terminal = new boolean[16];
        edgeLabel = new char[32];
        edgeTarget = new int[32];
        edgeNext = new int[32];
    }

    public int nodeCount() { return nodes; }
    public int edgeCount() { return edges; }

    public void add(String value) {
        Objects.requireNonNull(value, "value");
        int node = 0;
        int index = 0;
        for (; index < value.length(); index++) {
            int edge = findEdge(node, value.charAt(index));
            if (edge < 0) break;
            node = edgeTarget[edge];
        }
        // A missing edge implies that the entire remaining suffix is new.
        // Reserve every lane before creating any observable nodes or edges.
        reserve(value.length() - index);
        for (; index < value.length(); index++) {
            int target = newNode();
            int edge = newEdge(value.charAt(index), target, firstEdge[node]);
            firstEdge[node] = edge;
            node = target;
        }
        terminal[node] = true;
    }

    public boolean contains(String value) {
        int node = findNode(value);
        return node >= 0 && terminal[node];
    }

    public boolean hasPrefix(String prefix) {
        return findNode(prefix) >= 0;
    }

    public int longestStoredPrefixLength(String value) {
        Objects.requireNonNull(value, "value");
        int node = 0;
        int best = terminal[0] ? 0 : -1;
        for (int index = 0; index < value.length(); index++) {
            int edge = findEdge(node, value.charAt(index));
            if (edge < 0) break;
            node = edgeTarget[edge];
            if (terminal[node]) best = index + 1;
        }
        return best;
    }

    private int findNode(String value) {
        Objects.requireNonNull(value, "value");
        int node = 0;
        for (int index = 0; index < value.length(); index++) {
            int edge = findEdge(node, value.charAt(index));
            if (edge < 0) return -1;
            node = edgeTarget[edge];
        }
        return node;
    }

    private int findEdge(int node, char label) {
        for (int edge = firstEdge[node]; edge >= 0; edge = edgeNext[edge]) {
            if (edgeLabel[edge] == label) return edge;
        }
        return -1;
    }

    private void reserve(int suffixLength) {
        int neededNodes = Math.addExact(nodes, suffixLength);
        int neededEdges = Math.addExact(edges, suffixLength);
        if (neededNodes <= firstEdge.length && neededEdges <= edgeLabel.length) return;
        int[] newFirstEdge = firstEdge;
        boolean[] newTerminal = terminal;
        char[] newLabel = edgeLabel;
        int[] newTarget = edgeTarget;
        int[] newNext = edgeNext;
        if (neededNodes > firstEdge.length) {
            int old = firstEdge.length;
            int capacity = grownCapacity(old, neededNodes);
            newTerminal = Arrays.copyOf(terminal, capacity);
            newFirstEdge = Arrays.copyOf(firstEdge, capacity);
            Arrays.fill(newFirstEdge, old, capacity, -1);
        }
        if (neededEdges > edgeLabel.length) {
            int capacity = grownCapacity(edgeLabel.length, neededEdges);
            newTarget = Arrays.copyOf(edgeTarget, capacity);
            newNext = Arrays.copyOf(edgeNext, capacity);
            newLabel = Arrays.copyOf(edgeLabel, capacity);
        }
        // All five lane allocations succeeded. Publish the capacity transaction.
        terminal = newTerminal;
        firstEdge = newFirstEdge;
        edgeTarget = newTarget;
        edgeNext = newNext;
        edgeLabel = newLabel;
    }

    private static int grownCapacity(int current, int needed) {
        // Retain geometric growth, without signed overflow on the last doubling.
        long capacity = current;
        while (capacity < needed) capacity = Math.min(Integer.MAX_VALUE, capacity * 2);
        return (int) capacity;
    }

    private int newNode() {
        firstEdge[nodes] = -1;
        return nodes++;
    }

    private int newEdge(char label, int target, int next) {
        int edge = edges++;
        edgeLabel[edge] = label;
        edgeTarget[edge] = target;
        edgeNext[edge] = next;
        return edge;
    }
}

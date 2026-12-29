/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary The depth-first walk of a relation graph visits a node's descendants before its other
 *          neighbours, and a link that closes a long parent chain to a loop is refused
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main GraphWalkTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import jdk.internal.m3.paradigm.context.AbstractContextKernel;
import jdk.internal.m3.paradigm.context.CsrRelations;
import jdk.internal.m3.paradigm.context.IContextKernel.ContextMeta;
import jdk.internal.m3.paradigm.context.IContextKernel.IContextNode;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextId;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextSummary;

public class GraphWalkTest {
    private record Node(ContextId id) implements IContextNode {
        @Override
        public ContextMeta meta() {
            return null;
        }

        @Override
        public void accept(String eventType, String payload) { }

        @Override
        public List<String> history() {
            return List.of();
        }

        @Override
        public List<String> history(int limit) {
            return List.of();
        }

        @Override
        public void snapshot(ContextSummary summary) { }

        @Override
        public Optional<ContextSummary> loadSnapshot() {
            return Optional.empty();
        }

        @Override
        public void flush() { }

        @Override
        public boolean isLoaded() {
            return true;
        }
    }

    private static final class Kernel extends AbstractContextKernel {
        private final Map<UUID, UUID> parents = new HashMap<>();

        Kernel() {
            super(null);
        }

        @Override
        protected IContextNode doCreate(String component) {
            throw new UnsupportedOperationException();
        }

        @Override
        protected IContextNode doFork(UUID parentId, String component) {
            throw new UnsupportedOperationException();
        }

        @Override
        protected Optional<IContextNode> doLoad(UUID id) {
            return parents.containsKey(id)
                    ? Optional.of(new Node(new ContextId(id, parents.get(id), "c")))
                    : Optional.empty();
        }

        @Override
        protected void doLink(UUID childId, UUID newParentId) {
            parents.put(childId, newParentId);
        }

        @Override
        protected List<IContextNode> doChildren(UUID parentId) {
            return List.of();
        }

        @Override
        protected boolean doDelete(UUID id) {
            return false;
        }
    }

    public static void main(String[] args) {
        walk(4, new int[] {0, 0, 0, 1}, new int[] {1, 2, 3, 3}, new byte[4]);
        walk(1, new int[0], new int[0], new byte[0]);
        Random random = new Random(18);
        for (int round = 0; round < 300; round++) {
            int nodes = 1 + random.nextInt(9);
            int edges = random.nextInt(20);
            byte[] kinds = new byte[edges];
            for (int i = 0; i < edges; i++) kinds[i] = (byte) random.nextInt(3);
            walk(nodes, random.ints(edges, 0, nodes).toArray(),
                    random.ints(edges, 0, nodes).toArray(), kinds);
        }

        Kernel kernel = new Kernel();
        UUID[] chain = new UUID[2500];
        for (int i = 0; i < chain.length; i++) {
            chain[i] = new UUID(18, i);
            kernel.link(chain[i], i == 0 ? null : chain[i - 1]);
        }
        check(!kernel.wouldCreateLoop(new UUID(19, 0), chain[2499]), "a new leaf");
        for (int length : new int[] {1, 2, 999, 1000, 1001, 2499}) {
            try {
                kernel.link(chain[0], chain[length]);
                throw new AssertionError("accepted a loop over " + length + " links");
            } catch (IllegalArgumentException expected) {
                // The chain would have no root.
            }
        }
        // Data that loops already must not make the check run for ever.
        kernel.parents.put(chain[0], chain[2499]);
        check(!kernel.wouldCreateLoop(new UUID(19, 0), chain[7]), "a damaged chain");
    }

    private static void walk(int nodes, int[] from, int[] to, byte[] kinds) {
        CsrRelations graph = CsrRelations.of(nodes, from, to, kinds);
        for (long allowed : new long[] {0b001, 0b101, 0b111}) {
            for (int start = 0; start < nodes; start++) {
                List<Integer> wanted = new ArrayList<>();
                visit(start, from, to, kinds, allowed, wanted);
                int[] got = graph.depthFirst(start, allowed, nodes);
                check(wanted.equals(Arrays.stream(got).boxed().toList()),
                        "from " + start + ": " + Arrays.toString(got) + ", not " + wanted);
                got = graph.depthFirst(start, allowed, wanted.size());
                check(got.length == wanted.size(), "exact maximum");
                if (wanted.size() > 1) {
                    try {
                        graph.depthFirst(start, allowed, wanted.size() - 1);
                        throw new AssertionError("walked past the maximum");
                    } catch (IllegalArgumentException expected) {
                        // One node too many.
                    }
                }
            }
        }
    }

    private static void visit(int node, int[] from, int[] to, byte[] kinds, long allowed,
            List<Integer> seen) {
        seen.add(node);
        for (int edge = 0; edge < from.length; edge++) {
            if (from[edge] == node && (allowed >>> kinds[edge] & 1) != 0
                    && !seen.contains(to[edge])) {
                visit(to[edge], from, to, kinds, allowed, seen);
            }
        }
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}

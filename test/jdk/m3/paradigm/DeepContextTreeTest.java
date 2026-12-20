/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary deleteTree deletes a fork chain of 100000 contexts without a StackOverflowError, ends
 *          in data that loops, and calls children() and doDelete in the order of the recursion
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm DeepContextTreeTest
 */

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import jdk.internal.m3.paradigm.context.AbstractContextKernel;
import jdk.internal.m3.paradigm.context.IContextKernel.ContextMeta;
import jdk.internal.m3.paradigm.context.IContextKernel.IContextNode;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextId;
import jdk.internal.m3.paradigm.context.IContextMemento.ContextSummary;

public class DeepContextTreeTest {
    private static final int CHAIN = 100_000;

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

    /** Children from a map; doDelete answers false for the kept contexts; calls are logged. */
    private static final class Kernel extends AbstractContextKernel {
        private final Map<UUID, List<UUID>> children = new HashMap<>();
        private final Set<UUID> kept = new HashSet<>();
        private final List<String> calls = new ArrayList<>();

        Kernel() {
            super(null);
        }

        void add(UUID parent, UUID child) {
            children.computeIfAbsent(parent, key -> new ArrayList<>()).add(child);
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
            return Optional.empty();
        }

        @Override
        protected void doLink(UUID childId, UUID newParentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        protected List<IContextNode> doChildren(UUID parentId) {
            calls.add("children " + parentId);
            List<IContextNode> nodes = new ArrayList<>();
            for (UUID child : children.getOrDefault(parentId, List.of())) {
                nodes.add(new Node(new ContextId(child, parentId, "c")));
            }
            return nodes;
        }

        @Override
        protected boolean doDelete(UUID id) {
            calls.add("delete " + id);
            return !kept.contains(id);
        }
    }

    public static void main(String[] args) {
        // A fork chain: each context is the only child of the one before.
        Kernel kernel = new Kernel();
        for (int i = 1; i < CHAIN; i++) kernel.add(new UUID(7, i - 1), new UUID(7, i));
        kernel.kept.add(new UUID(7, 5));
        int deleted;
        try {
            deleted = kernel.deleteTree(new UUID(7, 0));
        } catch (StackOverflowError wrong) {
            throw new AssertionError("a chain of " + CHAIN + " contexts", wrong);
        }
        check(deleted == CHAIN - 1, "deleted " + deleted);
        check(kernel.calls.size() == 2 * CHAIN, "calls " + kernel.calls.size());
        check(kernel.calls.get(CHAIN).equals("delete " + new UUID(7, CHAIN - 1))
                && kernel.calls.get(2 * CHAIN - 1).equals("delete " + new UUID(7, 0)),
                "the deepest context first, the root last");

        // Data that loops already: a to b to a, and a context that is its own child.
        UUID a = new UUID(8, 1);
        UUID b = new UUID(8, 2);
        kernel = new Kernel();
        kernel.add(a, b);
        kernel.add(b, a);
        kernel.add(b, b);
        deleted = deleteOnce(kernel, a);
        check(deleted == 2, "a loop: deleted " + deleted);
        check(kernel.calls.equals(List.of("children " + a, "children " + b, "delete " + b,
                "delete " + a)), "a loop: " + kernel.calls);

        // Without loops, the calls and the count are those of the recursion it replaces.
        Random random = new Random(19);
        for (int round = 0; round < 400; round++) {
            int contexts = 1 + random.nextInt(12);
            Kernel walked = new Kernel();
            Kernel recursed = new Kernel();
            for (int edge = random.nextInt(3 * contexts); edge > 0; edge--) {
                int from = random.nextInt(contexts);
                int to = from + random.nextInt(contexts - from);
                if (to == from) continue;
                walked.add(new UUID(9, from), new UUID(9, to));
                recursed.add(new UUID(9, from), new UUID(9, to));
            }
            for (int i = 0; i < contexts; i++) {
                if (random.nextInt(4) == 0) {
                    walked.kept.add(new UUID(9, i));
                    recursed.kept.add(new UUID(9, i));
                }
            }
            int expected = recursive(recursed, new UUID(9, 0));
            deleted = walked.deleteTree(new UUID(9, 0));
            check(deleted == expected && walked.calls.equals(recursed.calls),
                    "round " + round + ": " + deleted + " " + walked.calls + ", not " + expected
                    + " " + recursed.calls);
        }
    }

    private static int deleteOnce(Kernel kernel, UUID root) {
        try {
            return kernel.deleteTree(root);
        } catch (StackOverflowError wrong) {
            throw new AssertionError("a loop", wrong);
        }
    }

    /** The recursion that deleteTree had. */
    private static int recursive(Kernel kernel, UUID id) {
        int count = 0;
        for (IContextNode child : kernel.children(id)) count += recursive(kernel, child.id().id());
        return count + (kernel.delete(id) ? 1 : 0);
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}

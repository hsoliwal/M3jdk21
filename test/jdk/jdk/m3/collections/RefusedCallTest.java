// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A flow, a flow source or an installed projection that is refused changes nothing
 * @modules jdk.m3.collections/jdk.internal.m3.collections.graph
 *          jdk.m3.collections/jdk.m3.collections
 *          jdk.m3.collections/jdk.m3.collections.graph
 * @run main RefusedCallTest
 */

import java.util.Random;

import jdk.internal.m3.collections.graph.LongPushRelabelMaxFlow;
import jdk.m3.collections.ObjectResidency;
import jdk.m3.collections.graph.LongMinCostFlow;

public class RefusedCallTest {
    private static final int VERTICES = 5;
    private static int accepted;
    private static int refused;

    private record Edge(int from, int to, long capacity, long cost) { }

    public static void main(String[] args) {
        refusedFlowKeepsCapacities();
        refusedVertexKeepsTheInstance();
        overflowUsesTheInstanceUp();
        refusedInstallLeavesTheSlotFree();
        Random random = new Random(20261227L);
        for (int round = 0; round < 20_000; round++) {
            flowMatchesFreshInstance(random);
        }
        if (accepted == 0 || refused == 0) throw new AssertionError("a case was not covered");
        System.out.println("accepted=" + accepted + " refused=" + refused);
    }

    private static void refusedFlowKeepsCapacities() {
        LongMinCostFlow flow = new LongMinCostFlow(2, 2);
        flow.addEdge(0, 1, 1L, 1L);
        flow.addEdge(0, 1, 5L, Long.MAX_VALUE / 2);
        try {
            flow.minCostFlow(0, 1, 6L);
            throw new AssertionError("a cost that has no long was accepted");
        } catch (ArithmeticException expected) {
            same(new LongMinCostFlow.Result(1L, 1L), flow.minCostFlow(0, 1, 1L),
                    "flow after a refused flow");
        }
    }

    /** After a refusal every later call answers like an instance that never saw it. */
    private static void flowMatchesFreshInstance(Random random) {
        Edge[] edges = new Edge[3 + random.nextInt(8)];
        for (int i = 0; i < edges.length; i++) {
            long cost = random.nextInt(6) == 0 ? Long.MAX_VALUE / (2 + random.nextInt(6))
                    : random.nextInt(9);
            edges[i] = new Edge(random.nextInt(VERTICES), random.nextInt(VERTICES),
                    random.nextInt(5), cost);
        }
        long first = 1 + random.nextInt(12);
        long second = 1 + random.nextInt(4);
        LongMinCostFlow used = build(edges);
        LongMinCostFlow.Result start;
        try {
            start = used.minCostFlow(0, VERTICES - 1, first);
            accepted++;
        } catch (ArithmeticException overflow) {
            refused++;
            same(answer(build(edges), second), answer(used, second), "after a refusal");
            return;
        }
        // Two accepted calls together send the flow and pay the cost of one larger call.
        Object whole = answer(build(edges), first + second);
        Object rest = answer(used, second);
        if (whole instanceof LongMinCostFlow.Result all
                && rest instanceof LongMinCostFlow.Result more) {
            same(all.flow(), start.flow() + more.flow(), "flow in two steps");
            same(all.cost(), start.cost() + more.cost(), "cost in two steps");
        }
    }

    private static LongMinCostFlow build(Edge[] edges) {
        LongMinCostFlow flow = new LongMinCostFlow(VERTICES, edges.length);
        for (Edge edge : edges) {
            flow.addEdge(edge.from(), edge.to(), edge.capacity(), edge.cost());
        }
        return flow;
    }

    private static Object answer(LongMinCostFlow flow, long maximum) {
        try {
            return flow.minCostFlow(0, VERTICES - 1, maximum);
        } catch (ArithmeticException overflow) {
            return "refused";
        }
    }

    private static void refusedVertexKeepsTheInstance() {
        for (int[] ends : new int[][] {{-1, 1}, {0, 2}}) {
            LongPushRelabelMaxFlow flow = new LongPushRelabelMaxFlow(2);
            flow.addEdge(0, 1, 3L);
            try {
                flow.maxFlow(ends[0], ends[1]);
                throw new AssertionError("a vertex outside the graph was accepted");
            } catch (IndexOutOfBoundsException expected) {
                flow.addEdge(0, 1, 4L);
                same(7L, flow.maxFlow(0, 1), "flow after a refused vertex");
            }
            try {
                flow.maxFlow(0, 1);
                throw new AssertionError("a second run was accepted");
            } catch (IllegalStateException expected) {
                same(4, flow.residualEdgeCount(), "edges");
            }
        }
    }

    /** The run changes the capacities, so a run that failed on the way cannot start again. */
    private static void overflowUsesTheInstanceUp() {
        LongPushRelabelMaxFlow flow = new LongPushRelabelMaxFlow(3);
        flow.addEdge(0, 1, Long.MAX_VALUE);
        flow.addEdge(0, 1, Long.MAX_VALUE);
        flow.addEdge(1, 2, 1L);
        try {
            flow.maxFlow(0, 2);
            throw new AssertionError("an excess that has no long was accepted");
        } catch (ArithmeticException expected) {
            // The next call is the check.
        }
        try {
            flow.maxFlow(0, 2);
            throw new AssertionError("a run after a failed run was accepted");
        } catch (IllegalStateException expected) {
            same(6, flow.residualEdgeCount(), "edges after a failed run");
        }
    }

    private static void refusedInstallLeavesTheSlotFree() {
        int flags = ObjectResidency.LAZY_CREATE | ObjectResidency.RECREATE
                | ObjectResidency.STRICT_NO_ESCAPE | ObjectResidency.OBSERVE_ONLY;
        ObjectResidency<String> arena = new ObjectResidency<>(2, flags, 100L, 0L,
                slot -> "made " + slot, null, null);
        arena.install(0, "kept", Long.MAX_VALUE);
        try {
            arena.install(1, "refused", 1L);
            throw new AssertionError("a byte count that has no long was accepted");
        } catch (ArithmeticException expected) {
            same(ObjectResidency.State.ABSENT, arena.state(1), "state");
            same(Long.MAX_VALUE, arena.residentBytes(), "bytes");
        }
        same(6, arena.use(1, 0L, String::length), "length of the made value");
        // Only a projection that the factory made can be retired; an installed one cannot.
        same(true, arena.retireUnborrowedProjection(1), "retired");
        same(false, arena.retireUnborrowedProjection(0), "installed projection retired");
    }

    private static void same(Object expected, Object actual, String what) {
        if (!expected.equals(actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }
}

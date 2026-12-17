/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary An index refuses an expected size it cannot hold instead of looping for ever, and a
 *          skill with the highest cost is not ranked as a free one
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main/othervm LargestSizesTest
 */

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jdk.internal.m3.paradigm.context.ContextSkillInventory;
import jdk.internal.m3.paradigm.context.ContextSkillInventory.Match;
import jdk.internal.m3.paradigm.context.ContextSkillInventory.Query;
import jdk.internal.m3.paradigm.context.ContextSkillInventory.Skill;
import jdk.internal.m3.paradigm.context.IndexDeque;
import jdk.internal.m3.paradigm.context.UidIndex;
import jdk.internal.m3.paradigm.context.UidIntIndex;

public class LargestSizesTest {
    public static void main(String[] args) throws Exception {
        for (int size : new int[] {(1 << 30) + 1, Integer.MAX_VALUE}) {
            refused(() -> new IndexDeque(size));
            refused(() -> new UidIndex(size));
            refused(() -> UidIntIndex.builder(size));
        }
        refused(() -> new UidIndex((1 << 29) + 1));

        for (int size : new int[] {0, 1, 8, 9, 100}) {
            IndexDeque deque = new IndexDeque(size);
            UidIndex index = new UidIndex(size);
            UidIntIndex.Builder builder = UidIntIndex.builder(size);
            for (int i = 0; i < 100; i++) {
                deque.addLast(i);
                index.put(i, -i, i);
                builder.put(i, -i, i);
            }
            check(deque.size() == 100 && deque.getLast() == 99, "deque of " + size);
            check(index.size() == 100 && index.get(99, -99) == 99, "index of " + size);
            check(builder.build().size() == 100, "built index of " + size);
        }

        Query anyCost = new Query("", Set.of(), Long.MAX_VALUE, Long.MAX_VALUE, 1, Long.MAX_VALUE,
                0, 0, 1, false, false, 10);
        List<String> order = new ContextSkillInventory(List.of(
                skill("free", 0, 0), skill("cheap", 10, 0), skill("dear", 1L << 59, 0),
                skill("dearest", Long.MAX_VALUE, Long.MAX_VALUE)))
                .rank(anyCost).stream().map(Match::skill).map(Skill::id).toList();
        check(order.equals(List.of("free", "cheap", "dear", "dearest")), "" + order);
    }

    private static Skill skill(String id, long cost, long latency) {
        return new Skill(id, "work", "direct:" + id, Set.of(), 5000, cost, latency, 0, 10, 0,
                5000, 1, true, true);
    }

    private static void refused(Runnable action) throws Exception {
        try {
            CompletableFuture.runAsync(action).get(60, TimeUnit.SECONDS);
        } catch (ExecutionException refused) {
            if (refused.getCause() instanceof IllegalArgumentException) return;
            throw refused;
        }
        throw new AssertionError("accepted");
    }

    private static void check(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}

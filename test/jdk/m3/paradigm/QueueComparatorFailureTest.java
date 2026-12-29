/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A comparator that throws while an element is added leaves the queue without the element,
 *          as in java.util.PriorityQueue
 * @modules jdk.m3.paradigm/jdk.internal.m3.paradigm.context
 * @run main QueueComparatorFailureTest
 */

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Random;

import jdk.internal.m3.paradigm.context.FlatPriorityQueue;
import jdk.internal.m3.paradigm.context.StorageType;

public class QueueComparatorFailureTest {
    static int left = Integer.MAX_VALUE;

    public static void main(String[] args) {
        Comparator<Integer> order = (a, b) -> {
            if (left-- == 0) throw new IllegalStateException("no more comparisons");
            return Integer.compare(a, b);
        };
        Comparator<String> words = Comparator.comparing(Integer::valueOf, order);
        for (int failAt = 0; failAt < 4; failAt++) {
            PriorityQueue<Integer> model = new PriorityQueue<>(order);
            check(failAt, new FlatPriorityQueue<>(StorageType.INT, order), model);
            check(failAt, new FlatPriorityQueue<>(StorageType.objects(), order), model);
        }
        FlatPriorityQueue<String> named = new FlatPriorityQueue<>(StorageType.objects(), words);
        named.addAll(List.of("30", "4", "21", "5"));
        check(List.of("4", "5", "21", "30"), drain(named));
    }

    private static void check(int failAt, Queue<Integer> queue, PriorityQueue<Integer> model) {
        left = Integer.MAX_VALUE;
        model.clear();
        Random random = new Random(failAt);
        for (int n = 0; n < 100; n++) {
            int value = random.nextInt(50);
            queue.add(value);
            model.add(value);
        }
        left = failAt;
        try {
            queue.offer(-1);
            throw new AssertionError("the comparator did not fail");
        } catch (IllegalStateException expected) {
            left = Integer.MAX_VALUE;
        }
        check(model.size(), queue.size());
        check(false, queue.contains(-1));
        queue.add(7);
        model.add(7);
        check(drain(model), drain(queue));
    }

    private static <E> List<E> drain(Queue<E> queue) {
        List<E> all = new ArrayList<>();
        for (E next; (next = queue.poll()) != null; ) all.add(next);
        return all;
    }

    private static void check(Object wanted, Object got) {
        if (!wanted.equals(got)) throw new AssertionError("wanted " + wanted + ", got " + got);
    }
}

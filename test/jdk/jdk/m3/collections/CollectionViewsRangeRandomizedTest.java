/*
 * @test
 * @summary Source-owned range metamorphic and progress/cancellation contracts
 * @modules jdk.m3.collections
 * @run main/othervm CollectionViewsRangeRandomizedTest
 */
// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import jdk.m3.collections.CollectionViews;
import jdk.m3.collections.DefaultProgressMonitor;

public final class CollectionViewsRangeRandomizedTest {
    private static long assertions;
    private static final long SEED = 0x4d3352414e474532L;
    private static void verify(boolean ok, String label) {
        assertions++;
        if (!ok) throw new AssertionError(label + " assertion=" + assertions);
    }
    private static List<Integer> owner(int kind, List<Integer> input) {
        return switch (kind) {
            case 0 -> new ArrayList<>(input);
            case 1 -> new LinkedList<>(input);
            case 2 -> Collections.unmodifiableList(new ArrayList<>(input));
            case 3 -> new CopyOnWriteArrayList<>(input);
            case 4 -> new ArrayList<>(input).subList(0, input.size());
            case 5 -> Arrays.asList(input.toArray(Integer[]::new));
            default -> throw new AssertionError(kind);
        };
    }
    private static void window(List<Integer> list, int from, int to) {
        List<Integer> selected = List.copyOf(list.subList(from, to));
        List<Integer> result = new ArrayList<>();
        CollectionViews.forEachRange(list, from, to, result::add);
        verify(result.equals(selected), "plain window");
        for (int k : new int[] {-1, 0, selected.size() / 2, selected.size(), selected.size() + 1}) {
            DefaultProgressMonitor monitor = new DefaultProgressMonitor();
            monitor.beginTask("bounded", selected.size() + 1L);
            long generation = monitor.state().generation();
            if (k == 0) monitor.setCanceled(true);
            List<Integer> got = new ArrayList<>();
            boolean canceled = false;
            try {
                CollectionViews.forEachRangeMonitored(list, from, to, value -> {
                    got.add(value);
                    if (k > 0 && got.size() == k) monitor.setCanceled(true);
                }, monitor);
            } catch (CancellationException expected) {
                canceled = true;
            }
            int expectedCount = k < 0 ? selected.size() : Math.min(k, selected.size());
            boolean expectedCanceled = k >= 0 && k <= selected.size();
            verify(canceled == expectedCanceled, "cancellation state");
            verify(got.equals(selected.subList(0, expectedCount)), "callback prefix");
            verify(monitor.state().worked() == expectedCount, "progress credit");
            verify(!monitor.state().done() && monitor.state().generation() == generation,
                    "borrowed monitor lifecycle");
        }
    }
    public static void main(String[] args) {
        SplittableRandom random = new SplittableRandom(SEED);
        for (int kind = 0; kind < 6; kind++) {
            for (int trial = 0; trial < 1024; trial++) {
                int length = random.nextInt(65);
                List<Integer> values = new ArrayList<>(length);
                for (int i = 0; i < length; i++) values.add(random.nextInt(-50, 51));
                List<Integer> list = owner(kind, values);
                int from = random.nextInt(length + 1);
                int to = from + random.nextInt(length - from + 1);
                window(list, from, to);
            }
        }
        System.out.println("M3_RANGE_RANDOMIZED_PASS seed=" + SEED + " assertions=" + assertions);
    }
}

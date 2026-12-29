/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary combinations, combinationSum and combinationSumUnique return a combination of 100000
 *          values without a StackOverflowError, in the order of the recursion they replaced
 * @modules jdk.m3.collections
 * @run main/othervm DeepBacktrackingTest
 */

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import jdk.m3.algorithm.BacktrackingAlgorithms;
import jdk.m3.algorithm.ProgressMonitor;

public class DeepBacktrackingTest {
    private static final int DEEP = 100_000;

    /** Records the checkCanceled and worked calls of one search. */
    private static final class Recorder implements ProgressMonitor {
        final StringBuilder calls = new StringBuilder();

        @Override
        public void checkCanceled() {
            calls.append('c');
        }

        @Override
        public void worked(long work) {
            calls.append('w').append(work);
        }
    }

    public static void main(String[] args) {
        deep();
        long seed = new Random().nextLong();
        System.out.println("seed " + seed);
        Random random = new Random(seed);
        for (int round = 0; round < 2000; round++) {
            sameAsRecursion(random);
        }
        System.out.println("PASS");
    }

    private static void deep() {
        int[][] all = run("combinations(100000, 100000)",
                () -> BacktrackingAlgorithms.combinations(DEEP, DEEP));
        check(all.length == 1 && all[0].length == DEEP, "one combination of 100000 values");
        for (int i = 0; i < DEEP; i++) {
            check(all[0][i] == i + 1, "value " + i);
        }
        int[][] sums = run("combinationSum({1}, 100000)",
                () -> BacktrackingAlgorithms.combinationSum(new int[] {1}, DEEP));
        check(sums.length == 1 && sums[0].length == DEEP, "one sum of 100000 ones");
        check(Arrays.stream(sums[0]).allMatch(v -> v == 1), "only ones");
        int[] ones = new int[DEEP];
        Arrays.fill(ones, 1);
        ProgressMonitor none = ProgressMonitor.none();
        List<List<Integer>> unique = run("combinationSumUnique(100000 ones, 100000)",
                () -> BacktrackingAlgorithms.combinationSumUnique(ones, DEEP, none));
        check(unique.size() == 1 && unique.get(0).size() == DEEP, "one unique sum of 100000 ones");
    }

    private interface Call<T> {
        T get();
    }

    private static <T> T run(String what, Call<T> call) {
        try {
            return call.get();
        } catch (StackOverflowError e) {
            throw new AssertionError(what + " overflowed the stack", e);
        }
    }

    private static void sameAsRecursion(Random random) {
        int n = random.nextInt(10);
        int k = random.nextInt(n + 1);
        check(same(BacktrackingAlgorithms.combinations(n, k), oldCombinations(n, k)),
                "combinations(" + n + ", " + k + ")");

        int[] candidates = values(random, 1 + random.nextInt(4), 1, 6);
        int target = random.nextInt(15);
        check(same(BacktrackingAlgorithms.combinationSum(candidates, target),
                oldCombinationSum(candidates, target)),
                "combinationSum(" + Arrays.toString(candidates) + ", " + target + ")");

        int[] values = values(random, random.nextInt(9), -3, 6);
        int sum = random.nextInt(18) - 5;
        Recorder now = new Recorder();
        List<List<Integer>> got = BacktrackingAlgorithms.combinationSumUnique(values, sum, now);
        Recorder before = new Recorder();
        List<List<Integer>> expected = oldCombinationSumUnique(values, sum, before);
        String what = "combinationSumUnique(" + Arrays.toString(values) + ", " + sum + ")";
        check(got.equals(expected), what + ": " + got + " != " + expected);
        check(now.calls.toString().equals(before.calls.toString()), what + " monitor calls");
    }

    private static int[] values(Random random, int count, int low, int high) {
        int[] values = new int[count];
        for (int i = 0; i < count; i++) {
            values[i] = low + random.nextInt(high - low + 1);
        }
        return values;
    }

    private static boolean same(int[][] got, int[][] expected) {
        return Arrays.deepEquals(got, expected);
    }

    // The recursion of BacktrackingAlgorithms before the change, as the reference.

    private static int[][] oldCombinations(int n, int k) {
        List<int[]> output = new ArrayList<>();
        oldCombine(1, n, 0, new int[k], output);
        return output.toArray(int[][]::new);
    }

    private static void oldCombine(int start, int n, int depth, int[] path, List<int[]> output) {
        if (depth == path.length) {
            output.add(path.clone());
            return;
        }
        int remaining = path.length - depth;
        for (int value = start; value <= n - remaining + 1; value++) {
            path[depth] = value;
            oldCombine(value + 1, n, depth + 1, path, output);
        }
    }

    private static int[][] oldCombinationSum(int[] candidates, int target) {
        int[] sorted = candidates.clone();
        Arrays.sort(sorted);
        List<int[]> output = new ArrayList<>();
        int[] path = new int[target == 0 ? 0 : target / Math.max(1, sorted[0]) + 1];
        oldSum(sorted, target, 0, path, 0, output);
        return output.toArray(int[][]::new);
    }

    private static void oldSum(int[] candidates, int remaining, int start, int[] path, int depth,
            List<int[]> output) {
        if (remaining == 0) {
            output.add(Arrays.copyOf(path, depth));
            return;
        }
        for (int i = start; i < candidates.length; i++) {
            if (i > start && candidates[i] == candidates[i - 1]) continue;
            int value = candidates[i];
            if (value > remaining) break;
            path[depth] = value;
            oldSum(candidates, remaining - value, i, path, depth + 1, output);
        }
    }

    private static List<List<Integer>> oldCombinationSumUnique(int[] candidates, int target,
            ProgressMonitor monitor) {
        int[] sorted = candidates.clone();
        Arrays.sort(sorted);
        monitor.checkCanceled(); // the check of AlgorithmSupport.begin
        List<List<Integer>> result = new ArrayList<>();
        oldUnique(sorted, target, 0, new ArrayList<>(), result, monitor);
        return List.copyOf(result);
    }

    private static void oldUnique(int[] values, int remaining, int start,
            ArrayList<Integer> current, List<List<Integer>> result, ProgressMonitor monitor) {
        monitor.checkCanceled();
        if (remaining == 0) {
            result.add(List.copyOf(current));
            monitor.worked(1);
            return;
        }
        for (int index = start; index < values.length; index++) {
            if (index > start && values[index] == values[index - 1]) {
                continue;
            }
            if (values[index] > remaining) {
                break;
            }
            current.add(values[index]);
            oldUnique(values, remaining - values[index], index + 1, current, result, monitor);
            current.removeLast();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary An unaddressable sparse key refuses without resizing or mutating live lanes
 * @modules jdk.m3.collections
 * @run main/othervm IntSparseSetMaxKeyTest
 */
import jdk.m3.collections.IntSparseSet;
import java.util.Arrays;
import java.util.Random;

public class IntSparseSetMaxKeyTest {
    private static long checks;
    private static void equal(boolean condition, String detail) {
        checks++;
        if (!condition) throw new AssertionError(detail);
    }
    private static void assertRefusedWithoutMutation(IntSparseSet set) {
        int[] before = set.toArray();
        long bytes = set.payloadBytes();
        int size = set.size();
        try {
            set.add(Integer.MAX_VALUE);
            throw new AssertionError("Integer.MAX_VALUE is not array-addressable");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
        equal(set.payloadBytes() == bytes, "rejection must not resize dense/sparse backing");
        equal(set.size() == size, "rejection must not alter size");
        equal(Arrays.equals(set.toArray(), before), "rejection must not alter dense order");
        equal(!set.contains(Integer.MAX_VALUE), "unaddressable key must remain absent");
    }
    public static void main(String[] args) {
        IntSparseSet singleton = new IntSparseSet(1, 1);
        equal(singleton.add(7), "initial insertion");
        assertRefusedWithoutMutation(singleton); // full dense lane: formerly resized then failed
        equal(singleton.add(8), "must still support add after refusal");
        equal(Arrays.equals(singleton.toArray(), new int[]{7, 8}), "order after refusal");
        equal(singleton.remove(7), "remove after refusal");
        equal(Arrays.equals(singleton.toArray(), new int[]{8}), "swap deletion remains correct");
        singleton.clear();
        assertRefusedWithoutMutation(singleton); // empty as well as full
        equal(singleton.add(0), "reinsert zero after clear");
        equal(singleton.contains(0), "zero membership");
        Random random = new Random(0x5350415253455f4cL);
        IntSparseSet set = new IntSparseSet(1, 1);
        boolean[] model = new boolean[128];
        for (int step = 0; step < 10000; step++) {
            int value = random.nextInt(model.length);
            if (random.nextBoolean()) {
                equal(set.add(value) == !model[value], "differential add at step " + step);
                model[value] = true;
            } else {
                equal(set.remove(value) == model[value], "differential remove at step " + step);
                model[value] = false;
            }
            if ((step & 255) == 0) {
                assertRefusedWithoutMutation(set);
                for (int i = 0; i < model.length; i++)
                    equal(set.contains(i) == model[i], "differential contains " + i);
            }
        }
        System.out.println("INT_SPARSE_MAX_KEY_PASS checks=" + checks);
    }
}

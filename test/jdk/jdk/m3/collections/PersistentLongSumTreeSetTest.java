// Copyright 2026 Hitesh Soliwal and contributors
// SPDX-License-Identifier: Apache-2.0

/*
 * @test
 * @summary A set that makes the node arrays grow still links its new nodes
 * @modules jdk.m3.collections/jdk.m3.collections.range
 * @run main PersistentLongSumTreeSetTest
 */

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import jdk.m3.collections.range.PersistentLongSumTree;

public class PersistentLongSumTreeSetTest {
    public static void main(String[] args) {
        Random random = new Random(20261227L);
        for (int size : new int[] {1, 2, 3, 8, 100}) {
            // No expected versions, so the node arrays start small and grow often.
            PersistentLongSumTree tree = new PersistentLongSumTree(size, 0);
            List<long[]> versions = new ArrayList<>();
            versions.add(new long[size]);
            for (int step = 0; step < 300; step++) {
                int base = random.nextInt(versions.size());
                int index = random.nextInt(size);
                long value = random.nextInt(1000) + 1;
                boolean add = random.nextBoolean();
                long[] expected = versions.get(base).clone();
                expected[index] = add ? expected[index] + value : value;
                int version = add ? tree.add(base, index, value) : tree.set(base, index, value);
                versions.add(expected);
                if (version != versions.size() - 1) throw new AssertionError("version " + version);
                check(tree, version, expected);
            }
            for (int version = 0; version < versions.size(); version++) {
                check(tree, version, versions.get(version));
            }
        }
    }

    private static void check(PersistentLongSumTree tree, int version, long[] expected) {
        long total = 0;
        for (int i = 0; i < expected.length; i++) {
            total += expected[i];
            if (tree.get(version, i) != expected[i]) {
                throw new AssertionError("version " + version + ", element " + i + ": "
                        + tree.get(version, i) + ", expected " + expected[i]);
            }
        }
        if (tree.rangeSum(version, 0, expected.length) != total) {
            throw new AssertionError("version " + version + ": wrong total");
        }
    }
}

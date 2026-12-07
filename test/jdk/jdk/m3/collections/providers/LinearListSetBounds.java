/*
 * Copyright 2026 Hitesh Soliwal and contributors
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary LinearList.set checks the logical index before addressing its backing array
 * @modules jdk.m3.collections/jdk.m3.collections.bifurcan
 * @run main LinearListSetBounds
 */

import java.util.ArrayList;
import java.util.List;

import jdk.m3.collections.bifurcan.IList;
import jdk.m3.collections.bifurcan.LinearList;

public class LinearListSetBounds {
    public static void main(String[] args) {
        IList<Integer> list = LinearList.of(10, 20, 30, 40);
        ArrayList<Integer> expected = new ArrayList<>(List.of(10, 20, 30, 40));
        checkRejected(list, expected);

        // Wrap the four-element backing array, then leave one unused slot.
        list.removeFirst().addLast(50).removeFirst();
        expected.removeFirst();
        expected.add(50);
        expected.removeFirst();
        checkRejected(list, expected);
        checkSet(list, expected, 0, 70);
        checkSet(list, expected, 2, 80);
        checkSet(list, expected, 3, 90);
        checkSet(list, expected, 4, 100);

        IList<Integer> empty = new LinearList<>(0);
        ArrayList<Integer> initiallyEmpty = new ArrayList<>();
        checkRejected(empty, initiallyEmpty);
        checkSet(empty, initiallyEmpty, 0, 10);
    }

    private static void checkRejected(IList<Integer> list, List<Integer> expected) {
        long[] indexes = {-1, list.size() + 1, Integer.MIN_VALUE, Integer.MAX_VALUE,
                          -(1L << 32), 1L << 32, Long.MIN_VALUE, Long.MAX_VALUE};
        int hash = list.hashCode();
        for (long index : indexes) {
            try {
                list.set(index, -999);
                throw new AssertionError("set(" + index + ") accepted for " + expected
                        + ", leaving " + list);
            } catch (IndexOutOfBoundsException expectedException) {
                checkContents(list, expected);
                if (list.hashCode() != hash) {
                    throw new AssertionError("Rejected set(" + index + ") changed the hash");
                }
            }
        }
    }

    private static void checkSet(IList<Integer> list, ArrayList<Integer> expected,
                                 int index, int value) {
        if (index == expected.size()) {
            expected.add(value);
        } else {
            expected.set(index, value);
        }
        if (list.set(index, value) != list) {
            throw new AssertionError("set(" + index + ") returned a different linear list");
        }
        checkContents(list, expected);
        if (list.hashCode() != LinearList.from(expected).hashCode()) {
            throw new AssertionError("Stale hash after set(" + index + ")");
        }
    }

    private static void checkContents(IList<Integer> list, List<Integer> expected) {
        if (list.size() != expected.size() || !expected.equals(list.stream().toList())) {
            throw new AssertionError("Expected " + expected + ", got " + list);
        }
    }
}

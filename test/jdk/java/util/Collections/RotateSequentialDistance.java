// SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
// SPDX-License-Identifier: Apache-2.0
/*
 * @test
 * @summary Check signed rotation distances across sequential and random-access list paths
 * @run main RotateSequentialDistance
 */
import java.util.AbstractSequentialList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Random;

public class RotateSequentialDistance {
    private static long cases;
    private static long elements;

    // Compute the source slot for each destination using independent long arithmetic.
    private static void verify(List<Object> list, int distance) {
        Object[] before = list.toArray();
        Collections.rotate(list, distance);
        int size = before.length;
        if (list.size() != size) throw new AssertionError("list size changed");
        int slot = 0;
        for (Object value : list) {
            int expected = (int) Math.floorMod((long) slot - distance, (long) size);
            if (value != before[expected]) {
                throw new AssertionError("size=" + size + " distance=" + distance
                        + " slot=" + slot + " expected source slot=" + expected);
            }
            slot++;
        }
        elements += slot;
        cases++;
    }

    private static List<Object> values(int size) {
        List<Object> list = new ArrayList<>(size);
        Object shared = new Object();
        for (int i = 0; i < size; i++) {
            list.add(i % 13 == 12 ? null : i % 7 == 6 ? shared : new Object());
        }
        return list;
    }

    private static void shapes(int size, int distance) {
        List<Object> original = values(size);
        verify(new LinkedList<>(original), distance);
        verify(new ArrayList<>(original), distance);
        verify(Arrays.asList(original.toArray()), distance);
        List<Object> parent = new LinkedList<>(original);
        Object first = new Object();
        Object last = new Object();
        parent.add(0, first);
        parent.add(last);
        verify(parent.subList(1, size + 1), distance);
        if (parent.get(0) != first || parent.get(size + 1) != last) {
            throw new AssertionError("sublist changed its neighbors");
        }
    }

    private static void noWrites() {
        for (int size : new int[]{0, 1, 99, 100, 128}) {
            List<Object> readOnly = Collections.unmodifiableList(new LinkedList<>(values(size)));
            for (int distance : new int[]{0, size, -size}) {
                verify(readOnly, distance);
            }
            if (size == 0 || ((long) Integer.MIN_VALUE) % size == 0) {
                verify(readOnly, Integer.MIN_VALUE);
            }
        }
    }

    // Observe the first reversal boundary at int-sized lengths without allocating a huge list.
    private static void hugeSplit(int size, int distance) {
        int expected = (int) Math.floorMod(-(long) distance, (long) size);
        class SplitObserved extends RuntimeException {
            private static final long serialVersionUID = 1L;
        }
        List<Object> logical = new AbstractSequentialList<>() {
            public int size() { return size; }
            public ListIterator<Object> listIterator(int index) {
                throw new AssertionError("unexpected element access");
            }
            public List<Object> subList(int from, int to) {
                if (expected == 0 || from != 0 || to != expected) {
                    throw new AssertionError("wrong split: " + from + ".." + to + " expected " + expected);
                }
                throw new SplitObserved();
            }
        };
        try {
            Collections.rotate(logical, distance);
            if (expected != 0) throw new AssertionError("no reversal");
        } catch (SplitObserved ok) {
            if (expected == 0) throw new AssertionError("unnecessary reversal");
        }
        cases++;
    }

    public static void main(String[] args) {
        // This size dispatches to the sequential strategy and exposes the original overflow.
        shapes(101, Integer.MIN_VALUE);
        for (int size : new int[]{0, 1, 2, 17, 97, 98, 99, 100, 101, 127, 128, 129, 255, 256, 257, 1025}) {
            for (int distance : new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -100001,
                    -2 * size, -size - 1, -size, -1, 0, 1, size, size + 1, 2 * size,
                    100001, Integer.MAX_VALUE - 1, Integer.MAX_VALUE}) {
                shapes(size, distance);
            }
        }
        Random random = new Random(0x4841524d4f4e59L);
        for (int i = 0; i < 500; i++) shapes(random.nextInt(550), random.nextInt());
        for (int size : new int[]{1 << 30, (1 << 30) + 1, Integer.MAX_VALUE}) {
            for (int distance : new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -size, 0,
                                          size, Integer.MAX_VALUE}) {
                hugeSplit(size, distance);
            }
        }
        noWrites();
        System.out.println("RotateSequentialDistance cases=" + cases + " elementIdentities=" + elements);
    }
}

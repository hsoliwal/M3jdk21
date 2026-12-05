/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary Every index-taking LinearList operation rejects indexes outside its documented range
 *          and leaves the list unchanged
 * @modules jdk.m3.collections/jdk.m3.collections.bifurcan
 * @run main LinearListIndexBounds
 */

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import jdk.m3.collections.bifurcan.IList;
import jdk.m3.collections.bifurcan.LinearList;

/**
 * LinearList's index-taking operations and their documented ranges:
 * {@code set} accepts {@code [0, size]} (IList: an index equal to the size appends);
 * {@code nth}, {@code update} and the {@code toList()} view's {@code get} accept {@code [0, size)};
 * {@code slice(start, end)} needs {@code 0 <= start} and {@code end <= size} when {@code start < end}.
 * LinearList has no index-taking add or remove: the {@code toList()} view refuses
 * {@code add(int, E)}, {@code set(int, E)} and {@code remove(int)} for every index.
 * Each list state below includes a full and a wrapped ring buffer, where an unchecked index
 * would overwrite a live element.
 */
public class LinearListIndexBounds {
    private static final int SENTINEL = -999;

    public static void main(String[] args) {
        // Full four-slot ring buffer, no wrap: set(-1) would address the last live slot.
        check("full", () -> LinearList.of(10, 20, 30, 40), List.of(10, 20, 30, 40));
        // Full and wrapped: offset 1, the last element sits in slot 0.
        check("full-wrapped", () -> LinearList.of(10, 20, 30, 40).removeFirst().addLast(50),
              List.of(20, 30, 40, 50));
        // Wrapped with one free slot.
        check("wrapped", () -> LinearList.of(10, 20, 30, 40).removeFirst().addLast(50).removeFirst(),
              List.of(30, 40, 50));
        check("single", () -> LinearList.of(10), List.of(10));
        check("empty", LinearList::new, List.of());
        System.out.println("LinearListIndexBounds: PASS");
    }

    private static void check(String state, Supplier<LinearList<Integer>> make, List<Integer> expected) {
        LinearList<Integer> list = make.get();
        checkContents(state, list, expected);
        int size = expected.size();
        for (long index : outside(size, true)) {
            rejectsSet(state, list, expected, index);
        }
        for (long index : outside(size, false)) {
            rejectsReads(state, list, expected, index);
        }
        rejectsSlices(state, list, expected);
        rejectsViewWrites(state, list, expected);
        if (size == 0) {
            rejectsEmptyEnds(state, list);
        } else {
            acceptsInPlace(state, make.get(), expected, 0);
            acceptsInPlace(state, make.get(), expected, size - 1);
        }
        acceptsAppend(state, make.get(), expected);
    }

    /** Indexes outside [0, size] for set (inclusive) or [0, size) for reads, near and far. */
    private static List<Long> outside(int size, boolean inclusive) {
        long first = inclusive ? size + 1L : size;
        long[] candidates = {-1, -2, -4, -size, -(size + 1L), first, first + 1, first + 3, size + 4L,
                             Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE + 1L,
                             1L << 32, -(1L << 32), Long.MAX_VALUE, Long.MIN_VALUE};
        List<Long> result = new ArrayList<>();
        for (long index : candidates) {
            boolean valid = index >= 0 && (inclusive ? index <= size : index < size);
            if (!valid && !result.contains(index)) {
                result.add(index);
            }
        }
        return result;
    }

    private static void rejectsSet(String state, LinearList<Integer> list, List<Integer> expected, long index) {
        int hash = list.hashCode();
        expectOutOfBounds(state, "set(" + index + ")", list, expected, () -> list.set(index, SENTINEL));
        if (list.hashCode() != hash) {
            throw new AssertionError(state + ": rejected set(" + index + ") changed the hash");
        }
    }

    private static void rejectsReads(String state, LinearList<Integer> list, List<Integer> expected, long index) {
        expectOutOfBounds(state, "nth(" + index + ")", list, expected, () -> list.nth(index));
        AtomicInteger calls = new AtomicInteger();
        expectOutOfBounds(state, "update(" + index + ")", list, expected,
                          () -> list.update(index, value -> { calls.incrementAndGet(); return SENTINEL; }));
        if (calls.get() != 0) {
            throw new AssertionError(state + ": update(" + index + ") called its function");
        }
        if (index >= Integer.MIN_VALUE && index <= Integer.MAX_VALUE) {
            int narrow = (int) index;
            expectOutOfBounds(state, "toList().get(" + narrow + ")", list, expected,
                              () -> list.toList().get(narrow));
        }
    }

    private static void rejectsSlices(String state, LinearList<Integer> list, List<Integer> expected) {
        long size = expected.size();
        expectOutOfBounds(state, "slice(-1, size)", list, expected, () -> list.slice(-1, size));
        expectOutOfBounds(state, "slice(0, size + 1)", list, expected, () -> list.slice(0, size + 1));
        expectOutOfBounds(state, "slice(Long.MIN_VALUE, 1)", list, expected, () -> list.slice(Long.MIN_VALUE, 1));
        if (!expected.equals(list.slice(0, size).stream().toList())) {
            throw new AssertionError(state + ": slice(0, size) is not the whole list");
        }
    }

    private static void rejectsViewWrites(String state, LinearList<Integer> list, List<Integer> expected) {
        java.util.List<Integer> view = list.toList();
        int size = expected.size();
        for (int index : new int[] {-1, 0, Math.max(0, size - 1), size, size + 1, Integer.MAX_VALUE}) {
            expectUnsupported(state, "toList().set(" + index + ")", list, expected, () -> view.set(index, SENTINEL));
            expectUnsupported(state, "toList().add(" + index + ")", list, expected, () -> view.add(index, SENTINEL));
            expectUnsupported(state, "toList().remove(" + index + ")", list, expected, () -> view.remove(index));
        }
    }

    private static void rejectsEmptyEnds(String state, LinearList<Integer> list) {
        List<Integer> none = List.of();
        expectOutOfBounds(state, "first()", list, none, list::first);
        expectOutOfBounds(state, "last()", list, none, list::last);
        expectOutOfBounds(state, "popFirst()", list, none, list::popFirst);
        expectOutOfBounds(state, "popLast()", list, none, list::popLast);
    }

    private static void acceptsInPlace(String state, LinearList<Integer> list, List<Integer> expected, int index) {
        List<Integer> changed = new ArrayList<>(expected);
        changed.set(index, 70 + index);
        if (list.set(index, 70 + index) != list) {
            throw new AssertionError(state + ": set(" + index + ") returned another list");
        }
        checkContents(state + " after set(" + index + ")", list, changed);
        if (list.nth(index) != 70 + index || list.toList().get(index) != 70 + index) {
            throw new AssertionError(state + ": nth/get(" + index + ") misses the new value");
        }
        changed.set(index, 90 + index);
        list.update(index, value -> value + 20);
        checkContents(state + " after update(" + index + ")", list, changed);
        if (list.hashCode() != LinearList.from(changed).hashCode()) {
            throw new AssertionError(state + ": stale hash after writes at " + index);
        }
    }

    private static void acceptsAppend(String state, LinearList<Integer> list, List<Integer> expected) {
        List<Integer> changed = new ArrayList<>(expected);
        changed.add(60);
        if (list.set(expected.size(), 60) != list) {
            throw new AssertionError(state + ": set(size) returned another list");
        }
        checkContents(state + " after set(size)", list, changed);
    }

    private static void expectOutOfBounds(String state, String call, IList<Integer> list, List<Integer> expected,
                                          Runnable action) {
        try {
            action.run();
        } catch (IndexOutOfBoundsException expectedException) {
            checkContents(state + " after rejected " + call, list, expected);
            return;
        }
        throw new AssertionError(state + ": " + call + " was accepted for " + expected + ", leaving " + list);
    }

    private static void expectUnsupported(String state, String call, IList<Integer> list, List<Integer> expected,
                                          Runnable action) {
        try {
            action.run();
        } catch (UnsupportedOperationException expectedException) {
            checkContents(state + " after rejected " + call, list, expected);
            return;
        }
        throw new AssertionError(state + ": " + call + " was accepted for " + expected + ", leaving " + list);
    }

    private static void checkContents(String state, IList<Integer> list, List<Integer> expected) {
        List<Integer> actual = new ArrayList<>();
        for (Integer value : list) {
            actual.add(value);
        }
        if (list.size() != expected.size() || !expected.equals(actual)) {
            throw new AssertionError(state + ": expected " + expected + ", got " + actual);
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!expected.get(i).equals(list.nth(i))) {
                throw new AssertionError(state + ": nth(" + i + ") = " + list.nth(i) + ", expected " + expected.get(i));
            }
        }
    }
}

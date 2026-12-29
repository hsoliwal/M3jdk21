// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Hitesh Soliwal and contributors.
package jdk.m3.collections;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import jdk.internal.m3.collections.FilteredLists;

/**
 * Required existing JNI selector oracle. Every Java predicate stays in Java;
 * only precomputed primitive row-position masks cross the JNI boundary.
 */
public final class FilteredCursorStateNativeProof {
    private static long checks;

    private FilteredCursorStateNativeProof() { }

    public static void main(String[] args) {
        if (!IndexMaskCompactor.nativeAvailable()) {
            throw new AssertionError("existing M3 index-mask JNI selector unavailable");
        }
        Random random = new Random(0x4d33434d534b2026L);
        for (int trial = 0; trial < 700; trial++) {
            int size = random.nextInt(180);
            List<Integer> values = new ArrayList<>(size);
            byte[] accepted = new byte[size];
            for (int index = 0; index < size; index++) {
                int value = random.nextInt(15) - 7;
                values.add(value);
                if ((value & 1) == 0) accepted[index] = 1;
            }
            int[] selected = IndexMaskCompactor.selectPositions(
                    accepted, 1, IndexMaskCompactor.Backend.NATIVE_REQUIRED);
            int[] javaSelected = IndexMaskCompactor.selectPositions(
                    accepted, 1, IndexMaskCompactor.Backend.JAVA);
            equal(true, Arrays.equals(javaSelected, selected),
                    "existing JNI selector exactly equals Java primitive oracle");
            List<Integer> expected = new ArrayList<>(selected.length);
            for (int physical : selected) expected.add(values.get(physical));
            equal(expected, copy(FilteredLists.filtered(
                    new ArrayList<>(values), value -> (value & 1) == 0)),
                    "live list selection versus existing JNI ordinal masks");
            equal(expected, copy(FilteredViews.filter(
                    (Collection<Integer>) values, value -> (value & 1) == 0)),
                    "read-only backed wrapper selection versus existing JNI masks");
            Deque<Integer> deque = new ArrayDeque<>(values);
            equal(expected, copy(FilteredDeques.filtered(
                    deque, value -> (value & 1) == 0)),
                    "deque selection versus existing JNI masks");
            if (selected.length > 0) {
                int sourceOrdinal = selected[0];
                selected[0] = -1;
                int[] fresh = IndexMaskCompactor.selectPositions(
                        accepted, 1, IndexMaskCompactor.Backend.NATIVE_REQUIRED);
                equal(sourceOrdinal, fresh[0],
                        "JNI position result is detached from later native selection");
                equal(expected.getFirst(), values.get(sourceOrdinal),
                        "original source is unaffected by native output mutation");
            }
        }
        verifyMaskAndChunkBoundaries();
        System.out.println("PASS M3FilteredCursorStateNativeProof checks=" + checks
                + " modes=Java-backed+native-required");
    }

    /** Exhaustive unsigned masks at empty, word and JNI chunk boundaries. */
    private static void verifyMaskAndChunkBoundaries() {
        for (int size : new int[]{0, 1, 2, 127, 128, 255, 256, 257, 511, 512, 513, 1023}) {
            byte[] states = new byte[size];
            for (int i = 0; i < size; i++) states[i] = (byte) (i * 73 + 19);
            byte[] original = states.clone();
            for (int mask = 0; mask <= 255; mask++) {
                int required = mask;
                int[] expected = java.util.stream.IntStream.range(0, size)
                        .filter(i -> ((original[i] & 255) & required) == required).toArray();
                int[] nativeResult = IndexMaskCompactor.selectPositions(
                        states, mask, IndexMaskCompactor.Backend.NATIVE_REQUIRED);
                equal(true, Arrays.equals(expected, nativeResult),
                        "native unsigned mask and chunk boundary");
                equal(true, Arrays.equals(expected, IndexMaskCompactor.selectPositions(
                        states, mask, IndexMaskCompactor.Backend.JAVA)),
                        "Java unsigned mask and chunk boundary");
                equal(true, Arrays.equals(original, states), "state input unchanged");
            }
        }
    }

    private static <T> List<T> copy(Iterable<T> source) {
        List<T> result = new ArrayList<>();
        for (T item : source) result.add(item);
        return result;
    }

    private static void equal(Object expected, Object actual, String why) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(why + " expected=" + expected + " actual=" + actual);
        }
    }
}

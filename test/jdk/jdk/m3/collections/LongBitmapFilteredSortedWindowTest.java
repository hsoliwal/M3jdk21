/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * @test
 * @summary Sorted sliced bitmap snapshots retain occurrence identities through JNI refinement
 * @requires (os.family == "linux" | os.family == "mac" | os.family == "windows")
 * @modules jdk.m3.collections/jdk.internal.m3.collections.bits
 * @run main/othervm -Xcheck:jni LongBitmapFilteredSortedWindowTest
 */
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongPredicate;
import jdk.internal.m3.collections.bits.LongBitmapFilteredSnapshot;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.LongIndexProjection;

public final class LongBitmapFilteredSortedWindowTest {
    private static final int SLICE_START = 5;
    private static final int NATIVE_CHUNK = 256;
    private static final int[] WIDTHS = {0, 1, 63, 64, 65, NATIVE_CHUNK - 1,
            NATIVE_CHUNK, NATIVE_CHUNK + 1, 2 * NATIVE_CHUNK - 1,
            2 * NATIVE_CHUNK, 2 * NATIVE_CHUNK + 1, 3 * NATIVE_CHUNK + 1};
    private static int checks;

    private static long[] input(int width) {
        long[] source = new long[SLICE_START + width + 13];
        for (int i = 0; i < source.length; i++) {
            source[i] = switch (i % 13) {
                case 0 -> Long.MIN_VALUE;
                case 12 -> Long.MAX_VALUE;
                default -> i * 47 % 13 - 6;
            };
        }
        return source;
    }

    private static Comparator<Integer> order(long[] source, boolean descending) {
        Comparator<Integer> comparator = Comparator.comparingLong(id -> source[id]);
        return descending ? comparator.reversed() : comparator;
    }

    private static void check(boolean predicate, String message) {
        checks++;
        if (!predicate) throw new AssertionError(message);
    }

    private record Selection(long[] source, List<Integer> input, List<Integer> retained) {
        private static Selection expected(long[] source, List<Integer> input, int phase) {
            List<Integer> retained = new ArrayList<>();
            for (int ordinal = 0; ordinal < input.size(); ordinal++) {
                if (admits(ordinal, phase)) retained.add(input.get(ordinal));
            }
            return new Selection(source, input, retained);
        }

        private static boolean admits(int ordinal, int phase) {
            return switch (phase) {
                case 0 -> ordinal % 7 != 3;
                case 1 -> (ordinal & 1) == 0 || ordinal % NATIVE_CHUNK == NATIVE_CHUNK - 1;
                case 2 -> false;
                case 3 -> true;
                default -> throw new AssertionError("unknown phase");
            };
        }

        private void verifyCalls(RecordingPredicate predicate) {
            check(predicate.ordinal == input.size(), "predicate visit count");
        }

        private List<Integer> reversedWindow(boolean descending) {
            List<Integer> reordered = new ArrayList<>(retained);
            reordered.sort(order(source, descending));
            int middle = Math.min(3, reordered.size());
            int end = Math.max(middle, reordered.size() - 2);
            return new ArrayList<>(reordered.subList(middle, end));
        }

        private void verify(LongBitmapFilteredSnapshot actual) {
            check(actual.size() == retained.size(), "selected cardinality");
            long[] materialized = actual.toArray();
            check(materialized.length == retained.size(), "materialized cardinality");
            BitSet expectedMask = new BitSet(source.length);
            for (int ordinal = 0; ordinal < retained.size(); ordinal++) {
                int id = retained.get(ordinal);
                check(actual.physicalIndex(ordinal) == id, "stable physical identity at " + ordinal);
                check(actual.get(ordinal) == source[id], "indexed value at " + ordinal);
                check(materialized[ordinal] == source[id], "materialized value at " + ordinal);
                expectedMask.set(id);
            }
            check(expectedMask.equals(actual.physicalMaskCopy()), "detached physical admission mask");
        }
    }

    private static final class RecordingPredicate implements LongPredicate {
        private final Selection expected;
        private final int phase;
        private int ordinal;

        private RecordingPredicate(Selection expected, int phase) {
            this.expected = expected;
            this.phase = phase;
        }

        @Override
        public boolean test(long value) {
            check(ordinal < expected.input().size(), "too many predicate callbacks");
            int id = expected.input().get(ordinal);
            check(value == expected.source()[id], "predicate encounter order at " + ordinal);
            return Selection.admits(ordinal++, phase);
        }
    }

    private static void verifyRefinements(
            LongBitmapFilteredSnapshot sortedSlice, long[] source, List<Integer> expectedInput,
            IndexMaskCompactor.Backend backend) {
        for (int phase = 1; phase <= 3; phase++) {
            Selection expected = Selection.expected(source, expectedInput, phase);
            RecordingPredicate predicate = new RecordingPredicate(expected, phase);
            LongBitmapFilteredSnapshot refined = sortedSlice.filtered(predicate, backend);
            expected.verify(refined);
            expected.verifyCalls(predicate);
        }
    }

    private static void verify(int width, boolean descending, IndexMaskCompactor.Backend backend) {
        long[] source = input(width);
        LongIndexProjection copy = LongIndexProjection.snapshot(source);
        List<Integer> ids = new ArrayList<>(source.length);
        for (int i = 0; i < source.length; i++) ids.add(i);
        ids.sort(order(source, descending));
        List<Integer> expectedInput = new ArrayList<>(ids.subList(SLICE_START, SLICE_START + width));
        LongIndexProjection sorted = descending ? copy.sortedDescending() : copy.sortedAscending();
        LongIndexProjection window = sorted.slice(SLICE_START, width);
        // Poison the mutable caller array after the snapshot but keep a separate oracle.
        Arrays.fill(source, 12345);
        long[] oracle = input(width);
        Selection expected = Selection.expected(oracle, expectedInput, 0);
        RecordingPredicate predicate = new RecordingPredicate(expected, 0);
        LongBitmapFilteredSnapshot selected = LongBitmapFilteredSnapshot.fromProjection(
                window, predicate, backend);
        expected.verify(selected);
        expected.verifyCalls(predicate);

        LongBitmapFilteredSnapshot reversed = descending ? selected.sortedAscending()
                : selected.sortedDescending();
        int offset = Math.min(3, selected.size());
        int end = Math.max(offset, selected.size() - 2);
        LongBitmapFilteredSnapshot reversedSlice = reversed.slice(offset, end - offset);
        verifyRefinements(reversedSlice, oracle, expected.reversedWindow(!descending), backend);
        expected.verify(selected);
        expected.verifyCalls(predicate);
    }

    public static void main(String[] args) {
        if (!IndexMaskCompactor.nativeAvailable()) {
            throw new AssertionError("owning m3_collections_mask JNI library unavailable");
        }
        for (IndexMaskCompactor.Backend backend : IndexMaskCompactor.Backend.values()) {
            for (int width : WIDTHS) {
                verify(width, false, backend);
                verify(width, true, backend);
            }
        }
        System.out.println("PASS LongBitmapFilteredSortedWindowTest checks=" + checks);
    }
}

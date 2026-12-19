/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test id=copies
 * @summary A failed Get&lt;Type&gt;ArrayElements copy is reported as OutOfMemoryError
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeArrayCopyFailure.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:3m:oom
 *      -Dm3.collections.lane.native=true -Dm3.matcollections.jni=true
 *      jdk.internal.m3.collections.NativeArrayCopyFailure copies
 */

/*
 * @test id=critical
 * @summary A failed GetPrimitiveArrayCritical is reported as OutOfMemoryError
 * @comment The checked JNI functions copy critical arrays too, so the limit applies to them. They
 *          keep the GC locked after a failed copy, so this run needs a VM that never collects.
 * @requires vm.gc.Epsilon
 * @modules jdk.m3.collections/jdk.internal.m3.collections
 * @compile --patch-module jdk.m3.collections=${test.src} NativeArrayCopyFailure.java
 * @run main/othervm --patch-module jdk.m3.collections=${test.classes}
 *      -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:3m:oom -Xcheck:jni
 *      -XX:+UnlockExperimentalVMOptions -XX:+UseEpsilonGC -Xmx1g
 *      -Dm3.collections.rank.native=true
 *      jdk.internal.m3.collections.NativeArrayCopyFailure critical
 */
package jdk.internal.m3.collections;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import jdk.internal.m3.collections.mat.IntFilterKernel;
import jdk.internal.m3.collections.packed.PackedNative;
import jdk.m3.arrays.IntPostingIndex;
import jdk.m3.collections.IndexMaskCompactor;
import jdk.m3.collections.LongAddressKernel;
import jdk.m3.collections.SpanIndex;

/**
 * The VM options make the copy of a large array fail. JNI then returns NULL and HotSpot throws
 * nothing, so a kernel that only returns leaves zeros or old values that look like an answer.
 * Growing inputs move the failure through every array of a kernel: each call has to be exact or
 * throw OutOfMemoryError. The libraries are optional: a kernel without its library is only named,
 * unless m3.test.native.required is set.
 */
public final class NativeArrayCopyFailure {
    private static final int LIMIT = 512 * 1024;
    private static final int ROWS = 300;
    private static final String MATRIX_LIBRARY = "m3.matmatrix.native.path";
    private static final IndexMaskCompactor.Backend NATIVE =
            IndexMaskCompactor.Backend.NATIVE_REQUIRED;

    private static final List<String> FAILURES = new ArrayList<>();
    private static int step;

    private NativeArrayCopyFailure() { }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "copies" -> copies();
            case "critical" -> critical();
            default -> throw new IllegalArgumentException(args[0]);
        }
        if (!FAILURES.isEmpty()) throw new AssertionError(String.join("; ", FAILURES));
    }

    private static void copies() {
        step = 16 * 1024;
        boolean lanes = LaneAlgorithms.partition3NativeAvailable();
        sweep("long partition", lanes, NativeArrayCopyFailure::partitionLongs);
        sweep("int partition", lanes, NativeArrayCopyFailure::partitionInts);
        boolean packed = PackedNative.nativeAvailable();
        sweep("pack", packed, NativeArrayCopyFailure::pack);
        sweep("unpack", packed, NativeArrayCopyFailure::unpack);
        sweep("int filter", IntFilterKernel.nativeAvailable(), NativeArrayCopyFailure::filter);
        Path arrays = library("m3_arrays");
        if (arrays != null) IntPostingIndex.loadNative(arrays);
        sweep("posting union", arrays != null, rows -> postings(rows, true));
        sweep("posting intersection", arrays != null, rows -> postings(rows, false));
        if (arrays != null) System.setProperty(MATRIX_LIBRARY, arrays.toString());
        sweep("array bit matrix", arrays != null && jdk.m3.arrays.BitMatrix.nativeAvailable(),
                NativeArrayCopyFailure::transposeArrays);
        Path matrix = library("m3_mat_bitmatrix");
        if (matrix != null) System.setProperty(MATRIX_LIBRARY, matrix.toString());
        sweep("collection bit matrix",
                matrix != null && jdk.internal.m3.collections.mat.BitMatrix.nativeAvailable(),
                NativeArrayCopyFailure::transposeCollections);
    }

    private static void critical() {
        step = 32 * 1024;
        boolean addresses = LongAddressKernel.nativeAvailable();
        sweep("gather", addresses, NativeArrayCopyFailure::gather);
        sweep("masked gather", addresses, NativeArrayCopyFailure::gatherSelected);
        boolean ranks = LongRankBatchNative.nativeAvailable();
        sweep("equal ranges", ranks, NativeArrayCopyFailure::equalRanges);
        sweep("equal range window", ranks, NativeArrayCopyFailure::equalRangeWindow);
        sweep("lower bounds", ranks, NativeArrayCopyFailure::lowerBounds);
        sweep("range counts", ranks, NativeArrayCopyFailure::rangeCounts);
        sweep("merged selection", ranks, NativeArrayCopyFailure::selectMerged);
        sweep("floor indices", ranks, NativeArrayCopyFailure::floorIndices);
        sweep("closest windows", ranks, NativeArrayCopyFailure::closestWindows);
        sweep("object signals", ObjectSignalOps.available(), NativeArrayCopyFailure::signals);
        boolean spans = SpanIndex.nativeAvailable();
        sweep("span batch", spans, rows -> spans(rows, false));
        sweep("span window", spans, rows -> spans(rows, true));
    }

    private static void sweep(String kernel, boolean available, IntConsumer call) {
        if (!available) {
            if (Boolean.getBoolean("m3.test.native.required")) {
                FAILURES.add(kernel + ": native library not loaded");
            }
            System.out.println("SKIPPED " + kernel + ", no native library");
            return;
        }
        int exact = 0;
        int refused = 0;
        for (int size = step; size <= LIMIT; size += step) {
            try {
                call.accept(size);
                exact++;
            } catch (OutOfMemoryError expected) {
                refused++;
            } catch (RuntimeException | AssertionError | LinkageError wrong) {
                FAILURES.add(kernel + " of " + size + ": " + wrong);
                return;
            }
        }
        System.out.println("PASS " + kernel + " exact=" + exact + " refused=" + refused);
        if (exact == 0 || refused == 0) FAILURES.add(kernel + ": limit not crossed");
    }

    private static void partitionLongs(int size) {
        long[] lane = new long[size];
        for (int row = 0; row < size; row++) lane[row] = row % 3;
        long bounds = LaneAlgorithms.partition3Prepared(lane, 0, size, 1L, true);
        for (int row = 0; row < size; row++) partitioned(bounds, row, Long.compare(lane[row], 1L));
    }

    private static void partitionInts(int size) {
        int rows = 2 * size;
        int[] lane = new int[rows];
        for (int row = 0; row < rows; row++) lane[row] = row % 3;
        long bounds = LaneAlgorithms.partition3Prepared(lane, 0, rows, 1, true);
        for (int row = 0; row < rows; row++) {
            partitioned(bounds, row, Integer.compare(lane[row], 1));
        }
    }

    private static void partitioned(long bounds, int row, int order) {
        int low = (int) (bounds >>> 32);
        int high = (int) bounds;
        equal(row < low ? -1 : row < high ? 0 : 1, order, row);
    }

    private static void pack(int size) {
        long[] values = new long[size];
        for (int row = 0; row < size; row++) values[row] = row & 0xff;
        same(PackedNative.pack(values, 8, false, false), PackedNative.pack(values, 8, false, true));
    }

    private static void unpack(int size) {
        long[] values = new long[size];
        for (int row = 0; row < size; row++) values[row] = row & 0xff;
        long[] words = PackedNative.pack(values, 8, false, false);
        same(values, PackedNative.unpack(words, size, 8, false, true));
    }

    private static void filter(int size) {
        int[] values = new int[size];
        for (int row = 0; row < size; row++) values[row] = row;
        int[] found = IntFilterKernel.indicesGreaterOrEqualNative(values, size - 2);
        if (!Arrays.equals(new int[] {size - 2, size - 1}, found)) {
            throw new AssertionError("filtered " + Arrays.toString(found));
        }
    }

    /** The index compares the native answer with the Java answer itself. */
    private static void postings(int size, boolean union) {
        int[] keys = new int[size];
        for (int row = 0; row < size; row++) keys[row] = row / 2;
        IntPostingIndex index = IntPostingIndex.ofKeys(keys);
        if (union) {
            index.countAny(IntPostingIndex.Backend.NATIVE_REQUIRED, 1, 2);
            index.any(IntPostingIndex.Backend.NATIVE_REQUIRED, 1, 2);
        } else {
            index.countAll(IntPostingIndex.Backend.NATIVE_REQUIRED, 1);
            index.all(IntPostingIndex.Backend.NATIVE_REQUIRED, 1);
        }
    }

    /** A transposed matrix is compared with the Java answer by the matrix itself. */
    private static void transposeArrays(int size) {
        jdk.m3.arrays.BitMatrix.builder(size / 8, 512).set(3, 5).build()
                .transpose(jdk.m3.arrays.BitMatrix.Backend.NATIVE_REQUIRED);
    }

    private static void transposeCollections(int size) {
        jdk.internal.m3.collections.mat.BitMatrix.builder(size / 8, 512).set(3, 5).build()
                .transpose(jdk.internal.m3.collections.mat.BitMatrix.Backend.NATIVE_REQUIRED);
    }

    private static void gather(int size) {
        int[] addresses = new int[ROWS];
        for (int row = 0; row < ROWS; row++) addresses[row] = ROWS - row;
        long[] gathered = LongAddressKernel.gather(ascending(size), addresses, 0, ROWS, NATIVE);
        for (int row = 0; row < ROWS; row++) equal(ROWS - row, gathered[row], row);
    }

    private static void gatherSelected(int size) {
        int[] addresses = new int[ROWS];
        for (int row = 0; row < ROWS; row++) addresses[row] = ROWS - row;
        long[] gathered = new long[ROWS];
        int count = LongAddressKernel.gatherSelectedInto(ascending(size), addresses,
                new byte[ROWS], 0, ROWS, gathered, 0, 0, 0, NATIVE);
        equal(ROWS, count, -1);
        for (int row = 0; row < ROWS; row++) equal(ROWS - row, gathered[row], row);
    }

    /** The older entry point has no Java caller left, but the library still exports it. */
    private static void equalRanges(int size) {
        int[] pairs = new int[2 * ROWS];
        try {
            Method kernel = LongRankBatchNative.class.getDeclaredMethod("equalRanges0",
                    long[].class, long[].class, int[].class);
            kernel.setAccessible(true);
            kernel.invoke(null, ascending(size), queries(), pairs);
        } catch (InvocationTargetException thrown) {
            if (thrown.getCause() instanceof OutOfMemoryError refused) throw refused;
            throw new AssertionError(thrown.getCause());
        } catch (ReflectiveOperationException changed) {
            throw new AssertionError(changed);
        }
        checkRanges(pairs);
    }

    private static void equalRangeWindow(int size) {
        int[] pairs = new int[2 * ROWS];
        LongRankBatchNative.equalRangesInto(ascending(size), queries(), 0, ROWS, pairs, 0, true);
        checkRanges(pairs);
    }

    private static void checkRanges(int[] pairs) {
        for (int row = 0; row < ROWS; row++) {
            equal(row + 1, pairs[2 * row], row);
            equal(row + 2, pairs[2 * row + 1], row);
        }
    }

    private static void lowerBounds(int size) {
        int[] found = new int[ROWS];
        LongRankBatchNative.lowerBoundsInto(ascending(size), queries(), 0, ROWS, found, 0);
        for (int row = 0; row < ROWS; row++) equal(row + 1, found[row], row);
    }

    private static void rangeCounts(int size) {
        long[] from = queries();
        long[] to = new long[ROWS];
        for (int row = 0; row < ROWS; row++) to[row] = from[row] + 7;
        int[] counts = new int[ROWS];
        LongRankBatchNative.rangeCountInto(ascending(size), from, to, 0, ROWS, counts, 0);
        for (int row = 0; row < ROWS; row++) equal(7, counts[row], row);
    }

    private static void selectMerged(int size) {
        long[] left = new long[size];
        long[] right = new long[size];
        for (int row = 0; row < size; row++) {
            left[row] = 2L * row;
            right[row] = 2L * row + 1;
        }
        long[] selected = new long[ROWS];
        LongRankBatchNative.selectMergedInto(left, right, queries(), 0, ROWS, selected, 0, true);
        for (int row = 0; row < ROWS; row++) equal(row + 1, selected[row], row);
    }

    private static void floorIndices(int size) {
        int[] found = new int[ROWS];
        LongRankBatchNative.floorIndicesInto(
                ascending(size), queries(), 0, ROWS, found, 0, true);
        for (int row = 0; row < ROWS; row++) equal(row + 1, found[row], row);
    }

    private static void closestWindows(int size) {
        int[] starts = new int[ROWS];
        LongRankBatchNative.closestWindowStartsInto(
                ascending(size), queries(), 0, ROWS, 1, starts, 0, true);
        for (int row = 0; row < ROWS; row++) equal(row + 1, starts[row], row);
    }

    private static void signals(int size) {
        int words = size / Long.SIZE;
        long[] planes = new long[Long.SIZE * words];
        Arrays.fill(planes, 2 * words, 3 * words, 0xffL);
        long[] selected = new long[words];
        Arrays.fill(selected, -1L);
        ObjectSignalOps.applyFeatureMasks(planes, words, 1L << 2, 1L << 3, selected);
        for (int word = 0; word < words; word++) equal(0xffL, selected[word], word);
    }

    private static void spans(int size, boolean window) {
        SpanIndex index = new SpanIndex();
        for (int span = 0; span < size / 2; span++) index.add(2 * span, 2L * span + 1, 0);
        SpanIndex.Snapshot snapshot = index.snapshot(0, 0);
        int[] rows = new int[ROWS];
        for (int row = 0; row < ROWS; row++) rows[row] = 2 * row + 1;
        int[] found = new int[ROWS];
        if (window) {
            snapshot.earliestCoveringInto(
                    rows, 0, ROWS, found, 0, SpanIndex.Backend.NATIVE_REQUIRED);
        } else {
            found = snapshot.earliestCoveringBatch(rows, SpanIndex.Backend.NATIVE_REQUIRED);
        }
        if (found == null) throw new AssertionError("no answer");
        for (int row = 0; row < ROWS; row++) equal(2 * row, found[row], row);
    }

    private static long[] ascending(int size) {
        long[] values = new long[size];
        for (int row = 0; row < size; row++) values[row] = row;
        return values;
    }

    private static long[] queries() {
        long[] queries = new long[ROWS];
        for (int row = 0; row < ROWS; row++) queries[row] = row + 1;
        return queries;
    }

    private static void same(long[] expected, long[] actual) {
        if (actual == null) throw new AssertionError("no answer");
        if (!Arrays.equals(expected, actual)) throw new AssertionError("wrong answer");
    }

    private static void equal(long expected, long actual, int row) {
        if (expected != actual) {
            throw new AssertionError("row " + row + ": expected " + expected + " but got "
                    + actual);
        }
    }

    /** Finds a library that its owner loads by path. */
    private static Path library(String name) {
        String file = System.mapLibraryName(name);
        String image = System.getProperty("java.home") + File.separator;
        String path = System.getProperty("java.library.path", "") + File.pathSeparator
                + image + "lib" + File.pathSeparator + image + "bin";
        for (String directory : path.split(File.pathSeparator)) {
            Path library = Path.of(directory.isEmpty() ? "." : directory, file);
            if (Files.isRegularFile(library)) return library.toAbsolutePath();
        }
        return null;
    }
}

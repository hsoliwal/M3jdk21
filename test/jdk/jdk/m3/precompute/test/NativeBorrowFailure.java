/*
 * SPDX-FileCopyrightText: 2026 Hitesh Soliwal and Contributors to the Synexia Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * @test
 * @summary A failed JNI array copy must not publish zero tuple values or codebook codes
 * @modules java.base/jdk.m3.precompute
 * @run main/othervm -XX:+UnlockDiagnosticVMOptions -XX:NativeMemoryTracking=summary
 *      -XX:MallocLimit=internal:3m:oom jdk.m3.precompute.test.NativeBorrowFailure
 */
package jdk.m3.precompute.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.IntConsumer;
import jdk.m3.precompute.FrozenLongTupleIndex;
import jdk.m3.precompute.IndexPrecomputeCapability;
import jdk.m3.precompute.NativePrecomputeOps;

/**
 * The VM option makes a large Get&lt;Type&gt;ArrayElements copy return NULL, and the VM does not
 * throw for it. Growing batches move the failure through every array of the two kernels: each
 * call has to return exact values or throw OutOfMemoryError. The tuple kernel is checked when
 * m3.precompute.native.path names its optional library.
 */
public final class NativeBorrowFailure {
    private static final int STEP = 16 * 1024;
    private static final int LIMIT = 512 * 1024;

    private NativeBorrowFailure() { }

    public static void main(String[] args) {
        String image = System.getProperty("java.home");
        String name = System.mapLibraryName("m3_ncm");
        Path library = Path.of(image, "lib", name);
        if (!Files.isRegularFile(library)) library = Path.of(image, "bin", name);
        boolean present = Files.isRegularFile(library);
        if (present && System.getProperty("m3.ncm.library") == null) {
            System.setProperty("m3.ncm.library", library.toString());
        }
        boolean codes = NativePrecomputeOps.ncmCodebookAvailable();
        if (present && !codes) throw new AssertionError("codebook kernel not loaded: " + library);
        if (codes) sweep("codebook", NativeBorrowFailure::nearestCodes);
        boolean tuples = NativePrecomputeOps.tuplesAvailable();
        if (tuples) sweep("tuple", NativeBorrowFailure::lookupTuples);
        System.out.println("PASS codebook=" + codes + " tuple=" + tuples);
    }

    private static void sweep(String kernel, IntConsumer batch) {
        int exact = 0, refused = 0;
        for (int rows = STEP; rows <= LIMIT; rows += STEP) {
            try {
                batch.accept(rows);
                exact++;
            } catch (OutOfMemoryError expected) {
                refused++;
            }
        }
        System.out.println(kernel + " exact=" + exact + " refused=" + refused);
        if (exact == 0 || refused == 0) throw new AssertionError(kernel + " limit not crossed");
    }

    private static void nearestCodes(int rows) {
        double[] vectors = new double[rows];
        for (int row = 0; row < rows; row++) vectors[row] = row % 4;
        int[] codes = NativePrecomputeOps.nearestNcmCodes(vectors, 0, rows,
                new double[] {3, 2, 1, 0}, 0, 4, 1, 0);
        if (codes == null) throw new AssertionError("no codes for " + rows + " rows");
        for (int row = 0; row < rows; row++) equal(3 - row % 4, codes[row], rows, row);
    }

    private static void lookupTuples(int rows) {
        long[] keys = new long[rows / 4];
        int[] values = new int[keys.length];
        for (int key = 0; key < keys.length; key++) {
            keys[key] = key * 3L;
            values[key] = key + 1;
        }
        FrozenLongTupleIndex index = FrozenLongTupleIndex.freeze(
                IndexPrecomputeCapability.TUPLE_ID, 1, keys, values);
        long[] queries = new long[rows];
        for (int row = 0; row < rows; row++) queries[row] = row;
        int[] found = NativePrecomputeOps.lookupTuples(index, queries, -7, 0);
        for (int row = 0; row < rows; row++) {
            boolean hit = row % 3 == 0 && row / 3 < keys.length;
            equal(hit ? row / 3 + 1 : -7, found[row], rows, row);
        }
    }

    private static void equal(int expected, int actual, int rows, int row) {
        if (expected != actual) {
            throw new AssertionError(rows + " rows, row " + row + ": expected " + expected
                    + " but got " + actual);
        }
    }
}
